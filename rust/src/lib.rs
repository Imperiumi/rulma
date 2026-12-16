use std::{
    collections::{HashMap, HashSet},
    fs,
    panic::AssertUnwindSafe,
    path::Path,
    sync::{Arc, OnceLock},
    time::Duration,
};

use chrono::{Datelike, Local, NaiveDate};
use jni::{
    objects::{JClass, JString},
    sys::jstring,
    JNIEnv,
};
use reqwest::{
    cookie::{CookieStore, Jar},
    Client, Url,
};
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};

type Res<T> = Result<T, Box<dyn std::error::Error + Send + Sync>>;

#[derive(Serialize, Deserialize, Default, Clone)]
struct Cache {
    #[serde(default)]
    cookie: Option<String>,
    #[serde(default)]
    base_url: Option<String>,
    #[serde(default)]
    saved_at: i64,
    #[serde(default)]
    schedule: Value,
    #[serde(default)]
    messages: Value,
    #[serde(default)]
    message_bodies: HashMap<String, String>,
    /// Optional school lunch menu source. Kept in the cache only so a later
    /// sync can tell whether the user still has lunch integration enabled.
    #[serde(default)]
    menu_url: Option<String>,
    /// Normalised `YYYY-MM-DD` -> meal lines. Capped when parsed.
    #[serde(default)]
    meals: HashMap<String, Vec<String>>,
    /// Attendance / lesson notes (tuntimerkinnät) parsed from Wilma's
    /// attendance view. Kept raw enough to resolve the course name and
    /// timetable start time when formatting the overview.
    #[serde(default)]
    attendance: Vec<AttendanceInfo>,
}

#[derive(Serialize, Deserialize, Default, Clone)]
struct AttendanceInfo {
    #[serde(default)]
    date: String,
    #[serde(default)]
    code: String,
    #[serde(default)]
    title: String,
    #[serde(default)]
    detail: String,
    #[serde(default)]
    teacher: String,
}

const MAX_MEALS_PER_DAY: usize = 12;
const MAX_MEAL_DAYS: usize = 400;
const MAX_MEAL_LINE_CHARS: usize = 180;

fn normalize_base_url(raw: &str) -> String {
    let trimmed = raw.trim().trim_end_matches('/');
    // No implicit tenant. Callers must surface an empty result as a
    // "Wilma URL not configured" error instead of silently logging in to a
    // school the user never chose.
    if trimmed.is_empty() {
        return String::new();
    }
    if let Some(rest) = trimmed.strip_prefix("https://") {
        return format!("https://{rest}");
    }
    if let Some(rest) = trimmed.strip_prefix("http://") {
        // Cleartext URLs typed by the user are upgraded, never used as-is.
        return format!("https://{rest}");
    }
    if trimmed.contains("://") {
        return String::new();
    }
    format!("https://{trimmed}")
}

/// Normalise an optional lunch-menu URL. Cleartext links are upgraded to
/// HTTPS; anything with another scheme (or no usable host) is rejected so the
/// reqwest client never has to make a cleartext request.
fn normalize_menu_url(raw: &str) -> Option<String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return None;
    }
    let candidate = if let Some(rest) = trimmed.strip_prefix("https://") {
        format!("https://{rest}")
    } else if let Some(rest) = trimmed.strip_prefix("http://") {
        format!("https://{rest}")
    } else if trimmed.contains("://") {
        return None;
    } else {
        format!("https://{trimmed}")
    };
    let url = Url::parse(&candidate).ok()?;
    if url.scheme() != "https" || url.host_str().map(str::is_empty).unwrap_or(true) {
        return None;
    }
    Some(url.to_string())
}

fn current_year() -> i32 {
    Local::now().year()
}

fn make_date(year: i32, month: u32, day: u32) -> Option<String> {
    NaiveDate::from_ymd_opt(year, month, day).map(|d| d.format("%Y-%m-%d").to_string())
}

fn jamix_date(value: &Value) -> Option<String> {
    let raw = if let Some(number) = value.as_i64() {
        number.to_string()
    } else {
        value.as_str()?.trim().to_string()
    };
    if raw.len() == 8 && raw.bytes().all(|b| b.is_ascii_digit()) {
        let year = raw[0..4].parse::<i32>().ok()?;
        let month = raw[4..6].parse::<u32>().ok()?;
        let day = raw[6..8].parse::<u32>().ok()?;
        return make_date(year, month, day);
    }
    find_date(&raw, current_year()).map(|(date, _, _)| date)
}

fn is_lunch_option(option: &Value) -> bool {
    option
        .get("name")
        .and_then(Value::as_str)
        .map(|name| {
            let lower = name.to_lowercase();
            lower.contains("lounas") || lower.contains("lunch")
        })
        .unwrap_or(false)
}

fn parse_jamix_day(day: &Value, out: &mut HashMap<String, Vec<String>>) {
    let Some(date) = day.get("date").and_then(jamix_date) else {
        return;
    };
    let Some(options) = day.get("mealoptions").and_then(Value::as_array) else {
        return;
    };
    let lunch_only = options.iter().any(is_lunch_option);
    let meals = out.entry(date).or_default();
    for option in options {
        if lunch_only && !is_lunch_option(option) {
            continue;
        }
        let Some(items) = option.get("menuItems").and_then(Value::as_array) else {
            continue;
        };
        for item in items {
            if let Some(name) = item.get("name").and_then(Value::as_str) {
                let cleaned = clean_meal_text(name);
                if !cleaned.is_empty() {
                    meals.push(cleaned);
                }
            }
        }
    }
}

/// Walk the JAMIX response without assuming a single wrapper shape. Menus are
/// usually `[{ menuTypes: [{ menus: [{ days: [...] }] }] }]`, but the parser
/// also accepts a bare menu or day object.
fn parse_jamix_value(value: &Value, out: &mut HashMap<String, Vec<String>>) {
    match value {
        Value::Array(items) => {
            for item in items {
                parse_jamix_value(item, out);
            }
        }
        Value::Object(object) => {
            if let Some(days) = object.get("days").and_then(Value::as_array) {
                for day in days {
                    parse_jamix_day(day, out);
                }
            }
            for key in ["menuTypes", "menus", "mealoptions", "menuItems"] {
                if let Some(child) = object.get(key) {
                    parse_jamix_value(child, out);
                }
            }
        }
        _ => {}
    }
}

fn clean_meal_text(raw: &str) -> String {
    strip_html(raw)
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
}

fn strip_cdata(text: &str) -> &str {
    let trimmed = text.trim();
    if let Some(rest) = trimmed.strip_prefix("<![CDATA[") {
        rest.strip_suffix("]]>").unwrap_or(rest)
    } else {
        trimmed
    }
}

fn extract_element(block: &str, tag: &str) -> Option<String> {
    let lower = block.to_ascii_lowercase();
    let open = format!("<{tag}");
    let close = format!("</{tag}>");
    let start = lower.find(&open)?;
    let after_open = start + lower[start..].find('>')? + 1;
    let end = after_open + lower[after_open..].find(&close)?;
    block.get(after_open..end).map(str::to_string)
}

fn element_blocks<'a>(text: &'a str, tag: &str) -> Vec<&'a str> {
    let lower = text.to_ascii_lowercase();
    let open = format!("<{tag}");
    let close = format!("</{tag}>");
    let mut blocks = Vec::new();
    let mut position = 0;
    while let Some(relative) = lower[position..].find(&open) {
        let start = position + relative;
        let Some(gt) = lower[start..].find('>') else {
            break;
        };
        let content_start = start + gt + 1;
        let Some(end_relative) = lower[content_start..].find(&close) else {
            break;
        };
        let end = content_start + end_relative;
        if let Some(block) = text.get(content_start..end) {
            blocks.push(block);
        }
        position = end + close.len();
    }
    blocks
}

fn iso_date_at(text: &str, start: usize) -> Option<(String, usize)> {
    let candidate = text.get(start..start + 10)?;
    let bytes = candidate.as_bytes();
    if bytes[4] != b'-' || bytes[7] != b'-' {
        return None;
    }
    if !bytes[..4].iter().all(|b| b.is_ascii_digit())
        || !bytes[5..7].iter().all(|b| b.is_ascii_digit())
        || !bytes[8..10].iter().all(|b| b.is_ascii_digit())
    {
        return None;
    }
    let year = candidate[0..4].parse::<i32>().ok()?;
    let month = candidate[5..7].parse::<u32>().ok()?;
    let day = candidate[8..10].parse::<u32>().ok()?;
    if text
        .as_bytes()
        .get(start + 10)
        .map(|b| b.is_ascii_digit())
        .unwrap_or(false)
    {
        return None;
    }
    Some((make_date(year, month, day)?, start + 10))
}

/// Parse `9.11.`, `9.11.2026` and `09.11.26`. The returned end offset lets the
/// caller reuse any text that followed the date on the same line.
fn dot_date_at(text: &str, start: usize, default_year: i32) -> Option<(String, usize)> {
    let bytes = text.as_bytes();
    let mut position = start;
    let day_start = position;
    while position < bytes.len() && position - day_start < 2 && bytes[position].is_ascii_digit() {
        position += 1;
    }
    if position == day_start || bytes.get(position) != Some(&b'.') {
        return None;
    }
    let day = text[day_start..position].parse::<u32>().ok()?;
    position += 1;

    let month_start = position;
    while position < bytes.len() && position - month_start < 2 && bytes[position].is_ascii_digit() {
        position += 1;
    }
    if position == month_start || bytes.get(position) != Some(&b'.') {
        return None;
    }
    let month = text[month_start..position].parse::<u32>().ok()?;
    position += 1;

    let mut year = default_year;
    let year_start = position;
    while position < bytes.len() && position - year_start < 4 && bytes[position].is_ascii_digit() {
        position += 1;
    }
    match position - year_start {
        4 => year = text[year_start..position].parse::<i32>().ok()?,
        2 => {
            let short = text[year_start..position].parse::<i32>().ok()?;
            year = if short < 70 {
                2000 + short
            } else {
                1900 + short
            };
        }
        0 => {}
        _ => position = year_start,
    }
    if bytes
        .get(position)
        .map(|b| b.is_ascii_digit())
        .unwrap_or(false)
    {
        return None;
    }
    Some((make_date(year, month, day)?, position))
}

fn find_date(text: &str, default_year: i32) -> Option<(String, usize, usize)> {
    let bytes = text.as_bytes();
    for (start, byte) in bytes.iter().enumerate() {
        if !byte.is_ascii_digit() {
            continue;
        }
        if let Some((date, end)) = iso_date_at(text, start) {
            return Some((date, start, end));
        }
        if let Some((date, end)) = dot_date_at(text, start, default_year) {
            return Some((date, start, end));
        }
    }
    None
}

fn month_from_token(token: &str) -> Option<u32> {
    let word = token
        .trim_matches(|c: char| !c.is_alphabetic())
        .to_lowercase();
    for (prefix, month) in [
        ("tammi", 1),
        ("helmi", 2),
        ("maalis", 3),
        ("huhti", 4),
        ("touko", 5),
        ("kesä", 6),
        ("heinä", 7),
        ("elo", 8),
        ("syys", 9),
        ("loka", 10),
        ("marras", 11),
        ("joulu", 12),
    ] {
        if word.starts_with(prefix) {
            return Some(month);
        }
    }
    match word.as_str() {
        "jan" | "january" => Some(1),
        "feb" | "february" => Some(2),
        "mar" | "march" => Some(3),
        "apr" | "april" => Some(4),
        "may" => Some(5),
        "jun" | "june" => Some(6),
        "jul" | "july" => Some(7),
        "aug" | "august" => Some(8),
        "sep" | "sept" | "september" => Some(9),
        "oct" | "october" => Some(10),
        "nov" | "november" => Some(11),
        "dec" | "december" => Some(12),
        _ => None,
    }
}

/// Handles RFC 822 / Atom-style dates such as `Mon, 14 Dec 2026 10:00:00`.
fn find_rfc_date(text: &str, default_year: i32) -> Option<String> {
    let cleaned = text.replace(',', " ");
    let tokens: Vec<&str> = cleaned.split_whitespace().collect();
    for (index, token) in tokens.iter().enumerate() {
        let Some(month) = month_from_token(token) else {
            continue;
        };
        let Some(day) = index
            .checked_sub(1)
            .and_then(|i| tokens[i].parse::<u32>().ok())
        else {
            continue;
        };
        let year = tokens
            .get(index + 1)
            .and_then(|token| {
                let digits: String = token.chars().take_while(|c| c.is_ascii_digit()).collect();
                if digits.len() == 4 {
                    digits.parse::<i32>().ok()
                } else {
                    None
                }
            })
            .unwrap_or(default_year);
        if let Some(date) = make_date(year, month, day) {
            return Some(date);
        }
    }
    None
}

fn decode_entities(input: String) -> String {
    input
        .replace("&nbsp;", " ")
        .replace("&#160;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&auml;", "ä")
        .replace("&Auml;", "Ä")
        .replace("&ouml;", "ö")
        .replace("&Ouml;", "Ö")
        .replace("&aring;", "å")
        .replace("&Aring;", "Å")
        .replace("&mdash;", "–")
        .replace("&ndash;", "–")
}

/// Strip tags but keep block-level boundaries as line breaks. Used by the
/// generic HTML and RSS fallbacks.
fn html_to_lines(input: &str) -> Vec<String> {
    // Decode first: Atom/RSS HTML is often escaped (`&lt;p&gt;`), while CDATA
    // feeds carry real tags. Both become real tags here.
    let decoded = decode_entities(input.to_string());
    let mut text = String::with_capacity(decoded.len());
    let mut in_tag = false;
    let mut tag = String::new();
    for ch in decoded.chars() {
        if in_tag {
            if ch == '>' {
                in_tag = false;
                let name = tag
                    .trim()
                    .trim_start_matches('/')
                    .trim_end_matches('/')
                    .split_whitespace()
                    .next()
                    .unwrap_or("")
                    .to_ascii_lowercase();
                if matches!(
                    name.as_str(),
                    "br" | "p"
                        | "div"
                        | "li"
                        | "tr"
                        | "td"
                        | "th"
                        | "h1"
                        | "h2"
                        | "h3"
                        | "h4"
                        | "h5"
                        | "h6"
                ) {
                    text.push('\n');
                } else {
                    text.push(' ');
                }
                tag.clear();
            } else {
                tag.push(ch);
            }
        } else if ch == '<' {
            in_tag = true;
        } else {
            text.push(ch);
        }
    }
    text.split('\n')
        .map(|line| line.split_whitespace().collect::<Vec<_>>().join(" "))
        .filter(|line| !line.is_empty())
        .collect()
}

fn remove_weekday_words(text: &str) -> String {
    text.split_whitespace()
        .filter(|word| {
            let normalised = word
                .trim_matches(|c: char| !c.is_alphabetic())
                .to_lowercase();
            !matches!(
                normalised.as_str(),
                "maanantai"
                    | "tiistai"
                    | "keskiviikko"
                    | "torstai"
                    | "perjantai"
                    | "lauantai"
                    | "sunnuntai"
                    | "ma"
                    | "ti"
                    | "ke"
                    | "to"
                    | "pe"
                    | "la"
                    | "su"
                    | "monday"
                    | "tuesday"
                    | "wednesday"
                    | "thursday"
                    | "friday"
                    | "saturday"
                    | "sunday"
                    | "mon"
                    | "tue"
                    | "wed"
                    | "thu"
                    | "fri"
                    | "sat"
                    | "sun"
            )
        })
        .collect::<Vec<_>>()
        .join(" ")
}

fn clean_meal_line(line: &str) -> Option<String> {
    let trimmed = line.trim_start_matches(|c: char| {
        c.is_whitespace() || matches!(c, '•' | '*' | '-' | '–' | '—' | '·')
    });
    let cleaned = clean_meal_text(trimmed);
    if cleaned.is_empty() || cleaned.chars().count() > MAX_MEAL_LINE_CHARS {
        return None;
    }
    let lower = cleaned.to_lowercase();
    let heading = lower.trim_end_matches(':').trim();
    if matches!(
        heading,
        "lounas" | "lunch" | "menu" | "ruokalista" | "kasvislounas" | "koululounas"
    ) {
        return None;
    }
    const NOISE_PREFIXES: &[&str] = &[
        "ainesosat",
        "ravintosis",
        "energia",
        "rasva",
        "hiilihydraat",
        "proteiini",
        "suola",
        "hinta",
        "allergeenit",
        "viikko ",
    ];
    if NOISE_PREFIXES
        .iter()
        .any(|prefix| lower.starts_with(prefix))
    {
        return None;
    }
    if remove_weekday_words(&cleaned).is_empty() {
        return None;
    }
    Some(cleaned)
}

fn add_date_grouped_text(text: &str, default_year: i32, out: &mut HashMap<String, Vec<String>>) {
    let mut current: Option<String> = None;
    for line in html_to_lines(text) {
        if let Some((date, start, end)) = find_date(&line, default_year) {
            let before = line.get(..start).unwrap_or("").trim();
            let after = line.get(end..).unwrap_or("").trim();
            let remainder = remove_weekday_words(&format!("{before} {after}"));
            current = Some(date.clone());
            out.entry(date).or_default();
            if !remainder.is_empty() {
                if let Some(meal) = clean_meal_line(&remainder) {
                    if let Some(current) = current.as_ref() {
                        out.entry(current.clone()).or_default().push(meal);
                    }
                }
            }
            continue;
        }
        if let Some(date) = current.as_ref() {
            if let Some(meal) = clean_meal_line(&line) {
                out.entry(date.clone()).or_default().push(meal);
            }
        }
    }
}

fn parse_feed(text: &str, out: &mut HashMap<String, Vec<String>>, default_year: i32) {
    let mut blocks = element_blocks(text, "item");
    blocks.extend(element_blocks(text, "entry"));
    for block in blocks {
        let raw_title = extract_element(block, "title").unwrap_or_default();
        let raw_body = extract_element(block, "content:encoded")
            .or_else(|| extract_element(block, "description"))
            .or_else(|| extract_element(block, "content"))
            .or_else(|| extract_element(block, "summary"))
            .unwrap_or_default();
        let title = strip_cdata(&raw_title).to_string();
        let body = strip_cdata(&raw_body).to_string();
        let title_date = find_date(&title, default_year)
            .map(|(date, _, _)| date)
            .or_else(|| find_rfc_date(&title, default_year));
        let published = extract_element(block, "pubDate")
            .or_else(|| extract_element(block, "updated"))
            .or_else(|| extract_element(block, "dc:date"))
            .or_else(|| extract_element(block, "date"));
        let combined = if let Some(date) = title_date {
            format!("{date}\n{body}")
        } else {
            let mut combined = format!("{title}\n{body}");
            if find_date(&combined, default_year).is_none()
                && find_rfc_date(&combined, default_year).is_none()
            {
                if let Some(date) = published.as_deref().and_then(|value| {
                    find_date(value, default_year)
                        .map(|(date, _, _)| date)
                        .or_else(|| find_rfc_date(value, default_year))
                }) {
                    combined = format!("{date}\n{combined}");
                }
            }
            combined
        };
        add_date_grouped_text(&combined, default_year, out);
    }
}

fn normalize_meals(meals: &mut HashMap<String, Vec<String>>) {
    meals.retain(|date, items| {
        !items.is_empty() && NaiveDate::parse_from_str(date, "%Y-%m-%d").is_ok()
    });
    for items in meals.values_mut() {
        let mut seen = HashSet::new();
        items.retain(|item| {
            let key = item.to_lowercase();
            !key.is_empty() && seen.insert(key)
        });
        items.truncate(MAX_MEALS_PER_DAY);
    }
    meals.retain(|_, items| !items.is_empty());
    if meals.len() > MAX_MEAL_DAYS {
        let mut dates: Vec<String> = meals.keys().cloned().collect();
        dates.sort();
        for date in dates.into_iter().take(meals.len() - MAX_MEAL_DAYS) {
            meals.remove(&date);
        }
    }
}

/// Parse a menu response as JAMIX JSON, RSS/Atom XML or plain HTML. Returning an
/// empty map means "nothing usable"; the caller then keeps cached meals.
fn parse_menu(body: &str) -> HashMap<String, Vec<String>> {
    let text = body.trim_start_matches('\u{feff}').trim();
    if text.is_empty() {
        return HashMap::new();
    }
    let mut meals = HashMap::new();

    if text.starts_with('{') || text.starts_with('[') {
        if let Ok(value) = serde_json::from_str::<Value>(text) {
            parse_jamix_value(&value, &mut meals);
            normalize_meals(&mut meals);
        }
        // Never feed a JSON-looking or broken JSON body to the HTML fallback.
        return meals;
    }

    let lower = text.to_ascii_lowercase();
    if ["<rss", "<feed", "<item", "<entry"]
        .iter()
        .any(|needle| lower.contains(needle))
    {
        parse_feed(text, &mut meals, current_year());
        if !meals.is_empty() {
            normalize_meals(&mut meals);
            return meals;
        }
    }

    add_date_grouped_text(text, current_year(), &mut meals);
    normalize_meals(&mut meals);
    meals
}

async fn fetch_menu(client: &Client, raw_url: &str) -> Res<HashMap<String, Vec<String>>> {
    let url = normalize_menu_url(raw_url).ok_or("invalid menu URL")?;
    let response = client
        .get(url)
        .timeout(Duration::from_secs(15))
        .send()
        .await?;
    if !response.status().is_success() {
        return Err(format!("menu HTTP {}", response.status()).into());
    }
    let body = response.text().await?;
    // A malformed menu must never take the Wilma sync down with it.
    let meals =
        std::panic::catch_unwind(AssertUnwindSafe(|| parse_menu(&body))).unwrap_or_default();
    if meals.is_empty() {
        return Err("no meals in menu".into());
    }
    Ok(meals)
}

fn merge_meals(
    configured: bool,
    fetched: Option<HashMap<String, Vec<String>>>,
    previous: HashMap<String, Vec<String>>,
) -> HashMap<String, Vec<String>> {
    if !configured {
        return HashMap::new();
    }
    match fetched {
        Some(meals) if !meals.is_empty() => meals,
        _ => previous,
    }
}

/// A single runtime for the whole process. Building a Tokio runtime per JNI
/// call allocated worker threads and was a measurable sync-path cost.
fn runtime() -> Option<&'static tokio::runtime::Runtime> {
    static RUNTIME: OnceLock<Option<tokio::runtime::Runtime>> = OnceLock::new();
    RUNTIME
        .get_or_init(|| {
            tokio::runtime::Builder::new_multi_thread()
                .enable_all()
                .build()
                .ok()
        })
        .as_ref()
}

fn error_json(message: impl Into<String>) -> String {
    json!({ "error": message.into() }).to_string()
}

/// Runs a JNI body without allowing a Rust panic to unwind across the FFI
/// boundary. The caller always receives valid JSON.
fn guarded(body: impl FnOnce() -> String) -> String {
    match std::panic::catch_unwind(AssertUnwindSafe(body)) {
        Ok(value) => value,
        Err(_) => error_json("internal native error"),
    }
}

fn to_jstring(env: &mut JNIEnv, value: String) -> jstring {
    match env.new_string(value) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}

fn read_arg(env: &mut JNIEnv, value: &JString) -> String {
    env.get_string(value).map(Into::into).unwrap_or_default()
}

fn cache_path(dir: &str) -> String {
    Path::new(dir)
        .join("wilma_cache.json")
        .to_string_lossy()
        .into_owned()
}

fn overview_cache_path(dir: &str) -> String {
    Path::new(dir)
        .join("wilma_overview.json")
        .to_string_lossy()
        .into_owned()
}

fn load_cache(dir: &str) -> Cache {
    if dir.is_empty() {
        return Cache::default();
    }
    let path = cache_path(dir);
    let size = fs::metadata(&path).map(|m| m.len()).unwrap_or(u64::MAX);
    if size > MAX_CACHE_BYTES {
        return Cache::default();
    }
    fs::read_to_string(path)
        .ok()
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or_default()
}

const MAX_CACHE_BYTES: u64 = 32 * 1024 * 1024;

fn save_cache(dir: &str, c: &Cache) -> Res<()> {
    write_atomic(&cache_path(dir), serde_json::to_string(c)?.as_bytes())?;
    Ok(())
}

fn save_overview(dir: &str, c: &Cache) {
    // Keep a pre-formatted copy next to the raw cache so the next cold start
    // can skip parsing the whole schedule and rebuilding the course index.
    let _ = write_atomic(
        &overview_cache_path(dir),
        format_overview_json(c).as_bytes(),
    );
}

/// Write through a temp file so a process death never leaves a truncated cache.
fn write_atomic(path: &str, bytes: &[u8]) -> std::io::Result<()> {
    let tmp = format!("{path}.tmp");
    fs::write(&tmp, bytes)?;
    fs::rename(&tmp, path)
}

/// Read the pre-formatted overview when it is at least as new as the raw cache.
fn load_overview_json(dir: &str) -> String {
    if dir.is_empty() {
        return format_overview_json(&Cache::default());
    }
    let overview_file = overview_cache_path(dir);
    let overview_size = fs::metadata(&overview_file)
        .map(|m| m.len())
        .unwrap_or(u64::MAX);
    if overview_size > MAX_CACHE_BYTES {
        return format_overview_json(&Cache::default());
    }

    let raw_modified = fs::metadata(cache_path(dir))
        .and_then(|m| m.modified())
        .ok();
    let overview_modified = fs::metadata(&overview_file).and_then(|m| m.modified()).ok();

    if let (Some(raw), Some(overview)) = (raw_modified, overview_modified) {
        if overview >= raw {
            if let Ok(text) = fs::read_to_string(&overview_file) {
                if text.trim_start().starts_with('{') {
                    return text;
                }
            }
        }
    }

    let formatted = format_overview_json(&load_cache(dir));
    let _ = write_atomic(&overview_file, formatted.as_bytes());
    formatted
}

fn make_client(base: &str, cookie: Option<&str>) -> Res<(Client, Arc<Jar>)> {
    let jar = Arc::new(Jar::default());
    let url: Url = base.parse()?;
    if let Some(c) = cookie {
        for part in c.split("; ") {
            if !part.is_empty() {
                jar.add_cookie_str(&format!("{part}; Path=/"), &url);
            }
        }
    }
    let client = Client::builder()
        .cookie_provider(jar.clone())
        .https_only(true)
        .timeout(Duration::from_secs(30))
        .build()?;
    Ok((client, jar))
}

async fn fetch_schedule(client: &Client, base: &str) -> Res<Option<Value>> {
    let resp = client.get(format!("{base}/overview")).send().await?;
    if !resp.status().is_success() {
        return Ok(None);
    }
    let text = resp.text().await?;
    match serde_json::from_str::<Value>(&text) {
        Ok(v) if v.get("Schedule").is_some() => Ok(Some(v)),
        _ => Ok(None),
    }
}

async fn fetch_messages(client: &Client, base: &str) -> Value {
    for path in ["/messages/list", "/messages"] {
        if let Ok(resp) = client.get(format!("{base}{path}")).send().await {
            if resp.status().is_success() {
                if let Ok(text) = resp.text().await {
                    if let Ok(v) = serde_json::from_str::<Value>(&text) {
                        if v.is_array()
                            || v.get("Messages").is_some()
                            || v.get("messages").is_some()
                        {
                            return v;
                        }
                    }
                }
            }
        }
    }
    json!([])
}

fn strip_html(input: &str) -> String {
    let with_breaks = input
        .replace(
            "<br>", "
",
        )
        .replace(
            "<br/>", "
",
        )
        .replace(
            "<br />", "
",
        )
        .replace(
            "</p>", "

",
        )
        .replace(
            "</div>", "
",
        )
        .replace(
            "</li>", "
",
        );

    let mut out = String::with_capacity(with_breaks.len());
    let mut in_tag = false;
    for ch in with_breaks.chars() {
        match ch {
            '<' => in_tag = true,
            '>' => in_tag = false,
            _ if !in_tag => out.push(ch),
            _ => {}
        }
    }

    out = out
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&auml;", "ä")
        .replace("&Auml;", "Ä")
        .replace("&ouml;", "ö")
        .replace("&Ouml;", "Ö")
        .replace("&aring;", "å")
        .replace("&Aring;", "Å");

    while out.contains(
        "


",
    ) {
        out = out.replace(
            "


", "

",
        );
    }
    out.trim().to_string()
}

async fn login(client: &Client, base: &str, user: &str, pass: &str) -> Res<()> {
    let idx: Value = client
        .get(format!("{base}/index_json"))
        .send()
        .await?
        .json()
        .await?;
    let sid = idx["SessionID"].as_str().ok_or("no SessionID")?;

    let res = client
        .post(format!("{base}/login"))
        .form(&[
            ("Login", user),
            ("Password", pass),
            ("SESSIONID", sid),
            ("returnpath", ""),
        ])
        .send()
        .await?;
    if !res.status().is_success() {
        return Err(format!("login HTTP {}", res.status()).into());
    }
    Ok(())
}

fn html_unescape(input: &str) -> String {
    input
        .replace("&nbsp;", " ")
        .replace("&#160;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&auml;", "ä")
        .replace("&Auml;", "Ä")
        .replace("&ouml;", "ö")
        .replace("&Ouml;", "Ö")
        .replace("&aring;", "å")
        .replace("&Aring;", "Å")
}

fn extract_student_prefix(html: &str) -> Option<String> {
    let mut rest = html;
    while let Some(pos) = rest.find("href=\"/!") {
        let after = &rest[pos + 8..];
        let digits: String = after.chars().take_while(|c| c.is_ascii_digit()).collect();
        if !digits.is_empty() {
            return Some(digits);
        }
        rest = &rest[pos + 8..];
    }
    None
}

fn parse_attendance_html(html: &str, out: &mut Vec<AttendanceInfo>) {
    let mut cursor = 0usize;
    let mut seen: HashSet<(String, String, String, String)> = HashSet::new();
    while let Some(tr_start) = html[cursor..].find("<tr") {
        let start = cursor + tr_start;
        let Some(tr_end_rel) = html[start..].find("</tr>") else {
            break;
        };
        let row = &html[start..start + tr_end_rel];
        cursor = start + tr_end_rel + 5;

        let Some(date_pos) = row.find("align=\"right\">") else {
            continue;
        };
        let date_text = row[date_pos + 14..]
            .split('<')
            .next()
            .unwrap_or("")
            .trim();
        let date = normalize_date(date_text);
        if date_text.is_empty() || !date_text.contains('.') {
            continue;
        }

        let mut pos = 0usize;
        while let Some(td_rel) = row[pos..].find("<td") {
            let td_start = pos + td_rel;
            let Some(td_end_rel) = row[td_start..].find("</td>") else {
                break;
            };
            let cell = &row[td_start..td_start + td_end_rel + 5];
            pos = td_start + td_end_rel + 5;
            if !cell.contains("class=\"event") {
                continue;
            }
            let open_end = cell.find('>').unwrap_or(cell.len());
            let open = &cell[..open_end];
            let Some(title_pos) = open.find("title=\"") else {
                continue;
            };
            let title_raw = &open[title_pos + 7..];
            let title_attr = title_raw.split('"').next().unwrap_or("");
            let decoded = html_unescape(title_attr);
            let (left, teacher) = match decoded.rsplit_once(" /") {
                Some((l, t)) => (l.trim(), t.trim()),
                None => (decoded.trim(), ""),
            };
            let (code_raw, desc_raw) = match left.split_once(';') {
                Some((c, d)) => (c.trim(), d.trim()),
                None => (left, ""),
            };
            if code_raw.is_empty() || desc_raw.is_empty() {
                continue;
            }
            let mut title = desc_raw.to_string();
            let mut detail = String::new();
            if desc_raw.starts_with("Myöhästyminen") {
                title = "Myöhästynyt tunnilta".to_string();
                detail = desc_raw
                    .trim_start_matches("Myöhästyminen")
                    .trim_start_matches(';')
                    .trim()
                    .to_string();
            } else if desc_raw.starts_with("Muu merkintä") {
                title = "Muu merkintä".to_string();
                if let Some(i) = desc_raw.find("POS:") {
                    detail = desc_raw[i..].trim().to_string();
                } else if let Some(i) = desc_raw.find("NEG:") {
                    detail = desc_raw[i..].trim().to_string();
                }
            } else if let Some((before, _)) = desc_raw.split_once(',') {
                if desc_raw.starts_with("Poissa") {
                    title = before.trim().to_string();
                }
            }
            let key = (date.clone(), code_raw.to_string(), title.clone(), teacher.to_string());
            if seen.insert(key) {
                out.push(AttendanceInfo {
                    date: date.clone(),
                    code: code_raw.to_string(),
                    title: title.replace("  ", " ").trim().to_string(),
                    detail: detail.replace("  ", " ").trim().to_string(),
                    teacher: teacher.to_string(),
                });
            }
        }
    }
}

async fn fetch_attendance(client: &Client, base: &str) -> Vec<AttendanceInfo> {
    let Ok(resp) = client.get(format!("{base}/")).send().await else {
        return Vec::new();
    };
    let Ok(html) = resp.text().await else {
        return Vec::new();
    };
    let Some(prefix) = extract_student_prefix(&html) else {
        return Vec::new();
    };
    let mut out = Vec::new();
    for url in [
        format!("{base}/!{prefix}/attendance/view"),
        format!("{base}/!{prefix}/attendance/view?range=-1"),
    ] {
        if let Ok(resp) = client.get(&url).send().await {
            if resp.status().is_success() {
                if let Ok(page) = resp.text().await {
                    parse_attendance_html(&page, &mut out);
                }
            }
        }
    }
    let mut seen: HashSet<(String, String, String, String, String)> = HashSet::new();
    out.retain(|n| seen.insert((n.date.clone(), n.code.clone(), n.title.clone(), n.detail.clone(), n.teacher.clone())));
    out
}

async fn refresh(
    dir: &str,
    raw_base: &str,
    user: &str,
    pass: &str,
    raw_menu_url: &str,
) -> Res<Cache> {
    let base = normalize_base_url(raw_base);
    if base.is_empty() {
        return Err("Invalid or missing Wilma URL".into());
    }
    let old = load_cache(dir);
    let same_host = old.base_url.as_deref() == Some(base.as_str());
    let initial_cookie = if same_host {
        old.cookie.as_deref()
    } else {
        None
    };

    let (client, jar) = make_client(&base, initial_cookie)?;

    let mut sched = if initial_cookie.is_some() {
        fetch_schedule(&client, &base).await?
    } else {
        None
    };

    if sched.is_none() {
        login(&client, &base, user, pass).await?;
        sched = fetch_schedule(&client, &base).await?;
    }
    let schedule = sched.ok_or("login failed or no schedule")?;
    let messages = fetch_messages(&client, &base).await;
    let fetched_attendance = fetch_attendance(&client, &base).await;
    let attendance = if fetched_attendance.is_empty() && same_host {
        old.attendance.clone()
    } else {
        fetched_attendance
    };

    // Lunch is optional and must never make the Wilma sync fail. Invalid,
    // unreachable or unparseable menus simply keep the previous meals, but only
    // for the same menu source: a failed fetch after the URL changed must not
    // show another school's old menu.
    let menu_url = normalize_menu_url(raw_menu_url);
    let previous_meals = if old.menu_url.as_deref() == menu_url.as_deref() {
        old.meals.clone()
    } else {
        HashMap::new()
    };
    let meals = match menu_url.as_deref() {
        Some(url) => merge_meals(true, fetch_menu(&client, url).await.ok(), previous_meals),
        None => merge_meals(false, None, HashMap::new()),
    };

    let url: Url = base.parse()?;
    let cookie = jar
        .cookies(&url)
        .and_then(|h| h.to_str().ok().map(String::from));

    let new = Cache {
        cookie,
        base_url: Some(base),
        saved_at: Local::now().timestamp(),
        schedule,
        messages,
        message_bodies: if same_host {
            old.message_bodies
        } else {
            HashMap::new()
        },
        menu_url,
        meals,
        attendance,
    };
    save_cache(dir, &new)?;
    save_overview(dir, &new);
    Ok(new)
}

async fn load_message_body(
    dir: &str,
    raw_base: &str,
    user: &str,
    pass: &str,
    msg_id: &str,
) -> Res<String> {
    let mut cache = load_cache(dir);
    if let Some(cached) = cache.message_bodies.get(msg_id) {
        if !cached.trim().is_empty() {
            return Ok(cached.clone());
        }
    }

    let base = normalize_base_url(raw_base);
    if base.is_empty() {
        return Err("Invalid or missing Wilma URL".into());
    }
    let (client, jar) = make_client(&base, cache.cookie.as_deref())?;

    let mut body_text = try_fetch_single_message(&client, &base, msg_id).await;
    if body_text.is_none() && !user.is_empty() && !pass.is_empty() {
        login(&client, &base, user, pass).await?;
        let url: Url = base.parse()?;
        cache.cookie = jar
            .cookies(&url)
            .and_then(|h| h.to_str().ok().map(String::from));
        body_text = try_fetch_single_message(&client, &base, msg_id).await;
    }

    let text = body_text.ok_or("Could not load message content")?;
    cache
        .message_bodies
        .insert(msg_id.to_string(), text.clone());
    let _ = save_cache(dir, &cache);
    // The formatted overview embeds message bodies; drop it so the next read
    // regenerates it instead of formatting on the message-open path.
    let _ = fs::remove_file(overview_cache_path(dir));
    Ok(text)
}

async fn try_fetch_single_message(client: &Client, base: &str, msg_id: &str) -> Option<String> {
    for path in [
        format!("/messages/{msg_id}"),
        format!("/messages/read/{msg_id}"),
        format!("/messages/{msg_id}?format=json"),
    ] {
        let Ok(resp) = client.get(format!("{base}{path}")).send().await else {
            continue;
        };
        if !resp.status().is_success() {
            continue;
        }
        let Ok(raw) = resp.text().await else {
            continue;
        };
        if let Ok(v) = serde_json::from_str::<Value>(&raw) {
            let target = v
                .get("Messages")
                .and_then(|m| m.as_array())
                .and_then(|a| a.first())
                .or_else(|| {
                    v.get("messages")
                        .and_then(|m| m.as_array())
                        .and_then(|a| a.first())
                })
                .unwrap_or(&v);

            let content = first_str(
                target,
                &[
                    "ContentHtml",
                    "Content",
                    "content",
                    "Body",
                    "body",
                    "Text",
                    "text",
                    "Message",
                    "message",
                ],
            );
            if !content.is_empty() {
                return Some(strip_html(&content));
            }
        }
    }
    None
}

fn sort_key(v: &Value) -> i64 {
    v.as_str()
        .map(|s| {
            let mut p = s.split(":").map(|x| x.parse::<i64>().unwrap_or(0));
            p.next().unwrap_or(0) * 60 + p.next().unwrap_or(0)
        })
        .unwrap_or(0)
}

fn first_str(v: &Value, keys: &[&str]) -> String {
    for k in keys {
        if let Some(s) = v.get(*k).and_then(|x| x.as_str()) {
            let t = s.trim();
            if !t.is_empty() {
                return t.to_string();
            }
        }
    }
    String::new()
}

fn extract_id(v: &Value, fallback_idx: usize) -> String {
    for k in ["Id", "id", "ID", "MessageId"] {
        if let Some(val) = v.get(k) {
            if let Some(s) = val.as_str() {
                if !s.trim().is_empty() {
                    return s.trim().to_string();
                }
            } else if let Some(n) = val.as_i64() {
                return n.to_string();
            }
        }
    }
    format!("idx_{fallback_idx}")
}

#[derive(Clone, Default)]
struct HomeworkInfo {
    date: String,
    text: String,
}

#[derive(Clone, Default)]
struct NoteInfo {
    date: String,
    topic: String,
    note: String,
    teacher: String,
}

#[derive(Clone, Default)]
struct CourseInfo {
    name: String,
    code: String,
    teachers: Vec<String>,
    homework: Vec<HomeworkInfo>,
    notes: Vec<NoteInfo>,
}

/// Normalize "YYYY-MM-DD" (optionally followed by time) and "D.M.YYYY" to ISO.
fn normalize_date(raw: &str) -> String {
    let t = raw.trim();
    if t.len() >= 10 && t.as_bytes()[4] == b'-' && t.as_bytes()[7] == b'-' {
        if let Some(head) = t.get(..10) {
            return head.to_string();
        }
    }
    let mut parts = t.split('.');
    if let (Some(d), Some(m), Some(y)) = (parts.next(), parts.next(), parts.next()) {
        let day = d.trim().parse::<u32>();
        let month = m.trim().parse::<u32>();
        let year = y.trim().get(..4).and_then(|s| s.parse::<u32>().ok());
        if let (Ok(day), Ok(month), Some(year)) = (day, month, year) {
            if (1..=31).contains(&day) && (1..=12).contains(&month) {
                return format!("{year:04}-{month:02}-{day:02}");
            }
        }
    }
    t.to_string()
}

fn string_list(v: &Value, key: &str, name_key: &str, code_key: &str) -> Vec<String> {
    v.get(key)
        .and_then(|x| x.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|item| {
                    let name = item
                        .get(name_key)
                        .and_then(|x| x.as_str())
                        .unwrap_or("")
                        .trim();
                    let code = item
                        .get(code_key)
                        .and_then(|x| x.as_str())
                        .unwrap_or("")
                        .trim();
                    let chosen = if name.is_empty() { code } else { name };
                    if chosen.is_empty() {
                        None
                    } else {
                        Some(chosen.to_string())
                    }
                })
                .collect()
        })
        .unwrap_or_default()
}

/// Index the overview's `Groups` by course/group id, including homework and diary.
fn build_course_index(schedule: &Value) -> HashMap<i64, CourseInfo> {
    let mut index = HashMap::new();
    let Some(groups) = schedule.get("Groups").and_then(|g| g.as_array()) else {
        return index;
    };
    for group in groups {
        let Some(id) = group.get("Id").and_then(|v| v.as_i64()) else {
            continue;
        };
        let text = |key: &str| {
            group
                .get(key)
                .and_then(|v| v.as_str())
                .unwrap_or("")
                .trim()
                .to_string()
        };
        let homework = group
            .get("Homework")
            .and_then(|v| v.as_array())
            .map(|arr| {
                arr.iter()
                    .filter_map(|hw| {
                        let text = hw
                            .get("Homework")
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .replace("\r\n", "\n");
                        let text = text.trim();
                        if text.is_empty() {
                            return None;
                        }
                        Some(HomeworkInfo {
                            date: normalize_date(
                                hw.get("Date").and_then(|v| v.as_str()).unwrap_or(""),
                            ),
                            text: text.to_string(),
                        })
                    })
                    .collect()
            })
            .unwrap_or_default();
        let notes = group
            .get("Diary")
            .and_then(|v| v.as_array())
            .map(|arr| {
                arr.iter()
                    .filter_map(|entry| {
                        let topic = entry
                            .get("Lesson")
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .trim()
                            .to_string();
                        let note = entry
                            .get("Note")
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .trim()
                            .to_string();
                        if topic.is_empty() && note.is_empty() {
                            return None;
                        }
                        let teacher_name = entry
                            .get("TeacherName")
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .trim();
                        let teacher_code = entry
                            .get("TeacherCode")
                            .and_then(|v| v.as_str())
                            .unwrap_or("")
                            .trim();
                        Some(NoteInfo {
                            date: normalize_date(
                                entry.get("Date").and_then(|v| v.as_str()).unwrap_or(""),
                            ),
                            topic,
                            note,
                            teacher: if teacher_name.is_empty() {
                                teacher_code.to_string()
                            } else {
                                teacher_name.to_string()
                            },
                        })
                    })
                    .collect()
            })
            .unwrap_or_default();
        let course_name = {
            let name = text("CourseName");
            if !name.is_empty() {
                name
            } else {
                let caption = text("Caption");
                if !caption.is_empty() {
                    caption
                } else {
                    text("FullCaption")
                }
            }
        };
        index.insert(
            id,
            CourseInfo {
                name: course_name,
                code: text("CourseCode"),
                teachers: string_list(group, "Teachers", "TeacherName", "TeacherCode"),
                homework,
                notes,
            },
        );
    }
    index
}

/// Best-effort lookup of the student's class/group caption shown in the
/// original Wilma header. Different Wilma versions put it under different
/// keys; if nothing matches this returns an empty string.
fn extract_student_group(schedule: &Value) -> String {
    const KEYS: &[&str] = &[
        "StudentGroup",
        "StudentGroupName",
        "GroupName",
        "GroupCaption",
        "ClassName",
        "ClassCaption",
        "StudentClass",
        "HomeGroup",
        "Class",
        "Group",
        "Luokka",
        "Koulutus",
    ];
    fn walk(v: &Value, keys: &[&str], depth: usize) -> Option<String> {
        if depth > 3 {
            return None;
        }
        let map = v.as_object()?;
        for key in keys {
            if let Some(s) = map.get(*key).and_then(|x| x.as_str()) {
                let t = s.trim();
                if t.len() >= 3 && t.len() <= 300 {
                    return Some(t.to_string());
                }
            }
        }
        for key in [
            "Student",
            "StudentInfo",
            "User",
            "UserInfo",
            "Profile",
            "Group",
            "GroupInfo",
            "Class",
            "ClassInfo",
            "Info",
        ] {
            if let Some(child) = map.get(key) {
                if let Some(found) = walk(child, keys, depth + 1) {
                    return Some(found);
                }
            }
        }
        None
    }
    if let Some(found) = walk(schedule, KEYS, 0) {
        return found;
    }
    // The overview JSON reliably carries the class code on each scheduled
    // lesson and on the course groups; use it when no fuller group caption is
    // available from another key.
    for key in ["Schedule", "Groups"] {
        if let Some(items) = schedule.get(key).and_then(|v| v.as_array()) {
            for item in items {
                if let Some(c) = item.get("Class").and_then(|v| v.as_str()) {
                    let t = c.trim();
                    if !t.is_empty() && t.len() <= 300 {
                        return t.to_string();
                    }
                }
            }
        }
    }
    String::new()
}

fn format_overview_json(c: &Cache) -> String {
    let courses = build_course_index(&c.schedule);
    let mut lessons: Vec<Value> = Vec::new();
    let mut start_by_group_date: HashMap<(i64, String), String> = HashMap::new();
    let mut attendance_start: HashMap<(String, String), String> = HashMap::new();
    if let Some(items) = c.schedule.get("Schedule").and_then(|s| s.as_array()) {
        for e in items {
            let start = e["Start"].as_str().unwrap_or("").to_string();
            if let Some(groups) = e["Groups"].as_array() {
                for group in groups {
                    if let Some(id) = group["Id"].as_i64() {
                        if let Some(dates) = e["DateArray"].as_array() {
                            for d in dates {
                                if let Some(date_str) = d.as_str() {
                                    start_by_group_date.insert(
                                        (id, normalize_date(date_str)),
                                        start.clone(),
                                    );
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if let Some(items) = c.schedule.get("Schedule").and_then(|s| s.as_array()) {
        for e in items {
            let group = e["Groups"].as_array().and_then(|g| g.first());
            let group_id = group.and_then(|g| g["Id"].as_i64());
            let course = group_id.and_then(|id| courses.get(&id));
            let name = group
                .and_then(|g| g["FullCaption"].as_str().or_else(|| g["Caption"].as_str()))
                .or_else(|| course.map(|c| c.name.as_str()).filter(|s| !s.is_empty()))
                .unwrap_or("?");
            let course_code = group
                .and_then(|g| g["ShortCaption"].as_str())
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(str::to_string)
                .or_else(|| course.map(|c| c.code.clone()).filter(|s| !s.is_empty()))
                .unwrap_or_default();
            let room = group
                .and_then(|g| g["Rooms"].as_array())
                .map(|rooms| {
                    rooms
                        .iter()
                        .filter_map(|r| r["Caption"].as_str())
                        .map(str::trim)
                        .filter(|s| !s.is_empty())
                        .collect::<Vec<_>>()
                        .join(", ")
                })
                .unwrap_or_default();
            let schedule_teachers = group
                .map(|g| string_list(g, "Teachers", "LongCaption", "Caption"))
                .unwrap_or_default();
            let teacher = if schedule_teachers.is_empty() {
                course.map(|c| c.teachers.join(", ")).unwrap_or_default()
            } else {
                schedule_teachers.join(", ")
            };

            if let Some(dates) = e["DateArray"].as_array() {
                for d in dates {
                    if let Some(date_str) = d.as_str() {
                        let date_key = normalize_date(date_str);
                        if let Some(c) = course {
                            if !c.code.is_empty() {
                                attendance_start
                                    .entry((c.code.clone(), date_key.clone()))
                                    .or_insert_with(|| e["Start"].as_str().unwrap_or("").to_string());
                            }
                        }
                        let homework: Vec<String> = course
                            .map(|c| {
                                c.homework
                                    .iter()
                                    .filter(|hw| hw.date == date_key)
                                    .map(|hw| hw.text.clone())
                                    .collect()
                            })
                            .unwrap_or_default();
                        let notes: Vec<Value> = course
                            .map(|c| {
                                c.notes
                                    .iter()
                                    .filter(|n| n.date == date_key)
                                    .map(|n| {
                                        json!({
                                            "topic": n.topic,
                                            "note": n.note,
                                            "teacher": n.teacher,
                                        })
                                    })
                                    .collect()
                            })
                            .unwrap_or_default();
                        lessons.push(json!({
                            "date": date_key,
                            "day": e["Day"].as_i64().unwrap_or(0),
                            "start": e["Start"].as_str().unwrap_or(""),
                            "end": e["End"].as_str().unwrap_or(""),
                            "name": name,
                            "courseCode": course_code,
                            "room": room,
                            "teacher": teacher,
                            "homework": homework,
                            "notes": notes,
                        }));
                    }
                }
            }
        }
    }

    lessons.sort_by(|a, b| {
        let da = a["date"].as_str().unwrap_or("");
        let db = b["date"].as_str().unwrap_or("");
        da.cmp(db)
            .then_with(|| sort_key(&a["start"]).cmp(&sort_key(&b["start"])))
    });

    let exams: Vec<Value> = c
        .schedule
        .get("Exams")
        .and_then(|ex| ex.as_array())
        .map(|arr| {
            arr.iter()
.map(|ex| {
let teacher = ex["Teachers"]
.as_array()
.and_then(|t| t.first())
.and_then(|t| t["TeacherName"].as_str())
.unwrap_or("");
json!({
"course": ex["CourseTitle"].as_str().or_else(|| ex["Course"].as_str()).unwrap_or("?"),
"name": ex["Name"].as_str().unwrap_or(""),
"date": normalize_date(ex["Date"].as_str().unwrap_or("")),
"grade": ex["Grade"].as_str().unwrap_or("-"),
"verbal": ex["VerbalGrade"].as_str().unwrap_or(""),
"teacher": teacher,
})
})
.collect()
        })
        .unwrap_or_default();

    let raw_msg_arr = if let Some(arr) = c.messages.as_array() {
        Some(arr.as_slice())
    } else if let Some(arr) = c.messages.get("Messages").and_then(|m| m.as_array()) {
        Some(arr.as_slice())
    } else if let Some(arr) = c.messages.get("messages").and_then(|m| m.as_array()) {
        Some(arr.as_slice())
    } else {
        None
    };

    let messages: Vec<Value> = raw_msg_arr
        .map(|arr| {
            arr.iter()
.enumerate()
.map(|(i, m)| {
let id = extract_id(m, i);
let subject = first_str(m, &["Subject", "subject", "Topic", "topic", "Caption"]);
let sender = first_str(m, &["Sender", "sender", "From", "from", "Author", "SenderName"]);
let date = first_str(m, &["Date", "date", "Sent", "sent", "TimeStamp", "Created"]);
let inline_body = first_str(
m,
&["ContentHtml", "Content", "content", "Body", "body", "Text", "text", "Message"],
);
let body = c
.message_bodies
.get(&id)
.cloned()
.unwrap_or_else(|| strip_html(&inline_body));
let unread = m
.get("Unread")
.and_then(|u| u.as_bool())
.or_else(|| m.get("IsRead").and_then(|r| r.as_bool()).map(|r| !r))
.unwrap_or(false);
json!({
"id": id,
"subject": if subject.is_empty() { "(No subject)".to_string() } else { subject },
"sender": sender,
"date": date,
"body": body,
"unread": unread,
})
})
.collect()
        })
        .unwrap_or_default();

    let mut note_items: Vec<Value> = Vec::new();
    let mut homework_items: Vec<Value> = Vec::new();
    for (id, course) in &courses {
        let course_name = if course.name.is_empty() {
            course.code.clone()
        } else {
            course.name.clone()
        };
        for hw in &course.homework {
            if hw.date.is_empty() || hw.text.trim().is_empty() {
                continue;
            }
            homework_items.push(json!({
                "date": hw.date,
                "course": course_name,
                "courseCode": course.code,
                "text": hw.text,
            }));
        }
        let _ = id;
    }
    for n in &c.attendance {
        if n.date.is_empty() {
            continue;
        }
        let matched_course = courses.values().find(|c| c.code == n.code);
        let course_name = matched_course
            .map(|c| {
                if c.name.is_empty() {
                    c.code.clone()
                } else {
                    c.name.clone()
                }
            })
            .unwrap_or_else(|| n.code.clone());
        let start = attendance_start
            .get(&(n.code.clone(), n.date.clone()))
            .cloned()
            .unwrap_or_default();
        note_items.push(json!({
            "date": n.date,
            "start": start,
            "course": course_name,
            "courseCode": n.code,
            "topic": n.title,
            "note": n.detail,
            "teacher": n.teacher,
        }));
    }
    note_items.sort_by(|a, b| {
        let da = a["date"].as_str().unwrap_or("");
        let db = b["date"].as_str().unwrap_or("");
        db.cmp(da).then_with(|| {
            sort_key(&b["start"]).cmp(&sort_key(&a["start"]))
        })
    });
    homework_items.sort_by(|a, b| {
        let da = a["date"].as_str().unwrap_or("");
        let db = b["date"].as_str().unwrap_or("");
        db.cmp(da)
    });

    json!({
    "base_url": c.base_url.clone().unwrap_or_default(),
    "studentGroup": extract_student_group(&c.schedule),
    "lessons": lessons,
    "notes": note_items,
    "homeworks": homework_items,
    "exams": exams,
    "messages": messages,
    "meals": c.meals,
    })
    .to_string()
}

#[no_mangle]
pub extern "system" fn Java_dev_rulma_app_WilmaBridge_getCachedOverview(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
) -> jstring {
    let out = guarded(|| {
        let dir = read_arg(&mut env, &cache_dir);
        load_overview_json(&dir)
    });
    to_jstring(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_dev_rulma_app_WilmaBridge_refreshOverview(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
    base_url: JString,
    user: JString,
    pass: JString,
    menu_url: JString,
) -> jstring {
    let out = guarded(|| {
        let dir = read_arg(&mut env, &cache_dir);
        let b = read_arg(&mut env, &base_url);
        let u = read_arg(&mut env, &user);
        let p = read_arg(&mut env, &pass);
        let m = read_arg(&mut env, &menu_url);

        let Some(rt) = runtime() else {
            return error_json("native runtime unavailable");
        };
        match rt.block_on(refresh(&dir, &b, &u, &p, &m)) {
            Ok(fresh) => format_overview_json(&fresh),
            Err(e) => error_json(e.to_string()),
        }
    });
    to_jstring(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_dev_rulma_app_WilmaBridge_getMessageBody(
    mut env: JNIEnv,
    _class: JClass,
    cache_dir: JString,
    base_url: JString,
    user: JString,
    pass: JString,
    msg_id: JString,
) -> jstring {
    let out = guarded(|| {
        let dir = read_arg(&mut env, &cache_dir);
        let b = read_arg(&mut env, &base_url);
        let u = read_arg(&mut env, &user);
        let p = read_arg(&mut env, &pass);
        let id = read_arg(&mut env, &msg_id);

        let Some(rt) = runtime() else {
            return error_json("native runtime unavailable");
        };
        match rt.block_on(load_message_body(&dir, &b, &u, &p, &id)) {
            Ok(body) => json!({ "body": body }).to_string(),
            Err(e) => error_json(e.to_string()),
        }
    });
    to_jstring(&mut env, out)
}

#[no_mangle]
pub extern "system" fn Java_dev_rulma_app_WilmaBridge_fetchWilmaServers(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let out = guarded(|| {
        let Some(rt) = runtime() else {
            return "{}".to_string();
        };
        rt.block_on(async {
            let Ok(client) = reqwest::Client::builder()
                .https_only(true)
                .timeout(Duration::from_secs(15))
                .build()
            else {
                return "{}".to_string();
            };
            match client
                .get("https://www.starsoft.fi/wilmat/wilmat.json")
                .send()
                .await
            {
                Ok(r) if r.status().is_success() => {
                    r.text().await.unwrap_or_else(|_| "{}".to_string())
                }
                _ => "{}".to_string(),
            }
        })
    });
    to_jstring(&mut env, out)
}

// Wilma cache JNI entrypoints

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn schedule_lessons_include_homework_and_notes() {
        let schedule = json!({
            "Schedule": [{
                "Day": 1,
                "Start": "08:00",
                "End": "09:00",
                "DateArray": ["2026-01-05"],
                "Groups": [{
                    "Id": 7,
                    "ShortCaption": "ma1",
                    "FullCaption": "Mathematics ma1",
                    "Rooms": [{ "Caption": "A1" }],
                    "Teachers": [{ "LongCaption": "Teacher One" }]
                }]
            }],
            "Groups": [{
                "Id": 7,
                "CourseName": "Mathematics",
                "CourseCode": "ma1",
                "Homework": [
                    { "Date": "2026-01-05", "Homework": "Exercises 1-3" },
                    { "Date": "2026-01-06", "Homework": "Other day" }
                ],
                "Diary": [
                    {
                        "Date": "2026-01-05",
                        "Lesson": "Fractions",
                        "Note": "Covered chapter 2",
                        "TeacherName": "Teacher One"
                    }
                ]
            }]
        });
        let cache = Cache {
            schedule,
            ..Cache::default()
        };

        let parsed: Value = serde_json::from_str(&format_overview_json(&cache)).unwrap();
        let lesson = &parsed["lessons"][0];

        assert_eq!(lesson["courseCode"], "ma1");
        assert_eq!(
            lesson["homework"].as_array().unwrap(),
            &[json!("Exercises 1-3")]
        );
        assert_eq!(lesson["notes"][0]["topic"], "Fractions");
        assert_eq!(lesson["notes"][0]["note"], "Covered chapter 2");
    }

    #[test]
    fn formatted_overview_cache_round_trips() {
        let unique = Local::now()
            .timestamp_nanos_opt()
            .unwrap_or_else(|| std::process::id() as i64);
        let dir = std::env::temp_dir().join(format!("rulma-overview-test-{unique}"));
        fs::create_dir_all(&dir).unwrap();
        let dir_str = dir.to_string_lossy().to_string();

        let schedule = json!({
            "Schedule": [{
                "Day": 1,
                "Start": "08:00",
                "End": "09:00",
                "DateArray": ["2026-01-05"],
                "Groups": [{ "Id": 1, "Caption": "Cached lesson" }]
            }]
        });
        let cache = Cache {
            schedule,
            ..Cache::default()
        };
        save_cache(&dir_str, &cache).unwrap();
        save_overview(&dir_str, &cache);

        let first = load_overview_json(&dir_str);
        assert!(first.contains("\"lessons\""));
        assert!(first.contains("Cached lesson"));

        let second = load_overview_json(&dir_str);
        assert_eq!(first, second);

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn lessons_without_details_have_empty_lists() {
        let schedule = json!({
            "Schedule": [{
                "Day": 2,
                "Start": "10:00",
                "End": "11:00",
                "DateArray": ["2026-01-07"],
                "Groups": [{ "Id": 9, "Caption": "History" }]
            }]
        });
        let cache = Cache {
            schedule,
            ..Cache::default()
        };

        let parsed: Value = serde_json::from_str(&format_overview_json(&cache)).unwrap();
        let lesson = &parsed["lessons"][0];

        assert_eq!(lesson["homework"].as_array().unwrap().len(), 0);
        assert_eq!(lesson["notes"].as_array().unwrap().len(), 0);
    }

    #[test]
    fn partial_or_malformed_cache_never_panics() {
        // Missing fields are tolerated thanks to serde defaults.
        let partial: Cache = serde_json::from_str(r#"{"cookie":"Wilma2SID=x"}"#).unwrap();
        assert!(partial.schedule.is_null());

        let unique = Local::now()
            .timestamp_nanos_opt()
            .unwrap_or_else(|| std::process::id() as i64);
        let dir = std::env::temp_dir().join(format!("rulma-malformed-test-{unique}"));
        fs::create_dir_all(&dir).unwrap();
        fs::write(dir.join("wilma_cache.json"), b"{ this is not json").unwrap();
        fs::write(dir.join("wilma_overview.json"), b"\0\0\0").unwrap();

        let dir_str = dir.to_string_lossy().to_string();
        let loaded = load_cache(&dir_str);
        assert!(loaded.schedule.is_null());
        let overview = load_overview_json(&dir_str);
        assert!(overview.trim_start().starts_with('{'));

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn empty_cache_dir_is_rejected_without_touching_disk() {
        let out = load_overview_json("");
        let parsed: Value = serde_json::from_str(&out).unwrap();
        assert_eq!(parsed["lessons"].as_array().unwrap().len(), 0);
    }

    #[test]
    fn cleartext_base_urls_are_upgraded() {
        assert_eq!(
            normalize_base_url("http://example.inschool.fi/"),
            "https://example.inschool.fi"
        );
        assert_eq!(
            normalize_base_url("example.inschool.fi"),
            "https://example.inschool.fi"
        );
        assert_eq!(normalize_base_url("ftp://example.inschool.fi"), "");
    }

    #[test]
    fn missing_base_urls_are_rejected_instead_of_defaulting_to_a_school() {
        assert_eq!(normalize_base_url(""), "");
        assert_eq!(normalize_base_url("   "), "");
    }

    #[test]
    fn jamix_menu_json_is_normalized() {
        let body = r#"[
            {
                "menuTypes": [{
                    "menus": [{
                        "days": [
                            {
                                "date": 20261214,
                                "mealoptions": [
                                    {
                                        "name": "Lounas",
                                        "menuItems": [
                                            { "name": "Lohikeitto" },
                                            { "name": "Kasviskeitto" },
                                            { "name": "Lohikeitto" }
                                        ]
                                    },
                                    {
                                        "name": "Välipala",
                                        "menuItems": [{ "name": "Pulla" }]
                                    }
                                ]
                            },
                            {
                                "date": "2026-12-15",
                                "mealoptions": [{
                                    "name": "Koululounas",
                                    "menuItems": [{ "name": "Jauhelihakastike" }]
                                }]
                            }
                        ]
                    }]
                }]
            }
        ]"#;

        let meals = parse_menu(body);

        assert_eq!(
            meals.get("2026-12-14").unwrap(),
            &["Lohikeitto", "Kasviskeitto"]
        );
        assert_eq!(meals.get("2026-12-15").unwrap(), &["Jauhelihakastike"]);
        assert!(!meals.values().flatten().any(|meal| meal == "Pulla"));
    }

    #[test]
    fn rss_menu_xml_is_normalized() {
        let body = r#"<?xml version="1.0" encoding="utf-8"?>
        <rss version="2.0">
          <channel>
            <title>Koulun ruokalista</title>
            <item>
              <title>Maanantai 14.12.2026</title>
              <description><![CDATA[
                Lounas: Lohikeitto<br/>
                Kasvis: Kasviskeitto<br/>
                Salaatti
              ]]></description>
            </item>
            <item>
              <title>Tiistai 15.12.2026</title>
              <description>Jauhelihakastike &amp; perunat<br/>Ruisleipä</description>
            </item>
          </channel>
        </rss>"#;

        let meals = parse_menu(body);

        assert_eq!(
            meals.get("2026-12-14").unwrap(),
            &["Lounas: Lohikeitto", "Kasvis: Kasviskeitto", "Salaatti"]
        );
        assert_eq!(
            meals.get("2026-12-15").unwrap(),
            &["Jauhelihakastike & perunat", "Ruisleipä"]
        );
    }

    #[test]
    fn atom_menu_xml_and_generic_html_fallbacks_work() {
        let atom = r#"<feed xmlns="http://www.w3.org/2005/Atom">
            <entry>
                <title>Keskiviikko 16.12.2026</title>
                <content type="html">&lt;p&gt;Keittolounas&lt;/p&gt;&lt;p&gt;Leipä&lt;/p&gt;</content>
            </entry>
        </feed>"#;
        let atom_meals = parse_menu(atom);
        assert_eq!(
            atom_meals.get("2026-12-16").unwrap(),
            &["Keittolounas", "Leipä"]
        );

        let html = r#"<h2>Torstai 17.12.2026</h2>
            <p>Lounas: Uunilohi</p>
            <p>Kasvis: Kasvispihvi</p>"#;
        let html_meals = parse_menu(html);
        assert_eq!(
            html_meals.get("2026-12-17").unwrap(),
            &["Lounas: Uunilohi", "Kasvis: Kasvispihvi"]
        );
    }

    #[test]
    fn malformed_menu_payloads_produce_no_meals() {
        assert!(parse_menu("not a menu").is_empty());
        assert!(parse_menu("<html><body>Nothing here</body></html>").is_empty());
        assert!(parse_menu(r#"{"unexpected":"json"}"#).is_empty());
        assert!(parse_menu(r#"<rss><channel></channel></rss>"#).is_empty());
    }

    #[test]
    fn menu_urls_are_https_only() {
        assert_eq!(
            normalize_menu_url("http://fi.jamix.cloud/apps/menuservice/rest/haku/menu/1/2")
                .as_deref(),
            Some("https://fi.jamix.cloud/apps/menuservice/rest/haku/menu/1/2")
        );
        assert_eq!(
            normalize_menu_url("fi.jamix.cloud/menu").as_deref(),
            Some("https://fi.jamix.cloud/menu")
        );
        assert!(normalize_menu_url("ftp://example.fi/menu").is_none());
        assert!(normalize_menu_url("javascript:alert(1)").is_none());
        assert!(normalize_menu_url("").is_none());
        assert!(normalize_menu_url("   ").is_none());
    }

    #[test]
    fn unreachable_menu_url_keeps_previous_meals() {
        let previous =
            HashMap::from([("2026-12-14".to_string(), vec!["Vanha keitto".to_string()])]);

        // Explicitly simulate a failed menu fetch. The merge helper is also
        // used by refresh(), so this covers the non-fatal path without making
        // the test depend on real network conditions.
        let merged = merge_meals(true, None, previous.clone());
        assert_eq!(merged, previous);

        let cleared = merge_meals(false, None, previous);
        assert!(cleared.is_empty());
    }

    #[tokio::test]
    async fn unreachable_menu_host_is_non_fatal() {
        let client = Client::builder()
            .https_only(true)
            .timeout(Duration::from_secs(2))
            .build()
            .unwrap();
        let fetched = fetch_menu(&client, "https://127.0.0.1:1/menu").await;
        assert!(fetched.is_err());
    }

    #[test]
    fn old_caches_without_menu_fields_still_load() {
        let cache: Cache =
            serde_json::from_str(r#"{"cookie":"Wilma2SID=x","menu_url":null}"#).unwrap();
        assert!(cache.meals.is_empty());
        assert!(cache.menu_url.is_none());
    }

    #[test]
    fn overview_includes_meal_map() {
        let cache = Cache {
            meals: HashMap::from([("2026-12-14".to_string(), vec!["Lohikeitto".to_string()])]),
            ..Cache::default()
        };

        let parsed: Value = serde_json::from_str(&format_overview_json(&cache)).unwrap();
        assert_eq!(parsed["meals"]["2026-12-14"][0], "Lohikeitto");
    }
}

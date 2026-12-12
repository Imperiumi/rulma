use std::{
    collections::HashMap,
    fs,
    panic::AssertUnwindSafe,
    path::Path,
    sync::{Arc, OnceLock},
    time::Duration,
};

use chrono::Local;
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
}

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

async fn refresh(dir: &str, raw_base: &str, user: &str, pass: &str) -> Res<Cache> {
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
        index.insert(
            id,
            CourseInfo {
                name: text("CourseName"),
                code: text("CourseCode"),
                teachers: string_list(group, "Teachers", "TeacherName", "TeacherCode"),
                homework,
                notes,
            },
        );
    }
    index
}

fn format_overview_json(c: &Cache) -> String {
    let courses = build_course_index(&c.schedule);
    let mut lessons: Vec<Value> = Vec::new();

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
"date": ex["Date"].as_str().unwrap_or(""),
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

    json!({
    "base_url": c.base_url.clone().unwrap_or_default(),
    "lessons": lessons,
    "exams": exams,
    "messages": messages,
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
) -> jstring {
    let out = guarded(|| {
        let dir = read_arg(&mut env, &cache_dir);
        let b = read_arg(&mut env, &base_url);
        let u = read_arg(&mut env, &user);
        let p = read_arg(&mut env, &pass);

        let Some(rt) = runtime() else {
            return error_json("native runtime unavailable");
        };
        match rt.block_on(refresh(&dir, &b, &u, &p)) {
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
}

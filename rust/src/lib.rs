use std::{collections::HashMap, fs, path::Path, sync::Arc};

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
    cookie: Option<String>,
    base_url: Option<String>,
    saved_at: i64,
    schedule: Value,
    #[serde(default)]
    messages: Value,
    #[serde(default)]
    message_bodies: HashMap<String, String>,
}

fn normalize_base_url(raw: &str) -> String {
    let trimmed = raw.trim().trim_end_matches("/");
    if trimmed.is_empty() {
        return "https://sakky.inschool.fi".to_string();
    }
    if trimmed.starts_with("http://") || trimmed.starts_with("https://") {
        trimmed.to_string()
    } else {
        format!("https://{trimmed}")
    }
}

fn cache_path(dir: &str) -> String {
    Path::new(dir)
        .join("wilma_cache.json")
        .to_string_lossy()
        .into_owned()
}

fn load_cache(dir: &str) -> Cache {
    fs::read_to_string(cache_path(dir))
        .ok()
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or_default()
}

fn save_cache(dir: &str, c: &Cache) -> Res<()> {
    fs::write(cache_path(dir), serde_json::to_string(c)?)?;
    Ok(())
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
    let client = Client::builder().cookie_provider(jar.clone()).build()?;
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
                        if v.is_array() || v.get("Messages").is_some() || v.get("messages").is_some() {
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
    let mut with_breaks = input
        .replace("<br>", "
")
        .replace("<br/>", "
")
        .replace("<br />", "
")
        .replace("</p>", "

")
        .replace("</div>", "
")
        .replace("</li>", "
");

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

while out.contains("


") {
out = out.replace("


", "

");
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
let old = load_cache(dir);
let same_host = old.base_url.as_deref() == Some(base.as_str());
let initial_cookie = if same_host { old.cookie.as_deref() } else { None };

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
message_bodies: if same_host { old.message_bodies } else { HashMap::new() },
};
save_cache(dir, &new)?;
Ok(new)
}

async fn load_message_body(dir: &str, raw_base: &str, user: &str, pass: &str, msg_id: &str) -> Res<String> {
let mut cache = load_cache(dir);
if let Some(cached) = cache.message_bodies.get(msg_id) {
if !cached.trim().is_empty() {
return Ok(cached.clone());
}
}

let base = normalize_base_url(raw_base);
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
cache.message_bodies.insert(msg_id.to_string(), text.clone());
let _ = save_cache(dir, &cache);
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
.or_else(|| v.get("messages").and_then(|m| m.as_array()).and_then(|a| a.first()))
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

fn format_overview_json(c: &Cache) -> String {
let mut lessons: Vec<Value> = Vec::new();

if let Some(items) = c.schedule.get("Schedule").and_then(|s| s.as_array()) {
for e in items {
let g = e["Groups"].as_array().and_then(|g| g.first());
let name = g
.and_then(|g| g["FullCaption"].as_str().or_else(|| g["Caption"].as_str()))
.unwrap_or("?");
let room = g
.and_then(|g| g["Rooms"].as_array())
.and_then(|r| r.first())
.and_then(|r| r["Caption"].as_str())
.unwrap_or("");
let teacher = g
.and_then(|g| g["Teachers"].as_array())
.and_then(|t| t.first())
.and_then(|t| t["LongCaption"].as_str().or_else(|| t["Caption"].as_str()))
.unwrap_or("");

if let Some(dates) = e["DateArray"].as_array() {
for d in dates {
if let Some(date_str) = d.as_str() {
lessons.push(json!({
"date": date_str,
"day": e["Day"].as_i64().unwrap_or(0),
"start": e["Start"].as_str().unwrap_or(""),
"end": e["End"].as_str().unwrap_or(""),
"name": name,
"room": room,
"teacher": teacher,
}));
}
}
}
}
}

lessons.sort_by(|a, b| {
let da = a["date"].as_str().unwrap_or("");
let db = b["date"].as_str().unwrap_or("");
da.cmp(db).then_with(|| sort_key(&a["start"]).cmp(&sort_key(&b["start"])))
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
"base_url": c.base_url.clone().unwrap_or_else(|| "https://sakky.inschool.fi".to_string()),
"lessons": lessons,
"exams": exams,
"messages": messages,
})
.to_string()
}

#[no_mangle]
pub extern "system" fn Java_fi_sakky_wilmafast_WilmaBridge_getCachedOverview(
mut env: JNIEnv,
_class: JClass,
cache_dir: JString,
) -> jstring {
let dir: String = env.get_string(&cache_dir).map(Into::into).unwrap_or_default();
let out = format_overview_json(&load_cache(&dir));
env.new_string(out).unwrap().into_raw()
}

#[no_mangle]
pub extern "system" fn Java_fi_sakky_wilmafast_WilmaBridge_refreshOverview(
mut env: JNIEnv,
_class: JClass,
cache_dir: JString,
base_url: JString,
user: JString,
pass: JString,
) -> jstring {
let dir: String = env.get_string(&cache_dir).map(Into::into).unwrap_or_default();
let b: String = env.get_string(&base_url).map(Into::into).unwrap_or_default();
let u: String = env.get_string(&user).map(Into::into).unwrap_or_default();
let p: String = env.get_string(&pass).map(Into::into).unwrap_or_default();

let rt = tokio::runtime::Runtime::new().unwrap();
let out = match rt.block_on(refresh(&dir, &b, &u, &p)) {
Ok(fresh) => format_overview_json(&fresh),
Err(e) => json!({ "error": e.to_string() }).to_string(),
};
env.new_string(out).unwrap().into_raw()
}

#[no_mangle]
pub extern "system" fn Java_fi_sakky_wilmafast_WilmaBridge_getMessageBody(
mut env: JNIEnv,
_class: JClass,
cache_dir: JString,
base_url: JString,
user: JString,
pass: JString,
msg_id: JString,
) -> jstring {
let dir: String = env.get_string(&cache_dir).map(Into::into).unwrap_or_default();
let b: String = env.get_string(&base_url).map(Into::into).unwrap_or_default();
let u: String = env.get_string(&user).map(Into::into).unwrap_or_default();
let p: String = env.get_string(&pass).map(Into::into).unwrap_or_default();
let id: String = env.get_string(&msg_id).map(Into::into).unwrap_or_default();

let rt = tokio::runtime::Runtime::new().unwrap();
let out = match rt.block_on(load_message_body(&dir, &b, &u, &p, &id)) {
Ok(body) => json!({ "body": body }).to_string(),
Err(e) => json!({ "error": e.to_string() }).to_string(),
};
env.new_string(out).unwrap().into_raw()
}

#[no_mangle]
pub extern "system" fn Java_fi_sakky_wilmafast_WilmaBridge_fetchWilmaServers(
env: JNIEnv,
_class: JClass,
) -> jstring {
let rt = tokio::runtime::Runtime::new().unwrap();
let out = rt.block_on(async {
let resp = reqwest::get("https://www.starsoft.fi/wilmat/wilmat.json").await;
match resp {
Ok(r) if r.status().is_success() => r.text().await.unwrap_or_else(|_| "{}".to_string()),
_ => "{}".to_string(),
}
});
env.new_string(out).unwrap().into_raw()
}

// Wilma cache JNI entrypoints

use std::{env, fs, sync::Arc};

use chrono::{Datelike, Local};
use reqwest::{
    cookie::{CookieStore, Jar},
    Client, Url,
};
use serde::{Deserialize, Serialize};
use serde_json::Value;

type Res<T> = Result<T, Box<dyn std::error::Error + Send + Sync>>;

const CACHE: &str = "wilma_cache.json";

/// The CLI has no baked-in tenant. Like the Android app, it requires the user
/// to supply a school URL instead of falling back to one silently.
fn base_url() -> Res<String> {
    let value = env::var("WILMA_URL")
        .map_err(|_| "WILMA_URL is required (e.g. https://example.inschool.fi)")?;
    let trimmed = value.trim().trim_end_matches('/');
    if trimmed.is_empty() {
        return Err("WILMA_URL is empty".into());
    }
    Ok(trimmed.to_string())
}

#[derive(Serialize, Deserialize, Default, Clone)]
struct Cache {
    cookie: Option<String>, // e.g. "Wilma2SID=abc123"
    saved_at: i64,
    schedule: Value, // raw /overview JSON
}

fn load_cache() -> Cache {
    fs::read_to_string(CACHE)
        .ok()
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or_default()
}

fn save_cache(c: &Cache) -> Res<()> {
    fs::write(CACHE, serde_json::to_string_pretty(c)?)?;
    Ok(())
}

fn make_client(base: &str, cookie: Option<&str>) -> Res<(Client, Arc<Jar>)> {
    let jar = Arc::new(Jar::default());
    let url: Url = base.parse()?;
    if let Some(c) = cookie {
        for part in c.split("; ") {
            jar.add_cookie_str(&format!("{part}; Path=/"), &url);
        }
    }
    let client = Client::builder().cookie_provider(jar.clone()).build()?;
    Ok((client, jar))
}

/// Returns None if we're not logged in (Wilma serves an HTML login page).
async fn fetch_schedule(base: &str, client: &Client) -> Res<Option<Value>> {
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

async fn login(base: &str, client: &Client, user: &str, pass: &str) -> Res<()> {
    // index_json hands out the session id the login form needs
    let idx: Value = client
        .get(format!("{base}/index_json"))
        .send()
        .await?
        .json()
        .await?;
    let sid = idx["SessionID"]
        .as_str()
        .ok_or("no SessionID in index_json")?;

    client
        .post(format!("{base}/login"))
        .form(&[
            ("Login", user),
            ("Password", pass),
            ("SESSIONID", sid),
            ("returnpath", ""),
        ])
        .send()
        .await?;
    Ok(())
}

async fn refresh(old: Cache) -> Res<Cache> {
    let base = base_url()?;
    let (client, jar) = make_client(&base, old.cookie.as_deref())?;

    // Try the saved session first
    let mut sched = if old.cookie.is_some() {
        fetch_schedule(&base, &client).await?
    } else {
        None
    };

    // Session dead or missing -> log in again
    if sched.is_none() {
        let user = env::var("WILMA_USER")?;
        let pass = env::var("WILMA_PASS")?;
        login(&base, &client, &user, &pass).await?;
        sched = fetch_schedule(&base, &client).await?;
    }
    let schedule = sched.ok_or("login failed or /overview returned no Schedule")?;

    let url: Url = base.parse()?;
    let cookie = jar
        .cookies(&url)
        .and_then(|h| h.to_str().ok().map(String::from));

    let new = Cache {
        cookie,
        saved_at: Local::now().timestamp(),
        schedule,
    };
    save_cache(&new)?;
    Ok(new)
}

/// Start/End may be minutes-from-midnight (number) or "H:MM" (string)
fn fmt_time(v: &Value) -> String {
    match v {
        Value::Number(n) => {
            let m = n.as_i64().unwrap_or(0);
            format!("{:02}:{:02}", m / 60, m % 60)
        }
        Value::String(s) => s.clone(),
        _ => "?".into(),
    }
}

fn sort_key(v: &Value) -> i64 {
    match v {
        Value::Number(n) => n.as_i64().unwrap_or(0),
        Value::String(s) => {
            let mut p = s.split(':').map(|x| x.parse::<i64>().unwrap_or(0));
            p.next().unwrap_or(0) * 60 + p.next().unwrap_or(0)
        }
        _ => 0,
    }
}

fn print_today(c: &Cache) {
    let today_str = Local::now().format("%Y-%m-%d").to_string();
    let Some(items) = c.schedule.get("Schedule").and_then(|s| s.as_array()) else {
        println!("(no cached schedule yet)");
        return;
    };

    let mut todays: Vec<&Value> = items
        .iter()
        .filter(|e| {
            e["DateArray"]
                .as_array()
                .map(|dates| dates.iter().any(|d| d.as_str() == Some(&today_str)))
                .unwrap_or(false)
        })
        .collect();

    todays.sort_by_key(|e| sort_key(&e["Start"]));

    if todays.is_empty() {
        println!("No classes on {today_str}.");
        return;
    }

    for e in todays {
        let groups = e["Groups"].as_array();
        let name = groups
            .and_then(|g| g.first())
            .and_then(|g| g["FullCaption"].as_str().or_else(|| g["Caption"].as_str()))
            .unwrap_or("?");

        let room = groups
            .and_then(|g| g.first())
            .and_then(|g| g["Rooms"].as_array())
            .and_then(|r| r.first())
            .and_then(|r| r["Caption"].as_str())
            .unwrap_or("");

        println!(
            "{}-{}  {}  [{}]",
            fmt_time(&e["Start"]),
            fmt_time(&e["End"]),
            name,
            room
        );
    }
}

#[tokio::main]
async fn main() -> Res<()> {
    let cache = load_cache();

    // 1. Instant output from cache
    println!("Today (cached):");
    print_today(&cache);

    // 2. Refresh in the background while we're already showing data
    let handle = tokio::spawn(refresh(cache.clone()));

    // (a real UI would keep running here; a CLI has to wait before exiting)
    match handle.await? {
        Ok(fresh) => {
            println!("\nRefreshed:");
            print_today(&fresh);
        }
        Err(e) => eprintln!("\nRefresh failed: {e}"),
    }
    Ok(())
}

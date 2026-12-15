use crate::{
    links::checked_url,
    model::{encode, text, Variant},
};
use regex::Regex;
use serde_json::{json, Value};
use std::sync::LazyLock;

static CHAPTER: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\[chapter:([^\]\r\n]{1,200})\]").unwrap());
static PIXIV_IMAGE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\[pixivimage:([0-9]{1,20})\]").unwrap());
static UPLOADED_IMAGE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"\[uploadedimage:[^\]\r\n]{1,200}\]").unwrap());
static NEWLINES: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"\n{3,}").unwrap());

#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
struct PixivImage {
    id: String,
    url: String,
    fallback_urls: Vec<String>,
    preview_url: Option<String>,
    width: u32,
    height: u32,
    motion_variants: Vec<Variant>,
}

fn failure(reason: &str) -> Option<String> {
    encode(json!({"error":reason}))
}

fn metadata_body(root: &Value) -> Result<&Value, &'static str> {
    if root["error"].as_bool() == Some(true) {
        let message = root["message"]
            .as_str()
            .unwrap_or_default()
            .to_ascii_lowercase();
        return Err(
            if message.contains("login") || message.contains("restrict") {
                "LOGIN_REQUIRED"
            } else {
                "PLATFORM_BLOCKED"
            },
        );
    }
    root.get("body")
        .filter(|body| body.is_object())
        .ok_or("NO_MEDIA")
}

fn dimensions(value: &Value) -> (u32, u32) {
    let width = value["width"]
        .as_u64()
        .and_then(|v| u32::try_from(v).ok())
        .filter(|v| *v <= 32768)
        .unwrap_or(0);
    let height = value["height"]
        .as_u64()
        .and_then(|v| u32::try_from(v).ok())
        .filter(|v| *v <= 32768)
        .unwrap_or(0);
    (width, height)
}

fn novel_text(raw: &str) -> String {
    let normalized = raw.replace("\r\n", "\n").replace('\r', "\n");
    let paginated = normalized.replace("[newpage]", "\n\n──────────\n\n");
    let chapters = CHAPTER.replace_all(&paginated, "\n\n# $1\n\n");
    let images = PIXIV_IMAGE.replace_all(&chapters, "[插图 $1]");
    let uploaded = UPLOADED_IMAGE.replace_all(&images, "[插图]");
    NEWLINES.replace_all(uploaded.trim(), "\n\n").into_owned()
}

pub fn parse(input: &str, context: &Value) -> Option<String> {
    let expected = context["id"].as_str()?;
    let kind = context["kind"].as_str()?;
    let has_session = context["session"].as_bool() == Some(true);
    if expected.is_empty()
        || expected.len() > 20
        || !expected.bytes().all(|byte| byte.is_ascii_digit())
        || !matches!(kind, "ILLUST" | "NOVEL")
    {
        return failure("MALFORMED");
    }

    let root: Value = match serde_json::from_str(input) {
        Ok(value) => value,
        Err(_) => return failure("MALFORMED"),
    };
    let metadata = match root.get("metadata") {
        Some(value) => value,
        None => return failure("MALFORMED"),
    };
    let body = match metadata_body(metadata) {
        Ok(body) => body,
        Err(reason) => return failure(reason),
    };
    let id = if kind == "ILLUST" {
        text(&body["illustId"]).or_else(|| text(&body["id"]))
    } else {
        text(&body["id"])
    };
    if id.as_deref() != Some(expected) {
        return failure("MALFORMED");
    }

    let title = if kind == "ILLUST" {
        body["illustTitle"].as_str()
    } else {
        body["title"].as_str()
    }
    .filter(|value| !value.trim().is_empty())
    .unwrap_or("Pixiv 作品")
    .chars()
    .take(4096)
    .collect::<String>();
    let author = body["userName"].as_str().unwrap_or_default();

    if kind == "NOVEL" {
        let gated = body["isLoginOnly"].as_bool() == Some(true)
            || body["xRestrict"]
                .as_u64()
                .is_some_and(|restriction| restriction > 0);
        let Some(content) = body["content"]
            .as_str()
            .filter(|value| !value.trim().is_empty())
        else {
            return failure("LOGIN_REQUIRED");
        };
        if gated && !has_session {
            return failure("LOGIN_REQUIRED");
        }
        if content.len() > 5 * 1024 * 1024 {
            return failure("MALFORMED");
        }
        let content = novel_text(content);
        if content.is_empty() {
            return failure("LOGIN_REQUIRED");
        }
        return encode(json!({
            "id": expected,
            "title": title,
            "author": author,
            "coverUrl": body.get("coverUrl").and_then(Value::as_str),
            "images": [],
            "novelText": content
        }));
    }

    if body["xRestrict"]
        .as_u64()
        .is_some_and(|restriction| restriction > 0)
        && !has_session
    {
        return failure("LOGIN_REQUIRED");
    }

    let Some(pages) = root.get("pages").and_then(Value::as_array) else {
        return failure("MALFORMED");
    };
    let mut images: Vec<PixivImage> = Vec::new();
    let mut cover_url: Option<String> = None;
    for page in pages.iter().take(48) {
        let urls = &page["urls"];
        let raw = urls["original"]
            .as_str()
            .or_else(|| urls["regular"].as_str());
        let Some(url) = raw.and_then(|candidate| checked_url(candidate, "pixivImage")) else {
            continue;
        };
        let preview_url = ["small", "regular"]
            .iter()
            .filter_map(|key| urls[key].as_str())
            .find_map(|candidate| checked_url(candidate, "pixivImage"))
            .filter(|preview| preview != &url);
        if cover_url.is_none() {
            cover_url = preview_url.clone().or_else(|| Some(url.clone()));
        }
        if images.iter().any(|image| image.url == url) {
            continue;
        }
        let fallback_urls = urls["regular"]
            .as_str()
            .and_then(|candidate| checked_url(candidate, "pixivImage"))
            .filter(|candidate| candidate != &url)
            .into_iter()
            .collect();
        let (width, height) = dimensions(page);
        images.push(PixivImage {
            id: format!("pixiv-image-{}", images.len() + 1),
            url,
            fallback_urls,
            preview_url,
            width,
            height,
            motion_variants: Vec::new(),
        });
    }
    if images.is_empty() {
        return failure("NO_MEDIA");
    }
    encode(json!({
        "id": expected,
        "title": title,
        "author": author,
        "coverUrl": cover_url,
        "images": images,
        "novelText": null
    }))
}

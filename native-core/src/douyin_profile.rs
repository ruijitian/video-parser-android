use crate::{
    links::checked_url,
    model::{encode, number, text},
};
use serde_json::{json, Value};
use std::collections::HashSet;

/// A feed page is metadata only. Download URLs are resolved just before saving.
pub fn parse(input: &str, sec_uid: &str) -> Option<String> {
    if !(8..=128).contains(&sec_uid.len())
        || !sec_uid
            .bytes()
            .all(|c| c.is_ascii_alphanumeric() || c == b'_' || c == b'-')
    {
        return None;
    }
    let root: Value = serde_json::from_str(input).ok()?;
    if number(&root["status_code"]).is_some_and(|code| code != 0) {
        return encode(json!({"posts":[],"hasMore":true,"cursor":"0","error":"BLOCKED"}));
    }
    let items = root["aweme_list"].as_array()?;
    if items.len() > 200 {
        return None;
    }
    let mut seen = HashSet::new();
    let posts: Vec<Value> = items.iter().filter_map(|item| {
        // Never import recommendations, reposts or another author's media.
        if item["author"]["sec_uid"].as_str() != Some(sec_uid) {
            return None;
        }
        let id = text(&item["aweme_id"])?;
        if id.is_empty() || id.len() > 20 || !id.bytes().all(|c| c.is_ascii_digit()) || !seen.insert(id.clone()) {
            return None;
        }
        if number(&item["status"]["private_status"]).is_some_and(|value| value != 0)
            || item["status"]["is_delete"].as_bool() == Some(true) {
            return None;
        }
        let images = item["images"].as_array()
            .or_else(|| item["image_post_info"]["images"].as_array());
        let image_count = images.map_or(0, Vec::len);
        if image_count == 0 && !item["video"].is_object() {
            return None;
        }
        let motion = images.is_some_and(|images| images.iter().any(|image| image["video"].is_object()));
        let mut cover = None;
        for field in ["cover", "origin_cover", "dynamic_cover"] {
            if cover.is_none() {
                cover = item["video"][field]["url_list"].as_array().and_then(|urls| {
                    urls.iter().filter_map(Value::as_str).find_map(|url| checked_url(url, "image"))
                });
            }
        }
        if cover.is_none() {
            cover = images.and_then(|images| images.first()).and_then(|image| {
                image["url_list"].as_array().and_then(|urls| {
                    urls.iter().filter_map(Value::as_str).find_map(|url| checked_url(url, "image"))
                })
            });
        }
        let kind = if motion { "实况图文" } else if image_count > 0 { "图文" } else { "视频" };
        let title: String = item["desc"].as_str().unwrap_or("").trim().chars().take(200).collect();
        Some(json!({
            "id":id,"title":if title.is_empty() { format!("抖音{kind}") } else { title },
            "author":item["author"]["nickname"].as_str().unwrap_or("").chars().take(80).collect::<String>(),
            "coverUrl":cover,"kind":kind,"imageCount":image_count,
            "url":format!("https://www.douyin.com/{}/{id}", if image_count > 0 { "note" } else { "video" })
        }))
    }).collect();
    let cursor = text(&root["max_cursor"])?;
    if cursor.len() > 20 || cursor.is_empty() || !cursor.bytes().all(|c| c.is_ascii_digit()) {
        return None;
    }
    let has_more = root["has_more"]
        .as_bool()
        .or_else(|| number(&root["has_more"]).map(|n| n != 0))?;
    encode(json!({"posts":posts,"hasMore":has_more,"cursor":cursor,"error":null}))
}

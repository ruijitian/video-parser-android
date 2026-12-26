use crate::{
    links::checked_url,
    model::{encode, number, strings, text, Variant},
};
use serde_json::{json, Value};
use std::collections::{BTreeMap, HashSet};

fn response(input: &str) -> Option<Value> {
    if input.len() > 5 * 1024 * 1024 {
        return None;
    }
    serde_json::from_str(input).ok()
}

fn failure(code: Option<i64>) -> Option<String> {
    encode(
        json!({"error": match code { Some(-101 | -104) => "LOGIN_REQUIRED", None => "MALFORMED", _ => "PLATFORM_BLOCKED" }}),
    )
}

pub fn view(input: &str) -> Option<String> {
    let root = response(input)?;
    let code = number(&root["code"]);
    if code != Some(0) {
        return failure(code);
    }
    let data = &root["data"];
    let title = text(&data["title"]).unwrap_or_default();
    if title.trim().is_empty() {
        return failure(None);
    }
    let Some(cid) = number(&data["cid"]).filter(|cid| *cid > 0) else {
        return encode(json!({"error":"NO_MEDIA"}));
    };
    encode(
        json!({"cid":cid,"title":title.trim(),"author":text(&data["owner"]["name"]).unwrap_or_default(),"coverUrl":text(&data["pic"])}),
    )
}

fn urls(stream: &Value) -> Vec<String> {
    let mut seen = HashSet::new();
    ["baseUrl", "base_url", "url"]
        .into_iter()
        .filter_map(|key| text(&stream[key]))
        .chain(
            ["backupUrl", "backup_url"]
                .into_iter()
                .flat_map(|key| strings(&stream[key])),
        )
        .filter_map(|url| checked_url(&url, "biliStream"))
        .filter(|url| seen.insert(url.clone()))
        .collect()
}

fn label(quality: i64) -> String {
    match quality {
        16 => "流畅 360P",
        32 => "清晰 480P",
        48 | 64 => "高清 720P",
        74 => "高清 720P60",
        80 => "超清 1080P",
        112 => "超清 1080P+",
        116 => "超清 1080P60",
        120 => "4K",
        125 => "HDR",
        126 => "杜比视界",
        127 => "8K",
        _ => return format!("可用清晰度 {quality}"),
    }
    .into()
}

pub fn play(input: &str, context: &Value) -> Option<String> {
    let root = response(input)?;
    let code = number(&root["code"]);
    if code != Some(0) {
        return failure(code);
    }
    let data = &root["data"];
    if !data.is_object() {
        return encode(json!({"error":"NO_MEDIA"}));
    }
    let bvid = context["bvid"].as_str()?;
    let quality = number(&data["quality"]).unwrap_or(32);
    let accepted: Vec<_> = data["accept_quality"]
        .as_array()
        .into_iter()
        .flatten()
        .filter_map(number)
        .collect();
    let descriptions = strings(&data["accept_description"]);
    let labels: BTreeMap<_, _> = accepted.iter().copied().zip(descriptions).collect();
    let dash = &data["dash"];
    let audio = dash["audio"]
        .as_array()
        .into_iter()
        .flatten()
        .max_by_key(|stream| number(&stream["bandwidth"]).unwrap_or(0))
        .map(urls)
        .unwrap_or_default();
    let mut tracks = BTreeMap::new();
    for stream in dash["video"].as_array().into_iter().flatten() {
        let Some(id) = number(&stream["id"]) else {
            continue;
        };
        let video_urls = urls(stream);
        if video_urls.is_empty() {
            continue;
        }
        // Prefer AVC when the same quality advertises codecs unsupported by older devices.
        let codec = number(&stream["codecid"]).unwrap_or(7);
        let priority = (codec == 7, number(&stream["bandwidth"]).unwrap_or(0));
        if tracks
            .get(&id)
            .is_some_and(|(existing, _)| *existing >= priority)
        {
            continue;
        }
        tracks.insert(id, (priority, video_urls));
    }
    let mut segments = Vec::new();
    let progressive = tracks.is_empty();
    if progressive {
        if let Some(parts) = data["durl"].as_array() {
            let mut ordered: Vec<_> = parts.iter().collect();
            if ordered.iter().any(|part| part.get("order").is_some()) {
                ordered.sort_by_key(|part| number(&part["order"]));
                if ordered
                    .iter()
                    .enumerate()
                    .any(|(i, part)| number(&part["order"]) != Some(i as i64 + 1))
                {
                    return encode(json!({"error":"MALFORMED"}));
                }
            }
            segments = ordered.into_iter().map(urls).collect();
            if segments.iter().any(Vec::is_empty) {
                return encode(json!({"error":"NO_MEDIA"}));
            }
            if let Some(first) = segments.first() {
                tracks.insert(quality, ((true, 0), first.clone()));
            }
            if segments.len() <= 1 {
                segments.clear();
            }
        }
    }
    let audio = if progressive { Vec::new() } else { audio };
    let variants: Vec<_> = tracks
        .into_iter()
        .rev()
        .map(|(id, (_, video_urls))| Variant {
            id: format!("bilibili-{bvid}-{id}"),
            label: labels.get(&id).cloned().unwrap_or_else(|| label(id)),
            video_url: video_urls[0].clone(),
            audio_url: audio.first().cloned(),
            referer_url: Some(format!("https://www.bilibili.com/video/{bvid}/")),
            fallback_video_urls: video_urls.into_iter().skip(1).collect(),
            fallback_audio_urls: audio.iter().skip(1).cloned().collect(),
            segments: std::mem::take(&mut segments),
        })
        .collect();
    encode(json!({"quality":quality,"accepted":accepted,"variants":variants}))
}

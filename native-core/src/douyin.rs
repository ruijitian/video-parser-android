use crate::{
    links::checked_url,
    model::{encode, number, strings, text, Image, Variant},
};
use regex::Regex;
use serde::Serialize;
use serde_json::{json, Value};
use std::{
    collections::{HashMap, HashSet},
    sync::LazyLock,
};
use url::Url;

const MAX_TEXT: usize = 5 * 1024 * 1024;
static MARKER: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r#""videoInfoRes"[[:space:]]*:[[:space:]]*"#).unwrap());
static SCRIPTS: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?is)<script([^>]*)>(.*?)</script>").unwrap());
static GEAR_RATIO: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?i)(?:^|[_-])([0-9]{3,4})p?(?:[_-]|$)").unwrap());
static GEAR_K: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"(?i)([0-9])k").unwrap());
static WATERMARK_PATH: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"(?i)/playwm/").unwrap());
static MEDIA_ID: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"^v[A-Za-z0-9]{10,80}$").unwrap());

fn image_array(item: &Value) -> Option<&Vec<Value>> {
    let post = &item["image_post_info"];
    [
        &item["image_infos"],
        &post["image_infos"],
        &post["images"],
        &post["image_list"],
        &item["images"],
        &item["image_list"],
    ]
    .into_iter()
    .find_map(|root| root.as_array().filter(|array| !array.is_empty()))
}

fn find_item(value: Value, depth: u8) -> Option<Value> {
    if depth > 64 {
        return None;
    }
    if value.get("aweme_id").is_some()
        && (value["video"].is_object() || image_array(&value).is_some())
    {
        return Some(value);
    }
    match value {
        Value::Object(object) => object
            .into_values()
            .find_map(|child| find_item(child, depth + 1)),
        Value::Array(array) => array
            .into_iter()
            .find_map(|child| find_item(child, depth + 1)),
        _ => None,
    }
}

fn json_item(text: &str) -> Option<Value> {
    let root: Value = serde_json::from_str(text).ok()?;
    if number(&root["status_code"]).is_some_and(|code| code != 0) {
        return None;
    }
    find_item(root, 0)
}

fn object_end(bytes: &[u8], start: usize) -> Option<usize> {
    let mut depth = 0usize;
    let mut quoted = false;
    let mut escaped = false;
    for (index, &byte) in bytes.iter().enumerate().skip(start) {
        if quoted {
            if escaped {
                escaped = false;
            } else if byte == 92 {
                escaped = true;
            } else if byte == b'"' {
                quoted = false;
            }
            continue;
        }
        match byte {
            b'"' => quoted = true,
            b'{' => {
                depth += 1;
                if depth > 128 {
                    return None;
                }
            }
            b'}' => {
                depth = depth.checked_sub(1)?;
                if depth == 0 {
                    return Some(index + 1);
                }
            }
            _ => {}
        }
    }
    None
}

pub fn extract_item(input: &str) -> Option<Value> {
    if input.len() > MAX_TEXT {
        return None;
    }
    let trimmed = input.trim();
    if trimmed.starts_with('{') || trimmed.starts_with('[') {
        if let Some(item) = json_item(trimmed) {
            return Some(item);
        }
    }
    if let Some(marker) = MARKER.find(input) {
        let start = marker.end() + input[marker.end()..].find('{')?;
        let end = object_end(input.as_bytes(), start)?;
        if let Some(item) = json_item(&input[start..end]) {
            return Some(item);
        }
    }
    for script in SCRIPTS.captures_iter(input) {
        let body = script[2].trim();
        if script[1].to_ascii_lowercase().contains("render_data") {
            let encoded = format!("data={body}");
            if let Some((_, decoded)) = url::form_urlencoded::parse(encoded.as_bytes()).next() {
                if let Some(item) = json_item(&decoded) {
                    return Some(item);
                }
            }
        }
        if let Some(item) = json_item(body) {
            return Some(item);
        }
        // Visit each balanced object once; never rescan every nested opening brace.
        let mut cursor = 0;
        while let Some(relative) = body[cursor..].find('{') {
            let start = cursor + relative;
            let Some(end) = object_end(body.as_bytes(), start) else {
                break;
            };
            if let Some(item) = json_item(&body[start..end]) {
                return Some(item);
            }
            cursor = end;
        }
    }
    None
}

fn image_urls(value: &Value) -> Vec<String> {
    match value {
        Value::Array(_) => strings(value),
        Value::Object(_) => {
            let urls = strings(&value["url_list"]);
            if !urls.is_empty() {
                urls
            } else {
                ["url", "uri"]
                    .into_iter()
                    .filter_map(|key| text(&value[key]))
                    .collect()
            }
        }
        _ => text(value).into_iter().collect(),
    }
}

pub fn images(item: &Value) -> Vec<Image> {
    extract_images(item, None)
}

fn extract_images(item: &Value, motion_context: Option<(&str, &str)>) -> Vec<Image> {
    let Some(array) = image_array(item) else {
        return Vec::new();
    };
    let mut image_seen = HashSet::new();
    array
        .iter()
        .enumerate()
        .filter_map(|(index, image)| {
            if !image.is_object() {
                return None;
            }
            let mut seen = HashSet::new();
            let urls: Vec<String> = [
                "label_origin",
                "origin_image",
                "label_large",
                "display_image",
                "url_list",
            ]
            .into_iter()
            .flat_map(|key| image_urls(&image[key]))
            .filter_map(|url| checked_url(&url, "image"))
            .filter(|url| seen.insert(url.clone()))
            .collect();
            let primary = urls.first()?.clone();
            if !image_seen.insert(primary.clone()) {
                return None;
            }
            let motion_video = image.get("video").filter(|video| {
                video.is_object()
                    && (video["play_addr"].is_object() || video["bit_rate"].is_array())
            });
            Some(Image {
                // Both album endpoints publish the same storage URI even when their CDN URLs differ.
                id: image["uri"]
                    .as_str()
                    .filter(|uri| {
                        uri.starts_with("tos-")
                            && uri.split_once('/').is_some_and(|(_, key)| !key.is_empty())
                    })
                    .map(|uri| format!("asset:{uri}"))
                    .or_else(|| text(&image["id"]).map(|id| format!("id:{id}")))
                    .unwrap_or_else(|| format!("image-{}", index + 1)),
                url: primary,
                fallback_urls: urls.into_iter().skip(1).collect(),
                motion_variants: motion_context
                    .and_then(|(id, referer)| {
                        motion_video.map(|video| {
                            let motion_id = format!("{id}-image-{}", index + 1);
                            let available = variants(video, &motion_id, referer);
                            if available.is_empty() {
                                fallback_variant(video, &motion_id, referer)
                                    .into_iter()
                                    .collect()
                            } else {
                                available
                            }
                        })
                    })
                    .unwrap_or_default(),
                motion_media_id: motion_video.and_then(|video| text(&video["play_addr"]["uri"])),
                motion_source_edge: motion_video
                    .and_then(
                        |video| match (number(&video["width"]), number(&video["height"])) {
                            (Some(width), Some(height)) => Some(width.min(height)),
                            _ => None,
                        },
                    )
                    .unwrap_or(0),
            })
        })
        .collect()
}

fn normalize_ratio(raw: &str) -> Option<String> {
    let lower = raw.trim().to_ascii_lowercase();
    let value = lower.trim_end_matches('p');
    let height = match value {
        "2k" => 1440,
        "4k" => 2160,
        "8k" => 4320,
        _ => value.parse().ok()?,
    };
    (144..=4320).contains(&height).then(|| format!("{height}p"))
}

fn ratio_label(ratio: &str) -> String {
    match normalize_ratio(ratio).as_deref() {
        Some("1440p") => "2K".into(),
        Some("2160p") => "4K".into(),
        Some("4320p") => "8K".into(),
        Some(value) => value.to_ascii_uppercase(),
        None => ratio.to_ascii_uppercase(),
    }
}

fn gear_ratio(value: &Value) -> Option<String> {
    let gear = value.as_str()?;
    if let Some(capture) = GEAR_RATIO.captures(gear) {
        return normalize_ratio(&capture[1]);
    }
    GEAR_K
        .captures(gear)
        .and_then(|capture| normalize_ratio(&format!("{}k", &capture[1])))
}

fn url_ratio(raw: &str) -> Option<String> {
    Url::parse(raw)
        .ok()?
        .query_pairs()
        .find(|(key, _)| key.eq_ignore_ascii_case("ratio"))
        .and_then(|(_, value)| normalize_ratio(&value))
}

pub fn resolution_label(width: i64, height: i64) -> String {
    let edge = width.min(height);
    if edge >= 2160 {
        "4K".into()
    } else if edge >= 1400 {
        "2K".into()
    } else {
        format!("{edge}P")
    }
}

fn no_watermark(raw: &str, ratio: Option<&str>) -> Option<String> {
    checked_url(raw, "douyin")?;
    let (without_fragment, fragment) = raw
        .split_once('#')
        .map_or((raw, None), |(base, tail)| (base, Some(tail)));
    let (base, query) = without_fragment
        .split_once('?')
        .map_or((without_fragment, None), |(base, query)| {
            (base, Some(query))
        });
    let base = WATERMARK_PATH.replace_all(base, "/play/");
    let mut parts: Vec<String> = query
        .map(|query| query.split('&').map(str::to_owned).collect())
        .unwrap_or_default();
    if base.to_ascii_lowercase().contains("/play/") {
        if let Some(ratio) = ratio {
            if let Some(part) = parts.iter_mut().find(|part| part.starts_with("ratio=")) {
                *part = format!("ratio={ratio}");
            } else {
                parts.push(format!("ratio={ratio}"));
            }
        }
    }
    let mut result = base.into_owned();
    if !parts.is_empty() {
        result.push('?');
        result.push_str(&parts.join("&"));
    }
    if let Some(fragment) = fragment {
        result.push('#');
        result.push_str(fragment);
    }
    checked_url(&result, "douyin")
}

fn key(variant: &Variant) -> String {
    let label = variant
        .label
        .split(" · ")
        .next()
        .unwrap_or("")
        .to_ascii_uppercase();
    let numeric = label.strip_suffix('P').is_some_and(|value| {
        (3..=4).contains(&value.len()) && value.bytes().all(|byte| byte.is_ascii_digit())
    });
    if matches!(label.as_str(), "2K" | "4K" | "8K") || numeric {
        label
    } else {
        url_ratio(&variant.video_url)
            .map(|ratio| ratio_label(&ratio))
            .unwrap_or_else(|| variant.id.clone())
    }
}

pub fn rank(variant: &Variant) -> i64 {
    match key(variant).as_str() {
        "8K" => 4320,
        "4K" => 2160,
        "2K" => 1440,
        value => value.trim_end_matches('P').parse().unwrap_or(0),
    }
}

pub fn merge(candidates: Vec<Variant>) -> Vec<Variant> {
    let mut positions = HashMap::new();
    let mut merged: Vec<Variant> = Vec::new();
    for candidate in candidates {
        let quality = key(&candidate);
        if let Some(&index) = positions.get(&quality) {
            let existing: &mut Variant = &mut merged[index];
            let mut seen: HashSet<String> = existing.fallback_video_urls.iter().cloned().collect();
            seen.insert(existing.video_url.clone());
            existing.fallback_video_urls.extend(
                std::iter::once(candidate.video_url)
                    .chain(candidate.fallback_video_urls)
                    .filter(|url| seen.insert(url.clone())),
            );
        } else {
            positions.insert(quality, merged.len());
            merged.push(candidate);
        }
    }
    merged.sort_by_key(|variant| std::cmp::Reverse(rank(variant)));
    merged
}

fn variants(video: &Value, id: &str, referer: &str) -> Vec<Variant> {
    let mut candidates = Vec::new();
    if let Some(rates) = video["bit_rate"].as_array() {
        for (index, quality) in rates.iter().enumerate() {
            let address = &quality["play_addr"];
            if !address.is_object() {
                continue;
            }
            let urls = strings(&address["url_list"]);
            let gear = gear_ratio(&quality["gear_name"]);
            let ratio = gear
                .clone()
                .or_else(|| urls.first().and_then(|url| url_ratio(url)));
            let mut seen = HashSet::new();
            let urls: Vec<_> = urls
                .iter()
                .filter_map(|url| no_watermark(url, ratio.as_deref()))
                .filter(|url| seen.insert(url.clone()))
                .collect();
            let Some(primary) = urls.first() else {
                continue;
            };
            let width = number(&address["width"]).or_else(|| number(&quality["width"]));
            let height = number(&address["height"]).or_else(|| number(&quality["height"]));
            let label = match (width, height) {
                (Some(width), Some(height)) if width > 0 && height > 0 => {
                    resolution_label(width, height)
                }
                _ => strings(&address["url_list"])
                    .first()
                    .and_then(|url| url_ratio(url))
                    .or(gear)
                    .map(|ratio| ratio_label(&ratio))
                    .unwrap_or_else(|| format!("可用清晰度 {}", index + 1)),
            };
            let quality_id = text(&quality["gear_name"])
                .or_else(|| number(&quality["bit_rate"]).map(|rate| rate.to_string()))
                .unwrap_or_else(|| (index + 1).to_string());
            candidates.push((
                number(&quality["bit_rate"]).unwrap_or(0),
                Variant {
                    id: format!("douyin-{id}-{index}-{quality_id}"),
                    label,
                    video_url: primary.clone(),
                    referer_url: Some(referer.into()),
                    fallback_video_urls: urls.into_iter().skip(1).collect(),
                    ..Variant::default()
                },
            ));
        }
    }
    candidates.sort_by_key(|(rate, _)| std::cmp::Reverse(*rate));
    let mut candidates: Vec<Variant> = candidates.into_iter().map(|(_, variant)| variant).collect();
    let mut ratios: Vec<(String, Vec<String>)> = Vec::new();
    for url in strings(&video["play_addr"]["url_list"]) {
        let Some(ratio) = url_ratio(&url) else {
            continue;
        };
        let Some(url) = no_watermark(&url, Some(&ratio)) else {
            continue;
        };
        if let Some((_, urls)) = ratios.iter_mut().find(|(value, _)| value == &ratio) {
            if !urls.contains(&url) {
                urls.push(url);
            }
        } else {
            ratios.push((ratio, vec![url]));
        }
    }
    if ratios.len() >= 2 {
        candidates.extend(ratios.into_iter().map(|(ratio, urls)| Variant {
            id: format!("douyin-{id}-ratio-{ratio}"),
            label: ratio_label(&ratio),
            video_url: urls[0].clone(),
            referer_url: Some(referer.into()),
            fallback_video_urls: urls.into_iter().skip(1).collect(),
            ..Variant::default()
        }));
    }
    merge(candidates)
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct DouyinMedia {
    title: String,
    author: String,
    cover_url: Option<String>,
    variants: Vec<Variant>,
    images: Vec<Image>,
    media_id: Option<String>,
    source_edge: i64,
    max_edge: i64,
    fallback_variant: Option<Variant>,
}

pub fn extract(input: &str, context: &Value) -> Option<DouyinMedia> {
    let item = extract_item(input)?;
    let id = context["id"].as_str()?;
    if text(&item["aweme_id"]).is_some_and(|actual| actual != id) {
        return None;
    }
    let note = context["note"].as_bool().unwrap_or(false);
    let referer = context["referer"].as_str().unwrap_or("");
    let image_items = image_array(&item);
    let motion_video = image_items.and_then(|images| {
        images.iter().find_map(|image| {
            image.get("video").filter(|video| {
                video.is_object()
                    && (video["play_addr"].is_object() || video["bit_rate"].is_array())
            })
        })
    });
    let video = motion_video
        .or_else(|| {
            let video = &item["video"];
            let has_visual_duration = number(&video["duration"]).unwrap_or(0) > 0;
            (video.is_object() && (image_items.is_none() || has_visual_duration)).then_some(video)
        })
        .unwrap_or(&item);
    let desc = text(&item["desc"]).unwrap_or_default();
    let title = if desc.trim().is_empty() {
        format!("抖音{} {id}", if note { "图文" } else { "视频" })
    } else {
        desc.trim().into()
    };
    let author = text(&item["author"]["nickname"]).unwrap_or_default();
    let images = extract_images(&item, Some((id, referer)));
    let cover_url = images.first().map(|image| image.url.clone()).or_else(|| {
        video["cover"]["url_list"]
            .as_array()
            .and_then(|array| array.first())
            .and_then(text)
    });
    let variants = variants(video, id, referer);
    let fallback_variant = fallback_variant(video, id, referer);
    let max_edge = variants.iter().map(rank).max().unwrap_or(0);
    let source_edge = match (number(&video["width"]), number(&video["height"])) {
        (Some(width), Some(height)) => width.min(height),
        _ => 0,
    };
    Some(DouyinMedia {
        title,
        author,
        cover_url,
        variants,
        images,
        media_id: text(&video["play_addr"]["uri"]),
        source_edge,
        max_edge,
        fallback_variant,
    })
}

fn fallback_variant(video: &Value, id: &str, referer: &str) -> Option<Variant> {
    let mut seen = HashSet::new();
    let urls: Vec<_> = strings(&video["play_addr"]["url_list"])
        .iter()
        .filter_map(|url| no_watermark(url, Some("1080p")))
        .filter(|url| seen.insert(url.clone()))
        .collect();
    urls.first().map(|url| Variant {
        id: format!("douyin-{id}-source"),
        label: match (number(&video["width"]), number(&video["height"])) {
            (Some(width), Some(height)) => format!("无水印 · {width} × {height}"),
            _ => "无水印".into(),
        },
        video_url: url.clone(),
        referer_url: Some(referer.into()),
        fallback_video_urls: urls.iter().skip(1).cloned().collect(),
        ..Variant::default()
    })
}

pub fn merged_json(input: &str) -> Option<String> {
    let variants = merge(serde_json::from_str(input).ok()?);
    let max_edge = variants.iter().map(rank).max().unwrap_or(0);
    encode(json!({"variants":variants,"maxEdge":max_edge}))
}

pub fn probe_ratios(media_id: &str, context: &str) -> Vec<String> {
    let (source, existing) = context
        .split_once(':')
        .and_then(|(a, b)| Some((a.parse::<i64>().ok()?, b.parse::<i64>().ok()?)))
        .unwrap_or((0, 0));
    if !MEDIA_ID.is_match(media_id) {
        return Vec::new();
    }
    if source > 0 && source <= existing {
        return vec!["default".into()];
    }
    std::iter::once("default".into())
        .chain(
            [2160, 1440, 1080, 720]
                .into_iter()
                .filter(|&height| height > existing && (source <= 0 || height <= source))
                .map(|height| format!("{height}p")),
        )
        .collect()
}

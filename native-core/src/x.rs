use crate::{
    links::checked_url,
    model::{encode, number, text, Image, Variant},
};
use regex::Regex;
use serde::Serialize;
use serde_json::{json, Value};
use std::sync::LazyLock;
use url::Url;

static SIZE: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"/([0-9]{2,5})x([0-9]{2,5})/").unwrap());

fn failure(reason: &str) -> Option<String> {
    encode(json!({"error":reason}))
}

fn image_url(item: &Value) -> Option<String> {
    ["media_url_https", "url", "thumbnail_url", "poster"]
        .iter()
        .filter_map(|key| item[*key].as_str())
        .find_map(|raw| checked_url(raw, "xImage"))
}

fn original(raw: &str) -> Option<String> {
    let mut url = Url::parse(&checked_url(raw, "xImage")?).ok()?;
    if !url.path().starts_with("/media/") {
        return None;
    }
    // Old-style URLs can encode the rendition as a suffix instead of a query.
    if let Some((path, _)) = url.path().rsplit_once(':') {
        let path = path.to_owned();
        url.set_path(&path);
    }
    let pairs: Vec<(String, String)> = url
        .query_pairs()
        .filter(|(key, _)| key != "name")
        .map(|(key, value)| (key.into_owned(), value.into_owned()))
        .collect();
    url.set_query(None);
    url.query_pairs_mut()
        .extend_pairs(pairs)
        .append_pair("name", "orig");
    Some(url.into())
}

#[derive(Debug)]
struct Stream {
    width: u32,
    height: u32,
    bitrate: i64,
    url: String,
}

fn stream(value: &Value, direct: bool) -> Option<Stream> {
    let raw = value["url"].as_str().or_else(|| value["src"].as_str())?;
    let url = checked_url(raw, "xStream")?;
    let parsed = Url::parse(&url).ok()?;
    if !parsed.path().ends_with(".mp4") {
        return None;
    }
    let dimensions = SIZE
        .captures(parsed.path())
        .and_then(|size| Some((size[1].parse().ok()?, size[2].parse().ok()?)));
    let (width, height) = dimensions.unwrap_or_else(|| {
        if direct {
            (
                value["width"]
                    .as_u64()
                    .and_then(|v| u32::try_from(v).ok())
                    .unwrap_or(0),
                value["height"]
                    .as_u64()
                    .and_then(|v| u32::try_from(v).ok())
                    .unwrap_or(0),
            )
        } else {
            (0, 0)
        }
    });
    let (width, height) = if width <= 16384 && height <= 16384 {
        (width, height)
    } else {
        (0, 0)
    };
    Some(Stream {
        width,
        height,
        bitrate: number(&value["bitrate"]).unwrap_or(0),
        url,
    })
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct XVariant {
    #[serde(flatten)]
    stream: Variant,
    animated_gif: bool,
}

fn video_variants(
    item: &Value,
    index: usize,
    multiple: bool,
    animated_gif: bool,
    referer: &str,
) -> Vec<XVariant> {
    let candidates = item
        .pointer("/video_info/variants")
        .or_else(|| item.get("variants"))
        .or_else(|| item.get("formats"));
    let mut streams: Vec<Stream> = candidates
        .and_then(Value::as_array)
        .into_iter()
        .flatten()
        .take(32)
        .filter_map(|candidate| stream(candidate, false))
        .collect();
    if let Some(direct) = stream(item, true) {
        streams.push(direct);
    }
    streams.sort_by(|a, b| {
        (u64::from(b.width) * u64::from(b.height), b.bitrate)
            .cmp(&(u64::from(a.width) * u64::from(a.height), a.bitrate))
    });
    let mut groups: Vec<(u32, u32, Variant)> = Vec::new();
    for entry in streams {
        if groups
            .iter()
            .any(|(_, _, v)| v.video_url == entry.url || v.fallback_video_urls.contains(&entry.url))
        {
            continue;
        }
        if let Some((_, _, variant)) = groups.iter_mut().find(|(w, h, _)| {
            entry.width > 0 && entry.height > 0 && *w == entry.width && *h == entry.height
        }) {
            variant.fallback_video_urls.push(entry.url);
            continue;
        }
        let size = if entry.width > 0 && entry.height > 0 {
            format!("{}×{}", entry.width, entry.height)
        } else {
            format!("MP4 {}", groups.len() + 1)
        };
        let label = if multiple {
            format!(
                "{} {} · {size}",
                if animated_gif { "GIF" } else { "视频" },
                index + 1
            )
        } else {
            size
        };
        let variant = Variant {
            id: format!("x-{}-{}", index + 1, groups.len() + 1),
            label,
            video_url: entry.url,
            referer_url: Some(referer.to_owned()),
            ..Default::default()
        };
        groups.push((entry.width, entry.height, variant));
    }
    groups
        .into_iter()
        .map(|(_, _, stream)| XVariant {
            stream,
            animated_gif,
        })
        .collect()
}

pub fn parse(input: &str, context: &Value) -> Option<String> {
    let expected = context["id"].as_str()?;
    if expected.is_empty() || expected.len() > 20 || !expected.bytes().all(|b| b.is_ascii_digit()) {
        return failure("MALFORMED");
    }
    let root: Value = serde_json::from_str(input).ok()?;
    if root["__typename"] == "TweetTombstone" || root["tombstone"].is_object() {
        return failure("PLATFORM_BLOCKED");
    }
    if let Some(code) = root.get("code").and_then(number) {
        if code != 200 {
            return failure(match code {
                401 => "LOGIN_REQUIRED",
                403 => "PLATFORM_BLOCKED",
                404 => "NO_MEDIA",
                _ => "MALFORMED",
            });
        }
    }
    let tweet = root.get("tweet").unwrap_or(&root);
    let id = text(&tweet["id_str"]).or_else(|| text(&tweet["id"]));
    if id.as_deref() != Some(expected) {
        return failure("MALFORMED");
    }
    if tweet
        .pointer("/author/protected")
        .or_else(|| tweet.pointer("/user/protected"))
        .and_then(Value::as_bool)
        == Some(true)
    {
        return failure("LOGIN_REQUIRED");
    }
    let mut entries: Vec<(&Value, &str)> = Vec::new();
    if let Some(all) = tweet
        .get("mediaDetails")
        .or_else(|| tweet.pointer("/media/all"))
        .and_then(Value::as_array)
        .filter(|all| !all.is_empty())
    {
        entries.extend(
            all.iter()
                .take(16)
                .map(|entry| (entry, entry["type"].as_str().unwrap_or(""))),
        );
    } else {
        if let Some(photos) = tweet
            .pointer("/media/photos")
            .or_else(|| tweet.get("photos"))
            .and_then(Value::as_array)
        {
            entries.extend(photos.iter().take(16).map(|photo| (photo, "photo")));
        }
        if let Some(videos) = tweet.pointer("/media/videos").and_then(Value::as_array) {
            entries.extend(
                videos
                    .iter()
                    .take(16)
                    .map(|video| (video, video["type"].as_str().unwrap_or("video"))),
            );
        } else if let Some(video) = tweet.get("video").filter(|v| v.is_object()) {
            entries.push((video, video["type"].as_str().unwrap_or("video")));
        }
    }
    let videos: Vec<_> = entries
        .iter()
        .filter(|(_, kind)| matches!(*kind, "video" | "animated_gif" | "gif"))
        .copied()
        .collect();
    let referer = format!("https://x.com/i/status/{expected}");
    let variants: Vec<_> = videos
        .iter()
        .enumerate()
        .flat_map(|(i, (video, kind))| {
            video_variants(
                video,
                i,
                videos.len() > 1,
                matches!(*kind, "gif" | "animated_gif"),
                &referer,
            )
        })
        .collect();
    let mut images: Vec<Image> = Vec::new();
    for (item, kind) in &entries {
        if *kind != "photo" {
            continue;
        }
        let Some(raw) = image_url(item) else {
            continue;
        };
        let Some(url) = original(&raw) else {
            continue;
        };
        if images.iter().any(|image| image.url == url) {
            continue;
        }
        let fallback_urls = if url != raw { vec![raw] } else { Vec::new() };
        images.push(Image {
            id: format!("x-image-{}", images.len() + 1),
            url,
            fallback_urls,
            motion_variants: Vec::new(),
            motion_media_id: None,
            motion_source_edge: 0,
        });
    }
    if variants.is_empty() && images.is_empty() {
        return failure("NO_MEDIA");
    }
    let cover = videos
        .iter()
        .find_map(|(video, _)| image_url(video))
        .or_else(|| images.first().map(|image| image.url.clone()));
    let title = tweet["text"]
        .as_str()
        .filter(|t| !t.trim().is_empty())
        .map(|t| t.chars().take(4096).collect::<String>())
        .unwrap_or_else(|| format!("X 帖子 {expected}"));
    let author = tweet
        .pointer("/user/name")
        .or_else(|| tweet.pointer("/author/name"))
        .and_then(Value::as_str)
        .unwrap_or("");
    encode(
        json!({"id":expected,"title":title,"author":author,"coverUrl":cover,"variants":variants,"images":images}),
    )
}

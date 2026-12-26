use serde::{Deserialize, Serialize};
use serde_json::Value;

#[derive(Clone, Debug, Default, Deserialize, Serialize)]
#[serde(rename_all = "camelCase", default)]
pub struct Variant {
    pub id: String,
    pub label: String,
    pub video_url: String,
    pub audio_url: Option<String>,
    pub referer_url: Option<String>,
    pub fallback_video_urls: Vec<String>,
    pub fallback_audio_urls: Vec<String>,
    pub segments: Vec<Vec<String>>,
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Image {
    pub id: String,
    pub url: String,
    pub fallback_urls: Vec<String>,
    pub motion_variants: Vec<Variant>,
    pub motion_media_id: Option<String>,
    pub motion_source_edge: i64,
}

pub fn text(value: &Value) -> Option<String> {
    match value {
        Value::String(s) => Some(s.clone()),
        Value::Number(_) | Value::Bool(_) => Some(value.to_string()),
        _ => None,
    }
}

pub fn number(value: &Value) -> Option<i64> {
    value.as_i64().or_else(|| value.as_str()?.parse().ok())
}

pub fn strings(value: &Value) -> Vec<String> {
    value
        .as_array()
        .map(|a| a.iter().filter_map(text).collect())
        .unwrap_or_default()
}

pub fn encode(value: impl Serialize) -> Option<String> {
    serde_json::to_string(&value).ok()
}

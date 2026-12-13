use serde_json::{json, Value};
use videoparser_core::{inspect_mp4, transform};

fn call(op: &str, input: &str, context: Value) -> Value {
    serde_json::from_str(&transform(op, input, &context.to_string()).expect("native result"))
        .unwrap()
}

#[test]
fn parses_shared_links_and_rejects_impostor_hosts() {
    let parsed = call(
        "link",
        "复制打开 https://bili2233.cn/eIDs771，7.92",
        Value::Null,
    );
    assert_eq!(parsed["platform"], "BILIBILI");
    assert_eq!(parsed["uri"], "https://bili2233.cn/eIDs771");
    assert!(call(
        "link",
        "https://bilibili.com.evil.test/video/BV1xx411c7mD",
        Value::Null
    )["error"]
        .is_string());
}

#[test]
fn reads_existing_share_fixture() {
    let item = call(
        "item",
        include_str!("../../app/src/test/resources/douyin/share-video.html"),
        Value::Null,
    );
    assert_eq!(item["aweme_id"], "7718019863353473265");
    assert_eq!(item["desc"], "公开视频测试标题");
}

#[test]
fn unifies_quality_labels_and_keeps_mirrors() {
    let item = json!({"aweme_id":"123","video":{"bit_rate":[
        {"bit_rate":1800000,"play_addr":{"width":1920,"height":1080,"url_list":["https://v3.douyinvod.com/high.mp4"]}},
        {"bit_rate":900000,"play_addr":{"width":1920,"height":1080,"url_list":["https://v3.douyinvod.com/mirror.mp4"]}}]}});
    let media = call(
        "douyin",
        &item.to_string(),
        json!({"id":"123","referer":"https://www.iesdouyin.com/share/video/123/","note":false}),
    );
    assert_eq!(media["variants"].as_array().unwrap().len(), 1);
    assert_eq!(media["variants"][0]["label"], "1080P");
    assert_eq!(
        media["variants"][0]["fallbackVideoUrls"][0],
        "https://v3.douyinvod.com/mirror.mp4"
    );
}

#[test]
fn prefers_original_images_and_filters_download_only_entries() {
    let images = call("images", &json!({"images":[{"origin_image":{"url_list":["https://p3.douyinpic.com/original.jpg","https://evil.test/x"]},"url_list":["https://p3.douyinpic.com/preview.jpg"]},{"download_url_list":["https://p3.douyinpic.com/watermark.jpg"]}]}).to_string(), Value::Null);
    assert_eq!(images.as_array().unwrap().len(), 1);
    assert_eq!(images[0]["url"], "https://p3.douyinpic.com/original.jpg");
    assert_eq!(
        images[0]["fallbackUrls"][0],
        "https://p3.douyinpic.com/preview.jpg"
    );
}

#[test]
fn uses_all_actual_dash_tracks_from_one_response() {
    let data = json!({"code":0,"data":{"quality":80,"accept_quality":[120,80],"accept_description":["4K","超清 1080P"],"dash":{"video":[
        {"id":120,"baseUrl":"https://v.bilivideo.com/4k.m4s"},{"id":80,"baseUrl":"https://v.bilivideo.com/1080.m4s"}],
        "audio":[{"bandwidth":192000,"baseUrl":"https://v.bilivideo.com/audio.m4s"}]}}});
    let play = call(
        "biliPlay",
        &data.to_string(),
        json!({"bvid":"BV1xx411c7mD"}),
    );
    let variants = play["variants"].as_array().unwrap();
    assert_eq!(variants.len(), 2);
    assert_eq!(variants[0]["label"], "4K");
    assert_eq!(variants[0]["audioUrl"], "https://v.bilivideo.com/audio.m4s");
}

#[test]
fn reads_actual_mp4_dimensions_and_rejects_truncation() {
    let mut bytes = vec![0u8; 92];
    bytes[..4].copy_from_slice(&92u32.to_be_bytes());
    bytes[4..8].copy_from_slice(b"tkhd");
    bytes[84..88].copy_from_slice(&(3840u32 << 16).to_be_bytes());
    bytes[88..92].copy_from_slice(&(2160u32 << 16).to_be_bytes());
    assert_eq!(&inspect_mp4(&bytes, 0)[..2], &[3840, 2160]);
    assert_eq!(inspect_mp4(&bytes[..7], 0), [0, 0, -1]);
}

#[test]
fn rejects_unsafe_download_urls() {
    assert!(transform("url", "https://v.douyinvod.com/video.mp4", "stream").is_some());
    for url in [
        "http://v.douyinvod.com/a",
        "https://v.douyinvod.com.evil.test/a",
        "https://user@v.douyinvod.com/a",
        "https://v.douyinvod.com:443/a",
    ] {
        assert!(transform("url", url, "stream").is_none(), "{url}");
    }
}

#[test]
fn handles_unterminated_scripts_without_recursive_rescans() {
    let text = format!("<script>window.noise={}</script>", "{".repeat(20000));
    assert!(transform("item", &text, "").is_none());
}

use serde_json::{json, Value};
use videoparser_core::transform;

fn parse(payload: Value) -> Value {
    transform(
        "xMedia",
        &payload.to_string(),
        r#"{"id":"1818329917903516049"}"#,
    )
    .and_then(|raw| serde_json::from_str(&raw).ok())
    .unwrap_or(Value::Null)
}

#[test]
fn recognizes_x_twitter_and_i_status_links_without_tracking() {
    for raw in [
        "分享 https://x.com/user/status/1818329917903516049?a=tracking&s=20",
        "https://mobile.twitter.com/user/status/1818329917903516049/video/1",
        "https://x.com/i/status/1818329917903516049",
        "https://twitter.com/i/web/status/1818329917903516049",
    ] {
        let link: Value = serde_json::from_str(&transform("link", raw, "").unwrap()).unwrap();
        assert_eq!(link["platform"], "X", "{raw}");
        assert_eq!(link["id"], "1818329917903516049");
        assert_eq!(link["uri"], "https://x.com/i/status/1818329917903516049");
    }
    for raw in [
        "https://x.com.evil.test/u/status/123",
        "https://x.com/home",
        "https://x.com/u/status/123abc",
        "https://x.com/u/status/123/evil",
    ] {
        let link: Value = serde_json::from_str(&transform("link", raw, "").unwrap()).unwrap();
        assert!(link["error"].is_string(), "{raw}");
    }
}

#[test]
fn selects_actual_mp4_sizes_and_never_downloads_hls_as_mp4() {
    let media = parse(
        json!({"id_str":"1818329917903516049","text":"Public video","user":{"name":"Author"},"mediaDetails":[{
        "type":"video","media_url_https":"https://pbs.twimg.com/ext_tw_video_thumb/1/cover.jpg",
        "video_info":{"variants":[
            {"content_type":"application/x-mpegURL","url":"https://video.twimg.com/a/master.m3u8"},
            {"content_type":"video/mp4","bitrate":632000,"url":"https://video.twimg.com/a/320x608/low.mp4"},
            {"content_type":"video/mp4","bitrate":2176000,"url":"https://video.twimg.com/a/672x1280/high.mp4"},
            {"content_type":"video/mp4","bitrate":1000000,"url":"https://video.twimg.com/a/672x1280/mirror.mp4"},
            {"content_type":"video/mp4","url":"https://evil.test/1920x1080/a.mp4"}
        ]}}]}),
    );
    assert_eq!(media["variants"].as_array().unwrap().len(), 2);
    assert_eq!(media["variants"][0]["label"], "672×1280");
    assert_eq!(
        media["variants"][0]["videoUrl"],
        "https://video.twimg.com/a/672x1280/high.mp4"
    );
    assert_eq!(
        media["variants"][0]["fallbackVideoUrls"][0],
        "https://video.twimg.com/a/672x1280/mirror.mp4"
    );
    assert_eq!(
        media["coverUrl"],
        "https://pbs.twimg.com/ext_tw_video_thumb/1/cover.jpg"
    );
    assert_eq!(media["author"], "Author");
}

#[test]
fn selects_original_photos_without_quote_or_video_thumbnail_images() {
    let media = parse(
        json!({"id_str":"1818329917903516049","text":"Photos","mediaDetails":[
        {"type":"photo","media_url_https":"https://pbs.twimg.com/media/one.jpg?name=small"},
        {"type":"photo","media_url_https":"https://pbs.twimg.com/media/two?format=png&name=small"},
        {"type":"photo","media_url_https":"https://evil.test/image.jpg"}
    ],"quoted_tweet":{"photos":[{"url":"https://pbs.twimg.com/media/quote.jpg"}]}}),
    );
    assert_eq!(media["images"].as_array().unwrap().len(), 2);
    assert_eq!(
        media["images"][0]["url"],
        "https://pbs.twimg.com/media/one.jpg?name=orig"
    );
    assert_eq!(
        media["images"][1]["url"],
        "https://pbs.twimg.com/media/two?format=png&name=orig"
    );
    assert!(media["variants"].as_array().unwrap().is_empty());
}

#[test]
fn reads_fxtwitter_public_photos_and_keeps_original_fallback() {
    let media = parse(
        json!({"code":200,"tweet":{"id":"1818329917903516049","text":"Photo post","author":{"name":"Public author","protected":false},"media":{"all":[
        {"type":"photo","url":"https://pbs.twimg.com/media/one.jpg?name=orig"},
        {"type":"photo","url":"https://pbs.twimg.com/media/two.png"}
    ],"photos":[{"type":"photo","url":"https://pbs.twimg.com/media/one.jpg?name=orig"}]}}}),
    );
    assert_eq!(media["images"].as_array().unwrap().len(), 2);
    assert_eq!(
        media["images"][1]["url"],
        "https://pbs.twimg.com/media/two.png?name=orig"
    );
    assert_eq!(
        media["images"][1]["fallbackUrls"][0],
        "https://pbs.twimg.com/media/two.png"
    );
}

#[test]
fn preserves_mixed_posts_and_does_not_merge_different_videos() {
    let clip = |name: &str| json!({"type":"video","variants":[{"content_type":"video/mp4","url":format!("https://video.twimg.com/a/1280x720/{name}.mp4")} ]});
    let media = parse(
        json!({"code":200,"tweet":{"id":"1818329917903516049","media":{"all":[
            clip("one"), {"type":"photo","url":"https://pbs.twimg.com/media/photo.jpg"}, clip("two")
        ]}}}),
    );
    let videos = media["variants"].as_array().unwrap();
    assert_eq!(videos.len(), 2);
    assert_ne!(videos[0]["id"], videos[1]["id"]);
    assert_eq!(videos[0]["label"], "视频 1 · 1280×720");
    assert_eq!(videos[1]["label"], "视频 2 · 1280×720");
    assert_eq!(media["images"].as_array().unwrap().len(), 1);
}

#[test]
fn rejects_wrong_post_private_data_and_unavailable_content() {
    assert_eq!(
        parse(json!({"id_str":"99","photos":[]}))["error"],
        "MALFORMED"
    );
    assert_eq!(
        parse(json!({"__typename":"TweetTombstone"}))["error"],
        "PLATFORM_BLOCKED"
    );
    assert_eq!(parse(json!({"code":404}))["error"], "NO_MEDIA");
    assert_eq!(
        parse(json!({"code":200,"tweet":{"id":"1818329917903516049","author":{"protected":true}}}))
            ["error"],
        "LOGIN_REQUIRED"
    );
    assert_eq!(
        parse(json!({"id_str":"1818329917903516049","text":"Text only"}))["error"],
        "NO_MEDIA"
    );
}

#[test]
fn accepts_only_the_x_cdn_hosts_and_https() {
    for (url, policy) in [
        ("https://video.twimg.com/a.mp4", "xStream"),
        ("https://pbs.twimg.com/media/a.jpg", "xImage"),
        ("https://pbs.twimg.com/media/a.jpg", "image"),
        ("https://video.twimg.com/a.mp4", "stream"),
        ("https://x.com/i/status/123", "refererX"),
    ] {
        assert_eq!(transform("url", url, policy).as_deref(), Some(url));
    }
    for url in [
        "http://video.twimg.com/a.mp4",
        "https://video.twimg.com.evil.test/a.mp4",
        "https://video.twimg.com:444/a.mp4",
        "https://x.com@evil.test/a.mp4",
        "https://127.0.0.1/a.mp4",
    ] {
        assert!(transform("url", url, "xStream").is_none());
    }
}

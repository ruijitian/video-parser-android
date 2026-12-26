use serde_json::{json, Value};
use videoparser_core::{inspect_mp4, transform};

fn call(op: &str, input: &str, context: Value) -> Value {
    serde_json::from_str(&transform(op, input, &context.to_string()).expect("native result"))
        .unwrap()
}

#[test]
fn never_offers_a_partial_segment_set() {
    let url = "https://v.bilivideo.com/one.mp4";
    for parts in [
        json!([{"order":1,"url":url},{"order":3,"url":url}]),
        json!([{"order":1,"url":url},{"order":1,"url":url}]),
        json!([{"url":url},{}]),
    ] {
        let out = call(
            "biliPlay",
            &json!({"code":0,"data":{"durl":parts}}).to_string(),
            json!({"bvid":"BV1234567890"}),
        );
        assert!(out["error"].is_string());
        assert!(out["variants"].is_null());
    }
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
fn recognizes_bilibili_space_links_as_video_profiles() {
    for raw in [
        "https://space.bilibili.com/3537107247172282",
        "https://space.bilibili.com/3537107247172282/video?spm_id_from=333.1007",
        "https://m.bilibili.com/space/3537107247172282?plat_id=1&share_from=space",
    ] {
        let parsed = call("link", raw, Value::Null);
        assert_eq!(parsed["platform"], "BILIBILI");
        assert_eq!(parsed["kind"], "USER");
        assert_eq!(parsed["id"], "3537107247172282");
        assert_eq!(
            parsed["uri"],
            "https://space.bilibili.com/3537107247172282/video"
        );
    }
}

#[test]
fn parses_douyin_slides_share_routes_as_media_links() {
    let parsed = call(
        "link",
        "https://www.iesdouyin.com/share/slides/7715695469389312497/?is_slides=1",
        Value::Null,
    );
    assert_eq!(parsed["platform"], "DOUYIN");
    assert_eq!(parsed["id"], "7715695469389312497");
}

#[test]
fn keeps_per_image_motion_id_and_probes_default_when_reported_quality_is_maximum() {
    let media_id = "v1e00fgi0000dcgcu9fog65vfjancuo0";
    let input = json!({
        "aweme_detail": {
            "aweme_id": "7719397545487826362",
            "images": [{
                "url_list": ["https://p3.douyinpic.com/live.jpg"],
                "video": {
                    "width": 720,
                    "height": 960,
                    "play_addr": {"uri": media_id, "url_list": ["https://v99-coldx.douyinvod.com/live.mp4"]},
                    "bit_rate": [{"gear_name":"normal_720_0","bit_rate":679016,"play_addr":{
                        "width":720,"height":960,"url_list":["https://v99-coldx.douyinvod.com/live.mp4"]
                    }}]
                }
            }]
        }
    }).to_string();
    let media = call(
        "douyin",
        &input,
        json!({"id":"7719397545487826362","note":true}),
    );

    assert_eq!(media["images"][0]["motionMediaId"], media_id);
    assert_eq!(media["images"][0]["motionSourceEdge"], 720);
    let ratios: Vec<String> = serde_json::from_str(
        &transform("ratios", media_id, "720:720").expect("default quality probe"),
    )
    .unwrap();
    assert_eq!(ratios, ["default"]);
}

#[test]
fn allows_douyin_static_cdn_and_rejects_lookalike_hosts() {
    let cdn = "https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/video.mp4";
    assert_eq!(transform("url", cdn, "douyin").as_deref(), Some(cdn));
    assert_eq!(
        transform("url", "https://douyinstatic.com/obj/video.mp4", "douyin").as_deref(),
        Some("https://douyinstatic.com/obj/video.mp4")
    );
    assert!(transform(
        "url",
        "https://douyinstatic.com.evil.test/obj/video.mp4",
        "douyin"
    )
    .is_none());
    assert!(transform(
        "url",
        "https://evil-douyinstatic.com/obj/video.mp4",
        "douyin"
    )
    .is_none());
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
fn extracts_douyin_live_photo_video_instead_of_top_level_audio() {
    let item = json!({
        "aweme_id":"7715695469389312497",
        "desc":"实况图片测试",
        "video":{
            "width":1080,
            "height":640,
            "play_addr":{
                "uri":"https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/background-audio",
                "url_list":["https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/background-audio"]
            }
        },
        "images":[
            {"clip_type":2,"width":1080,"height":640,"url_list":["https://p3.douyinpic.com/static.webp"]},
            {
                "clip_type":5,
                "live_photo_type":1,
                "width":1280,
                "height":720,
                "url_list":["https://p3.douyinpic.com/live-photo.webp"],
                "video":{
                    "width":1280,
                    "height":720,
                    "bit_rate":[{
                        "gear_name":"adapt_lowest_720_1",
                        "bit_rate":1080185,
                        "play_addr":{
                            "width":1280,
                            "height":720,
                            "url_list":["https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/live-photo.mp4"]
                        }
                    }],
                    "play_addr":{
                        "uri":"v1e00fgi0000dc9qehvog65t5q28jvc0_h264_720p_1080185",
                        "url_list":["https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/live-photo.mp4"]
                    }
                }
            }
        ]
    });

    for note in [false, true] {
        let media = call(
            "douyin",
            &item.to_string(),
            json!({"id":"7715695469389312497","referer":"https://www.iesdouyin.com/share/slides/7715695469389312497/","note":note}),
        );
        assert_eq!(media["images"].as_array().unwrap().len(), 2);
        assert!(media["images"][0]["motionVariants"]
            .as_array()
            .is_some_and(|variants| variants.is_empty()));
        assert_eq!(
            media["images"][1]["motionVariants"][0]["videoUrl"],
            "https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/live-photo.mp4"
        );
        assert_eq!(media["variants"].as_array().unwrap().len(), 1);
        assert_eq!(media["variants"][0]["label"], "720P");
        assert_eq!(
            media["variants"][0]["videoUrl"],
            "https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/live-photo.mp4"
        );
        assert_ne!(
            media["variants"][0]["videoUrl"],
            "https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/background-audio"
        );
    }

    let mut multiple = item.clone();
    multiple["images"][0]["video"] = json!({
        "width":1920,"height":1080,
        "play_addr":{"url_list":["https://sf6-cdn-tos.douyinstatic.com/first-motion.mp4"]}
    });
    let multiple_media = call(
        "douyin",
        &multiple.to_string(),
        json!({"id":"7715695469389312497","referer":"https://www.iesdouyin.com/share/slides/7715695469389312497/","note":true}),
    );
    assert_eq!(
        multiple_media["images"][0]["motionVariants"][0]["videoUrl"],
        "https://sf6-cdn-tos.douyinstatic.com/first-motion.mp4"
    );
    assert_eq!(
        multiple_media["images"][1]["motionVariants"][0]["videoUrl"],
        "https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/live-photo.mp4"
    );
    assert_ne!(
        multiple_media["images"][0]["motionVariants"][0]["id"],
        multiple_media["images"][1]["motionVariants"][0]["id"]
    );

    let image_only = json!({
        "aweme_id":"7715695469389312498",
        "video":{
            "duration":0,
            "play_addr":{
                "uri":"https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/background-audio",
                "url_list":["https://sf6-cdn-tos.douyinstatic.com/obj/tos-cn-ve-2774/background-audio"]
            }
        },
        "images":[{"clip_type":2,"url_list":["https://p3.douyinpic.com/static-only.webp"]}]
    });
    let media = call(
        "douyin",
        &image_only.to_string(),
        json!({"id":"7715695469389312498","note":false}),
    );
    assert_eq!(media["images"].as_array().unwrap().len(), 1);
    assert!(media["variants"].as_array().unwrap().is_empty());
    assert!(media["fallbackVariant"].is_null());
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

#[test]
fn motion_photo_xmp_describes_jpeg_and_exact_video_length() {
    let xml =
        videoparser_core::transform("motionPhotoXmp", "123456", "").expect("motion JPG metadata");
    assert!(xml.contains("Camera:MotionPhoto=\"1\""));
    assert!(xml.contains("Item:Mime=\"image/jpeg\""));
    assert!(xml.contains("Item:Semantic=\"Primary\""));
    assert!(xml.contains("Item:Mime=\"video/mp4\""));
    assert!(xml.contains("Item:Length=\"123456\""));
    assert!(xml.contains("Camera:MicroVideoOffset=\"123456\""));
    for invalid in ["0", "-1", "4294967297", "<xml>"] {
        assert!(videoparser_core::transform("motionPhotoXmp", invalid, "").is_none());
    }
}

#[test]
fn motion_photo_exif_has_xiaomi_mvimg_byte_in_exif_ifd() {
    let json = transform("motionPhotoExif", "", "").expect("Xiaomi MVIMG EXIF segment");
    let bytes: Vec<u8> = serde_json::from_str(&json).unwrap();
    assert_eq!(&bytes[..4], &[0xff, 0xe1, 0, (bytes.len() - 2) as u8]);
    assert_eq!(&bytes[4..10], b"Exif\0\0");
    let tiff = &bytes[10..];
    assert_eq!(&tiff[..4], b"MM\0*");
    let u16_at = |i| u16::from_be_bytes(tiff[i..i + 2].try_into().unwrap());
    let u32_at = |i| u32::from_be_bytes(tiff[i..i + 4].try_into().unwrap());
    let ifd0 = u32_at(4) as usize;
    let entries = u16_at(ifd0) as usize;
    let pointer = (0..entries)
        .map(|n| ifd0 + 2 + n * 12)
        .find(|i| u16_at(*i) == 0x8769)
        .unwrap();
    assert_eq!(u16_at(pointer + 2), 4);
    let exif_ifd = u32_at(pointer + 8) as usize;
    assert_eq!(u16_at(exif_ifd), 1);
    let tag = exif_ifd + 2;
    assert_eq!(u16_at(tag), 0x8897);
    assert_eq!(u16_at(tag + 2), 1);
    assert_eq!(u32_at(tag + 4), 1);
    assert_eq!(tiff[tag + 8], 1);
    assert_eq!(u32_at(tag + 12), 0);
}

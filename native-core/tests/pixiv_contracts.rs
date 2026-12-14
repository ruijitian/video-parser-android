use serde_json::{json, Value};
use videoparser_core::transform;

fn parse(id: &str, kind: &str, payload: Value) -> Value {
    transform(
        "pixivMedia",
        &payload.to_string(),
        &json!({"id":id,"kind":kind}).to_string(),
    )
    .and_then(|raw| serde_json::from_str(&raw).ok())
    .unwrap_or(Value::Null)
}

#[test]
fn recognizes_pixiv_artwork_and_novel_share_links_without_tracking_parameters() {
    for (raw, kind, id) in [
        (
            "分享 https://www.pixiv.net/artworks/153165831?utm_source=share",
            "ILLUST",
            "153165831",
        ),
        (
            "天地自从容 #pixiv https\\://www\\.pixiv.net/artworks/153165831\\",
            "ILLUST",
            "153165831",
        ),
        (
            "https://www.pixiv.net/novel/show.php?id=27465100&ref=share",
            "NOVEL",
            "27465100",
        ),
        (
            "https://pixiv.net/novel/show.php?id=27465100",
            "NOVEL",
            "27465100",
        ),
    ] {
        let link: Value = serde_json::from_str(&transform("link", raw, "").unwrap()).unwrap();
        assert_eq!(link["platform"], "PIXIV", "{raw}");
        assert_eq!(link["kind"], kind, "{raw}");
        assert_eq!(link["id"], id, "{raw}");
    }
}

#[test]
fn selects_original_pixiv_artwork_images_and_preserves_actual_page_dimensions() {
    let media = parse(
        "153165831",
        "ILLUST",
        json!({
            "metadata":{"error":false,"body":{
                "illustId":"153165831","illustTitle":"天地自从容","userName":"落花入梦",
                "xRestrict":0,"pageCount":1,"width":1440,"height":1080
            }},
            "pages":[{"urls":{
                "small":"https://i.pximg.net/c/540x540_70/img-master/a.jpg",
                "regular":"https://i.pximg.net/img-master/a.jpg",
                "original":"https://i.pximg.net/img-original/a.png"
            },"width":1440,"height":1080}]
        }),
    );
    assert_eq!(media["id"], "153165831");
    assert_eq!(media["title"], "天地自从容");
    assert_eq!(media["author"], "落花入梦");
    assert_eq!(media["images"].as_array().unwrap().len(), 1);
    assert_eq!(
        media["images"][0]["url"],
        "https://i.pximg.net/img-original/a.png"
    );
    assert_eq!(
        media["images"][0]["previewUrl"],
        "https://i.pximg.net/c/540x540_70/img-master/a.jpg"
    );
    assert_eq!(media["images"][0]["width"], 1440);
    assert_eq!(media["images"][0]["height"], 1080);
    assert_eq!(
        media["coverUrl"],
        "https://i.pximg.net/c/540x540_70/img-master/a.jpg"
    );
}

#[test]
fn converts_public_pixiv_novel_formatting_to_downloadable_plain_text() {
    let media = parse(
        "27465100",
        "NOVEL",
        json!({"metadata":{"error":false,"body":{
            "id":"27465100","title":"公开小说","userName":"作者","xRestrict":0,
            "isLoginOnly":false,"content":"第一段\n[newpage]\n[chapter:第二章]\n第二段\n[pixivimage:123456]"
        }}}),
    );
    assert_eq!(media["id"], "27465100");
    assert_eq!(media["title"], "公开小说");
    assert_eq!(
        media["novelText"],
        "第一段\n\n──────────\n\n# 第二章\n\n第二段\n[插图 123456]"
    );
}

#[test]
fn refuses_to_parse_pixiv_login_only_novel_without_a_returned_body() {
    let media = parse(
        "27465100",
        "NOVEL",
        json!({"metadata":{"error":false,"body":{
            "id":"27465100","title":"受限小说","userName":"作者","xRestrict":1,
            "isLoginOnly":true,"content":null
        }}}),
    );
    assert_eq!(media["error"], "LOGIN_REQUIRED");
    assert!(media.get("novelText").is_none());
}

#[test]
fn rejects_wrong_pixiv_ids_untrusted_image_hosts_and_non_https_media() {
    let media = parse(
        "153165831",
        "ILLUST",
        json!({"metadata":{"error":false,"body":{
            "illustId":"999","illustTitle":"wrong","userName":"author",
            "xRestrict":0,"pageCount":1
        }},"pages":[{"urls":{"original":"https://evil.test/p.png"}}]}),
    );
    assert_eq!(media["error"], "MALFORMED");

    assert!(transform(
        "url",
        "https://i.pximg.net/img-original/a.png",
        "pixivImage"
    )
    .is_some());
    assert!(transform("url", "http://i.pximg.net/img-original/a.png", "pixivImage").is_none());
    assert!(transform("url", "https://i.pximg.net.evil.test/a.png", "pixivImage").is_none());
}

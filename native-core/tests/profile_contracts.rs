use serde_json::{json, Value};
use videoparser_core::transform;

const USER: &str = "MS4wLjABAAAA_example";
fn parse(input: Value) -> Option<Value> {
    transform("douyinProfile", &input.to_string(), USER).map(|s| serde_json::from_str(&s).unwrap())
}
fn post(id: &str, owner: &str) -> Value {
    json!({"aweme_id":id,"desc":"公开作品","author":{"sec_uid":owner,"nickname":"作者"},
        "video":{"cover":{"url_list":["https://p3.douyinpic.com/cover.jpg"]}}})
}

#[test]
fn imports_only_selected_authors_visible_media_and_deduplicates() {
    let first = post("12345", USER);
    let mut image = post("12346", USER);
    image["images"] = json!([{"url_list":["https://p3.douyinpic.com/a.jpg"],"video":{}}]);
    let mut private = post("12347", USER);
    private["status"] = json!({"private_status":1});
    let output = parse(json!({"status_code":0,"aweme_list":[first.clone(),first,image,private,post("222", "another_user")],"max_cursor":"456","has_more":1})).unwrap();
    assert_eq!(output["posts"].as_array().unwrap().len(), 2);
    assert_eq!(
        output["posts"][0]["url"],
        "https://www.douyin.com/video/12345"
    );
    assert_eq!(output["posts"][1]["kind"], "实况图文");
    assert_eq!(
        output["posts"][1]["url"],
        "https://www.douyin.com/note/12346"
    );
    assert_eq!(output["hasMore"], true);
    assert_eq!(output["cursor"], "456");
}

#[test]
fn never_turns_a_challenge_or_unknown_response_into_a_complete_empty_homepage() {
    assert_eq!(parse(json!({"status_code":8})).unwrap()["error"], "BLOCKED");
    assert!(parse(json!({"status_code":0})).is_none());
    assert!(parse(json!({"aweme_list":[],"max_cursor":"bad","has_more":false})).is_none());
    let empty = parse(json!({"aweme_list":[],"max_cursor":0,"has_more":false})).unwrap();
    assert_eq!(empty["hasMore"], false);
}

#[test]
fn rejects_malformed_ids_and_unapproved_cover_hosts() {
    let bad_id = post("123/../456", USER);
    let mut bad_cover = post("789", USER);
    bad_cover["video"]["cover"]["url_list"] = json!(["https://evil.example/cover"]);
    let output =
        parse(json!({"aweme_list":[bad_id,bad_cover],"max_cursor":1,"has_more":0})).unwrap();
    assert_eq!(output["posts"].as_array().unwrap().len(), 1);
    assert!(output["posts"][0]["coverUrl"].is_null());
}

#[test]
fn recognizes_shared_author_links_and_removes_tracking_data() {
    for path in [
        format!("https://www.iesdouyin.com/share/user/{USER}?sec_uid=wrong"),
        format!("https://www.douyin.com/user/{USER}"),
    ] {
        let output: Value = serde_json::from_str(&transform("link", &path, "").unwrap()).unwrap();
        assert_eq!(output["kind"], "USER");
        assert_eq!(output["id"], USER);
        assert_eq!(output["uri"], format!("https://www.douyin.com/user/{USER}"));
    }
    let output: Value = serde_json::from_str(
        &transform(
            "link",
            &format!("https://www.douyin.com.evil.example/user/{USER}"),
            "",
        )
        .unwrap(),
    )
    .unwrap();
    assert!(output["error"].is_string());
}

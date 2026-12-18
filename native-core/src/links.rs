use regex::Regex;
use serde_json::{json, Value};
use std::sync::LazyLock;
use url::Url;

pub const DOUYIN_STREAM_HOSTS: [&str; 7] = [
    "douyinvod.com",
    "snssdk.com",
    "bytecdn.cn",
    "bytecdn.com",
    "douyincdn.com",
    "douyinstatic.com",
    "zjcdn.com",
];
const IMAGE_HOSTS: [&str; 5] = [
    "douyinpic.com",
    "byteimg.com",
    "bytecdn.cn",
    "snssdk.com",
    "ibytedtos.com",
];
static SHARE_SUFFIX: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"[,，][0-9]+(?:[.][0-9]+)?$").unwrap());
static DOUYIN_ID: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(r"/(?:video|share/video|share/slides|note|share/note)/([0-9]+)").unwrap()
});
static QUERY_ID: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"(?:modal_id|aweme_id)=([0-9]+)").unwrap());
static BVID: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"/video/(BV[0-9A-Za-z]{10,})").unwrap());
static BILIBILI_MID: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"^/(?:space/)?([0-9]{1,20})(?:/video)?/?$").unwrap());
static X_STATUS: LazyLock<Regex> = LazyLock::new(|| {
    Regex::new(
        r"^/(?:[A-Za-z0-9_]{1,15}|i/web)/status/([0-9]{1,20})(?:/(?:video|photo)/[1-9][0-9]*)?/?$",
    )
    .unwrap()
});
static PIXIV_ARTWORK: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"^/artworks/([0-9]{1,20})/?$").unwrap());
static PIXIV_NOVEL: LazyLock<Regex> = LazyLock::new(|| Regex::new(r"^/novel/show\.php$").unwrap());
static DOUYIN_USER: LazyLock<Regex> =
    LazyLock::new(|| Regex::new(r"^/(?:share/)?user/([A-Za-z0-9_-]{8,128})/?$").unwrap());

pub fn host_matches(host: &str, roots: &[&str]) -> bool {
    roots.iter().any(|root| {
        host == *root
            || host
                .strip_suffix(root)
                .is_some_and(|prefix| prefix.ends_with('.'))
    })
}

fn authority(raw: &str) -> Option<&str> {
    Some(
        raw.split_once("//")?
            .1
            .split(['/', '?', '#'])
            .next()
            .unwrap_or(""),
    )
}

fn strict_url(raw: &str) -> Option<Url> {
    if raw
        .chars()
        .any(|c| c.is_whitespace() || c.is_control() || c == char::from(92))
    {
        return None;
    }
    let url = Url::parse(raw).ok()?;
    if url.scheme() != "https" || authority(raw)?.contains('@') {
        return None;
    }
    Some(url)
}

pub fn checked_url(raw: &str, policy: &str) -> Option<String> {
    let raw = if policy == "image" && raw.starts_with("//") {
        format!("https:{raw}")
    } else {
        raw.to_owned()
    };
    let url = strict_url(&raw)?;
    if !raw.starts_with("https://") || authority(&raw)?.contains(':') {
        return None;
    }
    let host = url.host_str()?;
    let allowed = match policy {
        "image" => {
            host_matches(host, &IMAGE_HOSTS) || matches!(host, "pbs.twimg.com" | "i.pximg.net")
        }
        "xImage" => host == "pbs.twimg.com",
        "pixivImage" => host == "i.pximg.net",
        "xStream" => host == "video.twimg.com",
        "douyin" => host_matches(host, &DOUYIN_STREAM_HOSTS),
        "biliStream" => host_matches(host, &["bilivideo.com", "bilivideo.cn"]),
        "stream" => {
            host_matches(host, &DOUYIN_STREAM_HOSTS)
                || host_matches(host, &["bilivideo.com", "bilivideo.cn"])
                || host == "video.twimg.com"
        }
        "refererDouyin" => host_matches(host, &["douyin.com", "iesdouyin.com"]),
        "refererBilibili" => host_matches(host, &["bilibili.com"]),
        "refererX" => matches!(
            host,
            "x.com" | "www.x.com" | "twitter.com" | "www.twitter.com"
        ),
        "refererPixiv" => matches!(host, "pixiv.net" | "www.pixiv.net"),
        _ => false,
    };
    allowed.then_some(raw)
}

pub fn parse_link(input: &str) -> Value {
    let trimmed = input.trim();
    let lower = trimmed.to_ascii_lowercase();
    let start = lower
        .find("https://")
        .or_else(|| lower.find(r"https\://"))
        .unwrap_or(0);
    let candidate = trimmed[start..].split_whitespace().next().unwrap_or("");
    let unescaped = candidate
        .replace(r"\:", ":")
        .replace(r"\.", ".")
        .replace(r"\/", "/");
    let no_suffix = SHARE_SUFFIX.replace(&unescaped, "");
    let raw = no_suffix.trim_end_matches([
        '\\', '，', ',', '。', '.', '！', '!', '？', '?', ')', '）', '】', ']',
    ]);
    let Some(url) = strict_url(raw) else {
        return json!({"error":"请提供安全的 HTTPS 分享链接"});
    };
    if url.port().is_some_and(|port| port != 443) {
        return json!({"error":"链接地址不安全"});
    }
    let host = url.host_str().unwrap_or("").trim_end_matches('.');
    let id = DOUYIN_ID
        .captures(url.path())
        .or_else(|| QUERY_ID.captures(url.query().unwrap_or("")))
        .map(|capture| capture[1].to_owned());
    match host {
        "x.com" | "www.x.com" | "twitter.com" | "www.twitter.com" | "mobile.twitter.com"
        | "mobile.x.com" => match X_STATUS.captures(url.path()) {
            Some(capture) => {
                let id = &capture[1];
                json!({"platform":"X","uri":format!("https://x.com/i/status/{id}"),"id":id})
            }
            None => json!({"error":"请提供单条 X 帖子链接"}),
        },
        "pixiv.net" | "www.pixiv.net" => {
            if let Some(capture) = PIXIV_ARTWORK.captures(url.path()) {
                let id = &capture[1];
                json!({"platform":"PIXIV","kind":"ILLUST","uri":format!("https://www.pixiv.net/artworks/{id}"),"id":id})
            } else if PIXIV_NOVEL.is_match(url.path()) {
                let id = url.query_pairs().find_map(|(key, value)| {
                    (key == "id"
                        && !value.is_empty()
                        && value.len() <= 20
                        && value.bytes().all(|byte| byte.is_ascii_digit()))
                    .then(|| value.into_owned())
                });
                match id {
                    Some(id) => {
                        json!({"platform":"PIXIV","kind":"NOVEL","uri":format!("https://www.pixiv.net/novel/show.php?id={id}"),"id":id})
                    }
                    None => json!({"error":"请提供单篇 Pixiv 小说链接"}),
                }
            } else {
                json!({"error":"请提供 Pixiv 插画或小说链接"})
            }
        }
        "v.douyin.com" | "www.douyin.com" | "douyin.com" | "www.iesdouyin.com"
        | "iesdouyin.com"
            if url.path().len() > 1 =>
        {
            if let Some(capture) = DOUYIN_USER.captures(url.path()) {
                let sec_uid = &capture[1];
                json!({"platform":"DOUYIN","kind":"USER","uri":format!("https://www.douyin.com/user/{sec_uid}"),"id":sec_uid})
            } else {
                json!({"platform":"DOUYIN","uri":raw,"id":id})
            }
        }
        "b23.tv" | "bili2233.cn" if url.path().len() > 1 => {
            json!({"platform":"BILIBILI","uri":raw,"id":null})
        }
        "bilibili.com" | "www.bilibili.com" | "space.bilibili.com" | "m.bilibili.com" => {
            if let Some(capture) = BILIBILI_MID.captures(url.path()) {
                let mid = &capture[1];
                json!({"platform":"BILIBILI","kind":"USER","uri":format!("https://space.bilibili.com/{mid}/video"),"id":mid})
            } else if let Some(capture) = BVID.captures(url.path()) {
                json!({"platform":"BILIBILI","uri":raw,"id":capture[1].to_owned()})
            } else {
                json!({"error":"请提供哔哩哔哩视频或个人空间链接"})
            }
        }
        _ => json!({"error":"暂不支持该平台"}),
    }
}

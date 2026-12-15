# License and attribution notice

## Original code

Original application code and project documentation are licensed under the root [MIT License](../LICENSE). Dependency licenses and third-party artwork are separate; the root MIT license does not relicense those materials or media downloaded by users.

## Referenced projects

The platform parsers were independently implemented. No parser or signature source from the following two projects is copied into this repository, and neither project is a required runtime service.

- **DLWangSan/douyin_parse** — public workflow and public no-watermark `play/` URL pattern reference. On 2026-12-13 its default `master` branch contained no standalone LICENSE file, and GitHub reported no detected license. Its README includes learning/non-commercial-use guidance. **Do not assume this upstream is MIT-licensed or copy its source based on this notice.**
  https://github.com/DLWangSan/douyin_parse
- **NANblogink/bilibilidownloadtool** — public Bilibili download workflow reference, MIT License. A copy of its published notice is retained in [bilibilidownloadtool-MIT.txt](bilibilidownloadtool-MIT.txt).
  https://github.com/NANblogink/bilibilidownloadtool

## Bundled dependencies and tooling

X metadata parsing is independently implemented from public response schemas. Official X syndication is the preferred source; the public FxTwitter / FxEmbed API at https://api.fxtwitter.com is a runtime fallback for public post metadata. Only the post ID is sent (along with ordinary network headers/IP); platform account cookies are not forwarded. See [PRIVACY.md](../docs/PRIVACY.md). FxEmbed is an external service, not an embedded library, and its source is not copied or bundled. Service/API documentation: https://docs.fxembed.com/api/introduction ; upstream: https://github.com/FxEmbed/FxEmbed .

The public yt-dlp Twitter extractor was consulted to confirm syndication response field names (https://github.com/yt-dlp/yt-dlp/blob/master/yt_dlp/extractor/twitter.py). No yt-dlp source is copied into or bundled with this project; its license is not substituted by this repository's MIT license.

- **compose-miuix-ui/miuix** (Miuix 0.4.9) provides the UI library under Apache-2.0.
  https://github.com/compose-miuix-ui/miuix
- **Gradle Wrapper** retains its original Apache-2.0 headers. The Apache-2.0 text is included in [Apache-2.0.txt](Apache-2.0.txt).
- AndroidX / Compose, Kotlin / coroutines, OkHttp and Gson retain their own upstream licenses. Their dependency versions are declared in Gradle; nothing in the root MIT license overrides their notices.
- Rust direct and transitive dependency versions are locked in `native-core/Cargo.lock`. Full recorded license/copyright texts are included in [rust-third-party-notices.txt](../app/src/main/assets/rust-third-party-notices.txt), which is also bundled in the APK. These include the MIT/Apache-2.0 options of jni, regex, serde, serde_json and url, plus Unicode/ICU and other transitive notices.

Do not remove license and copyright notices when redistributing dependencies. This list describes the current build inputs and is not a grant of rights to upstream trademarks or platform content.

## Artwork

The launcher and in-app icon derive from user-provided character artwork. This repository does not assert ownership of the original illustration or grant a license to the character/artwork. The root MIT license applies to the icon-generation script, not the source illustration or derived image assets. See [design/README.md](../design/README.md). Replace the artwork with material you are authorized to use before your own public redistribution.

## Platform content and accounts

The project grants no rights to third-party videos, images, logos or account data. Users must have permission to save content and follow platform terms. Official Bilibili WebView authentication handles passwords; the application stores only the documented encrypted session data. Paywall, DRM, bulk collection, live capture and access-control bypass are unsupported.

## Motion photo format references

The Xiaomi EXIF marker (ExifIFD 0x8897, BYTE, value 1) was cross-checked against Serendo/LivePhoto2XiaomiPhoto (`mi.config`, `converter-cli.ps1`, commit c57098c35abbb4aae18abcff9d83af14c076bf58) and flashlab/motion-live-photo (`src/lib/extractmotion.ts`). These are format references only; their source and tooling are not copied into or bundled with the APK. The minimal TIFF/EXIF writer is independently implemented in Rust. Standard XMP container reference: https://developer.android.com/media/platform/motion-photo-format . Motion-photo recognition and playback depend on the gallery app and device; testing on a device does not establish compatibility with every gallery.

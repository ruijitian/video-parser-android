# 贡献说明

欢迎报告可复现问题或提交小范围修复。请先阅读 [编译指南](docs/BUILDING.md) 与 [架构说明](docs/ARCHITECTURE.md)。

## 提交问题

请提供应用版本、Android / WebView 版本、设备架构、实际结果、预期结果和复现步骤。解析问题可提供仍公开可访问的分享链接；不要上传无授权媒体。日志、截图和页面响应须先脱敏，不得包含密码、Cookie 或令牌。

## 提交代码

1. Fork 仓库并建立主题分支，一个 PR 聚焦一个问题。
2. Rust 变更运行 `cargo fmt`、`cargo clippy --locked --all-targets -- -D warnings`、`cargo test --locked`（在 native-core 中执行）。
3. Android / JNI 变更运行 `:app:testReleaseUnitTest :app:lintRelease :app:assembleRelease`；涉及混淆时验证真实 Release 包。
   作者主页观察器更改另运行 `node --test scripts/test-author-feed.cjs`，覆盖官方来源过滤与浏览器响应透传。
4. 行为、依赖或编译方式变化需同步 README、相关 `docs/` 页面和 CHANGELOG；明确版本号、测试证据及仍未覆盖的范围，保持 Release 说明与仓库文档一致。
5. 保留 Cargo.lock、Gradle Wrapper 和必要 JNI / DTO 保留规则。不要提交缓存、密钥、APK 或抓取的账号数据。

当前版本的测试命令、工具版本和验证结果见 [编译指南](docs/BUILDING.md)；发布变更见 [更新记录](CHANGELOG.md)。

新增特性请先讨论范围。保持 NexioUI / SoftGlass 组件、系统深色模式和统一页面模式；菜单直接使用 OptionDropdownMenu，不恢复手拼展开；避免为简单变更新增大型依赖。贡献者应确保有权提交相应代码或素材，原创代码贡献沿用项目 MIT 许可。

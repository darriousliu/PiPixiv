# Git Flow 发布流程

版本发布统一使用 Git Flow：

- 生产分支：`master`
- 开发分支：`develop`
- 发布分支：`release/vX.Y.Z`
- 正式标签：注释标签 `vX.Y.Z`

## 1. 发布前检查

- 检查工作区、远端分支、目标标签及 GitHub Release 的状态，保留用户已有修改。
- 版本号升级须直接在 `develop` 上完成并提交，不要等到创建 `release/vX.Y.Z` 后再升级，避免后续 Git Flow 合并产生不必要的提交分叉。
- 正常发布不重写已推送的分支历史，已发布的版本标签不得移动或覆盖；已有同名标签或 Release 时先核对其状态和提交，避免重复发布。

## 2. 在 `develop` 升级版本并提交

同步以下文件的版本号（Gradle 与 iOS 的版本名、构建号须一致；构建号沿用项目现有编码，如 `2.6.0 → 20600`）：

- `gradle.properties`：`versionName` / `versionCode`
- `iosApp/Configuration/Config.xcconfig`：`MARKETING_VERSION` / `CURRENT_PROJECT_VERSION`
- 根目录当前源码版本：`README.md`、`README-zh-TW.md`、`README-en.md`、`README-ja.md`

同时核对四份 README 首屏徽章的内容、链接、样式和顺序是否一致：

- Kotlin、Compose Multiplatform 徽章动态读取 `master` 上的 `gradle/libs.versions.toml`；
- 下载最新版、F-Droid、下载量和构建状态徽章由 shields.io 实时获取，均不写死版本号；
- 平台、系统要求、发布渠道或 Telegram 频道等静态内容有变化时，同步修改四种语言的对应徽章。

提交信息使用：`chore(release): 升级版本至 X.Y.Z`。

## 3. 创建发布分支并合并到 `master`

1. 完成版本配置检查及受影响的验证，检查暂存差异并运行 `git diff --check`。
2. 从已完成版本升级的最新 `develop` 创建 `release/vX.Y.Z`（使用 Git Flow 命令时执行 `git flow release start vX.Y.Z`；当前配置的版本标签前缀为空，版本参数本身须包含 `v`）。
3. 将发布分支以 `--no-ff` 合并到 `master`，提交信息使用：`chore(release): 发布 vX.Y.Z`。

## 4. 打正式标签并合并回 `develop`

1. 在 `master` 的发布合并提交上创建注释标签 `vX.Y.Z`；标签必须指向该发布提交，不直接指向 `develop` 或发布分支的 tip。
2. 将该标签以 `--no-ff` 合并回 `develop`，提交信息使用：`chore(release): 将 vX.Y.Z 发布结果合并回开发分支`。

## 5. 推送并核对远端

- 正常推送 `master`、`develop` 与版本标签 `vX.Y.Z`。
- 核对远端合并关系及标签指向正确无误。

## 6. 准备双语 Release 正文

- 按历史 GitHub Release 格式整理中英双语的新功能、问题修复、Issue 处理情况、下载表及完整变更链接，内容以自上一正式版本以来的实际变更为准。
- 正文只在中文与英文之间保留一条 `---` 分隔线，两处下载小节及完整变更链接前用空行分组。
- 中英两处下载表下方的 iOS 侧载说明均须附上 SideStore / LiveContainer / AltStore 软件源链接（均使用 `https://` 链接，确保 GitHub 与 Telegram 公告正常渲染）：
  - 中文：
    ```markdown
    > iOS IPA 安装前需自行签名，可使用 SideStore、LiveContainer、AltStore 或 Sideloadly；推荐添加软件源实现自动更新：[官网动态源](https://pipixiv.com/apps.json) / [GitHub 静态源](https://raw.githubusercontent.com/darriousliu/PiPixiv/master/apps.json)。
    ```
  - 英文：
    ```markdown
    > The iOS IPA must be signed before installing. You can use SideStore, LiveContainer, AltStore, or Sideloadly, or add the app source for automatic updates: [Website source](https://pipixiv.com/apps.json) / [GitHub mirror](https://raw.githubusercontent.com/darriousliu/PiPixiv/master/apps.json).
    ```
- `.github/workflows/release.yml` 同时响应 `master` 和 `v*` 标签推送，须根据版本标签和发布提交 SHA 识别正式标签构建；只有标签构建会汇总 Release 附件。

## 7. 等待流水线汇总并正式发布

1. 正式发布前等待标签流水线及最终 Release 汇总任务全部成功。
2. 核对全部 7 个附件均已上传且版本正确：
   - Android Default APK
   - Android FOSS APK
   - iOS IPA
   - Windows x86_64 MSI
   - macOS arm64 DMG
   - Linux x86_64 AppImage
   - Linux x86_64 deb
3. 流水线会将 Release 写为草稿并使用 `Release vX.Y.Z` 占位正文，因此须在汇总结束后写回最终双语正文，再正式发布为最新稳定版，避免正文或发布状态被流水线覆盖。

## 8. 发布后核对与清理

- 核对公开 Release 的正文、附件和最新稳定版状态。
- 核对 iOS 侧载软件源更新：
  - 等待 `.github/workflows/update-ios-source.yml` 运行完成，确认 `master` 上的 `apps.json` 已自动更新到本次版本（含版本号、构建号、IPA 大小与 SHA-256），且未触发不必要的全平台构建；
  - 分别验证 `https://raw.githubusercontent.com/darriousliu/PiPixiv/master/apps.json` 与 `https://pipixiv.com/apps.json`（官网缓存最多约 15 分钟刷新）中 `apps[0].versions[0]` 已指向新版本；
  - 若需手动重新同步，可触发 `Update iOS Sideload Source` 工作流或本地执行 `python3 scripts/generate_altstore_source.py`。
- 确认 README 徽章显示新版本号及 `master` 上的 Kotlin、Compose Multiplatform 版本（shields.io 有缓存，可稍后复核；F-Droid 徽章随 F-Droid 收录进度更新，可能滞后）。
- 清理本次临时发布分支，保留正式标签及 `master` / `develop` 的合并记录。
- 构建或发布失败时保留草稿和发布分支，处理问题后继续，不将未完成的发布报告为已完成。

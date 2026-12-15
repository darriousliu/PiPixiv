<div align="center">

[简体中文](./README.md) | [繁體中文](./README-zh-TW.md) | **English** | [日本語](./README-ja.md)

<a href="https://github.com/darriousliu/PiPixiv">
  <img src=".idea/icon.svg" width="88" height="88" alt="PiPixiv Logo" />
</a>

# PiPixiv

An open-source third-party Pixiv client built with Compose Multiplatform

**[Website](https://pipixiv.com/en)** &nbsp;·&nbsp; **[Installation](#download)** &nbsp;·&nbsp; **[Features](#features)** &nbsp;·&nbsp; **[Architecture](#architecture)**

[![Android](https://img.shields.io/badge/Android-24292F?style=flat-square&logo=android&logoColor=3DDC84)](#download)
[![iOS](https://img.shields.io/badge/iOS-24292F?style=flat-square&logo=apple&logoColor=FFFFFF)](#download)
[![Windows][windows-badge]](#download)
[![macOS](https://img.shields.io/badge/macOS-24292F?style=flat-square&logo=apple&logoColor=FFFFFF)](#download)
[![Linux](https://img.shields.io/badge/Linux-24292F?style=flat-square&logo=linux&logoColor=FCC624)](#download)

[![Download latest release](https://img.shields.io/github/v/release/darriousliu/PiPixiv?style=for-the-badge&logo=github&logoColor=white&label=Download&labelColor=1689DD&color=0068B8)](https://github.com/darriousliu/PiPixiv/releases/latest)
[![F-Droid](https://img.shields.io/f-droid/v/com.mrl.pixiv?style=for-the-badge&logo=f-droid&logoColor=white&label=F-Droid&labelColor=24292F&color=3B434E)](https://f-droid.org/packages/com.mrl.pixiv/)

[![Downloads](https://img.shields.io/github/downloads/darriousliu/PiPixiv/total?style=flat-square&logo=github&logoColor=FFFFFF&label=Downloads&labelColor=24292F&color=3B434E)](https://github.com/darriousliu/PiPixiv/releases)
[![Build status](https://img.shields.io/github/actions/workflow/status/darriousliu/PiPixiv/release.yml?style=flat-square&logo=githubactions&logoColor=58A6FF&label=Build&labelColor=24292F)](https://github.com/darriousliu/PiPixiv/actions/workflows/release.yml)
[![Telegram](https://img.shields.io/badge/Telegram-%40PiPixivChannel-3B434E?style=flat-square&logo=telegram&logoColor=26A5E4&labelColor=24292F)](https://t.me/PiPixivChannel)
[![LINUX DO](https://img.shields.io/badge/LINUX%20DO-Community-3B434E?style=flat-square&labelColor=24292F)](https://linux.do)

[![Kotlin](https://img.shields.io/badge/dynamic/toml?url=https%3A%2F%2Fraw.githubusercontent.com%2Fdarriousliu%2FPiPixiv%2Fmaster%2Fgradle%2Flibs.versions.toml&query=%24.versions.kotlin&style=flat-square&label=Kotlin&logo=kotlin&logoColor=A97BFF&labelColor=24292F&color=3B434E)](https://kotlinlang.org)
[![Compose Multiplatform](https://img.shields.io/badge/dynamic/toml?url=https%3A%2F%2Fraw.githubusercontent.com%2Fdarriousliu%2FPiPixiv%2Fmaster%2Fgradle%2Flibs.versions.toml&query=%24.versions.composeMultiplatform&style=flat-square&label=Compose%20Multiplatform&logo=jetpackcompose&logoColor=4285F4&labelColor=24292F&color=3B434E)](https://www.jetbrains.com/compose-multiplatform/)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/preview-dark.png" />
  <img width="100%" alt="PiPixiv on iPhone, desktop (Windows / macOS / Linux), and Android phone and tablet" src="docs/preview-light.png" />
</picture>

</div>

[windows-badge]: https://img.shields.io/badge/Windows-24292F?style=flat-square&logo=data%3Aimage%2Fsvg%2Bxml%3Bbase64%2CPHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHZpZXdCb3g9IjAgMCAyNCAyNCI%2BPHBhdGggZmlsbD0iIzAwQTRFRiIgZD0iTTAgMGgxMS4zNzd2MTEuMzcySDB6bTEyLjYyMyAwSDI0djExLjM3MkgxMi42MjN6TTAgMTIuNjIzaDExLjM3N1YyNEgwem0xMi42MjMgMEgyNFYyNEgxMi42MjN6Ii8%2BPC9zdmc%2B

## Features

- 🎨 **Illustrations and manga**: Browse recommendations, rankings, followed artists' updates, and UGOIRA animations. Download originals individually or in batches and manage the download queue.
- 📖 **Novel reader**: Read in an immersive view with adjustable font size and line spacing, and switch chapters from a bottom toolbar. Reading progress is saved automatically, with series contents, Pixiv reading markers, and TXT export.
- 🤖 **AI translation**: Translate novels with OpenAI, Claude, Gemini, or compatible endpoints. Translations stream in and are cached locally.
- 👥 **Multiple accounts**: Sign in with OAuth or a web cookie and switch accounts instantly. Browsing history and reading progress are kept separately for each account.
- 🌐 **Network options**: Use the system proxy, a direct connection, or an HTTP / SOCKS proxy. ECH is supported on Android, iOS, and desktop, and a built-in network check helps diagnose problems.
- 🖥️ **Screens and appearance**: Adaptive layouts for phones, tablets, and desktops, a customizable theme color and dark mode, 13 interface languages, and keyboard shortcuts on desktop.

<details>
<summary><b>Full feature list</b></summary>

#### Accounts

- Sign in with a Pixiv account (OAuth) or with a web cookie (PHPSESSID), without entering a token manually.
- Add, switch, or remove accounts in **Settings → Switch accounts**. Browsing history, search history, Read Later, and novel reading progress are stored per account. Removing an account keeps its local data by default.
- An expired access token no longer delays startup; it is refreshed when a request needs it. If your sign-in has expired, a dialog asks you to sign in again.
- Confirm before signing out.

#### Browsing

- Recommended illustrations on the home page in a waterfall layout.
- Latest updates, grouped into Discover, Bookmarks, and Following.
- Rankings: daily, weekly, monthly, male / female-oriented, AI-generated, and more.
- Switch between illustration and novel views on Home, Feed, Collection, Ranking, and Search. Your choice is remembered.
- Local illustration and novel history with search, clearing, and automatic cleanup. Pixiv Premium users can enable cloud history.

#### Illustrations

- Artwork details, including multi-page works, UGOIRA animations, and related artworks.
- Choose the preview image quality, zoom in, and browse related artworks at their original aspect ratios.
- Download originals or animated GIFs with custom filenames and a managed download queue. For multi-image works, download the selected images or all of them.

#### Novels

- Immersive reading with adjustable font size and line spacing and a draggable scrollbar. Your position is kept when you change the layout or resize a split pane, and the text column has a maximum width on wide screens.
- A floating toolbar at the bottom of the reader offers previous chapter, back to top, and next chapter. While you read, it shrinks to a progress pill that expands when tapped.
- See the full title, tags, synopsis, publication date, and statistics. While reading, view series information and jump to the author's profile or the series contents.
- Images embedded in a novel fill the text column at their original aspect ratio, and you can open and zoom in on them.
- Supports all pixiv novel markup: chapter titles, page jumps, bold, italics, emphasis dots, ruby, and links.
- Continue a series from its contents page, which shows the last-read chapter and progress percentage. While reading, open the chapter list in a bottom sheet to jump to another chapter.
- Reading progress is saved and restored automatically. Supports Pixiv novel reading markers and TXT export.
- Add novels to Read Later, even without AI translation set up.

#### AI translation

- Works with OpenAI, Claude, Gemini, and compatible endpoints, including services on your local network. Configure the model, timeout, and request parameters.
- Fetch the list of available models, limit global concurrency, and translate the text, title, and synopsis.
- Translations stream in, are cached locally, and can be toggled with the original text.
- Read Later translation queue: check task status, retry failed tasks, and regenerate translations.

#### Search

- Pick illustrations, novels, or users from the filter row on the search page, and sort results by popularity, date, and more.
- ID Search looks up a single artwork, novel, or user of the selected type by its exact ID, regardless of the R-18 setting.
- Tap the search term on a results page to add more tags to the current search.
- Set the default matching mode, sorting, and AI content filter. Illustration and novel searches each remember their last sorting and filters across restarts.
- Show results as a continuous scroll or in pages, with previous / next and jump-to-page controls where supported.
- Illustration results can use square thumbnails or an original-aspect-ratio waterfall layout. Novel cards appear in one column on phones and gain columns as the list gets wider.
- Long-press a tag to bookmark it or copy it to the clipboard.

#### Users and bookmarks

- View an author's bio, profile, workspace, illustration / manga / novel submissions, and public bookmarks. Tap the avatar to enlarge it, or a novel preview to start reading.
- A profile's **Details** sheet fills in the bio, website, social links, gender, and age from the Pixiv website when the app API leaves them out.
- View following lists, with public and private tabs for your own follows.
- Read and post comments.
- Bookmark illustrations and novels, follow or unfollow authors, and filter bookmarks by tag.

#### Network and privacy

- On a fresh install, Mainland China defaults to ECH while other regions default to the system proxy. You can switch between system proxy, direct connection, manual HTTP / SOCKS proxy, and ECH at any time, and new requests use the saved setting immediately. In ECH mode, Pixiv-managed hosts use encrypted connections while auxiliary services and web sign-in continue to follow the system network.
- Set a custom App API proxy domain in **Network settings**, and run a **Network check** for DNS, the Pixiv API, the Pixiv website, sign-in, and image downloads.
- When Pixiv is under maintenance or its servers return an error, pages say so instead of showing a generic network error.
- Choose whether R-18 content is shown and whether the clipboard is read when you open Search. Android Default, iOS, and desktop users can turn off anonymous usage statistics.
- Block artworks, users, and tags, and filter long novel tags by length and segment count.

#### Settings and data

- Choose a theme color in **Settings → Appearance**: use your wallpaper colors on Android 12 and later, pick one of 10 presets, or set a custom color. You can also set the palette style and dark mode, use a pure black background in dark mode, and check changes in a live preview.
- General settings: language, image source, grid columns, private bookmarks, and more. The bottom navigation can be a floating liquid-glass bar or a standard bar.
- Deep link support. Links to pixiv artworks, novels, and users in descriptions and novel text open in the app.
- Clear the cache and import or export backups in **App data**. If any items are pending after an upgrade, retry them one by one in **Data recovery**, or import and export legacy data packages.
- View logs from the current and previous runs in **My → About → App logs**, filter them by level, and copy or share them.
- When a new version is available, an update dialog opens at launch with the release notes in Markdown, and Download opens the installer for your platform in the browser. Once closed, it stays hidden for the rest of the day. Installs from stores such as F-Droid or Obtainium show only a badge. Open the Telegram updates channel from **My → About**.

#### Desktop

- Press `R` in a list to scroll to the top or refresh, use the arrow keys to scroll, and press `Esc` to go back.

</details>

## Download

Current source version: **2.9.1**. Installers for every platform are on [GitHub Releases](https://github.com/darriousliu/PiPixiv/releases/latest).

| Platform | Requirement | Package |
| --- | --- | --- |
| Android | Android 8.0 or later | APK (Default / FOSS), also on [F-Droid](https://f-droid.org/packages/com.mrl.pixiv/) |
| iOS | iOS 18 or later | Unsigned IPA; install & auto-update via SideStore / LiveContainer / AltStore / Feather source, or sign manually |
| Windows | Windows 10 or later, x86_64 | MSI |
| macOS | macOS 12 or later, Apple Silicon (arm64) | DMG |
| Linux | Ubuntu 22.04 / Debian 12 or later (or an equivalent distro), x86_64 | AppImage / deb |

Android comes in two variants:

- **Default** includes Firebase and Sentry for crash reporting and anonymous usage statistics. Anonymous statistics can be turned off in Settings.
- **FOSS** contains no analytics or crash-reporting dependencies. This is the variant published on F-Droid.

> [!TIP]
> **Automatic updates via SideStore / LiveContainer / AltStore / Feather / StikStore / TrollApps**: tap the button below on iPhone or iPad for one-tap import, or copy either source URL into **Sources → +** in your sideloader to install PiPixiv and receive stable updates automatically:
>
> <a href="https://pipixiv.com/en/source"><img src="https://img.shields.io/badge/Add%20App%20Source-SideStore%20%2F%20LiveContainer%20%2F%20AltStore%20%2F%20Feather-0068B8?style=for-the-badge&logo=apple&logoColor=white&labelColor=1689DD" alt="Add PiPixiv iOS App Source" /></a>
>
> Website dynamic source (recommended):
> ```text
> https://pipixiv.com/apps.json
> ```
>
> GitHub static source (mirror):
> ```text
> https://raw.githubusercontent.com/darriousliu/PiPixiv/master/apps.json
> ```

Release announcements are posted to the Telegram channel [@PiPixivChannel](https://t.me/PiPixivChannel).

## Architecture

PiPixiv is built with Kotlin Multiplatform. The UI, business logic, networking, and storage all live in shared code, and each platform keeps only a thin entry layer. Shared code is compiled for Android, iOS (arm64 devices and simulators), and the JVM desktop.

### Modules

```text
         app                 desktopApp            iosApp + iosExport
      (Android)       (Windows / macOS / Linux)    (iOS, Swift Export)
          |                       |                         |
          +-----------------------+-------------------------+
                                  |
                                  v
                             composeApp
                                  |
                                  v
                              feature/*
                                  |
              +-------------------+
              |                   |
              v                   v
          common/ui ----> common/repository
                                  |
                                  v
      +-------------------------------------------------------+
      |  datasource-remote   datasource-local   network   ai  |
      +-------------------------------------------------------+
                                  |
                                  v
                      common/core   common/data
```

The diagram shows the main dependency directions by layer. Arrows point to the module being depended on.

| Module | Responsibility |
| --- | --- |
| `app` | Android entry point: Default / FOSS builds, signing, and the Baseline Profile |
| `desktopApp` | Desktop entry point, packaged as MSI, DMG, AppImage, and deb with Nucleus |
| `iosApp`, `iosExport` | Xcode project; `iosExport` uses Swift Export to expose shared code to Swift as `PiPixivKit` |
| `composeApp` | Shared app shell that assembles the feature modules, navigation, and dependency injection |
| `feature/*` | Screens split by feature, such as `picture`, `novel`, `manga`, `collection`, and `setting` |
| `common/ui` | Theme, shared components, and paging states |
| `common/repository` | Repository layer combining the remote API, local database, networking, and AI translation |
| `common/datasource-remote` | Pixiv API definitions built with Ktorfit |
| `common/datasource-local` | Local database built with Room 3 |
| `common/network` | Ktor client, proxy support, and ECH |
| `common/ai` | Translation providers such as OpenAI, Claude, and Gemini |
| `common/core` | Key-value storage, logging, routing, coroutines, ViewModel base classes, and other foundations |
| `common/data` | Data models and user preferences |
| `common/analytics-default`, `common/analytics-foss` | Two implementations of analytics and crash reporting; the build variant picks one |
| `common/platform-api` | Interfaces implemented natively, such as saving to Photos and ZIP handling on iOS in Swift |
| `common/icons` | Icons |
| `lib_strings` | String resources for 13 languages |

### Tech stack

| Area | Choice |
| --- | --- |
| UI | Compose Multiplatform, Material 3 Expressive, adaptive layouts; MaterialKolor generates theme colors from a seed color |
| Navigation | Navigation 3 |
| Dependency injection | Koin, Koin Annotations (KSP) |
| Networking | Ktor and Ktorfit; OkHttp engine on Android and desktop, Darwin engine on iOS, with a custom engine for Pixiv requests in ECH mode |
| ECH | ECH configs fetched over DoH; Conscrypt connections on Android and desktop, and a rustls-based Rust transport called through cinterop on iOS |
| Storage | Room 3 (bundled SQLite), MMKV ([mmkv-kotlin](https://github.com/darriousliu/mmkv-kotlin)) |
| Images | Coil 3, ZoomImage |
| Foundations | Kotlin Coroutines / Flow, kotlinx.serialization, Kermit, FileKit |
| Monitoring | Firebase Crashlytics / Analytics and Sentry (Default builds only) |
| Desktop | Nucleus for windowing, WebView, and installer packaging, with an optional JVM AOT cache |
| iOS | Swift Export exposes Kotlin modules; platform features are implemented in Swift |

### Engineering

- **Convention plugins**: `pixiv.multiplatform`, `pixiv.multiplatform.compose`, `pixiv.android.application`, and `pixiv.desktop.compose` in `build-logic` keep module build configuration consistent.
- **Dependencies**: Versions live in [`gradle/libs.versions.toml`](./gradle/libs.versions.toml), and Renovate opens upgrade PRs automatically. FOSS builds check the dependency graph to make sure no analytics dependencies slip in.
- **CI** Pushes to `develop` and `feature/**` build all platforms. Development IPAs skip Kotlin/Native whole-program optimization. Select `fullIosRelease` in Dev Builds to test an optimized IPA. Version tags always use full optimization and publish seven packages (Android Default and FOSS, iOS, Windows, macOS, Linux AppImage and deb). CI also checks translations and Fastlane metadata.
- **Performance and tooling**: A Baseline Profile speeds up Android startup. During development, desktop supports Compose Hot Reload and Android and the iOS Simulator support HotSwan hot reload.

## Building locally

Requirements:

- JDK 25 (Gradle downloads the toolchain through Foojay if it is missing)
- An Android Studio release that supports Android Gradle Plugin 9.5
- macOS, Xcode, and rustup to build for iOS (`common/network/rust/rust-toolchain.toml` selects the stable Rust channel and the iOS targets)

For local builds, pass `-PapplyFirebasePlugins=false` to build the FOSS variant, so you don't need the Firebase and Sentry configuration files:

```bash
# Android
./gradlew :app:assembleDebug -PapplyFirebasePlugins=false

# Desktop
./gradlew :desktopApp:run -PapplyFirebasePlugins=false
```

Android FOSS / F-Droid uses the official ONNX Runtime from Maven Central (with telemetry removed and disabled), while Android Default and desktop consume the minimal Maven packages published by [PiPixiv-ONNXRuntime](https://github.com/darriousliu/PiPixiv-ONNXRuntime) (`pipixiv-onnxruntime-android`, `pipixiv-onnxruntime-jvm`, and OS-specific `pipixiv-onnxruntime-nativelib-*`). All ORT targets share a single pure-Kotlin inference implementation and the same `.ort` model packages, so building Android or desktop in this repository no longer requires the NDK, CMake, Ninja, or Python. See the [runtime guide](./native/manga-vision/README.md).

For iOS, open `iosApp/PiPixiv.xcodeproj` in Xcode and run it from there.

The app version is maintained in [`gradle.properties`](./gradle.properties) and the [iOS configuration](./iosApp/Configuration/Config.xcconfig).

## Contributing

Issues and pull requests are welcome. Conventions for code style, commit messages, localization, and UI checks are in [AGENTS.md](./AGENTS.md), and the UI design guidelines are in [DESIGN.md](./DESIGN.md).

You're also welcome to share feedback and talk about PiPixiv in the [LINUX DO](https://linux.do) community.

## Star history

<a href="https://www.star-history.com/?repos=darriousliu%2FPiPixiv&amp;type=date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=darriousliu/PiPixiv&amp;type=Date&amp;theme=dark" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=darriousliu/PiPixiv&amp;type=Date" />
    <img alt="PiPixiv's GitHub star growth curve" src="https://api.star-history.com/svg?repos=darriousliu/PiPixiv&amp;type=Date" width="800" />
  </picture>
</a>

## Acknowledgments

This project uses or draws on these open-source projects:

- [Coil](https://github.com/coil-kt/coil): A cross-platform image loading library powered by Kotlin Coroutines
- [Koin](https://github.com/InsertKoinIO/koin): A pragmatic, lightweight dependency injection framework for Kotlin
- [Multiplatform Markdown Renderer](https://github.com/mikepenz/multiplatform-markdown-renderer): Markdown rendering for Compose Multiplatform
- [Mihon](https://github.com/mihonapp/mihon): Reference for in-app language switching
- [pixez-flutter](https://github.com/Notsfsssf/pixez-flutter): Reference for the sign-in implementation
- [Pixiv-MultiPlatform](https://github.com/magic-cucumber/Pixiv-MultiPlatform): Reference for desktop scrolling shortcuts

## License

PiPixiv is licensed under [Apache-2.0](./LICENSE).

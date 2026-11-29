# PiPixiv Wear OS 客户端

Galaxy Watch 7（Wear OS 6 / Android 16）独立运行的第三方 Pixiv 客户端，基于 Jetpack Compose for
Wear OS 构建，不需要手机端配套应用。

- 包名：`com.mrl.pixiv.wear`
- 版本：跟随主工程 `versionName` / `versionCode`
- 安装包体积：约 2 MB（已开启 R8 代码缩减与资源压缩）
- 支持 ABI：`armeabi-v7a`、`arm64-v8a`、`x86_64`

---

## 环境要求

### 运行时

| 项目 | 要求 |
|---|---|
| 设备 | Wear OS 3.0 及以上（实测 Galaxy Watch 7，SM-L3150） |
| 系统 | Android 11（API 30）及以上 |
| 权限 | `INTERNET`、`ACCESS_NETWORK_STATE` |
| 网络 | 能访问 `app-api.pixiv.net`、`oauth.secure.pixiv.net`、`i.pximg.net` |

> 大多数 Wear OS 设备只有 32 位 `armeabi-v7a`，因此 APK 必须包含该 ABI，
> 否则安装会失败并报 `INSTALL_FAILED_INVALID_APK (res=-114)`。

### 构建

| 项目 | 要求 |
|---|---|
| JDK | 25（Gradle 工具链固定为 Oracle JDK 25） |
| Android Compose SDK | 37，minSdk 26 |
| Android Studio | 支持 AGP 9.5 的版本 |
| Gradle | 使用仓库自带 `gradlew`（9.9.2） |

```bash
# 构建 release 包（未签名）
./gradlew :wearApp:assembleRelease

# 输出位置
wearApp/build/outputs/apk/release/wearApp-release-unsigned.apk
```

签名后安装到手表：

```bash
apksigner sign --ks <your>.jks --ks-key-alias <alias> \
  --out wearApp-release-signed.apk \
  wearApp/build/outputs/apk/release/wearApp-release-unsigned.apk

adb install -r wearApp-release-signed.apk
```

---

## 登录

手表浏览器普遍会拦截 `pixiv://` 自定义 scheme 的跳转：授权完成后页面会停在
`accounts.pixiv.net/post-redirect`，不会自动回到应用（详见下方「为什么不能自动回调」）。

因此登录改为「**获取链接 → 在其他设备授权 → 从浏览器控制台取回调地址**」的方式。

![登录页](./login.png)

### 操作步骤

1. 手表进入「登录 Pixiv」页面，点 **获取授权链接**（只生成，不会自动打开浏览器）。
2. 点 **复制授权链接**，把链接发到手机或电脑上打开。
3. 在浏览器完成 Pixiv 登录与授权。
4. 授权完成后页面停在下图这种位置，**不会**跳转：

   ```
   https://accounts.pixiv.net/post-redirect?return_to=https%3A%2F%2Fapp-api.pixiv.net%2Fweb%2Fv1%2Fusers%2Fauth%2Fpixiv%2Fstart%3F...
   ```

5. 在该页面按 **F12** 打开开发者工具，切到 **Console**，找到类似下面这行：

   ```
   Failed to launch 'pixiv://account/login?code=xxxxxxxx&via=login' because the scheme does not have a registered handler.
   ```

   授权码 `code=` 就是这里后面那一串。也可以到 **Network** 面板找 `start` 请求的
   302 响应头 `Location`，同样包含 `pixiv://account/login?code=...`。
6. 复制完整的 `pixiv://account/login?code=...` 地址，发回手表，点 **从剪贴板粘贴**，
   再点 **完成登录**。

> 登录页底部还有一项 **「浏览器授权（如果您的设备支持回调，可以选择这一项）」**。
> 若你的设备能正常处理 `pixiv://` 回跳（例如已安装官方 Pixiv 客户端或第三方客户端声明了该 scheme），
> 可以直接用它一次性完成。

> 授权链接与对应的 `code_verifier` 是**一次性配对**，有效期 30 分钟。中途失败需重新获取链接。

### 为什么不能自动回调

在 Galaxy Watch 7 上实测：

- `pixiv://account/login` 已在应用中正确注册，`am start` 能正常拉起。
- 但默认浏览器（三星浏览器）**无法解析该 scheme**：

  ```
  pixiv://account/login -> 不可见
  tel: / mailto: / weixin: -> 同样不可见
  https://           -> 可见
  ```

  这是 Android 11 起的**包可见性（Package Visibility）**限制：调用方（浏览器）没有声明
  `<queries>` 查询该 scheme，就看不到对应 Activity。被调方无法单方面让自己“被看见”，
  因此浏览器回跳在任何应用侧改动下都走不通。

### 实现说明

- 授权码通过 OAuth2 PKCE（S256）换取令牌。
- `redirect_uri` 必须是 `https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback`，
  这是服务端校验的参数，与浏览器跳转用的 `pixiv://` 地址不是一回事，混用会返回
  `The redirect URI is missing or do not match`。
- `code_verifier` 与回跳的授权码都持久化在 DataStore 中，避免跳转浏览器后进程被回收导致登录失败。
- 授权链接同时输出到 logcat（tag: `WearLogin`），方便开发时直接取用：

  ```bash
  adb logcat -s WearLogin
  ```

- 访问令牌过期时自动用 `refresh_token` 续期；续期失败会提示重新登录。

---

## 功能

### 首页：推荐

- 推荐插画列表，卡片展示缩略图、标题、作者，支持分页加载。
- 顶部显示当前分类，点击进入分类页。

### 分类

- 支持 **推荐 / 新作 / 关注 / 漫画** 四种分类，以及搜索入口。
- 当前分类使用实心按钮高亮，其余为浅色按钮。

> 日榜与周榜依赖 Pixiv Premium，未列入。

### 详情

- 大图浏览，支持**双击放大**与**双指缩放 / 单指拖拽**。
- 多页作品支持上一页 / 下一页翻页，翻页后自动回到图片顶部。
- 显示标题、作者、标签；点击标签直接跳转搜索。
- 底部展示相关作品推荐，可点击进入。
- 收藏按钮为纯图标，收藏后高亮。

### 收藏

- 主界面横滑第二页，展示当前账号的公开收藏列表。
- 账号切换或重新登录时自动重新加载。
- 空状态显示「还没有收藏」。

### 我的

- 主界面横滑第三页。
- 展示圆形头像、昵称、账号。
- 提供「清除图片缓存」按钮，执行后短暂显示释放的空间大小。

### 搜索

- 输入框与搜索按钮同处一栏。
- 输入框右侧箭头展开排序选项（最新 / 最旧 / 热门），带展开动画。
- 搜索结果支持无限滚动分页。
- 未搜索时展示热门标签，点击直接搜索。

### 页面切换

```
[推荐] ←横滑→ [收藏] ←横滑→ [我的]
```

使用 Wear OS 原生 `HorizontalPager`。

---

## 相对手机端的主要修改

### 网络层

手表端未直接复用 `common:network`，而是新建了轻量实现。原因是 `common:network` 依赖
`common:core`，后者会引入 Compose Resources、Coil、MMKV、Navigation3、Analytics 等
手表上用不到的大体积依赖。

新建的 `WearApiClient` 保留了必要的部分：

- 复刻 `X-Client-Hash` 的 MD5 签名逻辑（`WearAppHeaders`），与手机端保持一致。
- 图片请求强制携带 `Referer: https://www.pixiv.net/`，否则 `i.pximg.net` 返回 403。
- 移除了 ECH、代理路由等手表端不需要的能力。

### 已修复的问题

| 问题 | 原因 | 处理 |
|---|---|---|
| 安装失败 `res=-114` | 手表只有 32 位 ABI | `abiFilters` 增加 `armeabi-v7a` |
| 启动崩溃 `wear-navigator` | 用了标准 `rememberNavController` | 改用 `rememberSwipeDismissableNavController` |
| 页面全黑 | `composable` 用了 `androidx.navigation.compose` 版本，与 Wear 导航器不匹配 | 改用 `androidx.wear.compose.navigation.composable` |
| 图片不显示（403） | Coil 默认网络栈不带 Referer | 通过 `KtorNetworkFetcherFactory` 注入 Referer |
| 序列化器找不到 | 模块缺少 `kotlin-serialization` 编译器插件 | 在 `plugins` 中应用该插件 |
| 登录报 `redirect URI mismatch` | `redirect_uri` 误用了浏览器跳转地址 | 改为 OAuth 要求的 callback URL |
| 详情页卡住不动 | 令牌刷新网络请求在互斥锁内执行，锁被长期占用 | 改为锁外执行 + 合并并发刷新 |
| 连续操作后请求永久挂起 | OkHttp 默认 `maxRequestsPerHost = 5` 被占满 | 调大至 16，总并发 32，超时缩短至 15 秒 |
| 返回时闪登录页 | `collectAsStateWithLifecycle(initialValue = false)` 先渲染未登录状态 | 改为三态 `Boolean?` |
| 详情页返回后列表空白 | `HomeViewModel` 随页面重建 | 提升到导航图外层 |
| 收藏始终失败 | 收藏接口用 query 参数，Pixiv 要求 form body | 改用 `submitForm` |

### 体积优化

启用 R8 与资源压缩后，APK 从 **19.5 MB 降至 2.02 MB**。
`proguard-rules.pro` 中保留了 kotlinx.serialization 官方推荐的 keep 规则，避免序列化器被误删。

---

## 已知限制

- **不验证 `state` 参数**：Pixiv 不会回传该参数，因此仅依靠一次性的 `code_verifier` 防重放。
- **仅支持公开收藏**：私密收藏（`restrict=private`）未接入。
- **不支持小说**：当前仅实现插画与漫画浏览。
- **不显示评论**：暂无评论读取与发表功能。
- **无离线缓存**：断网时无法浏览已加载过的列表。
- **依赖非公开接口**：Pixiv App API 为逆向分析所得，接口或签名规则变更可能导致功能失效。

## 合规声明

本项目为非官方第三方客户端，与 Pixiv 官方无关。所有内容版权归原作者及 Pixiv 所有。
请自行承担使用非公开接口带来的账号风险。

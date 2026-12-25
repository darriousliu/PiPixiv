package com.mrl.pixiv.setting.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterAlt
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.NetworkWifi
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.workCardColors
import com.mrl.pixiv.common.compose.ui.BookmarkIcon
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.ContentErrorState
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.FollowButton
import com.mrl.pixiv.common.compose.ui.InfoGroup
import com.mrl.pixiv.common.compose.ui.ListTrailingMeta
import com.mrl.pixiv.common.compose.ui.ListTrailingValue
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.compose.ui.PillFilterChip
import com.mrl.pixiv.common.compose.ui.SectionHeader
import com.mrl.pixiv.common.compose.ui.SeriesWatchButton
import com.mrl.pixiv.common.compose.ui.TagItem
import com.mrl.pixiv.common.compose.ui.UserPreviewCard
import com.mrl.pixiv.common.compose.ui.novel.NovelBookmarkAction
import com.mrl.pixiv.common.compose.ui.novel.NovelCard
import com.mrl.pixiv.common.compose.ui.novel.NovelPreviewGrid
import com.mrl.pixiv.common.compose.ui.novel.NovelReadLaterButtonContent
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.isDebug
import com.mrl.pixiv.setting.components.SettingChoiceGroupRow
import com.mrl.pixiv.setting.components.SettingChoiceRow
import com.mrl.pixiv.setting.components.SettingConnectedChoices
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingPreset
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingSectionTitle
import com.mrl.pixiv.setting.components.SettingSliderRow
import com.mrl.pixiv.setting.components.SettingSwitchRow
import com.mrl.pixiv.setting.components.SettingTextFieldDialog
import com.mrl.pixiv.setting.components.maskSecret
import com.mrl.pixiv.setting.components.menuCheckMark
import com.mrl.pixiv.setting.components.settingDangerSegmentColors
import kotlinx.coroutines.launch

@Composable
fun ComponentGalleryScreen(navigationManager: NavigationManager = currentNavigationManager()) {
    if (isDebug) ComponentGalleryContent(onBack = navigationManager::popBackStack)
}

@Composable
private fun ComponentGalleryContent(onBack: () -> Unit) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("组件样张") },
                subtitle = { Text("设置首页用折叠大标题，子页用 TopAppBar") },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        SettingPageColumn(innerPadding, topAppBarScrollBehavior = scrollBehavior) {
            SettingsSamples()
            ChoiceSamples()
            FormSamples()
            HeadingSamples()
            TagSamples()
            ListStateSamples()
            CardSamples()
            PopupSamples()
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun GallerySection(number: Int, title: String, note: String) {
    Spacer(Modifier.height(24.dp))
    if (number != 1) HorizontalDivider()
    Spacer(Modifier.height(16.dp))
    Text("$number  $title", style = MaterialTheme.typography.headlineSmall)
    Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun GalleryCaption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp, top = 8.dp, end = 8.dp),
    )
}

@Composable
private fun SettingsSamples() {
    GallerySection(
        1, "设置分组",
        "分段卡片统一用 surfaceContainer，同组以 SegmentedGap 分隔，首尾大圆角、中间小圆角；站内跳转不加箭头，只有外部链接带 OpenInNew。",
    )
    SettingGroup(title = "通用") {
        item {
            SettingRow("语言", Icons.Rounded.Language, onClick = {}, supportingContent = { Text("跟随系统") })
        }
        item { SettingRow("外观", Icons.Rounded.Palette, onClick = {}) }
        item { SettingRow("网络", Icons.Rounded.NetworkWifi, onClick = {}) }
        item { SettingRow("应用链接", Icons.Rounded.Link, onClick = {}) }
    }

    var autoHide by remember { mutableStateOf(true) }
    var fullResolution by remember { mutableStateOf(true) }
    var filterLongTags by remember { mutableStateOf(false) }
    SettingGroup(title = "图片预览") {
        item {
            SettingSwitchRow(
                "自动隐藏预览控件", Icons.Rounded.VisibilityOff, autoHide, { autoHide = it },
                supportingText = "在作品详情页的图片区域停留几秒后隐藏按钮和页码",
            )
        }
        item {
            SettingSwitchRow(
                "点击打开全分辨率预览", Icons.Rounded.TouchApp, fullResolution, { fullResolution = it },
                supportingText = "关闭后，在作品详情页点击图片不会进入全屏原图预览",
            )
        }
        item {
            SettingSwitchRow(
                "过滤小说长标签", Icons.Rounded.FilterAlt, filterLongTags, { filterLongTags = it },
                supportingText = "隐藏包含过长或分段过多标签的小说",
            )
        }
        item {
            SettingRow(
                "屏蔽的标签", Icons.Rounded.Tag,
                trailingContent = { ListTrailingMeta("12") },
            )
        }
    }

    SettingGroup(title = "关于") {
        item {
            SettingRow(
                "检查更新", Icons.Rounded.Refresh, onClick = {},
                trailingContent = {
                    Badge { Text("有新版本", Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
                },
            )
        }
        item { SettingRow("开源许可", Icons.Rounded.Info, onClick = {}) }
        item {
            SettingRow(
                "项目主页", Icons.Rounded.Code, onClick = {},
                supportingContent = { Text("在浏览器中打开 GitHub") },
                trailingContent = { Icon(Icons.Rounded.OpenInNew, contentDescription = null) },
            )
        }
    }

    SettingGroup(title = "账号") {
        item { SettingRow("切换账户", Icons.Rounded.People, onClick = {}) }
        item {
            SettingRow(
                "登出",
                Icons.AutoMirrored.Rounded.Logout,
                onClick = {},
                colors = settingDangerSegmentColors(),
            )
        }
    }
}

private val themeChoices = listOf("跟随系统", "浅色", "深色")

@Composable
private fun ChoiceSamples() {
    GallerySection(2, "选项选择", "2–4 个短选项用 FilledTonalToggleButton 相连按钮组（默认 tonal 配色、40dp、等宽）；文案长或多于 4 个用分组菜单。")
    GalleryCaption("A. 整节只有一个选择：按钮组直接放在页面背景上（外观页写法）")
    var theme by remember { mutableStateOf(themeChoices.first()) }
    SettingSectionTitle("深色模式")
    SettingConnectedChoices(themeChoices, theme, { theme = it }, { it })
    GalleryCaption("跟随系统时随设备的深色模式切换")

    GalleryCaption("B. 选择是多行分组中的一项：不可点击的分段卡片，按钮组在标题下方，左缘与图标对齐")
    var columns by remember { mutableStateOf("自适应") }
    var layout by remember { mutableStateOf("方形网格") }
    var quality by remember { mutableStateOf("中等") }
    var showAiBadge by remember { mutableStateOf(true) }
    var concurrentDownloads by remember { mutableStateOf(2) }
    SettingGroup(title = "作品网格") {
        item {
            SettingSliderRow(
                title = "并行下载数量",
                icon = Icons.Rounded.Download,
                value = concurrentDownloads,
                valueRange = 1..6,
                onValueChange = { concurrentDownloads = it },
                supportingText = "同时执行的最大下载任务数",
            )
        }
        item {
            SettingChoiceGroupRow(
                "作品展示列数（竖屏）", Icons.Rounded.ViewModule, listOf("2", "3", "4", "自适应"),
                columns, { columns = it }, { it },
            )
        }
        item {
            SettingChoiceGroupRow(
                "插画搜索结果布局", Icons.Rounded.Collections, listOf("方形网格", "原始比例"),
                layout, { layout = it }, { it },
            )
        }
        item {
            SettingChoiceGroupRow(
                "预览图片质量", Icons.Rounded.Image, listOf("中等", "高", "原图"),
                quality, { quality = it }, { it }, description = "原图会消耗更多流量",
            )
        }
        item { SettingSwitchRow("显示 AI 生成标记", Icons.Rounded.AutoAwesome, showAiBadge, { showAiBadge = it }) }
    }

    GalleryCaption("C. 选项多于 4 个或文案较长：整行可点，行尾显示当前值，弹出单组菜单")
    GalleryCaption("行尾：可编辑值与下拉值用 labelLarge + primary，下拉值后接 20dp 三角；只读计数用 bodyMedium + onSurfaceVariant；统一左侧 8dp")
    val targets = listOf("标签（部分一致）", "标签（完全一致）", "标题和说明文字")
    val orders = listOf("按热门度", "从新到旧", "从旧到新", "按收藏数", "按浏览数")
    var target by remember { mutableStateOf(targets.first()) }
    var order by remember { mutableStateOf(orders.first()) }
    SettingGroup(title = "搜索") {
        item { SettingChoiceRow("默认搜索目标", Icons.Rounded.Search, target, targets, { target = it }, { it }) }
        item { SettingChoiceRow("默认排序", Icons.AutoMirrored.Rounded.Sort, order, orders, { order = it }, { it }) }
    }
}

private const val ExampleEndpoint = "https://api.openai.com/v1"
private const val ExampleKey = "sk-demo-1234567890"
private const val ExampleModel = "gpt-6-luna"
private const val TimeoutMin = 30
private const val TimeoutMax = 1800
private const val ConcurrencyMin = 1

private enum class FormField { Endpoint, ApiKey, Model, Timeout, Concurrency }

@Composable
private fun FormSamples() {
    GallerySection(
        3, "表单类设置（AI 翻译、网络代理、文件名格式）",
        "每项是一行分段值行：文本项的副标题显示格式化后的当前值；带说明的数值项副标题保留说明，当前值放在行尾。点按弹出对话框单独编辑，确认时校验并立即保存，页面不平铺输入框、不设整页「保存」。",
    )
    var endpoint by remember { mutableStateOf(ExampleEndpoint) }
    var apiKey by remember { mutableStateOf(ExampleKey) }
    var model by remember { mutableStateOf(ExampleModel) }
    var timeout by remember { mutableStateOf(180) }
    var concurrency by remember { mutableStateOf(2) }
    var responseApi by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FormField?>(null) }
    SettingGroup(title = "连接") {
        item {
            SettingRow(
                "接口地址", Icons.Rounded.Link, onClick = { editing = FormField.Endpoint },
                supportingContent = { Text(endpoint) },
            )
        }
        item {
            SettingRow(
                "API Key", Icons.Rounded.Lock, onClick = { editing = FormField.ApiKey },
                supportingContent = { Text(maskSecret(apiKey)) },
            )
        }
        item {
            SettingRow(
                "模型", Icons.Rounded.Storage, onClick = { editing = FormField.Model },
                supportingContent = { Text(model) },
            )
        }
    }
    SettingGroup(title = "请求") {
        item {
            SettingRow(
                "生成超时", Icons.Rounded.History, onClick = { editing = FormField.Timeout },
                supportingContent = { Text("单次生成请求的最长等待时间") },
                trailingContent = { ListTrailingValue("$timeout 秒") },
            )
        }
        item {
            SettingRow(
                "最大并发请求数", Icons.Rounded.NetworkCheck, onClick = { editing = FormField.Concurrency },
                supportingContent = { Text("即时翻译与稍后阅读共用的并发上限") },
                trailingContent = { ListTrailingValue(concurrency.toString()) },
            )
        }
    }
    SettingGroup(title = "高级") {
        item {
            SettingSwitchRow(
                "使用 Response API", Icons.Rounded.Code, responseApi, { responseApi = it },
                supportingText = "仅 OpenAI 兼容接口可用",
            )
        }
    }
    val close = { editing = null }
    when (editing) {
        FormField.Endpoint -> SettingTextFieldDialog(
            title = "接口地址",
            initialValue = endpoint,
            onConfirm = { endpoint = it; close() },
            onDismissRequest = close,
            supportingText = "以 /v1 结尾的 OpenAI 兼容地址",
            keyboardType = KeyboardType.Uri,
            validate = { if (it.startsWith("https://") || it.startsWith("http://")) null else "请输入以 http:// 或 https:// 开头的地址" },
        )
        FormField.ApiKey -> SettingTextFieldDialog(
            title = "API Key",
            initialValue = apiKey,
            onConfirm = { apiKey = it; close() },
            onDismissRequest = close,
            supportingText = "只保存在本机",
            secret = true,
            validate = { if (it.isBlank()) "API Key 不能为空" else null },
        )
        FormField.Model -> SettingTextFieldDialog(
            title = "模型",
            initialValue = model,
            onConfirm = { model = it; close() },
            onDismissRequest = close,
            supportingText = "填写服务商提供的模型名称",
            validate = { if (it.isBlank()) "模型名称不能为空" else null },
        )
        FormField.Timeout -> SettingTextFieldDialog(
            title = "生成超时",
            initialValue = timeout.toString(),
            onConfirm = { timeout = it.toInt(); close() },
            onDismissRequest = close,
            supportingText = "每次 AI 生成请求的超时时间，可设置为 $TimeoutMin–$TimeoutMax 秒",
            suffix = "秒",
            keyboardType = KeyboardType.Number,
            presets = listOf(60, 180, 300, 600).map { SettingPreset("$it 秒", it.toString()) },
            validate = { value ->
                val seconds = value.toIntOrNull()
                if (seconds != null && seconds in TimeoutMin..TimeoutMax) null else "请输入 $TimeoutMin–$TimeoutMax 之间的整数"
            },
        )
        FormField.Concurrency -> SettingTextFieldDialog(
            title = "最大并发请求数",
            initialValue = concurrency.toString(),
            onConfirm = { concurrency = it.toInt(); close() },
            onDismissRequest = close,
            supportingText = "即时翻译与稍后阅读共用的并发上限，最小为 $ConcurrencyMin，请按服务商额度设置",
            keyboardType = KeyboardType.Number,
            validate = { value ->
                val count = value.toIntOrNull()
                if (count != null && count >= ConcurrencyMin) null else "请输入不小于 $ConcurrencyMin 的有效整数"
            },
        )
        null -> Unit
    }
}

@Composable
private fun HeadingSamples() {
    GallerySection(4, "标题层级", "设置类页面与内容页的小节标题分开用。")
    SettingSectionTitle("设置页分组标题")
    GalleryCaption("labelLarge · primary，只用于设置及其子页面")
    SectionHeader(
        "内容页区块标题",
        action = {
            TextButton(
                onClick = {},
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) { Text("查看全部") }
        },
    )
    GalleryCaption("titleMedium 强调，用于作品详情、搜索、个人主页等内容页")
}

@Composable
private fun TagSamples() {
    GallerySection(5, "标签、筛选与元信息", "四种控件各司其职，不混用。")
    val spacing = Arrangement.spacedBy(8.dp)
    GalleryCaption("作品标签 Tag：Pixiv 作品的标签，点按进入标签搜索")
    FlowRow(horizontalArrangement = spacing, verticalArrangement = spacing) {
        TagItem(Tag("オリジナル", "原创"), onClick = {})
        TagItem(Tag("女の子", "女孩子"), onClick = {})
        TagItem(Tag("風景", "风景"), onClick = {})
    }

    GalleryCaption("筛选 FilterChip：列表上方筛选内容范围")
    var filter by remember { mutableStateOf("全部") }
    FlowRow(horizontalArrangement = spacing, verticalArrangement = spacing) {
        listOf("全部", "公开", "非公开").forEach { label ->
            PillFilterChip(selected = filter == label, onClick = { filter = label }, label = label)
        }
    }

    GalleryCaption("相连按钮组 FilledTonalToggleButton：设置里的互斥选项")
    var workType by remember { mutableStateOf("插画") }
    SettingConnectedChoices(listOf("插画", "漫画", "小说"), workType, { workType = it }, { it })

    GalleryCaption("元信息 MetaPill：只读信息，不可点按；多项并列属性拆成独立标签放入 FlowRow，严禁用「·」拼接")
    FlowRow(horizontalArrangement = spacing, verticalArrangement = spacing) {
        MetaPill("12,345", leadingIcon = Icons.Rounded.Visibility)
        MetaPill("2,048", leadingIcon = Icons.Rounded.Favorite)
        MetaPill("3P")
        MetaPill(
            text = "Responses",
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        MetaPill(
            text = "Chat Completions",
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MetaPill(
            text = "需 API Key",
            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        )
    }
}

@Composable
private fun ListStateSamples() {
    GallerySection(6, "列表状态", "列表为空时用居中加载；已有内容时任何刷新都只用顶部下拉指示器，两者不同时出现。")
    StateFrame("首次加载（列表为空）") { ContentLoadingState(Modifier.fillMaxSize()) }
    StateFrame("空列表") { ContentEmptyState(Modifier.fillMaxSize()) }
    StateFrame("首次加载失败", height = 320.dp) { ContentErrorState(onRetry = {}, modifier = Modifier.fillMaxSize()) }
    StateFrame("已有内容时刷新：只显示顶部指示器", height = 280.dp) {
        val scrollState = rememberScrollState()
        ContentPullToRefreshBox(
            scrollableState = scrollState,
            isRefreshing = true, hasContent = true, onRefresh = {}, modifier = Modifier.fillMaxSize(),
        ) {
            Column(Modifier.verticalScroll(scrollState)) { FakeRows(4) }
        }
    }
    StateFrame("加载更多", height = 280.dp) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { FakeRows(3) }
            ContentLoadingState(compact = true)
        }
    }
    StateFrame("加载更多失败", height = 300.dp) {
        Column {
            Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { FakeRows(3) }
            ContentErrorState(
                onRetry = {},
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                compact = true,
            )
        }
    }
}

@Composable
private fun StateFrame(caption: String, height: Dp = 240.dp, content: @Composable BoxScope.() -> Unit) {
    GalleryCaption(caption)
    val shape = MaterialTheme.shapes.large
    Box(
        modifier = Modifier.fillMaxWidth().height(height)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clip(shape),
        content = content,
    )
}

@Composable
private fun FakeRows(count: Int) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        repeat(count) { index ->
            SegmentedListItem(
                onClick = {},
                shapes = ListItemDefaults.segmentedShapes(index, count),
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                leadingContent = { Icon(Icons.Rounded.Image, contentDescription = null) },
                supportingContent = { Text("示例说明") },
            ) { Text("示例条目 ${index + 1}") }
        }
    }
}

@Composable
private fun CardSamples() {
    GallerySection(
        7, "卡片与信息块",
        "两类容器：独立内容卡片是列表、网格或瀑布流里互不相连的单元，统一用标准 ElevatedCard；" +
            "分段信息块是同一对象的几段信息，用分段容器，始终纯平、不加阴影。",
    )
    GalleryCaption("作品卡（瀑布流/网格）：ElevatedCard 底色 surfaceContainerHigh + 默认 1dp，16dp 圆角，间距 8dp；窄图网格用默认 12dp；左侧封面模拟白底插画")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WorkCardSample(
            title = "示例作品 A",
            author = "示例作者",
            cover = MaterialTheme.colorScheme.surfaceContainerLowest,
            initialBookmarked = true,
            modifier = Modifier.weight(1f),
        )
        WorkCardSample(
            title = "示例作品 B",
            author = "示例作者",
            cover = MaterialTheme.colorScheme.surfaceContainerHighest,
            initialBookmarked = false,
            modifier = Modifier.weight(1f),
        )
    }
    GalleryCaption("小说卡片：封面按原图比例显示。右侧系列名可单独点按，作者、字数和日期同排，标签紧随其后。操作在卡底横排")
    var readLater by remember { mutableStateOf(false) }
    var bookmarked by remember { mutableStateOf(false) }
    NovelPreviewGrid(itemCount = 1) {
        NovelCard(
            title = "星图的另一页",
            coverUrl = "",
            onClick = {},
            author = "北天文台的观测员",
            wordCount = 1933,
            publicationDate = "2024-08-23",
            seriesTitle = "星图手记",
            onSeriesClick = {},
            tags = listOf(
                Tag("旅の記録", "旅行手记"), Tag("星空"), Tag("短編", "短篇"),
                Tag("観測日誌", "观测日志"), Tag("天文台"), Tag("冬の夜", "冬夜"),
            ),
            onViewMoreClick = {},
            trailingActions = {
                NovelReadLaterButtonContent(isAdded = readLater, onClick = { readLater = !readLater })
                NovelBookmarkAction(
                    isBookmarked = bookmarked,
                    isPrivate = false,
                    count = if (bookmarked) 878 else 877,
                    onClick = { bookmarked = !bookmarked },
                    onLongClick = {},
                )
            },
        )
    }
    GalleryCaption("用户卡片（用户列表/推荐）：同一种 ElevatedCard")
    var followed by remember { mutableStateOf(false) }
    UserPreviewCard(
        userName = "示例用户",
        userAvatar = "",
        isFollowed = followed,
        onClick = {},
        onFollowClick = { followed = !followed },
        subtitle = "@example",
        thumbnailCount = 3,
        thumbnail = { _, modifier -> Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) },
    )
    GalleryCaption(
        "关注按钮 FollowButton：未关注用实心 Button（primary），已关注用 OutlinedButton。" +
            "与追更按钮共用 BinaryActionButton。两态同高同宽，请求中图标换成加载指示器并禁用。" +
            "三行依次在页面背景、分段卡片（groupContainer）和底部面板（surfaceContainerLow）上",
    )
    FollowButtonSamples()
    GalleryCaption(
        "追更按钮 SeriesWatchButton：与关注按钮共用 BinaryActionButton，未追更用实心 Button（primary），" +
            "已追更用 OutlinedButton。系列页在分段卡片（groupContainer）里整宽显示",
    )
    SeriesWatchButtonSamples()
    GalleryCaption("分段信息块（详情页/设置）：groupContainer 分段，2dp 间隙、外大内小圆角，无阴影")
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        InfoGroup(index = 0, count = 2) {
            Text("中秋月饼你站哪一派？", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MetaPill(
                    text = "2026-09-15",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    tabular = true,
                )
                MetaPill(
                    text = "12,345",
                    leadingIcon = Icons.Rounded.Visibility,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                MetaPill(
                    text = "2,048",
                    leadingIcon = Icons.Rounded.Favorite,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        InfoGroup(index = 1, count = 2, onClick = {}) {
            Text("评论", style = MaterialTheme.typography.titleSmall)
            Text(
                "查看 128 条评论",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FollowButtonSamples() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FollowButtonSampleRow()
        Surface(color = MaterialTheme.colorScheme.groupContainer, shape = MaterialTheme.shapes.large) {
            FollowButtonSampleRow(Modifier.padding(16.dp))
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
            FollowButtonSampleRow(Modifier.padding(16.dp))
        }
    }
}

@Composable
private fun SeriesWatchButtonSamples() {
    Surface(color = MaterialTheme.colorScheme.groupContainer, shape = MaterialTheme.shapes.large) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SeriesWatchButton(
                isWatching = false,
                onClick = {},
                modifier = Modifier.fillMaxWidth(),
            )
            SeriesWatchButton(
                isWatching = true,
                onClick = {},
                modifier = Modifier.fillMaxWidth(),
            )
            SeriesWatchButton(
                isWatching = false,
                onClick = {},
                modifier = Modifier.fillMaxWidth(),
                isUpdating = true,
            )
        }
    }
}

@Composable
private fun FollowButtonSampleRow(modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        FollowButton(isFollowing = false, onClick = {})
        FollowButton(isFollowing = true, onClick = {})
        FollowButton(isFollowing = false, onClick = {}, isUpdating = true)
    }
}

/** 作品卡样例：与带标题的 IllustItem 同一结构，封面用纯色块代替图片。 */
@Composable
private fun WorkCardSample(
    title: String,
    author: String,
    cover: Color,
    initialBookmarked: Boolean,
    modifier: Modifier = Modifier,
) {
    var bookmarked by remember { mutableStateOf(initialBookmarked) }
    ElevatedCard(modifier = modifier, shape = MaterialTheme.shapes.large, colors = workCardColors()) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.8f).background(cover))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    author,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = { bookmarked = !bookmarked },
                shapes = IconButtonDefaults.shapes(),
            ) {
                BookmarkIcon(isBookmarked = bookmarked, isPrivate = false, iconSize = 20.dp)
            }
        }
    }
}

@Composable
private fun PopupSamples() {
    GallerySection(
        8, "弹出层",
        "菜单统一用 DropdownMenuPopup + DropdownMenuGroup：单选用 SelectableDropdownMenuItem，多选用 CheckableDropdownMenuItem，纯操作用 DropdownMenuItem；常规与危险操作分成两组。" +
            "底部面板里的分段行用 surfaceContainerHigh；单选面板点按即选中并收起，只有多选或复杂筛选面板在底部保留确认按钮。",
    )
    var showDialog by remember { mutableStateOf(false) }
    var showChoiceSheet by remember { mutableStateOf(false) }
    var showMultiSheet by remember { mutableStateOf(false) }
    var restrict by remember { mutableStateOf(0) }
    var showMenu by remember { mutableStateOf(false) }
    var showGroupedMenu by remember { mutableStateOf(false) }
    var showCheckMenu by remember { mutableStateOf(false) }
    var menuChoice by remember { mutableStateOf(0) }
    var visibleFields by remember { mutableStateOf(setOf("标题", "作者")) }
    val spacing = Arrangement.spacedBy(8.dp)
    FlowRow(horizontalArrangement = spacing, verticalArrangement = spacing) {
        OutlinedButton(onClick = { showDialog = true }, shapes = ButtonDefaults.shapes()) { Text("对话框") }
        OutlinedButton(onClick = { showChoiceSheet = true }, shapes = ButtonDefaults.shapes()) { Text("单选面板") }
        OutlinedButton(onClick = { showMultiSheet = true }, shapes = ButtonDefaults.shapes()) { Text("多选面板") }
        Box {
            OutlinedButton(onClick = { showMenu = true }, shapes = ButtonDefaults.shapes()) { Text("单选菜单") }
            DropdownMenuPopup(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                    themeChoices.forEachIndexed { index, label ->
                        SelectableDropdownMenuItem(
                            selected = menuChoice == index,
                            onClick = {
                                menuChoice = index
                                showMenu = false
                            },
                            text = { Text(label) },
                            shapes = MenuDefaults.itemShape(index, themeChoices.size),
                            trailingContent = menuCheckMark(menuChoice == index),
                        )
                    }
                }
            }
        }
        Box {
            OutlinedButton(onClick = { showGroupedMenu = true }, shapes = ButtonDefaults.shapes()) { Text("分组菜单") }
            val actions = listOf(
                "复制链接" to Icons.Rounded.ContentCopy,
                "分享" to Icons.Rounded.Share,
                "在浏览器中打开" to Icons.Rounded.OpenInNew,
            )
            DropdownMenuPopup(expanded = showGroupedMenu, onDismissRequest = { showGroupedMenu = false }) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 2)) {
                    actions.forEachIndexed { index, [label, icon] ->
                        DropdownMenuItem(
                            onClick = { showGroupedMenu = false },
                            text = { Text(label) },
                            shape = MenuDefaults.itemShape(index, actions.size).shape,
                            leadingIcon = { Icon(icon, contentDescription = null) },
                        )
                    }
                }
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, 2)) {
                    DropdownMenuItem(
                        onClick = { showGroupedMenu = false },
                        text = { Text("屏蔽此作者") },
                        shape = MenuDefaults.itemShape(0, 1).shape,
                        leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                    )
                }
            }
        }
        Box {
            OutlinedButton(onClick = { showCheckMenu = true }, shapes = ButtonDefaults.shapes()) { Text("多选菜单") }
            val fields = listOf("标题", "作者", "收藏数")
            DropdownMenuPopup(expanded = showCheckMenu, onDismissRequest = { showCheckMenu = false }) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                    fields.forEachIndexed { index, label ->
                        CheckableDropdownMenuItem(
                            checked = label in visibleFields,
                            onCheckedChange = { checked ->
                                visibleFields = if (checked) visibleFields + label else visibleFields - label
                            },
                            text = { Text(label) },
                            shapes = MenuDefaults.itemShape(index, fields.size),
                            trailingContent = menuCheckMark(label in visibleFields),
                        )
                    }
                }
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("清除缓存") },
            text = { Text("将删除已缓存的图片，不影响收藏与下载。") },
            confirmButton = {
                TextButton(
                    onClick = { showDialog = false },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) { Text("清除") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDialog = false },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) { Text("取消") }
            },
        )
    }
    if (showChoiceSheet) {
        ChoiceSheetSample(selected = restrict, onSelect = { restrict = it }, onDismiss = { showChoiceSheet = false })
    }
    if (showMultiSheet) MultiSheetSample(onDismiss = { showMultiSheet = false })
}

/** 面板内分段行的底色：面板本身是 surfaceContainerLow，行要高一档才分得开。 */
@Composable
private fun sheetSegmentColors() =
    ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)

/**
 * 面板内容：标题、分段行和可选的底部按钮。
 *
 * ModalBottomSheet 默认的 contentWindowInsets 已经留出导航栏，内容区底部只再加 16dp。
 */
@Composable
private fun SheetContent(
    title: String,
    rows: @Composable ColumnScope.() -> Unit,
    bottom: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        val optionsModifier = if (bottom == null) {
            Modifier
        } else {
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
        }
        Column(optionsModifier) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap), content = rows)
        }
        if (bottom != null) {
            Spacer(Modifier.height(24.dp))
            bottom()
        }
    }
}

/** 单选面板：点按即选中并收起，不设确认按钮。 */
@Composable
private fun ChoiceSheetSample(selected: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    val options = listOf(
        "公开收藏" to Icons.Rounded.Language,
        "非公开收藏" to Icons.Rounded.Lock,
    )
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        SheetContent(
            title = "收藏方式",
            rows = {
                options.forEachIndexed { index, [label, icon] ->
                    SegmentedListItem(
                        selected = selected == index,
                        onClick = {
                            onSelect(index)
                            scope.launch { sheetState.hide() }.invokeOnCompletion {
                                if (!sheetState.isVisible) onDismiss()
                            }
                        },
                        shapes = ListItemDefaults.segmentedShapes(index, options.size),
                        colors = sheetSegmentColors(),
                        leadingContent = { Icon(icon, contentDescription = null) },
                        trailingContent = menuCheckMark(selected == index),
                    ) { Text(label) }
                }
            },
        )
    }
}

/** 多选面板：勾选多项后用底部按钮统一确认。 */
@Composable
private fun MultiSheetSample(onDismiss: () -> Unit) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        MultiChoiceSheetContent {
            scope.launch { sheetState.hide() }.invokeOnCompletion {
                if (!sheetState.isVisible) onDismiss()
            }
        }
    }
}

@Composable
internal fun MultiChoiceSheetContent(onSave: () -> Unit) {
    val tags = listOf("原创", "风景", "猫", "水彩")
    var checked by remember { mutableStateOf(setOf("原创", "水彩")) }
    SheetContent(
        title = "收藏标签",
        rows = {
            tags.forEachIndexed { index, tag ->
                val isChecked = tag in checked
                SegmentedListItem(
                    checked = isChecked,
                    onCheckedChange = { checked = if (it) checked + tag else checked - tag },
                    shapes = ListItemDefaults.segmentedShapes(index, tags.size),
                    colors = sheetSegmentColors(),
                    leadingContent = { Icon(Icons.Rounded.Tag, contentDescription = null) },
                    trailingContent = { Checkbox(checked = isChecked, onCheckedChange = null) },
                ) { Text(tag) }
            }
        },
        bottom = {
            Button(
                onClick = onSave,
                modifier = Modifier.fillMaxWidth(),
                shapes = ButtonDefaults.shapes(),
            ) { Text("保存") }
        },
    )
}

@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import bot.charlies.androiddesign.preview.kit.*
import kotlin.math.roundToInt

// ───────────────────────── 示例数据 ─────────────────────────

private data class Work(
    val title: String, val author: String, val asset: String, val ratio: Float,
    val pages: Int = 1, val saved: Boolean = false, val ai: Boolean = false,
)

/** 首页第一张、详情页展示的同一件三页作品。 */
private val hero = Work("夏日车站", "青柳ミナト", "tram", 986f / 1480f, pages = 3)
private val heroPages = listOf("tram" to 986f / 1480f, "valley" to 1.5f, "garden" to 1f)

private val feed = listOf(
    hero,
    Work("海边的温室", "Lumi", "garden", 1f, saved = true),
    Work("深海水母", "凪川", "jelly", 1.5f, ai = true),
    Work("雨夜·樱花街", "灯里", "rain", 0.75f, saved = true),
    Work("秋日高架桥", "山野 遥", "valley", 1.5f, pages = 2),
    Work("水母之梦", "凪川", "jelly", 0.8f, pages = 4),
    Work("等待下一班车", "青柳ミナト", "tram", 1f),
    Work("霓虹雨巷", "灯里", "rain", 1.25f, saved = true),
    Work("山谷的秋天", "林野", "valley", 0.75f),
    Work("午后花园", "麦穗", "garden", 0.8f),
)
private val related = listOf(feed[3], feed[2], feed[9], feed[4], feed[7], feed[1], feed[5], feed[8])

private val heroTags = listOf(
    "オリジナル" to "原创", "風景" to "风景", "女の子" to "女孩子", "夏" to "夏天", "電車" to "电车",
)
private val authorWorks = listOf("rain", "jelly", "garden", "valley", "tram")
private const val CAPTION = "七月的午后，等一班慢悠悠的电车。风把站牌吹得轻轻作响，远处的山谷正一点点变成金色。系列第 3 话。"

private val destinations = listOf(
    "首页" to "home", "排行" to "leaderboard", "最新" to "auto_awesome", "搜索" to "search", "我的" to "person",
)

// ───────────────────────── 看板 ─────────────────────────

val preview = designBoard(name = "PiPixiv · M3 Expressive", seed = 0xFF00B4FFL, variant = PaletteVariant.TonalSpot) {
    direction("定稿") {
        screen("home") { Home() }
        screen("detail") { Detail(toInfo = false) }
        screen("info") { Detail(toInfo = true) }
        screen("settings") { AppearanceSettings() }
        screen("display") { AppearanceSettings(toDisplay = true) }
    }
}

/**
 * 分组底色：surfaceContainerLow，比页面底色只高半级、无阴影。
 * 只用来归组（设置、我的、详情信息区），不和瀑布流作品卡片（surfaceContainerHigh）抢层级。
 */
@Composable
private fun groupColor(): Color = MaterialTheme.colorScheme.surfaceContainerLow

// ───────────────────────── 基础件 ─────────────────────────

@Composable
private fun art(asset: String) = designPainter("assets/pipixiv-exploration/$asset.jpg")

@Composable
private fun codeFont() = remember { bundledFontFamily(BundledFont.GoogleSansCode, weight = 500) }

/** 让整页宽的作品画面越过列表左右内边距，贴满屏幕。 */
private fun Modifier.bleed(edge: Dp) = layout { measurable, constraints ->
    val inset = edge.roundToPx()
    val width = constraints.maxWidth + inset * 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-inset, 0) }
}

/** 作品角标：页数、AI 合成一枚小胶囊，压在缩略图左上角。 */
@Composable
private fun WorkBadges(w: Work, modifier: Modifier = Modifier) {
    if (w.pages <= 1 && !w.ai) return
    Surface(modifier, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(
            Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (w.pages > 1) {
                SymbolIcon("filter_none", "${w.pages} 页", size = 12.dp)
                Text("${w.pages}", style = MaterialTheme.typography.labelSmall, fontFamily = codeFont())
            }
            if (w.ai) Text("AI", style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun Heart(saved: Boolean) = SymbolIcon(
    "favorite", if (saved) "取消收藏" else "收藏", filled = saved, size = 20.dp,
    tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMediumEmphasized,
)

// ───────────────────────── 作品卡片（首页与相关作品共用） ─────────────────────────

/**
 * 瀑布流卡片：surfaceContainerHigh + 1dp 阴影，比页面底色深一级，用来把一件件作品分开。
 * 圆角取 shapes.medium（12dp），图片按原画幅显示，标题与作者放在图片下方，不压在画面上。
 */
@Composable
private fun FeedCard(w: Work, modifier: Modifier = Modifier) {
    Surface(
        onClick = {}, modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 1.dp,
    ) {
        Column {
            Box {
                Image(
                    art(w.asset), w.title, Modifier.fillMaxWidth().aspectRatio(w.ratio),
                    contentScale = ContentScale.Crop,
                )
                WorkBadges(w, Modifier.align(Alignment.TopStart).padding(8.dp))
            }
            Row(
                Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(w.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text(
                        w.author, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = {}) { Heart(w.saved) }
            }
        }
    }
}

// ───────────────────────── 首页 ─────────────────────────

@Composable
private fun Home() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            val edge = if (wide) 24.dp else 16.dp
            val gap = if (wide) 12.dp else 8.dp
            Row(Modifier.fillMaxSize()) {
                if (wide) NavRail()
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        Column(Modifier.fillMaxSize()) {
                            HomeTopBar()
                            FeedTabs(wide)
                            // 与现有「自动」列数一致：Adaptive(150dp)，手机约 2 列，宽度增加时列数随之增加。
                            LazyVerticalStaggeredGrid(
                                columns = StaggeredGridCells.Adaptive(150.dp),
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                contentPadding = PaddingValues(start = edge, end = edge, top = 8.dp, bottom = 24.dp),
                                horizontalArrangement = Arrangement.spacedBy(gap),
                                verticalItemSpacing = gap,
                            ) { items(feed + feed + feed) { FeedCard(it) } }
                        }
                        MainFabs(Modifier.align(Alignment.BottomEnd).padding(16.dp))
                    }
                    // 未开启液态玻璃导航：标准导航栏贴底。
                    if (!wide) DockedNav()
                }
            }
        }
    }
}

/**
 * Main 四个页面共用的右下角按钮组（沿用现状）：
 * 回到顶部（secondaryContainer，滚动后出现）在上，插画 / 小说切换主 FAB（primaryContainer）在下，间距 12dp。
 */
@Composable
private fun MainFabs(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        FloatingActionButton(
            onClick = {},
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) { SymbolIcon("arrow_upward", "回到顶部") }
        FloatingActionButton(onClick = {}) { SymbolIcon("book", "切换到小说") }
    }
}

/** 顶栏沿用现状：标题 + 推荐用户。刷新按钮去掉，下拉刷新仍可用。 */
@Composable
private fun HomeTopBar() {
    TopAppBar(
        title = { Text("PiPixiv") },
        actions = {
            IconButton(onClick = {}, shapes = IconButtonDefaults.shapes()) { SymbolIcon("person_search", "推荐用户") }
        },
    )
}

/** 插画 / 漫画是同级内容源：Tab。宽屏靠左、限宽，不拉满整行。 */
@Composable
private fun FeedTabs(wide: Boolean) {
    PrimaryTabRow(
        selectedTabIndex = 0, divider = {},
        modifier = if (wide) Modifier.padding(start = 8.dp).widthIn(max = 240.dp) else Modifier,
    ) {
        listOf("插画", "漫画").forEachIndexed { i, t -> Tab(selected = i == 0, onClick = {}, text = { Text(t) }) }
    }
}

/** 未开启液态玻璃导航时的标准导航栏：贴底，不做悬浮胶囊。液态玻璃开启时沿用现有的悬浮玻璃导航。 */
@Composable
private fun DockedNav() {
    ShortNavigationBar {
        destinations.forEachIndexed { i, (label, icon) ->
            ShortNavigationBarItem(
                selected = i == 0, onClick = {},
                icon = { SymbolIcon(icon, null, filled = i == 0) }, label = { Text(label) },
            )
        }
    }
}

@Composable
private fun NavRail() {
    WideNavigationRail(
        state = rememberWideNavigationRailState(),
        colors = WideNavigationRailDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        destinations.forEachIndexed { i, (label, icon) ->
            WideNavigationRailItem(
                railExpanded = false, selected = i == 0, onClick = {},
                icon = { SymbolIcon(icon, null, filled = i == 0) }, label = { Text(label) },
            )
        }
    }
}

// ───────────────────────── 作品详情 ─────────────────────────

/**
 * 详情：作品画面全宽、无圆角、页与页之间无缝；顶栏与操作条浮在画面上，不操作时自动隐藏。
 * 画面之后是信息区：标题区平铺在底色上，作者与评论用分组，最后接首页同款瀑布流。
 * 840dp 起左右分栏：左侧只放画面，右侧放信息与相关作品。
 */
@Composable
private fun Detail(toInfo: Boolean) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= 840.dp) {
                val pane = (maxWidth * 0.34f).coerceIn(400.dp, 480.dp)
                Row(Modifier.fillMaxSize()) {
                    // 宽屏每页按视口完整显示：竖图按高、横图按宽，居中且不裁切。
                    BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                        val list = rememberLazyListState()
                        val paneW = maxWidth
                        val paneH = maxHeight
                        LazyColumn(
                            Modifier.fillMaxSize(), state = list,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            itemsIndexed(heroPages) { i, (asset, ratio) ->
                                val w = minOf(paneW, paneH * ratio)
                                PageImage(asset, ratio, i, Modifier.width(w))
                            }
                        }
                        DetailTopBar(page = listPage(list))
                    }
                    // 操作条和窄屏一样悬浮在信息栏底部，不占布局高度；列表底部留出它的高度，滚到底时内容不被遮住。
                    Box(Modifier.width(pane).fillMaxHeight()) {
                        DetailFeed(
                            state = rememberLazyStaggeredGridState(), edge = 24.dp, gap = 12.dp, showPages = false,
                        )
                        ArtworkActions(Modifier.align(Alignment.BottomCenter))
                    }
                }
            } else {
                val medium = maxWidth >= 600.dp
                val edge = if (medium) 24.dp else 16.dp
                val heights = heroPages.map { maxWidth / it.second }
                val state = rememberInfoState(toInfo, heights.fold(0.dp) { a, h -> a + h })
                Box(Modifier.fillMaxSize()) {
                    DetailFeed(state = state, edge = edge, gap = if (medium) 12.dp else 8.dp, showPages = true)
                    DetailTopBar(page = gridPage(state, heights))
                    ArtworkActions(Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }
}

@Composable
private fun PageImage(asset: String, ratio: Float, index: Int, modifier: Modifier = Modifier) {
    Image(
        art(asset), "第 ${index + 1} 页", modifier.fillMaxWidth().aspectRatio(ratio),
        contentScale = ContentScale.Crop,
    )
}

/** 画面、信息区与相关作品同在一个瀑布流里：画面与信息占满整行，相关作品与首页一样按 Adaptive(150dp) 排列。 */
@Composable
private fun DetailFeed(
    state: LazyStaggeredGridState, edge: Dp, gap: Dp, showPages: Boolean, bottom: Dp = 104.dp,
) {
    val full = StaggeredGridItemSpan.FullLine
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(start = edge, end = edge, bottom = bottom),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalItemSpacing = gap,
    ) {
        if (showPages) {
            item(span = full) {
                Column(Modifier.bleed(edge)) {
                    heroPages.forEachIndexed { i, (asset, ratio) -> PageImage(asset, ratio, i) }
                }
            }
        }
        // 信息区随内容列铺满，不另设宽度上限。
        val info = Modifier.fillMaxWidth()
        item(span = full) { TitleBlock(info.padding(top = if (showPages) 16.dp else 24.dp)) }
        item(span = full) { AuthorGroup(info.padding(top = 8.dp)) }
        item(span = full) { CommentsEntry(info) }
        item(span = full) { SectionTitle("相关作品", Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp)) }
        items(related) { FeedCard(it) }
    }
}

/** 标题区直接落在底色上：标题、数据、简介、标签。 */
@Composable
private fun TitleBlock(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(hero.title, style = MaterialTheme.typography.headlineSmallEmphasized)
        FlexBox(config = { wrap(FlexWrap.Wrap); gap(row = 8.dp, column = 16.dp) }) {
            Stat("visibility", "12,480", "浏览")
            Stat("favorite", "2,315", "收藏数")
            Stat("schedule", "2026-08-14 20:30", "发布时间")
        }
        Text(CAPTION, style = MaterialTheme.typography.bodyMedium)
        FlexBox(config = { wrap(FlexWrap.Wrap); gap(row = 0.dp, column = 8.dp) }) {
            heroTags.forEach { TagToken(it) }
        }
    }
}

@Composable
private fun Stat(icon: String, value: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        SymbolIcon(icon, label, size = 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value, style = MaterialTheme.typography.labelLarge, fontFamily = codeFont(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 标签：不可选的内容标记。8dp 圆角的实底小块，无描边、无勾选。
 * 和 FilterChip（描边 + 选中打勾）、ToggleButton 组（连接式、单选）在外形上分开。
 */
@Composable
private fun TagToken(tag: Pair<String, String>) {
    Surface(onClick = {}, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.heightIn(min = 32.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("#${tag.first}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(tag.second, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 作者分组：作者行 + 其他作品，分段列表（外侧 16dp，内侧 4dp）。 */
@Composable
private fun AuthorGroup(modifier: Modifier = Modifier) {
    val colors = ListItemDefaults.segmentedColors(containerColor = groupColor())
    Column(modifier, verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        SegmentedListItem(
            onClick = {},
            shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
            colors = colors,
            leadingContent = {
                Image(art("valley"), null, Modifier.size(40.dp).clip(CircleShape), contentScale = ContentScale.Crop)
            },
            supportingContent = { Text("ID 1234567", fontFamily = codeFont()) },
            trailingContent = { FilledTonalButton(onClick = {}) { Text("关注") } },
        ) { Text(hero.author) }
        SegmentedListItem(
            onClick = {},
            shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
            colors = colors,
            supportingContent = {
                // Adaptive：按最小 96dp 算出这一行放几张，再用 weight 平分剩余宽度，各宽度下缩略图大小接近。
                BoxWithConstraints(Modifier.padding(top = 8.dp).fillMaxWidth()) {
                    val gap = 8.dp
                    val count = ((maxWidth + gap) / (96.dp + gap)).toInt().coerceAtLeast(1)
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        repeat(count) { i ->
                            Image(
                                art(authorWorks[i % authorWorks.size]), "作者作品",
                                Modifier.weight(1f).aspectRatio(1f).clip(MaterialTheme.shapes.small),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                }
            },
        ) { Text("其他作品") }
    }
}

@Composable
private fun CommentsEntry(modifier: Modifier = Modifier) {
    SegmentedListItem(
        onClick = {},
        modifier = modifier,
        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
        colors = ListItemDefaults.segmentedColors(containerColor = groupColor()),
        leadingContent = { SymbolIcon("chat_bubble", null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        trailingContent = {
            Text("128", style = MaterialTheme.typography.labelLarge, fontFamily = codeFont())
        },
    ) { Text("查看评论") }
}

/** 顶栏浮在画面上：返回 · 首页 · 页码 · 更多。不操作数秒后与操作条一起隐藏。 */
@Composable
private fun DetailTopBar(page: Int, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(64.dp).padding(horizontal = 8.dp)) {
        Row(Modifier.align(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BarButton("arrow_back", "返回")
            BarButton("home", "回到首页")
        }
        Surface(
            Modifier.align(Alignment.Center), shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Text(
                "$page / ${heroPages.size}", Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge, fontFamily = codeFont(),
            )
        }
        BarButton("more_vert", "更多", Modifier.align(Alignment.CenterEnd))
    }
}

@Composable
private fun BarButton(icon: String, desc: String, modifier: Modifier = Modifier) {
    FilledTonalIconButton(
        onClick = {}, modifier,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) { SymbolIcon(icon, desc) }
}

/** 操作层级：收藏是全页唯一的 primary 实底 FAB；下载、分享是工具条里的普通图标按钮。 */
@Composable
private fun ArtworkActions(modifier: Modifier = Modifier) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier.padding(bottom = 16.dp),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {}, modifier = Modifier.testTag("ad:primary"),
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { SymbolIcon("favorite", "收藏") }
        },
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
    ) {
        IconButton(onClick = {}) { SymbolIcon("download", "下载") }
        IconButton(onClick = {}) { SymbolIcon("share", "分享") }
    }
}

/** "info" 画面：滚到最后一页底部，只露出 200dp 画面，用来展示信息区。 */
@Composable
private fun rememberInfoState(toInfo: Boolean, pagesHeight: Dp): LazyStaggeredGridState {
    val offset = with(LocalDensity.current) { (pagesHeight - 200.dp).coerceAtLeast(0.dp).roundToPx() }
    return rememberLazyStaggeredGridState(
        initialFirstVisibleItemIndex = 0,
        initialFirstVisibleItemScrollOffset = if (toInfo) offset else 0,
    )
}

@Composable
private fun gridPage(state: LazyStaggeredGridState, heights: List<Dp>): Int {
    val density = LocalDensity.current
    val starts = remember(heights) {
        with(density) { heights.runningFold(0f) { acc, h -> acc + h.toPx() } }
    }
    val page by remember(state, starts) {
        derivedStateOf {
            if (state.firstVisibleItemIndex > 0) heroPages.size
            else (starts.indexOfLast { it <= state.firstVisibleItemScrollOffset } + 1).coerceIn(1, heroPages.size)
        }
    }
    return page
}

@Composable
private fun listPage(state: LazyListState): Int {
    val page by remember(state) { derivedStateOf { minOf(state.firstVisibleItemIndex, heroPages.lastIndex) + 1 } }
    return page
}

// ───────────────────────── 设置（沿用现有外观页） ─────────────────────────

/**
 * 外观页按现状保留：小顶栏、样机卡片、色板、两组连接按钮和「显示」开关行。
 * 唯一改动：「显示」下两行开关的底色由作品卡片的 surfaceContainerHigh 改为 groupColor()。
 * 宽屏规则同现有实现：右栏放得下 320dp 时双栏，否则单栏、样机卡片高 468dp。
 */
@Composable
private fun AppearanceSettings(toDisplay: Boolean = false) {
    // toDisplay：滚到页底，展示「显示」两行开关的新底色。
    val scroll = rememberScrollState(if (toDisplay) Int.MAX_VALUE else 0)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize()) {
            TopAppBar(
                title = { Text("外观") },
                navigationIcon = {
                    IconButton(onClick = {}, shapes = IconButtonDefaults.shapes()) { SymbolIcon("arrow_back", "返回") }
                },
            )
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val side = (maxWidth - 24.dp * 3 - 200.dp).coerceAtMost(400.dp)
                if (side >= 320.dp) {
                    Row(
                        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(24.dp),
                    ) {
                        PreviewCard(wide = true, Modifier.weight(1f).fillMaxHeight())
                        Column(Modifier.width(side).verticalScroll(scroll).padding(bottom = 16.dp)) {
                            AppearanceOptions()
                        }
                    }
                } else {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(scroll)
                            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    ) {
                        PreviewCard(wide = false, Modifier.fillMaxWidth().height(468.dp))
                        AppearanceOptions()
                    }
                }
            }
        }
    }
}

/** 样机卡片：展示容器，28dp + surfaceContainerHigh，与现有实现一致。看板只能生成当前配色，故只画一台样机。 */
@Composable
private fun PreviewCard(wide: Boolean, modifier: Modifier = Modifier) {
    Surface(modifier, color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.extraLarge) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(if (wide) 16.dp else 24.dp), contentAlignment = Alignment.Center) {
            val width = minOf(maxWidth, minOf(maxHeight, 640.dp) / 2)
            PhoneMockup(Modifier.size(width, width * 2))
        }
    }
}

@Composable
private fun PhoneMockup(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier.semantics { contentDescription = "外观预览" },
        shape = RoundedCornerShape(24.dp), color = colors.surface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Box(Modifier.scaledPhoneCanvas()) {
            Box(Modifier.fillMaxSize().clipToBounds()) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().height(64.dp).padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Bar(60.dp, 18.dp)
                        Spacer(Modifier.weight(1f))
                        listOf("person_search", "refresh").forEach {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                SymbolIcon(it, null, tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(48.dp)) {
                        HorizontalDivider(Modifier.align(Alignment.BottomCenter))
                        Row(Modifier.fillMaxSize()) {
                            repeat(2) { i ->
                                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                    Bar(36.dp, 12.dp, if (i == 0) colors.primary else colors.onSurfaceVariant)
                                    if (i == 0) Spacer(
                                        Modifier.align(Alignment.BottomCenter).size(36.dp, 3.dp).background(colors.primary, CircleShape),
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val heights = listOf(180.dp, 240.dp, 200.dp, 160.dp, 220.dp, 260.dp)
                        repeat(2) { c ->
                            Column(
                                Modifier.weight(1f).wrapContentHeight(Alignment.Top, unbounded = true),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) { repeat(4) { r -> SkeletonCard(heights[(r * 2 + c) % heights.size]) } }
                        }
                    }
                }
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 92.dp)
                        .size(56.dp).background(colors.primaryContainer, MaterialTheme.shapes.large),
                    contentAlignment = Alignment.Center,
                ) { SymbolIcon("book", null, tint = colors.onPrimaryContainer) }
                Row(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                        .height(64.dp).background(colors.surfaceContainer, CircleShape).padding(horizontal = 6.dp),
                ) {
                    listOf("home", "leaderboard", "schedule", "search", "person").forEachIndexed { i, icon ->
                        val tint = if (i == 0) colors.onSecondaryContainer else colors.onSurfaceVariant
                        Column(
                            Modifier.weight(1f).fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                        ) {
                            Box(
                                Modifier.size(48.dp, 32.dp).then(
                                    if (i == 0) Modifier.background(colors.secondaryContainer, CircleShape) else Modifier,
                                ),
                                contentAlignment = Alignment.Center,
                            ) { SymbolIcon(icon, null, tint = tint) }
                            Spacer(Modifier.size(22.dp, 8.dp).background(tint, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkeletonCard(height: Dp) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh, shadowElevation = 1.dp) {
        Column {
            Spacer(Modifier.fillMaxWidth().height(height).background(colors.surfaceContainerHighest))
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 6.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Bar(64.dp, 10.dp); Bar(40.dp, 8.dp)
                }
                Spacer(Modifier.size(18.dp).background(colors.onSurfaceVariant, CircleShape))
            }
        }
    }
}

@Composable
private fun Bar(width: Dp, height: Dp, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Spacer(Modifier.size(width, height).background(color, CircleShape))

/** 固定 360×720 测量后整体缩放，与现有样机一致。 */
private fun Modifier.scaledPhoneCanvas() = layout { measurable, constraints ->
    val w = 360.dp.roundToPx(); val h = 720.dp.roundToPx()
    val child = measurable.measure(Constraints.fixed(w, h))
    val scale = minOf(constraints.maxWidth.toFloat() / w, constraints.maxHeight.toFloat() / h)
    layout((w * scale).roundToInt(), (h * scale).roundToInt()) {
        child.placeWithLayer(0, 0) { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }
    }
}

@Composable
private fun AppearanceOptions() {
    SettingSectionTitle("主题色")
    ThemeSwatches()
    SettingSectionTitle("配色风格")
    ConnectedChoices(listOf("柔和", "素雅", "原色"), selected = 0)
    SettingSectionTitle("深色模式")
    ConnectedChoices(listOf("跟随系统", "浅色", "深色"), selected = 0)
    SettingSectionTitle("显示")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SettingSwitchRow("brightness_medium", "纯黑背景", "深色模式下使用纯黑，适合 OLED 屏幕", checked = false)
        SettingSwitchRow("blur_on", "液态玻璃导航", "关闭后使用标准底部导航栏。", checked = true)
    }
}

@Composable
private fun SettingSectionTitle(text: String) = Text(
    text, Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
)

/**
 * 主题色色板：56dp 三分圆盘，选中项变为 Cookie9Sided 并加勾。
 * 实际页面每个圆盘用对应种子生成的配色；看板只能取当前配色的不同角色示意。
 */
@Composable
private fun ThemeSwatches() {
    val c = MaterialTheme.colorScheme
    val swatches = listOf(
        Triple("壁纸", "wallpaper", listOf(c.secondary, c.tertiaryContainer, c.primary)),
        Triple("默认", null, listOf(c.inversePrimary, c.secondaryContainer, c.tertiary)),
        Triple("天青", "check", listOf(c.primary, c.secondaryContainer, c.tertiary)),
        Triple("靛蓝", null, listOf(c.secondary, c.primaryContainer, c.tertiary)),
        Triple("藤紫", null, listOf(c.tertiary, c.tertiaryContainer, c.secondary)),
        Triple("樱粉", null, listOf(c.tertiary, c.secondaryContainer, c.primary)),
        Triple("珊瑚", null, listOf(c.onTertiaryContainer, c.tertiaryContainer, c.secondary)),
        Triple("琥珀", null, listOf(c.onSecondaryContainer, c.surfaceContainerHighest, c.tertiary)),
        Triple("抹茶", null, listOf(c.secondary, c.tertiaryContainer, c.primary)),
        Triple("青碧", null, listOf(c.onPrimaryContainer, c.primaryContainer, c.tertiary)),
        Triple("墨", null, listOf(c.outline, c.surfaceContainerHighest, c.onSurfaceVariant)),
        Triple("自定义", "add", null),
    )
    var current by remember { mutableIntStateOf(2) }
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val gap = 8.dp
        val limit = ((maxWidth + gap) / (64.dp + gap)).toInt().coerceIn(1, swatches.size)
        val rows = (swatches.size + limit - 1) / limit
        val columns = (swatches.size + rows - 1) / rows
        val cell = (maxWidth - gap * (columns - 1)) / columns
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            swatches.chunked(columns).forEachIndexed { r, line ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    line.forEachIndexed { i, (label, badge, roles) ->
                        val index = r * columns + i
                        Swatch(label, if (index == current) "check" else badge.takeIf { it != "check" }, roles,
                            selected = index == current, onClick = { current = index }, modifier = Modifier.width(cell))
                    }
                }
            }
        }
    }
}

@Composable
private fun Swatch(label: String, badge: String?, roles: List<Color>?, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.clip(MaterialTheme.shapes.medium).selectable(selected, role = Role.RadioButton, onClick = onClick)
            .padding(bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier.size(56.dp).clip(if (selected) MaterialShapes.Cookie9Sided.toShape() else CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (roles == null) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                }
            } else {
                Canvas(Modifier.fillMaxSize()) {
                    val half = Size(size.width / 2, size.height / 2)
                    drawRect(roles[0])
                    drawRect(roles[1], Offset(0f, half.height), half)
                    drawRect(roles[2], Offset(half.width, half.height), half)
                }
            }
            if (badge != null) {
                Box(Modifier.size(28.dp).background(colors.surfaceContainerLowest, CircleShape), contentAlignment = Alignment.Center) {
                    SymbolIcon(badge, null, size = 18.dp, tint = colors.onSurface)
                }
            }
        }
        Text(
            label, Modifier.fillMaxWidth().padding(horizontal = 8.dp), textAlign = TextAlign.Center,
            style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onSurface else colors.onSurfaceVariant,
        )
    }
}

/** 少量、需要并排对比的单选：连接式 ToggleButton 组（现有外观页的做法）。 */
@Composable
private fun ConnectedChoices(options: List<String>, selected: Int) {
    var current by remember { mutableIntStateOf(selected) }
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { i, label ->
            ToggleButton(
                checked = i == current, onCheckedChange = { current = i },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            ) { Text(label, textAlign = TextAlign.Center) }
        }
    }
}

/** 现有 SettingSwitchRow：16dp 圆角、行间 4dp、普通图标。唯一改动是底色用 groupColor()。 */
@Composable
private fun SettingSwitchRow(icon: String, title: String, summary: String, checked: Boolean) {
    var on by remember { mutableStateOf(checked) }
    ListItem(
        onClick = { on = !on },
        modifier = Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(on) },
        leadingContent = { SymbolIcon(icon, null) },
        supportingContent = { Text(summary) },
        trailingContent = { Switch(checked = on, onCheckedChange = null) },
        verticalAlignment = Alignment.CenterVertically,
        shapes = ListItemDefaults.shapes(shape = MaterialTheme.shapes.large),
        colors = ListItemDefaults.colors(containerColor = groupColor()),
    ) { Text(title) }
}

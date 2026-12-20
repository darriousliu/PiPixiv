package com.mrl.pixiv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalMainNavigationBottomInset
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.router.MainPage
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.isImeVisible
import com.mrl.pixiv.strings.home
import com.mrl.pixiv.strings.my
import com.mrl.pixiv.strings.new_artworks
import com.mrl.pixiv.strings.ranking
import com.mrl.pixiv.strings.search
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

internal val mainNavigationItems: List<Pair<MainPage, StringResource>> = listOf(
    MainPage.Home to RStrings.home,
    MainPage.Ranking to RStrings.ranking,
    MainPage.Latest to RStrings.new_artworks,
    MainPage.Search to RStrings.search,
    MainPage.Profile to RStrings.my,
)

internal val NavigationSuiteType.isBottomNavigation: Boolean
    get() = this == NavigationSuiteType.NavigationBar ||
            this == NavigationSuiteType.ShortNavigationBarCompact ||
            this == NavigationSuiteType.ShortNavigationBarMedium

@Composable
internal fun MainNavigationLayout(
    selectedPage: MainPage,
    hasNewVersion: Boolean,
    layoutType: NavigationSuiteType,
    useLiquidGlassNavigation: Boolean,
    onSelectPage: (MainPage) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val isBottomNavigation = layoutType.isBottomNavigation
    val showBottomNavigation = isBottomNavigation && !WindowInsets.isImeVisible
    val floatingNavigation = showBottomNavigation && useLiquidGlassNavigation
    val scaffoldType = when {
        !isBottomNavigation -> layoutType
        !showBottomNavigation || floatingNavigation -> NavigationSuiteType.None
        layoutType == NavigationSuiteType.ShortNavigationBarMedium -> layoutType
        else -> NavigationSuiteType.ShortNavigationBarCompact
    }
    val contentLayer = if (floatingNavigation && isRuntimeShaderSupported()) {
        rememberGraphicsLayer()
    } else null
    val backdrop = contentLayer?.let { layer -> rememberLayerBackdrop { drawLayer(layer) } }
    val explicitParentPane = LocalPaneLayoutInfo.current
    val parentPane = explicitParentPane ?: currentPaneLayoutInfo()
    val density = LocalDensity.current
    val contentPaneHolder = remember {
        MainContentPaneSizeHolder(
            initialParentPane = parentPane,
            initialHasExplicitParentPane = explicitParentPane != null,
            initialDensity = density,
            initialScaffoldType = scaffoldType,
        )
    }
    contentPaneHolder.update(
        nextParentPane = parentPane,
        nextHasExplicitParentPane = explicitParentPane != null,
        nextDensity = density,
        nextScaffoldType = scaffoldType,
    )
    // 扣除左侧导航栏或固定底栏占位，向五大主页面提供实际内容窗格尺寸并完整继承分栏角色与右栏详情栈。
    val contentPaneInfo = remember(parentPane, contentPaneHolder) {
        parentPane.withSizeProvider(contentPaneHolder::resolveSize)
    }
    // 在底栏与侧栏之间切换时保留子页面状态。
    NavigationSuiteScaffold(
        modifier = modifier.onSizeChanged(contentPaneHolder::updateHostSize),
        layoutType = scaffoldType,
        navigationSuiteItems = {
            mainNavigationItems.forEach { [page, title] ->
                item(
                    selected = selectedPage == page,
                    onClick = { onSelectPage(page) },
                    icon = { MainNavigationIcon(page, hasNewVersion) },
                    label = {
                        val style = LocalTextStyle.current
                        Text(
                            text = stringResource(title),
                            textAlign = TextAlign.Center,
                            style = if (scaffoldType.isBottomNavigation) {
                                style.copy(hyphens = Hyphens.Auto)
                            } else style,
                        )
                    },
                )
            }
        },
    ) {
        // 同一轮测量先取得玻璃底栏高度，再布局列表和浮层，避免首帧使用旧基线。
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = LocalContentColor.current,
            bottomBar = {
                if (floatingNavigation) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        FloatingGlassNavigationBar(
                            selectedPage = selectedPage,
                            hasNewVersion = hasNewVersion,
                            backdrop = backdrop,
                            onSelectPage = onSelectPage,
                            modifier = Modifier
                                .widthIn(max = 480.dp)
                                .fillMaxWidth(),
                        )
                    }
                }
            },
        ) { navigationPadding ->
            val baseline = when {
                floatingNavigation -> navigationPadding.calculateBottomPadding()
                scaffoldType.isBottomNavigation -> 0.dp
                else -> Dp.Unspecified
            }
            CompositionLocalProvider(
                LocalMainNavigationBottomInset provides baseline,
                LocalPaneLayoutInfo provides contentPaneInfo,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged(contentPaneHolder::updateContentSize)
                        .then(
                            if (backdrop != null) {
                                val recordingBackground = MaterialTheme.colorScheme.background.copy(alpha = 1f)
                                Modifier
                                    .layerBackdrop(backdrop)
                                    .drawWithContent {
                                        // Share one recording between the screen and glass sampling.
                                        // The Scaffold's background is outside this source, so record
                                        // an opaque base even when a page has no content to draw yet.
                                        contentLayer.record {
                                            drawRect(recordingBackground)
                                            this@drawWithContent.drawContent()
                                        }
                                        drawLayer(contentLayer)
                                    }
                                    .graphicsLayer()
                            } else Modifier
                        )
                ) {
                    content()
                }
            }
        }
    }
}

private fun NavigationSuiteType.estimatedHorizontalChromeWidth(): Dp = when (this) {
    NavigationSuiteType.WideNavigationRailCollapsed -> 96.dp
    NavigationSuiteType.NavigationRail -> 80.dp
    NavigationSuiteType.WideNavigationRailExpanded -> 220.dp
    NavigationSuiteType.NavigationDrawer -> 240.dp
    else -> 0.dp
}

private class MainContentPaneSizeHolder(
    initialParentPane: PaneLayoutInfo,
    initialHasExplicitParentPane: Boolean,
    initialDensity: Density,
    initialScaffoldType: NavigationSuiteType,
) {
    // 使用原始字段做变更比对，避免在组合或布局回调中发生先读后写引发反向写入重组。
    private var rawParentPane: PaneLayoutInfo = initialParentPane
    private var rawHasExplicitParentPane: Boolean = initialHasExplicitParentPane
    private var rawDensity: Density = initialDensity
    private var rawScaffoldType: NavigationSuiteType = initialScaffoldType
    private var rawHostSize: IntSize? = null
    private var rawContentSize: IntSize? = null
    private var rawChromeWidthPx: Int? = null
    private var rawChromeHeightPx: Int? = null

    private var parentPaneState by mutableStateOf(initialParentPane)
    private var hasExplicitParentPaneState by mutableStateOf(initialHasExplicitParentPane)
    private var densityState by mutableStateOf(initialDensity)
    private var estimatedChromeWidthState by mutableStateOf(initialScaffoldType.estimatedHorizontalChromeWidth())
    private var measuredContentSizeState by mutableStateOf<IntSize?>(null)
    private var measuredChromeWidthPxState by mutableStateOf<Int?>(null)
    private var measuredChromeHeightPxState by mutableStateOf<Int?>(null)

    fun update(
        nextParentPane: PaneLayoutInfo,
        nextHasExplicitParentPane: Boolean,
        nextDensity: Density,
        nextScaffoldType: NavigationSuiteType,
    ) {
        if (rawParentPane !== nextParentPane) {
            rawParentPane = nextParentPane
            parentPaneState = nextParentPane
        }
        if (rawHasExplicitParentPane != nextHasExplicitParentPane) {
            rawHasExplicitParentPane = nextHasExplicitParentPane
            hasExplicitParentPaneState = nextHasExplicitParentPane
        }
        if (rawDensity != nextDensity) {
            rawDensity = nextDensity
            densityState = nextDensity
        }
        if (rawScaffoldType != nextScaffoldType) {
            rawScaffoldType = nextScaffoldType
            estimatedChromeWidthState = nextScaffoldType.estimatedHorizontalChromeWidth()
            rawChromeWidthPx = null
            rawChromeHeightPx = null
            measuredChromeWidthPxState = null
            measuredChromeHeightPxState = null
        }
    }

    fun updateHostSize(size: IntSize) {
        if (size.width > 0 && size.height > 0 && rawHostSize != size) {
            rawHostSize = size
            recomputeChrome()
        }
    }

    fun updateContentSize(size: IntSize) {
        if (size.width > 0 && size.height > 0 && rawContentSize != size) {
            rawContentSize = size
            measuredContentSizeState = size
            recomputeChrome()
        }
    }

    private fun recomputeChrome() {
        val host = rawHostSize ?: return
        val content = rawContentSize ?: return
        val chromeWidth = (host.width - content.width).coerceAtLeast(0)
        val chromeHeight = (host.height - content.height).coerceAtLeast(0)
        if (rawChromeWidthPx != chromeWidth) {
            rawChromeWidthPx = chromeWidth
            measuredChromeWidthPxState = chromeWidth
        }
        if (rawChromeHeightPx != chromeHeight) {
            rawChromeHeightPx = chromeHeight
            measuredChromeHeightPxState = chromeHeight
        }
    }

    fun resolveSize(): DpSize {
        val density = densityState
        val parentSize = parentPaneState.size
        if (hasExplicitParentPaneState) {
            val chromeWidthDp = measuredChromeWidthPxState?.let { with(density) { it.toDp() } }
                ?: estimatedChromeWidthState
            val chromeHeightDp = measuredChromeHeightPxState?.let { with(density) { it.toDp() } }
                ?: 0.dp
            return DpSize(
                width = (parentSize.width - chromeWidthDp).coerceAtLeast(0.dp),
                height = (parentSize.height - chromeHeightDp).coerceAtLeast(0.dp),
            )
        }
        val measured = measuredContentSizeState
        return if (measured != null) {
            with(density) { DpSize(measured.width.toDp(), measured.height.toDp()) }
        } else {
            DpSize(
                width = (parentSize.width - estimatedChromeWidthState).coerceAtLeast(0.dp),
                height = parentSize.height,
            )
        }
    }
}

@Composable
internal fun MainNavigationIcon(
    page: MainPage,
    hasNewVersion: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    BadgedBox(
        modifier = modifier,
        badge = { if (page == MainPage.Profile && hasNewVersion) Badge() },
    ) {
        Icon(page.icon, contentDescription = null, modifier = Modifier.size(24.dp), tint = tint)
    }
}

package com.mrl.pixiv.wear

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.mrl.pixiv.wear.auth.PkceAuthManager
import com.mrl.pixiv.wear.ui.HomePagerScreen
import com.mrl.pixiv.wear.ui.category.CategoryScreen
import com.mrl.pixiv.wear.ui.detail.DetailScreen
import com.mrl.pixiv.wear.ui.home.HomeScreen
import com.mrl.pixiv.wear.ui.home.HomeViewModel
import com.mrl.pixiv.wear.ui.login.LoginScreen
import com.mrl.pixiv.wear.ui.login.LoginViewModel
import com.mrl.pixiv.wear.ui.search.SearchScreen
import com.mrl.pixiv.wear.ui.search.SearchViewModel
import com.mrl.pixiv.wear.ui.theme.PiPixivWearTheme
import kotlinx.coroutines.launch

/**
 * 应用唯一 Activity，承载 Compose 导航。
 *
 * 同时兼容两种情况：
 * 1. 浏览器能正常跳回 `pixiv://account/login`（Chrome 等）
 * 2. 浏览器拦截跳转，用户手动粘贴回调地址（Gecko / 三星浏览器）
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            PiPixivWearTheme {
                WearApp(onOpenUrl = ::openInBrowser)
            }
        }

        // 冷启动时可能直接由登录回调唤起。
        handleAuthCallback(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleAuthCallback(intent)
    }

    /** 用系统浏览器打开授权页。 */
    private fun openInBrowser(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            // 设备没有可用浏览器时给个明确反馈，避免点了没反应。
            android.widget.Toast.makeText(this, "未找到可用的浏览器", android.widget.Toast.LENGTH_SHORT)
                .show()
        }
    }

    /**
     * 处理浏览器直接回跳的场景。
     *
     * 成功后首页会因 token 变化自动刷新；失败时无需提示，
     * 用户仍可在登录页手动粘贴回调地址重试。
     */
    private fun handleAuthCallback(intent: Intent?) {
        val data = intent?.data ?: return
        if (!PkceAuthManager.isLoginCallback(data)) return

        val code = PkceAuthManager.parseCode(data.toString()) ?: return

        lifecycleScope.launch {
            val app = application as WearApplication
            // 先存下 pending code，再由登录页消费，避免两处重复调用。
            app.tokenStore.savePendingCallbackCode(code)
        }
    }
}

/**
 * 应用导航图：首页 → 登录 / 详情。
 *
 * 注意：这里必须使用 `androidx.wear.compose.navigation` 的 `composable` 扩展，
 * 它注册的是 `WearNavigator.Destination`；若误用 `androidx.navigation.compose.composable`，
 * 导航图与 Wear 导航器类型不匹配，页面内容将完全不渲染（表现为黑屏）。
 */
@Composable
private fun WearApp(
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val navController = rememberSwipeDismissableNavController()

    // 在导航图外部创建，保证从详情页返回时不会重建导致列表状态丢失。
    val homeViewModel: HomeViewModel = viewModel()

    SwipeDismissableNavHost(
        navController = navController,
        startDestination = "home",
        modifier = modifier,
    ) {
        composable("home") {
            HomePagerScreen(
                homeViewModel = homeViewModel,
                onIllustClick = { id -> navController.navigate("detail/$id") },
                onLoginClick = { navController.navigate("login") },
                onCategoryClick = { navController.navigate("category") },
            )
        }

        composable("category") {
            val uiState by homeViewModel.uiState.collectAsStateWithLifecycle()
            CategoryScreen(
                current = uiState.category,
                onSelect = { category ->
                    homeViewModel.selectCategory(category)
                    navController.popBackStack()
                },
                onSearchClick = {
                    navController.popBackStack()
                    navController.navigate("search")
                },
            )
        }

        composable(
            route = "search?word={word}",
            arguments = listOf(
                navArgument("word") {
                    type = NavType.StringType
                    defaultValue = ""
                    nullable = true
                },
            ),
        ) { entry ->
            // 关键词来自路由：从详情页标签跳转时自动带入并搜索。
            val word = entry.arguments?.getString("word").orEmpty()
            val searchViewModel: SearchViewModel = viewModel()
            androidx.compose.runtime.LaunchedEffect(word) {
                if (word.isNotEmpty()) {
                    searchViewModel.searchWith(word)
                }
            }
            SearchScreen(
                viewModel = searchViewModel,
                onIllustClick = { id -> navController.navigate("detail/$id") },
            )
        }

        composable("login") {
            val viewModel: LoginViewModel = viewModel()
            LoginScreen(
                viewModel = viewModel,
                onOpenUrl = onOpenUrl,
                onLoggedIn = {
                    // 登录成功后回到首页，首页会因 token 变化自动刷新。
                    navController.popBackStack()
                },
            )
        }

        composable(
            route = "detail/{illustId}",
            arguments = listOf(navArgument("illustId") { type = NavType.LongType }),
        ) { entry ->
            val illustId = entry.arguments?.getLong("illustId") ?: 0L
            DetailScreen(
                illustId = illustId,
                onBack = { navController.popBackStack() },
                onTagClick = { tag ->
                    // 把标签作为搜索词带过去，进入搜索页后自动发起搜索。
                    navController.navigate("search?word=${android.net.Uri.encode(tag)}")
                },
                onRelatedClick = { id -> navController.navigate("detail/$id") },
            )
        }
    }
}

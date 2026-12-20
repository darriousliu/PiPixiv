package com.mrl.pixiv.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexAlignItems
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexJustifyContent
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.kts.spaceBy
import com.mrl.pixiv.common.mmkv.AccountStore
import com.mrl.pixiv.common.mmkv.withAccountStorageLock
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RDrawables
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.app_name
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.ic_launcher
import com.mrl.pixiv.strings.network_setting
import com.mrl.pixiv.strings.sign_in
import com.mrl.pixiv.strings.sign_in_with_cookie
import com.mrl.pixiv.strings.sign_in_with_token
import com.mrl.pixiv.strings.sign_up
import com.mrl.pixiv.strings.switch_to_another_account
import kotlinx.coroutines.awaitCancellation
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

private val WideContainerMaxWidth = 660.dp
private val WideContainerShape = RoundedCornerShape(24.dp)
private val WideBrandMinBasis = 180.dp
private val WideActionsMinBasis = 280.dp
private val WidePrimaryButtonMinBasis = 132.dp

@Composable
fun LoginOptionScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
    addAccount: Boolean = false,
) {
    var availability by remember { mutableStateOf(initialWebLoginAvailability()) }
    if (availability !is WebLoginAvailability.Available) {
        val lifecycleOwner = LocalLifecycleOwner.current
        LaunchedEffect(lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                if (availability !is WebLoginAvailability.Available) {
                    availability = WebLoginAvailability.Checking
                    availability = checkWebLoginAvailability()
                }
                awaitCancellation()
            }
        }
    }
    val onSwitchAccount: (() -> Unit)? = if (addAccount) {
        null
    } else {
        val accountChanges by AccountStore.accountChanges.collectAsStateWithLifecycle()
        val hasOtherAccounts = remember(accountChanges) {
            withAccountStorageLock {
                val activeUserId = AccountStore.activeUserId
                AccountStore.sessions.any { it.userId != activeUserId }
            }
        }
        if (hasOtherAccounts) {
            navigationManager::navigateToAccountManagementScreen
        } else {
            null
        }
    }

    LoginOptionContent(
        availability = availability,
        onSignIn = {
            navigationManager.navigate(Destination.Login(generateWebViewUrl(false), addAccount))
        },
        onSignUp = {
            navigationManager.navigate(Destination.Login(generateWebViewUrl(true), addAccount))
        },
        onTokenLogin = { navigationManager.navigate(Destination.OAuthLogin) },
        onCookieLogin = { navigationManager.navigate(Destination.WebCookieLogin) },
        onNetworkSettings = navigationManager::navigateToNetworkSettingScreen,
        modifier = modifier,
        onBack = if (addAccount) navigationManager::popBackStack else null,
        onSwitchAccount = onSwitchAccount,
    )
}

@Composable
internal fun LoginOptionContent(
    availability: WebLoginAvailability,
    onSignIn: () -> Unit,
    onSignUp: () -> Unit,
    onTokenLogin: () -> Unit,
    onCookieLogin: () -> Unit,
    onNetworkSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onSwitchAccount: (() -> Unit)? = null,
) {
    val isWide = currentPaneLayoutInfo().sizeClass.isWidthAtLeastMedium

    Scaffold(
        modifier = modifier,
        topBar = {
            if (onBack != null) {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(RStrings.back),
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onNetworkSettings, shapes = IconButtonDefaults.shapes()) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = stringResource(RStrings.network_setting),
                            )
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            if (onBack == null) {
                FloatingActionButton(
                    onClick = onNetworkSettings,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(RStrings.network_setting),
                    )
                }
            }
        },
    ) { innerPadding ->
        if (isWide) {
            WideLoginOptionBody(
                innerPadding = innerPadding,
                availability = availability,
                onSignIn = onSignIn,
                onSignUp = onSignUp,
                onTokenLogin = onTokenLogin,
                onCookieLogin = onCookieLogin,
                hasTopBar = onBack != null,
                onSwitchAccount = onSwitchAccount,
            )
        } else {
            CompactLoginOptionBody(
                innerPadding = innerPadding,
                availability = availability,
                onSignIn = onSignIn,
                onSignUp = onSignUp,
                onTokenLogin = onTokenLogin,
                onCookieLogin = onCookieLogin,
                hasTopBar = onBack != null,
                onSwitchAccount = onSwitchAccount,
            )
        }
    }
}

/** 窄屏（< 600dp）垂直单列居中登录入口。 */
@Composable
private fun CompactLoginOptionBody(
    innerPadding: PaddingValues,
    availability: WebLoginAvailability,
    onSignIn: () -> Unit,
    onSignUp: () -> Unit,
    onTokenLogin: () -> Unit,
    onCookieLogin: () -> Unit,
    hasTopBar: Boolean,
    modifier: Modifier = Modifier,
    onSwitchAccount: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .pageViewportPadding(innerPadding)
            .centeredColumnWidth(SingleColumnWidths.Form)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                top = if (hasTopBar) 24.dp else 75.dp,
                end = 16.dp,
                bottom = innerPadding.calculateBottomPadding() + if (hasTopBar) 24.dp else 96.dp,
            ),
        verticalArrangement = 10f.spaceBy,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(RDrawables.ic_launcher),
            contentDescription = null,
            modifier = Modifier
                .size(75.dp)
                .clip(CircleShape),
        )
        Button(
            onClick = onSignIn,
            enabled = availability is WebLoginAvailability.Available,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(RStrings.sign_in),
                textAlign = TextAlign.Center,
            )
        }
        Button(
            onClick = onSignUp,
            colors = ButtonDefaults.filledTonalButtonColors(),
            enabled = availability is WebLoginAvailability.Available,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(RStrings.sign_up),
                textAlign = TextAlign.Center,
            )
        }
        WebLoginUnavailableMessage(availability = availability)
        SwitchAccountActionButton(onSwitchAccount = onSwitchAccount)
        CredentialLoginButtons(
            onTokenLogin = onTokenLogin,
            onCookieLogin = onCookieLogin,
        )
    }
}

/** 宽屏（>= 600dp）居中卡片容器与 FlexBox 品牌/操作双区布局。 */
@Composable
private fun WideLoginOptionBody(
    innerPadding: PaddingValues,
    availability: WebLoginAvailability,
    onSignIn: () -> Unit,
    onSignUp: () -> Unit,
    onTokenLogin: () -> Unit,
    onCookieLogin: () -> Unit,
    hasTopBar: Boolean,
    modifier: Modifier = Modifier,
    onSwitchAccount: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .pageViewportPadding(innerPadding)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 24.dp,
                top = if (hasTopBar) 24.dp else 36.dp,
                end = 24.dp,
                bottom = innerPadding.calculateBottomPadding() + if (hasTopBar) 40.dp else 76.dp,
            ),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = WideContainerMaxWidth)
                .fillMaxWidth(),
            shape = WideContainerShape,
            color = MaterialTheme.colorScheme.groupContainer,
        ) {
            FlexBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 32.dp),
                config = {
                    wrap(FlexWrap.Wrap)
                    alignItems(FlexAlignItems.Center)
                    justifyContent(FlexJustifyContent.Center)
                    gap(row = 24.dp, column = 28.dp)
                },
            ) {
                WideLoginBrandSection(
                    modifier = Modifier.flex {
                        basis(clampedFlexBasis(flexBoxMainAxisMaxPx, WideBrandMinBasis))
                        grow(0.85f)
                    },
                )
                WideLoginActionsSection(
                    availability = availability,
                    onSignIn = onSignIn,
                    onSignUp = onSignUp,
                    onTokenLogin = onTokenLogin,
                    onCookieLogin = onCookieLogin,
                    modifier = Modifier.flex {
                        basis(clampedFlexBasis(flexBoxMainAxisMaxPx, WideActionsMinBasis))
                        grow(1.3f)
                    },
                    onSwitchAccount = onSwitchAccount,
                )
            }
        }
    }
}

/** 宽屏卡片左侧品牌锚点。 */
@Composable
private fun WideLoginBrandSection(
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Image(
            painter = painterResource(RDrawables.ic_launcher),
            contentDescription = null,
            modifier = Modifier
                .size(82.dp)
                .clip(CircleShape),
        )
        Text(
            text = stringResource(RStrings.app_name),
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

/** 宽屏卡片右侧操作区：首行网页登录/注册同行自适应折行，下方分隔凭据登录。 */
@Composable
private fun WideLoginActionsSection(
    availability: WebLoginAvailability,
    onSignIn: () -> Unit,
    onSignUp: () -> Unit,
    onTokenLogin: () -> Unit,
    onCookieLogin: () -> Unit,
    modifier: Modifier = Modifier,
    onSwitchAccount: (() -> Unit)? = null,
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val primaryButtonBasis = WidePrimaryButtonMinBasis * fontScale
    val webAvailable = availability is WebLoginAvailability.Available

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FlexBox(
            modifier = Modifier.fillMaxWidth(),
            config = {
                wrap(FlexWrap.Wrap)
                gap(row = 10.dp, column = 10.dp)
                alignItems(FlexAlignItems.Stretch)
            },
        ) {
            Button(
                onClick = onSignIn,
                enabled = webAvailable,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.flex {
                    basis(clampedFlexBasis(flexBoxMainAxisMaxPx, primaryButtonBasis))
                    grow(1f)
                },
            ) {
                Text(
                    text = stringResource(RStrings.sign_in),
                    textAlign = TextAlign.Center,
                )
            }
            Button(
                onClick = onSignUp,
                colors = ButtonDefaults.filledTonalButtonColors(),
                enabled = webAvailable,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.flex {
                    basis(clampedFlexBasis(flexBoxMainAxisMaxPx, primaryButtonBasis))
                    grow(1f)
                },
            ) {
                Text(
                    text = stringResource(RStrings.sign_up),
                    textAlign = TextAlign.Center,
                )
            }
        }
        WebLoginUnavailableMessage(availability = availability)
        SwitchAccountActionButton(onSwitchAccount = onSwitchAccount)
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        CredentialLoginButtons(
            onTokenLogin = onTokenLogin,
            onCookieLogin = onCookieLogin,
        )
    }
}

@Composable
private fun WebLoginUnavailableMessage(
    availability: WebLoginAvailability,
    modifier: Modifier = Modifier,
) {
    if (availability is WebLoginAvailability.Unavailable) {
        Text(
            text = stringResource(availability.messageRes),
            modifier = modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun SwitchAccountActionButton(
    onSwitchAccount: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (onSwitchAccount != null) {
        FilledTonalButton(
            onClick = onSwitchAccount,
            shapes = ButtonDefaults.shapes(),
            modifier = modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(RStrings.switch_to_another_account),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CredentialLoginButtons(
    onTokenLogin: () -> Unit,
    onCookieLogin: () -> Unit,
) {
    OutlinedButton(
        onClick = onTokenLogin,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(RStrings.sign_in_with_token),
            textAlign = TextAlign.Center,
        )
    }
    OutlinedButton(
        onClick = onCookieLogin,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = stringResource(RStrings.sign_in_with_cookie),
            textAlign = TextAlign.Center,
        )
    }
}

/** 限制 FlexBox 子项基础宽度不超过容器可用主轴宽度，避免窄栏溢出。 */
private fun Density.clampedFlexBasis(
    mainAxisMaxPx: Int,
    preferredBasis: Dp,
): Dp {
    if (mainAxisMaxPx == Constraints.Infinity || mainAxisMaxPx <= 0) return preferredBasis
    return preferredBasis.coerceAtMost(mainAxisMaxPx.toDp())
}

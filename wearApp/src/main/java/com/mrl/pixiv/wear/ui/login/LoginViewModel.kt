package com.mrl.pixiv.wear.ui.login

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.auth.LoginResult
import com.mrl.pixiv.wear.auth.PkceAuthManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 登录流程所处阶段。
 */
enum class LoginStage {
    /** 尚未开始登录。 */
    Idle,

    /** 已生成授权链接，等待用户在浏览器完成授权。 */
    WaitingForCallback,

    /** 正在用授权码换取令牌。 */
    Exchanging,

    /** 登录成功。 */
    Success,
}

/**
 * 登录页 UI 状态。
 */
data class LoginUiState(
    val stage: LoginStage = LoginStage.Idle,
    val input: String = "",
    /** 已生成的授权链接，为空表示尚未获取。 */
    val authUrl: String = "",
    val errorMessage: String? = null,
) {
    /** 输入中是否包含可解析的授权码。 */
    val canSubmit: Boolean
        get() = PkceAuthManager.parseCode(input) != null && stage != LoginStage.Exchanging
}

/**
 * 登录 ViewModel。
 *
 * 手表浏览器无法可靠跳回本应用，因此流程为：
 * 生成授权链接（同时打印到 logcat）→ 用户在任意设备打开并授权 →
 * 从回调地址中取出 code 粘贴回来完成登录。
 */
class LoginViewModel(
    private val app: WearApplication = WearApplication.instance,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    /**
     * 生成授权地址。
     *
     * 链接会存到 UiState 供界面显示与复制，同时写入 logcat 方便调试。
     *
     * @return 授权地址，供界面在手表浏览器中打开。
     */
    suspend fun buildAuthorizationUrl(): String {
        val url = app.authManager.buildAuthorizationUrl()
        Log.i(TAG, "授权链接（30 分钟内有效）：$url")
        _uiState.value = _uiState.value.copy(
            stage = LoginStage.WaitingForCallback,
            authUrl = url,
            errorMessage = null,
        )
        return url
    }

    /** 更新用户粘贴的文本。 */
    fun onInputChange(value: String) {
        _uiState.value = _uiState.value.copy(input = value, errorMessage = null)
    }

    /**
     * 检查是否有浏览器回跳暂存的授权码，有则自动完成登录。
     */
    fun consumeBrowserCallback() {
        if (_uiState.value.stage == LoginStage.Exchanging) return
        viewModelScope.launch {
            val code = app.tokenStore.consumePendingCallbackCode() ?: return@launch
            exchange(code)
        }
    }

    /** 提交粘贴的回调地址或授权码。 */
    fun submit() {
        val state = _uiState.value
        if (state.stage == LoginStage.Exchanging) return

        val code = PkceAuthManager.parseCode(state.input)
        if (code == null) {
            _uiState.value = state.copy(
                errorMessage = "这段文字里没有找到 code，请粘贴完整回调地址",
            )
            return
        }
        viewModelScope.launch { exchange(code) }
    }

    /** 用授权码换取令牌并更新状态。 */
    private suspend fun exchange(code: String) {
        _uiState.value = _uiState.value.copy(
            stage = LoginStage.Exchanging,
            errorMessage = null,
        )
        _uiState.value = when (val result = app.authManager.exchangeCode(code)) {
            is LoginResult.Success ->
                _uiState.value.copy(stage = LoginStage.Success, errorMessage = null)

            is LoginResult.InvalidCallback -> _uiState.value.copy(
                stage = LoginStage.WaitingForCallback,
                errorMessage = result.reason,
            )

            is LoginResult.TokenExchangeFailed -> _uiState.value.copy(
                stage = LoginStage.Idle,
                errorMessage = result.reason.take(100),
            )
        }
    }

    private companion object {
        const val TAG = "WearLogin"
    }
}

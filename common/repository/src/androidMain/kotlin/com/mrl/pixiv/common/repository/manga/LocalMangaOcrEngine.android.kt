package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.repository.model.BuildKonfig

internal actual fun configureMangaOrtNativeEnvironment() = Unit

internal actual val mangaOrtRuntimeVersion: String =
    if (BuildKonfig.useOfficialAndroidOrt) BuildKonfig.androidFossOrtVersion else BuildKonfig.ortVersion

internal actual val mangaOrtRuntimeDisplayName: String =
    if (BuildKonfig.useOfficialAndroidOrt) "ONNX Runtime" else "ONNX Runtime Minimal"

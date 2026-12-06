package com.mrl.pixiv.common.network

import org.koin.core.annotation.Named

// 注意：新增或重命名限定符时，必须同步在 app/proguard-rules.pro 和 desktopApp/compose-desktop.pro
// 中添加 `-keep class com.mrl.pixiv.common.network.<名称>`。Koin 生成的定义按完整类名字符串注册，
// 而 named<T>() 取运行时类名，类名被混淆后注入会抛 NoDefinitionFoundException。debug 包不混淆，
// 只有 Release 包会出问题。

@Named
annotation class ApiClient

@Named
annotation class AuthClient

@Named
annotation class ImageClient

@Named
annotation class WebClient
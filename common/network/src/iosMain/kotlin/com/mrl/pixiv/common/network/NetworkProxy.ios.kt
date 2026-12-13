package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import platform.Foundation.NSURLSessionConfiguration

fun NSURLSessionConfiguration.configureNetworkProxy(
    setting: BypassSetting = NetworkUtil.bypassSetting,
) {
    connectionProxyDictionary = when (setting) {
        // ECH 模式下非 Pixiv 服务、自定义反代/图源与后台下载均遵循系统代理；系统无代理时自动直连。
        BypassSetting.System, is BypassSetting.ECH -> null
        // 空字典表示显式直连；全部 Enable 设为 0 在 iOS 27 上仍会继承系统代理。
        BypassSetting.Direct -> emptyMap<Any?, Any>()
        is BypassSetting.Proxy -> buildMap<Any?, Any> {
            put("HTTPEnable", 0)
            put("HTTPSEnable", 0)
            put("SOCKSEnable", 0)
            put("ProxyAutoConfigEnable", 0)
            put("ProxyAutoDiscoveryEnable", 0)
            when (setting.proxyType) {
                BypassSetting.Proxy.ProxyType.HTTP -> {
                    put("HTTPEnable", 1)
                    put("HTTPProxy", setting.host)
                    put("HTTPPort", setting.port)
                    put("HTTPSEnable", 1)
                    put("HTTPSProxy", setting.host)
                    put("HTTPSPort", setting.port)
                }
                BypassSetting.Proxy.ProxyType.SOCKS -> {
                    put("SOCKSEnable", 1)
                    put("SOCKSProxy", setting.host)
                    put("SOCKSPort", setting.port)
                }
            }
        }
    }
}

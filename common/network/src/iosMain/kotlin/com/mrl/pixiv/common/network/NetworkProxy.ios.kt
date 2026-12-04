package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import platform.Foundation.NSURLSessionConfiguration

fun NSURLSessionConfiguration.configureNetworkProxy(
    setting: BypassSetting = NetworkUtil.bypassSetting,
) {
    connectionProxyDictionary = when (setting) {
        BypassSetting.System -> null
        // 空字典表示显式直连；全部 Enable 设为 0 在 iOS 27 上仍会继承系统代理。
        BypassSetting.Direct, is BypassSetting.ECH -> emptyMap<Any?, Any>()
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

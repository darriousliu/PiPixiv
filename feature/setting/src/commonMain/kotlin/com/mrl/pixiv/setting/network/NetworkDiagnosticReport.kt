package com.mrl.pixiv.setting.network

import com.mrl.pixiv.common.data.Constants.API_HOST
import com.mrl.pixiv.common.data.Constants.IMAGE_HOST
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.network.NetworkDiagnosticEvent
import com.mrl.pixiv.common.network.NetworkDiagnosticEventStatus
import com.mrl.pixiv.common.network.NetworkDiagnosticFailure
import com.mrl.pixiv.common.network.NetworkDiagnosticResolver
import com.mrl.pixiv.common.network.NetworkDiagnosticResult
import com.mrl.pixiv.common.network.NetworkDiagnosticRoute
import com.mrl.pixiv.common.network.NetworkDiagnosticRouteMode
import com.mrl.pixiv.common.network.NetworkDiagnosticSni
import com.mrl.pixiv.common.network.NetworkDiagnosticStage
import com.mrl.pixiv.common.network.NetworkDiagnosticStatus
import com.mrl.pixiv.common.network.NetworkDiagnosticTarget
import com.mrl.pixiv.common.network.NetworkSettings
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.app_api_proxy_title
import com.mrl.pixiv.strings.image_source
import com.mrl.pixiv.strings.label_default
import com.mrl.pixiv.strings.network_diagnostic_api
import com.mrl.pixiv.strings.network_diagnostic_attempted_route
import com.mrl.pixiv.strings.network_diagnostic_canceled
import com.mrl.pixiv.strings.network_diagnostic_connection_mode
import com.mrl.pixiv.strings.network_diagnostic_dns
import com.mrl.pixiv.strings.network_diagnostic_dns_doh
import com.mrl.pixiv.strings.network_diagnostic_dns_fallback
import com.mrl.pixiv.strings.network_diagnostic_dns_observed
import com.mrl.pixiv.strings.network_diagnostic_dns_system
import com.mrl.pixiv.strings.network_diagnostic_failed_stage
import com.mrl.pixiv.strings.network_diagnostic_failure_http
import com.mrl.pixiv.strings.network_diagnostic_failure_incomplete
import com.mrl.pixiv.strings.network_diagnostic_failure_proxy_auth
import com.mrl.pixiv.strings.network_diagnostic_failure_proxy_target
import com.mrl.pixiv.strings.network_diagnostic_failure_rate_limited
import com.mrl.pixiv.strings.network_diagnostic_failure_redirect
import com.mrl.pixiv.strings.network_diagnostic_failure_response
import com.mrl.pixiv.strings.network_diagnostic_failure_sample
import com.mrl.pixiv.strings.network_diagnostic_failure_size
import com.mrl.pixiv.strings.network_diagnostic_failure_timeout
import com.mrl.pixiv.strings.network_diagnostic_failure_transport
import com.mrl.pixiv.strings.network_diagnostic_image
import com.mrl.pixiv.strings.network_diagnostic_ipv6_fallback
import com.mrl.pixiv.strings.network_diagnostic_login
import com.mrl.pixiv.strings.network_diagnostic_not_observed
import com.mrl.pixiv.strings.network_diagnostic_passed
import com.mrl.pixiv.strings.network_diagnostic_pending
import com.mrl.pixiv.strings.network_diagnostic_proxy_dns
import com.mrl.pixiv.strings.network_diagnostic_requires_login
import com.mrl.pixiv.strings.network_diagnostic_reused
import com.mrl.pixiv.strings.network_diagnostic_route
import com.mrl.pixiv.strings.network_diagnostic_sni_encrypted
import com.mrl.pixiv.strings.network_diagnostic_sni_omitted
import com.mrl.pixiv.strings.network_diagnostic_sni_rejected
import com.mrl.pixiv.strings.network_diagnostic_snapshot
import com.mrl.pixiv.strings.network_diagnostic_stage_body
import com.mrl.pixiv.strings.network_diagnostic_stage_connect
import com.mrl.pixiv.strings.network_diagnostic_stage_proxy
import com.mrl.pixiv.strings.network_diagnostic_stage_tls
import com.mrl.pixiv.strings.network_diagnostic_time
import com.mrl.pixiv.strings.network_diagnostic_title
import com.mrl.pixiv.strings.network_diagnostic_website
import com.mrl.pixiv.strings.protocol_http
import com.mrl.pixiv.strings.protocol_socks
import com.mrl.pixiv.strings.status_completed
import com.mrl.pixiv.strings.status_failed
import com.mrl.pixiv.strings.status_running
import com.mrl.pixiv.strings.use_ech
import com.mrl.pixiv.strings.use_none
import com.mrl.pixiv.strings.use_system_proxy
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

private const val BYTES_PER_KB = 1024L
private const val BYTES_PER_MB = 1024L * 1024L

/** 将字节数格式化为紧凑的 B / KB / MB 文本。 */
internal fun formatDiagnosticBytes(bytes: Long): String = when {
    bytes < BYTES_PER_KB -> "$bytes B"
    bytes < BYTES_PER_MB -> "${formatTenths(bytes * 10L / BYTES_PER_KB)} KB"
    else -> "${formatTenths(bytes * 10L / BYTES_PER_MB)} MB"
}

private fun formatTenths(tenths: Long): String = "${tenths / 10}.${tenths % 10}"

/** 拼接主机与端口，IPv6 地址自动补齐方括号。 */
internal fun endpointLabel(host: String, port: Int?): String {
    if (port == null) return host
    val address = if (':' in host && !host.startsWith('[')) "[$host]" else host
    return "$address:$port"
}

/** 获取目标域名最后一次建立成功的连接事件。 */
internal fun NetworkDiagnosticResult.actualConnection(): NetworkDiagnosticEvent? =
    events.lastOrNull {
        it.host == host && it.stage == NetworkDiagnosticStage.CONNECT &&
            it.status == NetworkDiagnosticEventStatus.SUCCEEDED && it.route != null
    }

/** 当前路由是否经过代理。 */
internal fun NetworkDiagnosticRoute.isProxy(): Boolean = when (mode) {
    NetworkDiagnosticRouteMode.DIRECT, NetworkDiagnosticRouteMode.ECH -> false
    NetworkDiagnosticRouteMode.HTTP, NetworkDiagnosticRouteMode.SOCKS, NetworkDiagnosticRouteMode.PROXY -> true
}

/** 判断本次请求是否出现过 IPv6 连接失败后回退 IPv4 成功的情况。 */
internal fun NetworkDiagnosticResult.ipv6FailedBeforeIpv4(): Boolean {
    val failedIpv6Hosts = mutableSetOf<String>()
    for ((stage, status, host, _, route) in events) {
        host ?: continue
        route ?: continue
        val peer = route.peer ?: continue
        if (stage != NetworkDiagnosticStage.CONNECT || route.isProxy()) continue
        if (':' in peer && status == NetworkDiagnosticEventStatus.FAILED) {
            failedIpv6Hosts.add(host)
        }
        if (status == NetworkDiagnosticEventStatus.SUCCEEDED &&
            isIpv4Address(peer) && host in failedIpv6Hosts
        ) return true
    }
    return false
}

private fun isIpv4Address(value: String): Boolean =
    value.count { it == '.' } == 3 && value.all { it.isDigit() || it == '.' }

/** 汇总所有已观测到的 DNS 解析来源（去重且保序）。 */
internal fun observedDnsResolvers(state: NetworkDiagnosticUiState): List<NetworkDiagnosticResolver> =
    state.results.values
        .flatMap { it.events }
        .filter { it.stage == NetworkDiagnosticStage.DNS && it.status != NetworkDiagnosticEventStatus.STARTED }
        .flatMap { it.resolvers }
        .distinct()

/** 统计已观测到 DNS 事件的域名数量。 */
internal fun observedDnsHostCount(state: NetworkDiagnosticUiState): Int =
    state.results.values
        .flatMap { it.events }
        .filter { it.stage == NetworkDiagnosticStage.DNS && it.status != NetworkDiagnosticEventStatus.STARTED }
        .mapNotNull { it.host }
        .distinct()
        .size

/** 汇总 DNS 区块的状态文案资源。 */
internal fun dnsSummaryRes(state: NetworkDiagnosticUiState): StringResource = when {
    state.results.values.any { it.failureStage == NetworkDiagnosticStage.DNS } ->
        RStrings.status_failed
    state.results.values.any { result ->
        result.events.any {
            it.host != null && it.stage == NetworkDiagnosticStage.DNS &&
                it.status != NetworkDiagnosticEventStatus.STARTED
        }
    } -> RStrings.network_diagnostic_dns_observed
    state.results.isEmpty() -> pendingLabelRes(state.run)
    state.results.values.all { it.actualConnection()?.route?.isProxy() == true } ->
        RStrings.network_diagnostic_proxy_dns
    else -> RStrings.network_diagnostic_not_observed
}

internal fun targetTitleRes(target: NetworkDiagnosticTarget): StringResource = when (target) {
    NetworkDiagnosticTarget.APP_API -> RStrings.network_diagnostic_api
    NetworkDiagnosticTarget.WEB -> RStrings.network_diagnostic_website
    NetworkDiagnosticTarget.LOGIN -> RStrings.network_diagnostic_login
    NetworkDiagnosticTarget.IMAGE -> RStrings.network_diagnostic_image
}

internal fun pendingLabelRes(run: NetworkDiagnosticRun): StringResource = when (run) {
    NetworkDiagnosticRun.IDLE -> RStrings.network_diagnostic_pending
    NetworkDiagnosticRun.RUNNING -> RStrings.status_running
    NetworkDiagnosticRun.CANCELED -> RStrings.network_diagnostic_canceled
    NetworkDiagnosticRun.COMPLETED -> RStrings.network_diagnostic_not_observed
}

internal fun routeModeLabelRes(mode: NetworkDiagnosticRouteMode): StringResource = when (mode) {
    NetworkDiagnosticRouteMode.DIRECT -> RStrings.use_none
    NetworkDiagnosticRouteMode.ECH -> RStrings.use_ech
    NetworkDiagnosticRouteMode.HTTP -> RStrings.protocol_http
    NetworkDiagnosticRouteMode.SOCKS -> RStrings.protocol_socks
    NetworkDiagnosticRouteMode.PROXY -> RStrings.network_diagnostic_stage_proxy
}

internal fun stageLabelRes(stage: NetworkDiagnosticStage): StringResource = when (stage) {
    NetworkDiagnosticStage.DNS -> RStrings.network_diagnostic_dns
    NetworkDiagnosticStage.CONNECT -> RStrings.network_diagnostic_stage_connect
    NetworkDiagnosticStage.PROXY -> RStrings.network_diagnostic_stage_proxy
    NetworkDiagnosticStage.TLS -> RStrings.network_diagnostic_stage_tls
    NetworkDiagnosticStage.HTTP -> RStrings.protocol_http
    NetworkDiagnosticStage.BODY -> RStrings.network_diagnostic_stage_body
}

internal fun resolverLabelRes(resolver: NetworkDiagnosticResolver): StringResource = when (resolver) {
    NetworkDiagnosticResolver.SYSTEM -> RStrings.network_diagnostic_dns_system
    NetworkDiagnosticResolver.DOH -> RStrings.network_diagnostic_dns_doh
    NetworkDiagnosticResolver.FALLBACK -> RStrings.network_diagnostic_dns_fallback
}

internal fun sniLabelRes(sni: NetworkDiagnosticSni): StringResource = when (sni) {
    NetworkDiagnosticSni.ENCRYPTED -> RStrings.network_diagnostic_sni_encrypted
    NetworkDiagnosticSni.OMITTED -> RStrings.network_diagnostic_sni_omitted
    NetworkDiagnosticSni.REJECTED -> RStrings.network_diagnostic_sni_rejected
}

internal fun failureLabelRes(failure: NetworkDiagnosticFailure): StringResource = when (failure) {
    NetworkDiagnosticFailure.TIMEOUT -> RStrings.network_diagnostic_failure_timeout
    NetworkDiagnosticFailure.TRANSPORT -> RStrings.network_diagnostic_failure_transport
    NetworkDiagnosticFailure.PROXY_AUTH -> RStrings.network_diagnostic_failure_proxy_auth
    NetworkDiagnosticFailure.PROXY_UNSUPPORTED_TARGET -> RStrings.network_diagnostic_failure_proxy_target
    NetworkDiagnosticFailure.HTTP_STATUS -> RStrings.network_diagnostic_failure_http
    NetworkDiagnosticFailure.RATE_LIMITED -> RStrings.network_diagnostic_failure_rate_limited
    NetworkDiagnosticFailure.UNEXPECTED_RESPONSE -> RStrings.network_diagnostic_failure_response
    NetworkDiagnosticFailure.REDIRECT -> RStrings.network_diagnostic_failure_redirect
    NetworkDiagnosticFailure.SAMPLE_NOT_FOUND -> RStrings.network_diagnostic_failure_sample
    NetworkDiagnosticFailure.SIZE_LIMIT -> RStrings.network_diagnostic_failure_size
    NetworkDiagnosticFailure.INCOMPLETE_BODY -> RStrings.network_diagnostic_failure_incomplete
}

/** 生成用于复制到剪贴板的结构化纯文本自检报告。 */
internal suspend fun formatNetworkDiagnosticReport(
    state: NetworkDiagnosticUiState,
    settings: NetworkSettings,
): String = buildString {
    appendLine(getString(RStrings.network_diagnostic_title))
    appendLine()
    appendLine("[${getString(RStrings.network_diagnostic_snapshot)}]")
    val connectionText = when (val bypass = settings.bypassSetting) {
        BypassSetting.System -> getString(RStrings.use_system_proxy)
        BypassSetting.Direct -> getString(RStrings.use_none)
        is BypassSetting.ECH -> getString(RStrings.use_ech)
        is BypassSetting.Proxy -> {
            val protocol = getString(
                when (bypass.proxyType) {
                    BypassSetting.Proxy.ProxyType.HTTP -> RStrings.protocol_http
                    BypassSetting.Proxy.ProxyType.SOCKS -> RStrings.protocol_socks
                }
            )
            "$protocol ${endpointLabel(bypass.host, bypass.port)}"
        }
    }
    appendLine("${getString(RStrings.network_diagnostic_connection_mode)}: $connectionText")
    appendLine("${getString(RStrings.image_source)}: ${settings.imageHost.ifEmpty { IMAGE_HOST }}")
    val apiHostText = if (settings.appApiProxyHost.isBlank() || settings.appApiProxyHost == API_HOST) {
        "${getString(RStrings.label_default)} ($API_HOST)"
    } else {
        settings.appApiProxyHost
    }
    appendLine("${getString(RStrings.app_api_proxy_title)}: $apiHostText")

    for (target in NetworkDiagnosticTarget.entries) {
        val result = state.results[target] ?: continue
        appendLine()
        val statusText = when (result.status) {
            NetworkDiagnosticStatus.SUCCESS -> getString(
                if (target == NetworkDiagnosticTarget.IMAGE) RStrings.status_completed
                else RStrings.network_diagnostic_passed
            )
            NetworkDiagnosticStatus.REQUIRES_LOGIN -> getString(RStrings.network_diagnostic_requires_login)
            NetworkDiagnosticStatus.FAILED -> result.failure?.let { getString(failureLabelRes(it)) }
                ?: getString(RStrings.status_failed)
        }
        val headerParts = listOfNotNull(
            statusText,
            result.httpStatus?.let { "HTTP $it" },
            getString(RStrings.network_diagnostic_time, result.elapsedMillis.toString()),
            result.downloadedBytes?.let(::formatDiagnosticBytes),
        )
        appendLine("[${getString(targetTitleRes(target))}] ${result.host} — ${headerParts.joinToString(", ")}")
        if (result.status == NetworkDiagnosticStatus.FAILED) {
            val stageText = result.failureStage?.let { getString(stageLabelRes(it)) }
                ?: getString(RStrings.network_diagnostic_not_observed)
            appendLine("  ${getString(RStrings.network_diagnostic_failed_stage, stageText)}")
        }
        result.actualConnection()?.route?.let { route ->
            val routeText = listOfNotNull(
                getString(routeModeLabelRes(route.mode)),
                route.peer?.let { endpointLabel(it, route.port) },
            ).joinToString(" ")
            appendLine("  ${getString(RStrings.network_diagnostic_route, routeText)}")
        }
        if (result.ipv6FailedBeforeIpv4()) {
            appendLine("  ${getString(RStrings.network_diagnostic_ipv6_fallback)}")
        }
        for (event in result.events) {
            val eventParts = buildList {
                add(getString(stageLabelRes(event.stage)))
                val eventHost = event.host
                if (eventHost != null && eventHost != result.host) add(eventHost)
                when (event.status) {
                    NetworkDiagnosticEventStatus.STARTED -> Unit
                    NetworkDiagnosticEventStatus.SUCCEEDED -> add(getString(RStrings.status_completed))
                    NetworkDiagnosticEventStatus.FAILED -> add(getString(RStrings.status_failed))
                }
                event.httpStatus?.let { add("HTTP $it") }
                event.tlsVersion?.let(::add)
                event.sni?.let { add(getString(sniLabelRes(it))) }
                if (event.reusedConnection == true) add(getString(RStrings.network_diagnostic_reused))
                event.elapsedMillis?.let { add(getString(RStrings.network_diagnostic_time, it.toString())) }
            }
            appendLine("  - ${eventParts.joinToString(" | ")}")
            event.route?.let { route ->
                val routeText = listOfNotNull(
                    getString(routeModeLabelRes(route.mode)),
                    route.peer?.let { endpointLabel(it, route.port) },
                ).joinToString(" ")
                val res = if (event.stage == NetworkDiagnosticStage.CONNECT &&
                    event.status == NetworkDiagnosticEventStatus.SUCCEEDED
                ) {
                    RStrings.network_diagnostic_route
                } else {
                    RStrings.network_diagnostic_attempted_route
                }
                appendLine("    ${getString(res, routeText)}")
            }
            if (event.stage == NetworkDiagnosticStage.DNS && event.status != NetworkDiagnosticEventStatus.STARTED) {
                if (event.resolvers.isNotEmpty()) {
                    val resolvers = event.resolvers.distinct().map { getString(resolverLabelRes(it)) }
                    appendLine("    DNS: ${resolvers.joinToString(", ")}")
                }
                if (event.addresses.isNotEmpty()) {
                    appendLine("    IP: ${event.addresses.joinToString(", ")}")
                }
            }
        }
    }
}.trimEnd()

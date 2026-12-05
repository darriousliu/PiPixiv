package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration
import be.digitalia.compose.htmlconverter.HtmlStyle
import be.digitalia.compose.htmlconverter.htmlToAnnotatedString

fun hasValidNovelHttpAuthority(urlRemainder: String): Boolean {
    val authority = urlRemainder.substringBefore('/')
        .substringBefore('?')
        .substringBefore('#')
    if (authority.isBlank() || authority.any { it.code < 0x21 }) return false

    val hostAndPort = authority.substringAfterLast('@')
    val host = if (hostAndPort.startsWith('[')) {
        val closingBracket = hostAndPort.indexOf(']')
        if (closingBracket <= 1) return false
        val suffix = hostAndPort.substring(closingBracket + 1)
        if (suffix.isNotEmpty()) {
            if (!suffix.startsWith(':')) return false
            val port = suffix.drop(1).toIntOrNull() ?: return false
            if (port !in 1..65535) return false
        }
        hostAndPort.substring(1, closingBracket)
    } else {
        val portSeparator = hostAndPort.lastIndexOf(':')
        if (portSeparator == -1) {
            hostAndPort
        } else {
            val port = hostAndPort.substring(portSeparator + 1).toIntOrNull() ?: return false
            if (port !in 1..65535) return false
            hostAndPort.substring(0, portSeparator)
        }
    }

    return host.isNotBlank() &&
            host.all { it.isLetterOrDigit() || it == '.' || it == '-' || it == ':' }
}

fun novelCaptionToAnnotatedString(
    html: String,
    linkColor: Color,
    onLinkClick: (String) -> Unit,
): AnnotatedString = htmlToAnnotatedString(
    html = html,
    compactMode = true,
    style = HtmlStyle(
        textLinkStyles = TextLinkStyles(
            style = SpanStyle(
                color = linkColor,
                textDecoration = TextDecoration.Underline,
            )
        )
    ),
    linkInteractionListener = LinkInteractionListener { link ->
        val url = (link as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
        onLinkClick(url)
    },
)

package com.wordlens.dict.ui.components

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.net.URLDecoder

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun MdictWebView(
    htmlContent: String,
    pairedMddIds: List<String>,
    onLoadResource: (path: String, preferredMddIds: List<String>) -> ByteArray?,
    onEntryClick: (String) -> Unit,
    onSoundClick: (path: String, preferredMddIds: List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val currentPairedMddIds = rememberUpdatedState(pairedMddIds)
    val currentOnEntryClick = rememberUpdatedState(onEntryClick)
    val currentOnSoundClick = rememberUpdatedState(onSoundClick)
    val currentOnLoadResource = rememberUpdatedState(onLoadResource)

    val wrappedHtml = buildStyledHtml(htmlContent, isDark)

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = false
                setBackgroundColor(android.graphics.Color.TRANSPARENT)

                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val url = request?.url?.toString() ?: return false
                        when {
                            url.startsWith("entry://", ignoreCase = true) -> {
                                val target = runCatching {
                                    URLDecoder.decode(url.substringAfter("entry://"), "UTF-8")
                                }.getOrDefault(url.substringAfter("entry://"))
                                val cleanWord = target.substringBefore('#').trim()
                                if (cleanWord.isNotEmpty()) {
                                    currentOnEntryClick.value(cleanWord)
                                }
                                return true
                            }
                            url.startsWith("sound://", ignoreCase = true) -> {
                                val path = url.substringAfter("sound://").trim()
                                currentOnSoundClick.value(path, currentPairedMddIds.value)
                                return true
                            }
                            url.startsWith("https://mdict.local/", ignoreCase = true) -> {
                                val path = url.removePrefix("https://mdict.local/")
                                if (path.endsWith(".mp3", true) || path.endsWith(".wav", true) || path.endsWith(".ogg", true)) {
                                    currentOnSoundClick.value(path, currentPairedMddIds.value)
                                    return true
                                }
                                return false
                            }
                        }
                        return false
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val url = request?.url?.toString() ?: return null
                        val prefix = "https://mdict.local/"
                        if (!url.startsWith(prefix, ignoreCase = true)) return null
                        val rawPath = url.removePrefix(prefix).substringBefore('?').substringBefore('#')
                        val decodedPath = runCatching { URLDecoder.decode(rawPath, "UTF-8") }.getOrDefault(rawPath)
                        val bytes = currentOnLoadResource.value(decodedPath, currentPairedMddIds.value) ?: return null
                        val mime = guessMimeType(decodedPath)
                        return WebResourceResponse(mime, "UTF-8", ByteArrayInputStream(bytes))
                    }
                }
            }
        },
        update = { webView ->
            webView.loadDataWithBaseURL(
                "https://mdict.local/",
                wrappedHtml,
                "text/html",
                "UTF-8",
                null
            )
        }
    )
}

private fun buildStyledHtml(body: String, isDark: Boolean): String {
    val textColor = if (isDark) "#E6E8EC" else "#1E2024"
    val mutedColor = if (isDark) "#A3AAB8" else "#5D626C"
    val accentColor = if (isDark) "#8FB3F0" else "#2B4C7E"
    val borderColor = if (isDark) "#2E3440" else "#E4E2DA"
    val chipBg = if (isDark) "#262B35" else "#F0EFE9"

    return """
        <!DOCTYPE html>
        <html>
        <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0"/>
            <style>
                html, body {
                    margin: 0;
                    padding: 4px 6px 16px 6px;
                    background: transparent !important;
                    color: $textColor;
                    font-family: -apple-system, BlinkMacSystemFont, "Noto Sans SC", "Segoe UI", Roboto, sans-serif;
                    font-size: 16px;
                    line-height: 1.65;
                    word-wrap: break-word;
                    overflow-wrap: break-word;
                }
                a { color: $accentColor; text-decoration: none; }
                img { max-width: 100%; height: auto; }
                hr.entry-sep { border: none; border-top: 1px solid $borderColor; margin: 14px 0; }
                .tsv-entry .headword { margin: 0 0 6px 0; font-size: 19px; color: $accentColor; }
                .tsv-entry .def { white-space: pre-wrap; }
                table { border-collapse: collapse; max-width: 100%; }
                td, th { border: 1px solid $borderColor; padding: 4px 8px; }
                blockquote { border-left: 3px solid $accentColor; margin: 8px 0; padding: 4px 10px; background: $chipBg; border-radius: 4px; }
                .phon, .pron, .ipa { color: $mutedColor; font-family: "Lucida Sans Unicode", sans-serif; }
            </style>
        </head>
        <body>
            $body
        </body>
        </html>
    """.trimIndent()
}

private fun guessMimeType(path: String): String {
    val lower = path.lowercase()
    return when {
        lower.endsWith(".css") -> "text/css"
        lower.endsWith(".js") -> "application/javascript"
        lower.endsWith(".png") -> "image/png"
        lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> "image/jpeg"
        lower.endsWith(".gif") -> "image/gif"
        lower.endsWith(".svg") -> "image/svg+xml"
        lower.endsWith(".webp") -> "image/webp"
        lower.endsWith(".woff2") -> "font/woff2"
        lower.endsWith(".woff") -> "font/woff"
        lower.endsWith(".ttf") -> "font/ttf"
        lower.endsWith(".mp3") -> "audio/mpeg"
        lower.endsWith(".wav") -> "audio/wav"
        lower.endsWith(".ogg") -> "audio/ogg"
        else -> "application/octet-stream"
    }
}

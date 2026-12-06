package com.tahawin7512.panelreader.mhtml

import android.app.Activity
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.concurrent.Executors

class MhtmlReaderActivity : Activity() {

    companion object {
        const val EXTRA_URI = "mhtml_uri"
        const val EXTRA_NAME = "mhtml_name"
    }

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var resourceManager: MhtmlResourceManager

    private val executor = Executors.newSingleThreadExecutor()

    private var preparedDirectory: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        resourceManager = MhtmlResourceManager(this)

        buildScreen()
        openDocument()
    }

    private fun buildScreen() {

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.WHITE)
        }

        webView = WebView(this).apply {

            setBackgroundColor(Color.WHITE)

            settings.javaScriptEnabled = false
            settings.domStorageEnabled = false

            settings.allowFileAccess = true
            settings.allowContentAccess = false

            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false

            webChromeClient = WebChromeClient()

            webViewClient = object : WebViewClient() {

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    // Block navigation away from the document.
                    return true
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {

                    val url = request?.url?.toString()
                        ?: return null

                    return interceptLocalResource(url)
                }
            }
        }

        progressBar = ProgressBar(this).apply {
            isIndeterminate = true
        }

        root.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        root.addView(
            progressBar,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.Gravity.CENTER
            )
        )

        setContentView(root)
    }

    private fun openDocument() {

        val uriText = intent.getStringExtra(EXTRA_URI)

        if (uriText.isNullOrBlank()) {
            showError("MHTML file URI is missing.")
            return
        }

        val uri = try {
            Uri.parse(uriText)
        } catch (_: Exception) {
            showError("Invalid MHTML file URI.")
            return
        }

        executor.execute {

            try {

                val input = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException(
                        "Cannot read selected MHTML file."
                    )

                val bytes = input.use {
                    it.readBytes()
                }

                val document = MhtmlParser.parse(bytes)

                val directory = resourceManager.prepare(document)

                preparedDirectory = directory

                val html = prepareHtml(
                    document.html,
                    directory
                )

                runOnUiThread {

                    if (isFinishing || isDestroyed) {
                        return@runOnUiThread
                    }

                    webView.loadDataWithBaseURL(
                        Uri.fromFile(directory).toString().trimEnd('/') + "/",
                        html,
                        "text/html",
                        "UTF-8",
                        null
                    )

                    progressBar.visibility = View.GONE
                }

            } catch (error: Exception) {

                runOnUiThread {

                    if (!isFinishing && !isDestroyed) {
                        showError(
                            error.message
                                ?: "Could not open MHTML file."
                        )
                    }
                }
            }
        }
    }

    private fun prepareHtml(
        originalHtml: String,
        directory: File
    ): String {

        var html = originalHtml

        // Remove existing base tags.
        html = Regex(
            "<base\\b[^>]*>",
            RegexOption.IGNORE_CASE
        ).replace(html, "")

        val localBase = Uri.fromFile(directory)
            .toString()
            .trimEnd('/') + "/"

        // Rewrite embedded resource references.
        html = rewriteHtmlResources(html)

        // Rewrite CSS inside style attributes and style blocks.
        html = rewriteInlineCss(html)

        val injectedBase = """<base href="$localBase">"""

        val headPattern = Regex(
            "<head\\b[^>]*>",
            RegexOption.IGNORE_CASE
        )

        val headMatch = headPattern.find(html)

        html = if (headMatch != null) {

            html.replaceRange(
                headMatch.range,
                headMatch.value + injectedBase
            )

        } else {

            "<head>$injectedBase</head>$html"
        }

        return html
    }

    private fun rewriteHtmlResources(
        html: String
    ): String {

        val attributePattern = Regex(
            """(?i)\b(src|href|poster|background)\s*=\s*(["'])(.*?)\2"""
        )

        return attributePattern.replace(html) { match ->

            val attribute = match.groupValues[1]
            val quote = match.groupValues[2]
            val originalReference = match.groupValues[3]

            val localUrl = resolveResourceUrl(originalReference)

            if (localUrl != null) {
                "$attribute=$quote$localUrl$quote"
            } else {
                match.value
            }
        }
    }

    private fun rewriteInlineCss(
        html: String
    ): String {

        val styleAttributePattern = Regex(
            """(?i)(style\s*=\s*)(["'])(.*?)\2"""
        )

        var result = styleAttributePattern.replace(html) { match ->

            val prefix = match.groupValues[1]
            val quote = match.groupValues[2]
            val css = match.groupValues[3]

            "$prefix$quote${rewriteCss(css)}$quote"
        }

        val styleBlockPattern = Regex(
            """(?is)(<style\b[^>]*>)(.*?)(</style\s*>)"""
        )

        result = styleBlockPattern.replace(result) { match ->

            val opening = match.groupValues[1]
            val css = match.groupValues[2]
            val closing = match.groupValues[3]

            opening + rewriteCss(css) + closing
        }

        return result
    }

    private fun rewriteCss(css: String): String {

        val urlPattern = Regex(
            """(?i)url\(\s*(["']?)(.*?)\1\s*\)"""
        )

        return urlPattern.replace(css) { match ->

            val quote = match.groupValues[1]
            val reference = match.groupValues[2].trim()

            val localUrl = resolveResourceUrl(reference)

            if (localUrl != null) {
                "url($quote$localUrl$quote)"
            } else {
                match.value
            }
        }
    }

    private fun resolveResourceUrl(
        reference: String
    ): String? {

        val value = reference.trim()

        if (
            value.isBlank() ||
            value.startsWith("#") ||
            value.startsWith("data:", ignoreCase = true) ||
            value.startsWith("javascript:", ignoreCase = true)
        ) {
            return null
        }

        return resourceManager.getResourceUrl(value)
    }

    private fun interceptLocalResource(
        url: String
    ): WebResourceResponse? {

        val uri = try {
            Uri.parse(url)
        } catch (_: Exception) {
            return blockedResponse()
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)

        // Allow embedded data resources.
        if (scheme == "data") {
            return null
        }

        // Only local resources are allowed.
        if (scheme != "file" && scheme != "cid") {
            return blockedResponse()
        }

        val file = resourceManager.resolve(url)
            ?: resourceManager.resolve(
                uri.lastPathSegment.orEmpty()
            )
            ?: return blockedResponse()

        if (!file.exists() || !file.isFile) {
            return blockedResponse()
        }

        return try {

            val mimeType = mimeTypeFor(file)

            if (mimeType == "text/css") {

                val css = FileInputStream(file).use {
                    it.bufferedReader(Charsets.UTF_8).readText()
                }

                val rewrittenCss = rewriteCss(css)

                WebResourceResponse(
                    mimeType,
                    "UTF-8",
                    ByteArrayInputStream(
                        rewrittenCss.toByteArray(Charsets.UTF_8)
                    )
                )

            } else {

                WebResourceResponse(
                    mimeType,
                    null,
                    FileInputStream(file)
                )
            }

        } catch (_: Exception) {
            blockedResponse()
        }
    }

    private fun blockedResponse(): WebResourceResponse {

        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            403,
            "Forbidden",
            emptyMap(),
            ByteArrayInputStream(ByteArray(0))
        )
    }

    private fun mimeTypeFor(file: File): String {

        return when (
            file.extension.lowercase(Locale.ROOT)
        ) {

            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "svg" -> "image/svg+xml"
            "bmp" -> "image/bmp"
            "ico" -> "image/x-icon"

            "css" -> "text/css"
            "html", "htm" -> "text/html"
            "txt" -> "text/plain"

            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "eot" -> "application/vnd.ms-fontobject"

            else -> "application/octet-stream"
        }
    }

    private fun showError(message: String) {

        if (isFinishing || isDestroyed) return

        progressBar.visibility = View.GONE

        val errorView = TextView(this).apply {
            text = message
            textSize = 15f
            setTextColor(Color.DKGRAY)
            setPadding(32, 32, 32, 32)
            gravity = android.view.Gravity.CENTER
        }

        setContentView(errorView)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        finish()
    }

    override fun onDestroy() {

        if (::webView.isInitialized) {
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }

        executor.shutdownNow()

        if (::resourceManager.isInitialized) {
            resourceManager.cleanupCurrent()
        }

        super.onDestroy()
    }
}

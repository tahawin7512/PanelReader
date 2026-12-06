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
    private var documentLoaded = false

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

        val uri = Uri.parse(uriText)

        executor.execute {

            try {

                val input = contentResolver
                    .openInputStream(uri)
                    ?: throw IllegalStateException(
                        "Cannot read selected MHTML file."
                    )

                val bytes = input.use {
                    it.readBytes()
                }

                val document = MhtmlParser.parse(bytes)

                val directory = resourceManager.prepare(
                    document
                )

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
                        Uri.fromFile(directory).toString() + "/",
                        html,
                        "text/html",
                        "UTF-8",
                        null
                    )

                    documentLoaded = true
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

        val baseTag = Regex(
            "<base\\b[^>]*>",
            RegexOption.IGNORE_CASE
        )

        html = baseTag.replace(html, "")

        val localBase = Uri.fromFile(directory)
            .toString()
            .trimEnd('/') + "/"

        val injectedBase = """
            <base href="$localBase">
        """.trimIndent()

        val headPattern = Regex(
            "<head[^>]*>",
            RegexOption.IGNORE_CASE
        )

        html = if (headPattern.containsMatchIn(html)) {
            headPattern.replaceFirst(
                html
            ) {
                it.value + injectedBase
            }
        } else {
            "<head>$injectedBase</head>$html"
        }

        return html
    }

    private fun interceptLocalResource(
        url: String
    ): WebResourceResponse? {

        val uri = try {
            Uri.parse(url)
        } catch (_: Exception) {
            return null
        }

        val reference = when (
            uri.scheme?.lowercase(Locale.ROOT)
        ) {

            "file" -> {
                uri.lastPathSegment ?: return null
            }

            "cid" -> {
                "cid:${uri.schemeSpecificPart}"
            }

            else -> return null
        }

        val file = resourceManager.resolve(reference)
            ?: return null

        if (!file.exists() || !file.isFile) {
            return null
        }

        return try {

            WebResourceResponse(
                mimeTypeFor(file),
                "UTF-8",
                FileInputStream(file)
            )

        } catch (_: Exception) {
            null
        }
    }

    private fun mimeTypeFor(
        file: File
    ): String {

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

    private fun showError(
        message: String
    ) {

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

    override fun onBackPressed() {
        finish()
    }

    override fun onDestroy() {

        webView.stopLoading()
        webView.loadUrl("about:blank")
        webView.destroy()

        executor.shutdownNow()

        resourceManager.cleanupCurrent()

        super.onDestroy()
    }
}

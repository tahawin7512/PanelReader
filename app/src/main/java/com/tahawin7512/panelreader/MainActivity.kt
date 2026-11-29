
package com.tahawin7512.panelreader

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.github.barteksc.pdfviewer.PDFView
import java.util.zip.ZipInputStream

class MainActivity : Activity() {

    private lateinit var root: LinearLayout
    private lateinit var contentArea: FrameLayout
    private lateinit var statusText: TextView
    private lateinit var header: LinearLayout
    private lateinit var openButton: Button

    private var readerMode = false

    private val darkMode: Boolean
        get() = getSharedPreferences("settings", MODE_PRIVATE)
            .getBoolean("dark_mode", false)

    private val imageExtensions = setOf(
        "jpg", "jpeg", "png", "gif", "bmp", "webp"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    @Deprecated("Deprecated by Android")
    override fun onBackPressed() {
        if (readerMode) {
            showHome()
        } else {
            super.onBackPressed()
        }
    }

    private fun buildScreen() {
        val dark = darkMode

        val background = if (dark) {
            Color.rgb(20, 21, 27)
        } else {
            Color.rgb(245, 246, 250)
        }

        val foreground = if (dark) {
            Color.WHITE
        } else {
            Color.rgb(30, 32, 40)
        }

        window.statusBarColor = background
        window.navigationBarColor = background

        window.decorView.systemUiVisibility =
            if (dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(background)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }

        header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "Panel Reader"
            textSize = 23f
            setTextColor(foreground)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        header.addView(
            title,
            LinearLayout.LayoutParams(0, dp(52), 1f)
        )

        val themeButton = Button(this).apply {
            text = if (dark) "Light" else "Dark"

            setOnClickListener {
                getSharedPreferences("settings", MODE_PRIVATE)
                    .edit()
                    .putBoolean("dark_mode", !darkMode)
                    .apply()

                recreate()
            }
        }

        header.addView(themeButton)
        root.addView(header)

        openButton = Button(this).apply {
            text = "Open file"
            textSize = 16f

            backgroundTintList = ColorStateList.valueOf(
                Color.rgb(89, 107, 218)
            )

            setTextColor(Color.WHITE)

            setOnClickListener {
                openFilePicker()
            }
        }

        root.addView(
            openButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(52)
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
        )

        statusText = TextView(this).apply {
            text = "Choose a PDF, image, or CBZ file"
            textSize = 14f
            setTextColor(foreground)
            gravity = Gravity.CENTER_VERTICAL
        }

        root.addView(
            statusText,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(38)
            )
        )

        contentArea = FrameLayout(this).apply {
            setBackgroundColor(background)
        }

        root.addView(
            contentArea,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        setContentView(root)

        showMessage("Your comic reader is ready.")
    }

    private fun enterReaderMode() {
        readerMode = true

        header.visibility = View.GONE
        openButton.visibility = View.GONE
        statusText.visibility = View.GONE

        root.setPadding(0, 0, 0, 0)

        contentArea.setBackgroundColor(Color.BLACK)
    }

    private fun showHome() {
        readerMode = false

        header.visibility = View.VISIBLE
        openButton.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE

        root.setPadding(dp(14), dp(10), dp(14), dp(10))

        val background = if (darkMode) {
            Color.rgb(20, 21, 27)
        } else {
            Color.rgb(245, 246, 250)
        }

        contentArea.setBackgroundColor(background)

        showMessage("Your comic reader is ready.")
    }

    private fun openFilePicker() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"

            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf(
                    "application/pdf",
                    "image/*",
                    "application/zip",
                    "application/vnd.comicbook+zip",
                    "application/octet-stream"
                )
            )
        }

        startActivityForResult(picker, 1001)
    }

    @Deprecated("Deprecated by Android, kept for compatibility")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == 1001 && resultCode == RESULT_OK) {
            data?.data?.let {
                openUri(it)
            }
        }
    }

    private fun handleIncomingIntent(incoming: Intent?) {
        if (incoming == null) return

        val uri = when (incoming.action) {
            Intent.ACTION_VIEW -> incoming.data
            Intent.ACTION_SEND -> getSharedUri(incoming)
            else -> null
        }

        if (uri != null) {
            openUri(uri)
        }
    }

    @Suppress("DEPRECATION")
    private fun getSharedUri(incoming: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= 33) {
            incoming.getParcelableExtra(
                Intent.EXTRA_STREAM,
                Uri::class.java
            )
        } else {
            incoming.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    }

    private fun getDisplayName(uri: Uri): String {
        var name = ""

        try {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->

                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(
                        OpenableColumns.DISPLAY_NAME
                    )

                    if (index >= 0) {
                        name = cursor.getString(index) ?: ""
                    }
                }
            }
        } catch (_: Exception) {
        }

        return name.ifBlank {
            uri.lastPathSegment ?: "file"
        }
    }

    private fun openUri(uri: Uri) {
        val name = getDisplayName(uri)

        val extension = name
            .substringAfterLast('.', "")
            .lowercase()

        val mime = contentResolver.getType(uri) ?: ""

        when {
            extension == "pdf" ||
                mime == "application/pdf" -> {
                openPdf(uri)
            }

            extension in imageExtensions ||
                mime.startsWith("image/") -> {
                openImage(uri)
            }

            extension == "cbz" ||
                extension == "zip" ||
                mime == "application/zip" ||
                mime == "application/vnd.comicbook+zip" -> {
                openArchive(uri)
            }

            extension == "cbr" ||
                extension == "rar" -> {
                showMessage(
                    "RAR/CBR support is not available yet."
                )
            }

            else -> {
                showMessage(
                    "This file format is not supported yet."
                )
            }
        }
    }

    private fun openPdf(uri: Uri) {
        try {
            enterReaderMode()
            contentArea.removeAllViews()

            val pdfView = PDFView(this, null)

            contentArea.addView(
                pdfView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )

            pdfView.fromUri(uri)
                .enableSwipe(true)
                .pageFling(false)
                .load()

        } catch (error: Exception) {
            showMessage(
                "Could not open PDF: ${error.message}"
            )
        }
    }

    private fun openImage(uri: Uri) {
        enterReaderMode()

        Thread {
            try {
                val bitmap = contentResolver
                    .openInputStream(uri)
                    ?.use {
                        BitmapFactory.decodeStream(it)
                    }
                    ?: throw Exception("Image could not be decoded")

                runOnUiThread {
                    showSingleImage(bitmap)
                }

            } catch (error: Exception) {
                runOnUiThread {
                    showMessage(
                        "Could not open image: ${error.message}"
                    )
                }
            }
        }.start()
    }

    private fun showSingleImage(bitmap: Bitmap) {
        contentArea.removeAllViews()

        val scroll = ScrollView(this)

        val image = ImageView(this).apply {
            setImageBitmap(bitmap)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
        }

        scroll.addView(
            image,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        contentArea.addView(
            scroll,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun openArchive(uri: Uri) {
        enterReaderMode()

        Thread {
            try {
                val pages = mutableListOf<Pair<String, Bitmap>>()

                contentResolver.openInputStream(uri)?.use { stream ->

                    ZipInputStream(stream).use { zip ->

                        while (true) {
                            val entry = zip.nextEntry ?: break

                            if (!entry.isDirectory) {
                                val extension = entry.name
                                    .substringAfterLast('.', "")
                                    .lowercase()

                                if (extension in imageExtensions) {
                                    val bytes = zip.readBytes()

                                    val bitmap = BitmapFactory
                                        .decodeByteArray(
                                            bytes,
                                            0,
                                            bytes.size
                                        )

                                    if (bitmap != null) {
                                        pages.add(
                                            Pair(entry.name, bitmap)
                                        )
                                    }
                                }
                            }

                            zip.closeEntry()
                        }
                    }

                } ?: throw Exception("Cannot read archive")

                pages.sortBy {
                    it.first.lowercase()
                }

                if (pages.isEmpty()) {
                    throw Exception("No readable images found")
                }

                runOnUiThread {
                    showComicPages(pages)
                }

            } catch (error: Exception) {
                runOnUiThread {
                    showMessage(
                        "Could not open archive: ${error.message}"
                    )
                }
            }
        }.start()
    }

    private fun showComicPages(
        pages: List<Pair<String, Bitmap>>
    ) {
        contentArea.removeAllViews()

        val scroll = ScrollView(this)

        val pageContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        for ((_, bitmap) in pages) {

            val image = ImageView(this).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                adjustViewBounds = true
                setBackgroundColor(Color.BLACK)
            }

            pageContainer.addView(
                image,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(5)
                }
            )
        }

        scroll.addView(pageContainer)

        contentArea.addView(
            scroll,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun showMessage(message: String) {
        readerMode = false

        header.visibility = View.VISIBLE
        openButton.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE

        root.setPadding(dp(14), dp(10), dp(14), dp(10))

        val background = if (darkMode) {
            Color.rgb(20, 21, 27)
        } else {
            Color.rgb(245, 246, 250)
        }

        contentArea.setBackgroundColor(background)

        statusText.text = message
        contentArea.removeAllViews()

        val text = TextView(this).apply {
            this.text = message
            textSize = 17f
            gravity = Gravity.CENTER

            setTextColor(
                if (darkMode) Color.WHITE else Color.DKGRAY
            )

            setPadding(
                dp(24),
                dp(24),
                dp(24),
                dp(24)
            )
        }

        contentArea.addView(
            text,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun dp(value: Int): Int {
        return (
            value * resources.displayMetrics.density
        ).toInt()
    }
}

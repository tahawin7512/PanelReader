package com.tahawin7512.panelreader

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.github.barteksc.pdfviewer.PDFView
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream

class MainActivity : Activity() {

    private data class HistoryItem(
        val path: String,
        val name: String,
        val type: String,
        val page: Int
    )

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

    private val purple = Color.rgb(105, 83, 220)
    private val blue = Color.rgb(64, 125, 238)

    private val pageBackground: Int
        get() = if (darkMode) {
            Color.rgb(17, 19, 29)
        } else {
            Color.rgb(246, 247, 252)
        }

    private val mainTextColor: Int
        get() = if (darkMode) Color.WHITE else Color.rgb(32, 35, 49)

    private val secondaryTextColor: Int
        get() = if (darkMode) {
            Color.rgb(174, 180, 199)
        } else {
            Color.rgb(112, 117, 137)
        }

    private val historyPreferences
        get() = getSharedPreferences("reading_history", MODE_PRIVATE)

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

    // ------------------------------------------------
    // SCREEN
    // ------------------------------------------------

    private fun buildScreen() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(pageBackground)
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }

        header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brandArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(this).apply {
            text = "Panel Reader"
            textSize = 23f
            setTextColor(mainTextColor)
            typeface = Typeface.create(
                "sans-serif",
                Typeface.BOLD
            )
        }

        val subtitle = TextView(this).apply {
            text = "YOUR PERSONAL READING SPACE"
            textSize = 9f
            letterSpacing = 0.12f
            setTextColor(secondaryTextColor)
        }

        brandArea.addView(title)
        brandArea.addView(subtitle)

        header.addView(
            brandArea,
            LinearLayout.LayoutParams(0, dp(58), 1f)
        )

        val themeButton = TextView(this).apply {
            text = if (darkMode) "☀" else "☾"
            textSize = 23f
            gravity = Gravity.CENTER
            setTextColor(mainTextColor)
            background = roundedBackground(
                if (darkMode) Color.rgb(42, 45, 61)
                else Color.rgb(232, 234, 246),
                50
            )

            setOnClickListener {
                getSharedPreferences("settings", MODE_PRIVATE)
                    .edit()
                    .putBoolean("dark_mode", !darkMode)
                    .apply()

                recreate()
            }
        }

        header.addView(
            themeButton,
            LinearLayout.LayoutParams(dp(46), dp(46))
        )

        root.addView(header)

        contentArea = FrameLayout(this).apply {
            setBackgroundColor(pageBackground)
        }

        root.addView(
            contentArea,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        openButton = Button(this).apply {
            text = "OPEN A FILE     →"
            textSize = 15f
            letterSpacing = 0.06f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = gradientBackground(
                purple,
                blue,
                18
            )
            backgroundTintList = null
            isAllCaps = false

            setOnClickListener {
                openFilePicker()
            }
        }

        root.addView(
            openButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(58)
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(5)
            }
        )

        statusText = TextView(this).apply {
            text = "PDF  •  CBZ  •  IMAGES"
            textSize = 11f
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
            setTextColor(secondaryTextColor)
        }

        root.addView(
            statusText,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(27)
            )
        )

        setContentView(root)

        updateSystemBars()
        showHomeContent()
    }

    private fun showHomeContent() {
        contentArea.removeAllViews()
        contentArea.setBackgroundColor(pageBackground)

        val home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(20))
        }

        val welcome = TextView(this).apply {
            text = "WELCOME TO"
            textSize = 11f
            letterSpacing = 0.18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(purple)
        }

        home.addView(
            welcome,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(9)
            }
        )

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = gradientBackground(
                if (darkMode) Color.rgb(69, 54, 151)
                else Color.rgb(91, 75, 195),
                if (darkMode) Color.rgb(35, 91, 165)
                else Color.rgb(57, 119, 219),
                26
            )
            setPadding(dp(22), dp(26), dp(22), dp(26))
        }

        val illustration = FrameLayout(this).apply {
            background = roundedBackground(
                Color.argb(45, 255, 255, 255),
                24
            )
        }

        val bookIcon = TextView(this).apply {
            text = "▤"
            textSize = 76f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
        }

        illustration.addView(
            bookIcon,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        hero.addView(
            illustration,
            LinearLayout.LayoutParams(dp(116), dp(116)).apply {
                bottomMargin = dp(22)
            }
        )

        val heroTitle = TextView(this).apply {
            text = "Every story,\none page at a time."
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.create(
                "sans-serif",
                Typeface.BOLD
            )
            setLineSpacing(dp(3).toFloat(), 1f)
        }

        hero.addView(heroTitle)

        val heroDescription = TextView(this).apply {
            text = "A beautiful place for your comics\nand favorite PDF books."
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(231, 233, 255))
            setLineSpacing(dp(4).toFloat(), 1f)
        }

        hero.addView(
            heroDescription,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(13)
            }
        )

        home.addView(
            hero,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val sectionTitle = TextView(this).apply {
            text = "MADE FOR YOUR STORIES"
            textSize = 11f
            letterSpacing = 0.12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(secondaryTextColor)
        }

        home.addView(
            sectionTitle,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(24)
                bottomMargin = dp(10)
            }
        )

        val formats = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        addFormatCard(formats, "PDF", "Books")
        addFormatCard(formats, "CBZ", "Comics")
        addFormatCard(formats, "IMG", "Pictures")

        home.addView(
            formats,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(76)
            )
        )

        // Reading history section
        val historyHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val historyTitle = TextView(this).apply {
            text = "RECENTLY OPENED"
            textSize = 12f
            letterSpacing = 0.10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(mainTextColor)
        }

        historyHeader.addView(
            historyTitle,
            LinearLayout.LayoutParams(0, dp(40), 1f)
        )

        val clearButton = TextView(this).apply {
            text = "CLEAR ALL"
            textSize = 10f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(purple)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(4), dp(8))
            setOnClickListener {
                clearHistory()
            }
        }

        if (readHistory().isNotEmpty()) {
            historyHeader.addView(clearButton)
        }

        home.addView(
            historyHeader,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(42)
            ).apply {
                topMargin = dp(22)
            }
        )

        val historyItems = readHistory()

        if (historyItems.isEmpty()) {
            val emptyText = TextView(this).apply {
                text = "Your recently opened books and comics will appear here."
                textSize = 12f
                setTextColor(secondaryTextColor)
                setPadding(dp(14), dp(14), dp(14), dp(14))
                background = roundedBackground(
                    if (darkMode) Color.rgb(35, 38, 52)
                    else Color.WHITE,
                    14
                )            
            }
                
            home.addView(
                emptyText,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        } else {
            for (item in historyItems) {
                addHistoryRow(home, item)
            }
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }

        scroll.addView(
            home,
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

    private fun addFormatCard(
        parent: LinearLayout,
        format: String,
        description: String
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = roundedBackground(
                if (darkMode) Color.rgb(35, 38, 52)
                else Color.WHITE,
                15
            )
            elevation = dp(2).toFloat()
        }

        val formatText = TextView(this).apply {
            text = format
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(
                if (darkMode) Color.rgb(164, 151, 255)
                else purple
            )
        }

        val descriptionText = TextView(this).apply {
            text = description
            textSize = 11f
            setTextColor(secondaryTextColor)
        }

        card.addView(formatText)
        card.addView(descriptionText)

        val params = LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.MATCH_PARENT,
            1f
        )

        params.marginEnd = dp(7)
        params.marginStart = dp(7)

        parent.addView(card, params)
    }

    private fun addHistoryRow(
        parent: LinearLayout,
        item: HistoryItem
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBackground(
                if (darkMode) Color.rgb(35, 38, 52)
                else Color.WHITE,
                14
            )
            setPadding(dp(12), dp(8), dp(8), dp(8))
            elevation = dp(1).toFloat()
            isClickable = true
            setOnClickListener {
                openHistoryItem(item)
            }
        }

        val icon = TextView(this).apply {
            text = if (item.type == "pdf") "PDF" else "CBZ"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = roundedBackground(purple, 9)
        }

        row.addView(
            icon,
            LinearLayout.LayoutParams(dp(48), dp(42))
        )

        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(4), 0)
        }

        val fileName = TextView(this).apply {
            text = item.name
            textSize = 13f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(mainTextColor)
        }

        val progress = TextView(this).apply {
            text = "Page ${item.page + 1}  •  ${item.type.uppercase()}"
            textSize = 10f
            setTextColor(secondaryTextColor)
        }

        details.addView(fileName)
        details.addView(progress)

        row.addView(
            details,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        val deleteButton = TextView(this).apply {
            text = "×"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(secondaryTextColor)
            setPadding(dp(10), 0, dp(10), 0)
            setOnClickListener {
                deleteHistoryItem(item)
            }
        }

        row.addView(
            deleteButton,
            LinearLayout.LayoutParams(dp(40), dp(48))
        )

        parent.addView(
            row,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(64)
            ).apply {
                bottomMargin = dp(8)
            }
        )
    }

    // ------------------------------------------------
    // HISTORY STORAGE
    // ------------------------------------------------

    private fun readHistory(): MutableList<HistoryItem> {
        val result = mutableListOf<HistoryItem>()

        try {
            val json = historyPreferences.getString("items", "[]")
                ?: "[]"

            val array = JSONArray(json)

            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue

                val item = HistoryItem(
                    path = obj.optString("path"),
                    name = obj.optString("name"),
                    type = obj.optString("type"),
                    page = obj.optInt("page", 0)
                )

                if (item.path.isNotBlank() &&
                    item.type in listOf("pdf", "comic") &&
                    File(item.path).exists()
                ) {
                    result.add(item)
                }
            }
        } catch (_: Exception) {
        }

        return result
    }

    private fun saveHistory(items: List<HistoryItem>) {
        val array = JSONArray()

        for (item in items) {
            val obj = JSONObject()
            obj.put("path", item.path)
            obj.put("name", item.name)
            obj.put("type", item.type)
            obj.put("page", item.page)
            array.put(obj)
        }

        historyPreferences.edit()
            .putString("items", array.toString())
            .apply()
    }

    private fun addToHistory(item: HistoryItem) {
        val items = readHistory()

        val oldItems = items.filter {
            it.path != item.path
        }

        val updated = mutableListOf(item)
        updated.addAll(oldItems)

        while (updated.size > 10) {
            val removed = updated.removeAt(updated.lastIndex)
            try {
                File(removed.path).delete()
            } catch (_: Exception) {
            }
        }

        saveHistory(updated)
    }

    private fun updateHistoryPage(
        path: String?,
        page: Int
    ) {
        if (path == null || page < 0) return

        val items = readHistory()
        val index = items.indexOfFirst {
            it.path == path
        }

        if (index >= 0) {
            items[index] = items[index].copy(page = page)
            saveHistory(items)
        }
    }

    private fun deleteHistoryItem(item: HistoryItem) {
        val items = readHistory()
        val updated = items.filter {
            it.path != item.path
        }

        saveHistory(updated)

        try {
            File(item.path).delete()
        } catch (_: Exception) {
        }

        showHomeContent()
    }

    private fun clearHistory() {

        val items = readHistory()

        for (item in items) {
            try {
                File(item.path).delete()
            } catch (_: Exception) {
            }
        }

        historyPreferences.edit()
            .remove("items")
            .apply()

        showHomeContent()
    }

    private fun openHistoryItem(item: HistoryItem) {
        val file = File(item.path)

        if (!file.exists()) {
            deleteHistoryItem(item)
            showMessage("This saved file is no longer available.")
            return
        }

        val uri = Uri.fromFile(file)

        when (item.type) {
            "pdf" -> openPdf(uri, item.path, item.page)
            "comic" -> openArchive(uri, item.path, item.page)
        }
    }

    private fun saveFileToHistory(
        uri: Uri,
        name: String,
        type: String
    ) {
        Thread {
            try {
                val folder = File(filesDir, "reading_history")

                if (!folder.exists()) {
                    folder.mkdirs()
                }

                val extension = if (type == "pdf") "pdf" else "cbz"
                val destination = File(
                    folder,
                    "${UUID.randomUUID()}.$extension"
                )

                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destination).use { output ->
                        input.copyTo(output)
                    }
                } ?: throw Exception("Could not read the selected file")

                val item = HistoryItem(
                    path = destination.absolutePath,
                    name = name,
                    type = type,
                    page = 0
                )

                runOnUiThread {
                    addToHistory(item)

                    val savedUri = Uri.fromFile(destination)

                    if (type == "pdf") {
                        openPdf(savedUri, destination.absolutePath, 0)
                    } else {
                        openArchive(savedUri, destination.absolutePath, 0)
                    }
                }

            } catch (error: Exception) {
                runOnUiThread {
                    showMessage(
                        "Could not save file: ${error.message}"
                    )
                }
            }
        }.start()
    }

    private fun enterReaderMode() {
        readerMode = true

        header.visibility = View.GONE
        openButton.visibility = View.GONE
        statusText.visibility = View.GONE

        root.setPadding(0, 0, 0, 0)
        contentArea.setBackgroundColor(Color.BLACK)

        updateSystemBars()
    }

    private fun showHome() {
        readerMode = false

        header.visibility = View.VISIBLE
        openButton.visibility = View.VISIBLE
        statusText.visibility = View.VISIBLE

        root.setPadding(dp(20), dp(12), dp(20), dp(12))

        updateSystemBars()
        showHomeContent()
    }

    private fun updateSystemBars() {
        val background = if (readerMode) {
            Color.BLACK
        } else {
            pageBackground
        }

        window.statusBarColor = background
        window.navigationBarColor = background

        window.decorView.systemUiVisibility =
            if (!readerMode && !darkMode) {
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            } else {
                0
            }
    }

    private fun roundedBackground(
        color: Int,
        radius: Int
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun gradientBackground(
        startColor: Int,
        endColor: Int,
        radius: Int
    ): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(startColor, endColor)
        ).apply {
            cornerRadius = dp(radius).toFloat()
        }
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
                saveFileToHistory(uri, name, "pdf")
            }

            extension in imageExtensions ||
                mime.startsWith("image/") -> {
                openImage(uri)
            }

            extension == "cbz" ||
                extension == "zip" ||
                mime == "application/zip" ||
                mime == "application/vnd.comicbook+zip" -> {
                saveFileToHistory(uri, name, "comic")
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

    private fun openPdf(
        uri: Uri,
        historyPath: String? = null,
        startPage: Int = 0
    ) {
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

            val pageInfo = TextView(this).apply {
                text = ""
                textSize = 14f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(9), dp(16), dp(9))
                background = roundedBackground(
                    Color.argb(190, 45, 45, 55),
                    18
                )
                visibility = View.GONE
                alpha = 0f
            }

            val pageInfoParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            ).apply {
                bottomMargin = dp(24)
            }

            contentArea.addView(pageInfo, pageInfoParams)

            val hidePageInfo = Runnable {
                pageInfo.animate()
                    .alpha(0f)
                    .setDuration(180)
                    .withEndAction {
                        pageInfo.visibility = View.GONE
                    }
                    .start()
            }

            var currentPage = startPage.coerceAtLeast(0)
            var totalPages = 0

            fun showPageInfo() {
                pageInfo.text = if (totalPages > 0) {
                    "Page ${currentPage + 1} of $totalPages"
                } else {
                    "Page ${currentPage + 1}"
                }

                pageInfo.removeCallbacks(hidePageInfo)
                pageInfo.animate().cancel()
                pageInfo.visibility = View.VISIBLE
                pageInfo.alpha = 1f
                pageInfo.postDelayed(hidePageInfo, 1500L)
            }

            val tapDetector = GestureDetector(
                this,
                object : GestureDetector.SimpleOnGestureListener() {
                    override fun onSingleTapUp(e: MotionEvent): Boolean {
                        showPageInfo()
                        return true
                    }
                }
            )

            pdfView.setOnTouchListener { _, event ->
                tapDetector.onTouchEvent(event)
                false
            }

            pdfView.fromUri(uri)
                .defaultPage(currentPage)
                .enableSwipe(true)
                .pageFling(false)
                .onPageChange { page, pageCount ->
                    currentPage = page
                    totalPages = pageCount
                    updateHistoryPage(historyPath, page)
                    showPageInfo()
                }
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

    private fun openArchive(
        uri: Uri,
        historyPath: String? = null,
        startPage: Int = 0
    ) {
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

                                    val bitmap = BitmapFactory.decodeByteArray(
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
                } ?: throw Exception("Could not read archive")

                if (pages.isEmpty()) {
                    throw Exception("No readable comic pages found")
                }

                val sortedPages = pages.sortedBy {
                    it.first.lowercase()
                }

                runOnUiThread {
                    showComicPages(
                        sortedPages,
                        historyPath,
                        startPage
                    )
                }

            } catch (error: Exception) {
                runOnUiThread {
                    showMessage(
                        "Could not open comic: ${error.message}"
                    )
                }
            }
        }.start()
    }

    private fun showComicPages(
        pages: List<Pair<String, Bitmap>>,
        historyPath: String? = null,
        startPage: Int = 0
    ) {
        contentArea.removeAllViews()

        val scroll = ScrollView(this).apply {
            isFillViewport = false
            setBackgroundColor(Color.BLACK)
        }

        val pageContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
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
                    bottomMargin = dp(2)
                }
            )
        }

        scroll.addView(
            pageContainer,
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

        scroll.setOnScrollChangeListener {
                _, _, scrollY, _, _ ->

            var currentPage = 0

            for (i in 0 until pageContainer.childCount) {
                val child = pageContainer.getChildAt(i)

                if (child.bottom > scrollY) {
                    currentPage = i
                    break
                }

                currentPage = i
            }

            updateHistoryPage(historyPath, currentPage)
        }

        scroll.post {
            val safePage = startPage.coerceIn(0, pages.lastIndex)
            val target = pageContainer.getChildAt(safePage)

            if (target != null) {
                scroll.scrollTo(0, target.top)
            }
        }
    }

    private fun showMessage(message: String) {
        showHome()
        statusText.text = message
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
} 

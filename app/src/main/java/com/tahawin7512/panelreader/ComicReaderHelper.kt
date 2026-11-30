
package com.tahawin7512.panelreader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.util.AttributeSet
import android.util.LruCache
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.concurrent.Executors
import java.util.zip.ZipFile
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private data class ComicPageInfo(
    val name: String,
    val width: Int,
    val height: Int
)

/**
 * ImageView with pinch zoom and drag support.
 * Normal vertical gestures are passed to RecyclerView.
 */
private class ZoomComicImageView @JvmOverloads constructor(
    context: android.content.Context,
    attrs: AttributeSet? = null
) : ImageView(context, attrs) {

    private val imageMatrixValue = Matrix()
    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val factor = detector.scaleFactor
                val newScale = currentScale * factor

                if (newScale > 1f) {
                    val allowedFactor = when {
                        newScale > maxScale ->
                            maxScale / currentScale
                        newScale < minScale ->
                            minScale / currentScale
                        else -> factor
                    }

                    imageMatrixValue.postScale(
                        allowedFactor,
                        allowedFactor,
                        detector.focusX,
                        detector.focusY
                    )

                    currentScale *= allowedFactor
                    imageMatrix = imageMatrixValue
                    parent?.requestDisallowInterceptTouchEvent(true)
                }

                return true
            }
        }
    )

    private var currentScale = 1f
    private val minScale = 1f
    private val maxScale = 5f

    private var lastX = 0f
    private var lastY = 0f
    private var isDragging = false
    private var isPinching = false

    init {
        scaleType = ScaleType.MATRIX
        setBackgroundColor(Color.BLACK)
        isClickable = true
        isFocusable = true
    }

    fun setComicBitmap(bitmap: Bitmap?) {
        setImageBitmap(bitmap)

        currentScale = 1f
        imageMatrixValue.reset()
        imageMatrix = imageMatrixValue

        if (bitmap != null) {
            post {
                fitImageToView(bitmap)
            }
        }
    }

    private fun fitImageToView(bitmap: Bitmap) {
        if (width <= 0 || height <= 0) return

        val scaleX = width.toFloat() / bitmap.width
        val scaleY = height.toFloat() / bitmap.height
        val fitScale = min(scaleX, scaleY)

        val displayedWidth = bitmap.width * fitScale
        val displayedHeight = bitmap.height * fitScale

        val translateX = (width - displayedWidth) / 2f
        val translateY = (height - displayedHeight) / 2f

        imageMatrixValue.reset()
        imageMatrixValue.setScale(fitScale, fitScale)
        imageMatrixValue.postTranslate(translateX, translateY)

        currentScale = 1f
        imageMatrix = imageMatrixValue
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                isDragging = true
                isPinching = false

                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                isPinching = true
                isDragging = false

                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2 || isPinching) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }

                if (currentScale > 1.01f && isDragging) {
                    parent?.requestDisallowInterceptTouchEvent(true)

                    val dx = event.x - lastX
                    val dy = event.y - lastY

                    imageMatrixValue.postTranslate(dx, dy)
                    imageMatrix = imageMatrixValue

                    lastX = event.x
                    lastY = event.y
                    return true
                }

                // At normal zoom, allow RecyclerView to scroll vertically.
                parent?.requestDisallowInterceptTouchEvent(false)
                lastX = event.x
                lastY = event.y
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                isPinching = false
                isDragging = false

                if (currentScale <= 1.01f) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                } else {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }

                return true
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                isPinching = false

                parent?.requestDisallowInterceptTouchEvent(
                    currentScale > 1.01f
                )

                performClick()
                return true
            }
        }

        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

private class ComicPageAdapter(
    private val zipFilePath: String,
    private val pages: List<ComicPageInfo>,
    private val pageWidth: Int
) : RecyclerView.Adapter<ComicPageAdapter.PageViewHolder>() {

    private val executor = Executors.newFixedThreadPool(2)

    private val bitmapCache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
    ) {
        override fun sizeOf(key: String, bitmap: Bitmap): Int {
            return bitmap.byteCount / 1024
        }
    }

    inner class PageViewHolder(
        val image: ZoomComicImageView
    ) : RecyclerView.ViewHolder(image)

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int
    ): PageViewHolder {

        val imageView = ZoomComicImageView(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            scaleType = ImageView.ScaleType.MATRIX
            setBackgroundColor(Color.BLACK)
        }

        return PageViewHolder(imageView)
    }

    override fun getItemCount(): Int = pages.size

    override fun onBindViewHolder(
        holder: PageViewHolder,
        position: Int
    ) {
        val page = pages[position]

        val calculatedHeight = if (page.width > 0) {
            (pageWidth.toFloat() * page.height / page.width)
                .toInt()
                .coerceAtLeast(200)
        } else {
            (pageWidth * 1.45f).toInt()
        }

        holder.image.layoutParams = holder.image.layoutParams.apply {
            height = calculatedHeight
        }

        holder.image.tag = page.name
        holder.image.setComicBitmap(null)

        val cachedBitmap = bitmapCache.get(page.name)

        if (cachedBitmap != null && !cachedBitmap.isRecycled) {
            holder.image.setComicBitmap(cachedBitmap)
            return
        }

        executor.execute {
            val bitmap = decodeComicPage(page.name)

            if (bitmap != null) {
                bitmapCache.put(page.name, bitmap)

                holder.image.post {
                    if (holder.image.tag == page.name) {
                        holder.image.setComicBitmap(bitmap)
                    }
                }
            }
        }
    }

    override fun onViewRecycled(holder: PageViewHolder) {
        holder.image.tag = null
        holder.image.setComicBitmap(null)
        super.onViewRecycled(holder)
    }

    private fun decodeComicPage(entryName: String): Bitmap? {
        return try {
            ZipFile(File(zipFilePath)).use { zip ->
                val entry = zip.getEntry(entryName) ?: return null

                val boundsOptions = BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }

                zip.getInputStream(entry).use { input ->
                    BitmapFactory.decodeStream(
                        input,
                        null,
                        boundsOptions
                    )
                }

                val sampleSize = calculateSampleSize(
                    boundsOptions.outWidth,
                    pageWidth * 2
                )

                val decodeOptions = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }

                zip.getInputStream(entry).use { input ->
                    BitmapFactory.decodeStream(
                        input,
                        null,
                        decodeOptions
                    )
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun calculateSampleSize(
        originalWidth: Int,
        targetWidth: Int
    ): Int {
        if (originalWidth <= 0 || targetWidth <= 0) return 1

        var sampleSize = 1

        while (originalWidth / (sampleSize * 2) >= targetWidth) {
            sampleSize *= 2
        }

        return sampleSize.coerceAtLeast(1)
    }
}

fun MainActivity.openArchive(
    uri: Uri,
    historyPath: String?,
    page: Int = 0
) {
    enterReaderMode()
    updateHistoryPage(historyPath, page)

    Thread {
        try {
            var archiveFile: File? = null

            if (!historyPath.isNullOrEmpty()) {
                val existingFile = File(historyPath)

                if (existingFile.exists()) {
                    archiveFile = existingFile
                }
            }

            if (archiveFile == null) {
                val copiedFile = File(
                    cacheDir,
                    "temp_comic_${System.currentTimeMillis()}.cbz"
                )

                val input = contentResolver.openInputStream(uri)
                    ?: throw Exception("Could not read comic file")

                input.use {
                    copiedFile.outputStream().use { output ->
                        it.copyTo(output)
                    }
                }

                archiveFile = copiedFile
            }

            val finalFile = archiveFile
                ?: throw Exception("Comic file not found")

            val imageNames = mutableListOf<String>()

            ZipFile(finalFile).use { zip ->
                val entries = zip.entries()

                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()

                    if (!entry.isDirectory && isComicImage(entry.name)) {
                        imageNames.add(entry.name)
                    }
                }
            }

            imageNames.sortWith(
                Comparator { first, second ->
                    naturalCompare(first, second)
                }
            )

            if (imageNames.isEmpty()) {
                runOnUiThread {
                    showMessage("No images found in archive")
                }
                return@Thread
            }

            val pageInfo = mutableListOf<ComicPageInfo>()

            ZipFile(finalFile).use { zip ->
                for (name in imageNames) {
                    val entry = zip.getEntry(name) ?: continue

                    val options = BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }

                    zip.getInputStream(entry).use { input ->
                        BitmapFactory.decodeStream(
                            input,
                            null,
                            options
                        )
                    }

                    pageInfo.add(
                        ComicPageInfo(
                            name = name,
                            width = options.outWidth,
                            height = options.outHeight
                        )
                    )
                }
            }

            val validHistoryPath = historyPath ?: uri.toString()

            runOnUiThread {
                showComicPagesOptimized(
                    finalFile.absolutePath,
                    validHistoryPath,
                    pageInfo,
                    page
                )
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

private fun isComicImage(fileName: String): Boolean {
    val name = fileName.lowercase()

    return name.endsWith(".jpg") ||
        name.endsWith(".jpeg") ||
        name.endsWith(".png") ||
        name.endsWith(".webp") ||
        name.endsWith(".bmp") ||
        name.endsWith(".gif")
}

private fun naturalCompare(
    first: String,
    second: String
): Int {
    val firstParts = Regex("(\\d+|\\D+)")
        .findAll(first.lowercase())
        .map { it.value }
        .toList()

    val secondParts = Regex("(\\d+|\\D+)")
        .findAll(second.lowercase())
        .map { it.value }
        .toList()

    val count = min(firstParts.size, secondParts.size)

    for (i in 0 until count) {
        val a = firstParts[i]
        val b = secondParts[i]

        val result = if (
            a.all { it.isDigit() } &&
            b.all { it.isDigit() }
        ) {
            val numberA = a.trimStart('0').ifEmpty { "0" }
            val numberB = b.trimStart('0').ifEmpty { "0" }

            when {
                numberA.length != numberB.length ->
                    numberA.length.compareTo(numberB.length)

                else -> numberA.compareTo(numberB)
            }
        } else {
            a.compareTo(b)
        }

        if (result != 0) return result
    }

    return firstParts.size.compareTo(secondParts.size)
}

fun MainActivity.showComicPagesOptimized(
    cacheFilePath: String,
    historyPath: String,
    imageNames: List<ComicPageInfo>,
    targetPage: Int
) {
    contentArea.removeAllViews()

    val recyclerView = RecyclerView(this).apply {
        setBackgroundColor(Color.BLACK)
        layoutManager = LinearLayoutManager(
            this@showComicPagesOptimized,
            RecyclerView.VERTICAL,
            false
        )
        itemAnimator = null
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    val screenWidth = resources.displayMetrics.widthPixels

    val adapter = ComicPageAdapter(
        cacheFilePath,
        imageNames,
        screenWidth
    )

    recyclerView.adapter = adapter

    contentArea.addView(
        recyclerView,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )

    val safePage = targetPage.coerceIn(
        0,
        imageNames.lastIndex
    )

    val layoutManager = recyclerView.layoutManager
        as LinearLayoutManager

    recyclerView.post {
        layoutManager.scrollToPositionWithOffset(
            safePage,
            0
        )
    }

    var lastSavedPage = -1

    recyclerView.addOnScrollListener(
        object : RecyclerView.OnScrollListener() {

            override fun onScrollStateChanged(
                recyclerView: RecyclerView,
                newState: Int
            ) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    saveCurrentComicPage()
                }
            }

            override fun onScrolled(
                recyclerView: RecyclerView,
                dx: Int,
                dy: Int
            ) {
                if (recyclerView.scrollState ==
                    RecyclerView.SCROLL_STATE_IDLE
                ) {
                    saveCurrentComicPage()
                }
            }

            private fun saveCurrentComicPage() {
                val currentPage =
                    layoutManager.findFirstVisibleItemPosition()

                if (
                    currentPage != RecyclerView.NO_POSITION &&
                    currentPage != lastSavedPage
                ) {
                    lastSavedPage = currentPage
                    updateHistoryPage(historyPath, currentPage)
                }
            }
        }
    )
}

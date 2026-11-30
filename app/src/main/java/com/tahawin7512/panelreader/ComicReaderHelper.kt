package com.tahawin7512.panelreader

import android.animation.ValueAnimator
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
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.concurrent.Executors
import java.util.zip.ZipFile
import kotlin.math.abs
import kotlin.math.min

data class ComicPageInfo(
    val name: String,
    val width: Int,
    val height: Int
)

private class ZoomComicImageView @JvmOverloads constructor(
    context: android.content.Context,
    attrs: AttributeSet? = null
) : ImageView(context, attrs) {

    private val imageMatrixValue = Matrix()
    private var bitmapReference: Bitmap? = null

    private var currentScale = 1f
    private val minScale = 1f
    private val maxScale = 5f
    private val doubleTapScale = 2.5f

    private var lastX = 0f
    private var lastY = 0f
    private var isDragging = false
    private var isPinching = false

    private var zoomAnimator: ValueAnimator? = null

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {

            override fun onScaleBegin(
                detector: ScaleGestureDetector
            ): Boolean {
                zoomAnimator?.cancel()
                parent?.requestDisallowInterceptTouchEvent(true)
                isPinching = true
                return true
            }

            override fun onScale(
                detector: ScaleGestureDetector
            ): Boolean {

                val newScale = (currentScale * detector.scaleFactor)
                    .coerceIn(minScale, maxScale)

                val allowedFactor = newScale / currentScale

                if (abs(allowedFactor - 1f) > 0.0001f) {

                    imageMatrixValue.postScale(
                        allowedFactor,
                        allowedFactor,
                        detector.focusX,
                        detector.focusY
                    )

                    currentScale = newScale

                    clampImagePosition()
                    imageMatrix = imageMatrixValue
                }

                return true
            }

            override fun onScaleEnd(
                detector: ScaleGestureDetector
            ) {
                isPinching = false

                if (currentScale <= 1.01f) {
                    resetToFit()
                }
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {

            override fun onDown(e: MotionEvent): Boolean {
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {

                val targetScale = if (currentScale > 1.05f) {
                    1f
                } else {
                    doubleTapScale
                }

                animateZoomTo(
                    targetScale,
                    e.x,
                    e.y
                )

                return true
            }
        }
    )

    init {
        scaleType = ScaleType.MATRIX
        setBackgroundColor(Color.BLACK)
        isClickable = true
        isFocusable = true
    }

    fun setComicBitmap(bitmap: Bitmap?) {

        zoomAnimator?.cancel()

        bitmapReference = bitmap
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

        imageMatrixValue.setScale(
            fitScale,
            fitScale
        )

        imageMatrixValue.postTranslate(
            translateX,
            translateY
        )

        currentScale = 1f
        imageMatrix = imageMatrixValue
    }

    private fun resetToFit() {

        val bitmap = bitmapReference ?: return

        zoomAnimator?.cancel()

        currentScale = 1f
        fitImageToView(bitmap)
    }

    private fun animateZoomTo(
        targetScale: Float,
        focusX: Float,
        focusY: Float
    ) {

        zoomAnimator?.cancel()

        val safeTarget = targetScale.coerceIn(
            minScale,
            maxScale
        )

        val startScale = currentScale

        if (abs(startScale - safeTarget) < 0.01f) {
            return
        }

        zoomAnimator = ValueAnimator.ofFloat(
            startScale,
            safeTarget
        ).apply {

            duration = 200
            interpolator = DecelerateInterpolator()

            addUpdateListener { animator ->

                val newScale = animator.animatedValue as Float

                if (currentScale > 0f) {

                    val factor = newScale / currentScale

                    imageMatrixValue.postScale(
                        factor,
                        factor,
                        focusX,
                        focusY
                    )

                    currentScale = newScale

                    clampImagePosition()
                    imageMatrix = imageMatrixValue
                }
            }

            start()
        }
    }

    private fun clampImagePosition() {

        val bitmap = bitmapReference ?: return

        if (width <= 0 || height <= 0) return

        val values = FloatArray(9)
        imageMatrixValue.getValues(values)

        val scaleX = values[Matrix.MSCALE_X]
        val scaleY = values[Matrix.MSCALE_Y]

        val imageWidth = bitmap.width * scaleX
        val imageHeight = bitmap.height * scaleY

        val currentX = values[Matrix.MTRANS_X]
        val currentY = values[Matrix.MTRANS_Y]

        val correctedX = when {
            imageWidth <= width ->
                (width - imageWidth) / 2f

            currentX > 0f ->
                0f

            currentX + imageWidth < width ->
                width - imageWidth

            else ->
                currentX
        }

        val correctedY = when {
            imageHeight <= height ->
                (height - imageHeight) / 2f

            currentY > 0f ->
                0f

            currentY + imageHeight < height ->
                height - imageHeight

            else ->
                currentY
        }

        imageMatrixValue.postTranslate(
            correctedX - currentX,
            correctedY - currentY
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {

        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {

                zoomAnimator?.cancel()

                lastX = event.x
                lastY = event.y

                isDragging = true
                isPinching = false

                parent?.requestDisallowInterceptTouchEvent(
                    currentScale > 1.01f
                )

                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {

                isPinching = true
                isDragging = false

                parent?.requestDisallowInterceptTouchEvent(true)


private class ZoomComicImageView @JvmOverloads constructor(
    context: android.content.Context,
    attrs: AttributeSet? = null
) : ImageView(context, attrs) {

    private val imageMatrixValue = Matrix()
    private var bitmapReference: Bitmap? = null

    private var currentScale = 1f
    private val minScale = 1f
    private val maxScale = 5f
    private val doubleTapScale = 2.5f

    private var lastX = 0f
    private var lastY = 0f
    private var isDragging = false
    private var isPinching = false

    private var lastTapTime = 0L
    private var lastTapX = 0f
    private var lastTapY = 0f

    private val doubleTapTimeout =
        android.view.ViewConfiguration.getDoubleTapTimeout().toLong()

    private val doubleTapSlop =
        android.view.ViewConfiguration.get(context).scaledTouchSlop * 2f

    private var zoomAnimator: ValueAnimator? = null

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {

            override fun onScaleBegin(
                detector: ScaleGestureDetector
            ): Boolean {
                zoomAnimator?.cancel()
                parent?.requestDisallowInterceptTouchEvent(true)
                isPinching = true
                lastTapTime = 0L
                return true
            }

            override fun onScale(
                detector: ScaleGestureDetector
            ): Boolean {

                val newScale = (currentScale * detector.scaleFactor)
                    .coerceIn(minScale, maxScale)

                val allowedFactor = newScale / currentScale

                if (abs(allowedFactor - 1f) > 0.0001f) {

                    imageMatrixValue.postScale(
                        allowedFactor,
                        allowedFactor,
                        detector.focusX,
                        detector.focusY
                    )

                    currentScale = newScale

                    clampImagePosition()
                    imageMatrix = imageMatrixValue
                }

                return true
            }

            override fun onScaleEnd(
                detector: ScaleGestureDetector
            ) {
                isPinching = false

                if (currentScale <= 1.01f) {
                    resetToFit()
                }
            }
        }
    )

    init {
        scaleType = ScaleType.MATRIX
        setBackgroundColor(Color.BLACK)
        isClickable = true
        isFocusable = true
    }

    fun setComicBitmap(bitmap: Bitmap?) {

        zoomAnimator?.cancel()

        bitmapReference = bitmap
        setImageBitmap(bitmap)

        currentScale = 1f
        lastTapTime = 0L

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

        imageMatrixValue.setScale(
            fitScale,
            fitScale
        )

        imageMatrixValue.postTranslate(
            translateX,
            translateY
        )

        currentScale = 1f
        imageMatrix = imageMatrixValue
    }

    private fun resetToFit() {

        val bitmap = bitmapReference ?: return

        zoomAnimator?.cancel()

        currentScale = 1f
        fitImageToView(bitmap)
    }

    private fun animateZoomTo(
        targetScale: Float,
        focusX: Float,
        focusY: Float
    ) {

        zoomAnimator?.cancel()

        val safeTarget = targetScale.coerceIn(
            minScale,
            maxScale
        )

        val startScale = currentScale

        if (abs(startScale - safeTarget) < 0.01f) {
            return
        }

        zoomAnimator = ValueAnimator.ofFloat(
            startScale,
            safeTarget
        ).apply {

            duration = 220
            interpolator = DecelerateInterpolator()

            addUpdateListener { animator ->

                val newScale = animator.animatedValue as Float

                if (currentScale > 0f) {

                    val factor = newScale / currentScale

                    imageMatrixValue.postScale(
                        factor,
                        factor,
                        focusX,
                        focusY
                    )

                    currentScale = newScale

                    clampImagePosition()
                    imageMatrix = imageMatrixValue
                }
            }

            start()
        }
    }

    private fun handleDoubleTap(
        x: Float,
        y: Float
    ) {

        val targetScale = if (currentScale > 1.05f) {
            1f
        } else {
            doubleTapScale
        }

        animateZoomTo(
            targetScale,
            x,
            y
        )
    }

    private fun clampImagePosition() {

        val bitmap = bitmapReference ?: return

        if (width <= 0 || height <= 0) return

        val values = FloatArray(9)
        imageMatrixValue.getValues(values)

        val scaleX = values[Matrix.MSCALE_X]
        val scaleY = values[Matrix.MSCALE_Y]

        val imageWidth = bitmap.width * scaleX
        val imageHeight = bitmap.height * scaleY

        val currentX = values[Matrix.MTRANS_X]
        val currentY = values[Matrix.MTRANS_Y]

        val correctedX = when {
            imageWidth <= width ->
                (width - imageWidth) / 2f

            currentX > 0f ->
                0f

            currentX + imageWidth < width ->
                width - imageWidth

            else ->
                currentX
        }

        val correctedY = when {
            imageHeight <= height ->
                (height - imageHeight) / 2f

            currentY > 0f ->
                0f

            currentY + imageHeight < height ->
                height - imageHeight

            else ->
                currentY
        }

        imageMatrixValue.postTranslate(
            correctedX - currentX,
            correctedY - currentY
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {

        scaleDetector.onTouchEvent(event)

        when (event.actionMasked) {

            MotionEvent.ACTION_DOWN -> {

                zoomAnimator?.cancel()

                lastX = event.x
                lastY = event.y

                isDragging = true
                isPinching = false

                parent?.requestDisallowInterceptTouchEvent(
                    currentScale > 1.01f
                )

                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {

                isPinching = true
                isDragging = false
                lastTapTime = 0L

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

                    clampImagePosition()
                    imageMatrix = imageMatrixValue

                    lastX = event.x
                    lastY = event.y

                    return true
                }

                parent?.requestDisallowInterceptTouchEvent(false)

                lastX = event.x
                lastY = event.y

                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {

                isPinching = false
                isDragging = false

                parent?.requestDisallowInterceptTouchEvent(
                    currentScale > 1.01f
                )

                return true
            }

            MotionEvent.ACTION_UP -> {

                isDragging = false

                if (!isPinching && event.pointerCount == 1) {

                    val currentTime = event.eventTime

                    val deltaTime = currentTime - lastTapTime

                    val dx = event.x - lastTapX
                    val dy = event.y - lastTapY

                    val distanceSquared = dx * dx + dy * dy

                    val isDoubleTap =
                        lastTapTime != 0L &&
                        deltaTime in 1..doubleTapTimeout &&
                        distanceSquared <= doubleTapSlop * doubleTapSlop

                    if (isDoubleTap) {

                        lastTapTime = 0L

                        handleDoubleTap(
                            event.x,
                            event.y
                        )

                    } else {

                        lastTapTime = currentTime
                        lastTapX = event.x
                        lastTapY = event.y
                    }
                }

                isPinching = false

                parent?.requestDisallowInterceptTouchEvent(
                    currentScale > 1.01f
                )

                performClick()

                return true
            }

            MotionEvent.ACTION_CANCEL -> {

                isDragging = false
                isPinching = false
                lastTapTime = 0L

                parent?.requestDisallowInterceptTouchEvent(
                    currentScale > 1.01f
                )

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

                val entry = zip.getEntry(entryName)
                    ?: return null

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

                else ->
                    numberA.compareTo(numberB)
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

    val screenWidth = (
        contentArea.width.takeIf { it > 0 }
            ?: resources.displayMetrics.widthPixels
        ).coerceAtLeast(1)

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

    var hasRestoredPosition = false
    var lastSavedPage = safePage

    val saveHandler = android.os.Handler(
        android.os.Looper.getMainLooper()
    )

    fun findPageAtViewportCenter(): Int {

        val centerY = recyclerView.height / 2

        var closestPosition = RecyclerView.NO_POSITION
        var smallestDistance = Int.MAX_VALUE

        for (i in 0 until layoutManager.childCount) {

            val child = layoutManager.getChildAt(i) ?: continue

            val position = recyclerView.getChildAdapterPosition(child)

            if (position == RecyclerView.NO_POSITION) continue

            val top = layoutManager.getDecoratedTop(child)
            val bottom = layoutManager.getDecoratedBottom(child)

            if (centerY in top..bottom) {
                return position
            }

            val childCenter = (top + bottom) / 2
            val distance = abs(childCenter - centerY)

            if (distance < smallestDistance) {

                smallestDistance = distance
                closestPosition = position
            }
        }

        return closestPosition
    }

    fun saveCurrentComicPage() {

        if (!hasRestoredPosition) return

        val currentPage = findPageAtViewportCenter()

        if (
            currentPage != RecyclerView.NO_POSITION &&
            currentPage != lastSavedPage
        ) {

            lastSavedPage = currentPage

            updateHistoryPage(
                historyPath,
                currentPage
            )
        }
    }

    val saveRunnable = Runnable {
        saveCurrentComicPage()
    }

    // بازگرداندن صفحه قبلی مطالعه
    recyclerView.post {

        layoutManager.scrollToPositionWithOffset(
            safePage,
            0
        )

        recyclerView.post {

            hasRestoredPosition = true
            lastSavedPage = safePage
        }
    }

    recyclerView.addOnScrollListener(
        object : RecyclerView.OnScrollListener() {

            override fun onScrolled(
                recyclerView: RecyclerView,
                dx: Int,
                dy: Int
            ) {

                if (!hasRestoredPosition) return

                saveHandler.removeCallbacks(saveRunnable)

                saveHandler.postDelayed(
                    saveRunnable,
                    300
                )
            }

            override fun onScrollStateChanged(
                recyclerView: RecyclerView,
                newState: Int
            ) {

                if (newState == RecyclerView.SCROLL_STATE_IDLE) {

                    saveHandler.removeCallbacks(saveRunnable)

                    saveCurrentComicPage()
                }
            }
        }
    )
}

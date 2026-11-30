package com.tahawin7512.panelreader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PointF
import android.net.Uri
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.max
import kotlin.math.min

private data class ComicPageInfo(
    val name: String,
    val width: Int,
    val height: Int
)

fun MainActivity.openArchive(uri: Uri, historyPath: String?, page: Int = 0) {
    enterReaderMode()

    Thread {
        try {
            val existing = historyPath
                ?.takeIf { it.isNotBlank() }
                ?.let { File(it).takeIf(File::exists) }

            val archive = existing ?: File(
                cacheDir,
                "temp_comic_${System.currentTimeMillis()}.cbz"
            ).also { destination ->
                contentResolver.openInputStream(uri)?.use { input ->
                    destination.outputStream().use { output -> input.copyTo(output) }
                } ?: throw Exception("Could not read comic archive")
            }

            if (!archive.exists() || archive.length() == 0L) {
                throw Exception("Comic file is empty or missing")
            }

            val pages = readComicPageInfo(archive)
            if (pages.isEmpty()) {
                throw Exception("No supported images found in archive")
            }

            val stablePath = historyPath ?: archive.absolutePath
            runOnUiThread {
                showComicRecycler(archive, stablePath, pages, page)
            }
        } catch (error: Exception) {
            runOnUiThread {
                showMessage("Could not open archive: ${error.message}")
            }
        }
    }.start()
}

private fun readComicPageInfo(file: File): List<ComicPageInfo> {
    val result = mutableListOf<ComicPageInfo>()
    ZipFile(file).use { zip ->
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (entry.isDirectory || !isComicImage(entry.name)) continue

            try {
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                zip.getInputStream(entry).use { input ->
                    BitmapFactory.decodeStream(input, null, options)
                }
                if (options.outWidth > 0 && options.outHeight > 0) {
                    result.add(
                        ComicPageInfo(entry.name, options.outWidth, options.outHeight)
                    )
                }
            } catch (_: Exception) {
            }
        }
    }
    return result.sortedWith { a, b -> naturalCompare(a.name, b.name) }
}

private fun isComicImage(name: String): Boolean {
    val lower = name.lowercase()
    return lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
        lower.endsWith(".png") || lower.endsWith(".webp") ||
        lower.endsWith(".gif") || lower.endsWith(".bmp")
}

private fun naturalCompare(first: String, second: String): Int {
    val a = Regex("\\d+|\\D+").findAll(first.lowercase()).map { it.value }.toList()
    val b = Regex("\\d+|\\D+").findAll(second.lowercase()).map { it.value }.toList()
    for (i in 0 until min(a.size, b.size)) {
        val x = a[i]
        val y = b[i]
        val comparison = if (x.all(Char::isDigit) && y.all(Char::isDigit)) {
            x.toBigInteger().compareTo(y.toBigInteger())
        } else {
            x.compareTo(y)
        }
        if (comparison != 0) return comparison
    }
    return a.size.compareTo(b.size)
}

private fun MainActivity.showComicRecycler(
    archive: File,
    historyPath: String,
    pages: List<ComicPageInfo>,
    targetPage: Int
) {
    contentArea.removeAllViews()
    contentArea.setBackgroundColor(android.graphics.Color.BLACK)

    val recycler = RecyclerView(this).apply {
        layoutManager = LinearLayoutManager(this@showComicRecycler)
        setBackgroundColor(android.graphics.Color.BLACK)
        itemAnimator = null
        setHasFixedSize(false)
        adapter = ComicPageAdapter(archive, pages, resources.displayMetrics.widthPixels)
    }

    contentArea.addView(
        recycler,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )

    val safePage = targetPage.coerceIn(0, pages.lastIndex)
    val layoutManager = recycler.layoutManager as LinearLayoutManager
    recycler.post {
        layoutManager.scrollToPositionWithOffset(safePage, 0)
        updateHistoryPage(historyPath, safePage)
    }

    var lastSavedPage = safePage
    recycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
            if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                val current = layoutManager.findFirstVisibleItemPosition()
                if (current != RecyclerView.NO_POSITION && current != lastSavedPage) {
                    lastSavedPage = current
                    updateHistoryPage(historyPath, current)
                }
            }
        }

        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            val current = layoutManager.findFirstVisibleItemPosition()
            if (current != RecyclerView.NO_POSITION && current != lastSavedPage) {
                lastSavedPage = current
                updateHistoryPage(historyPath, current)
            }
        }
    })
}

private class ComicPageAdapter(
    private val archive: File,
    private val pages: List<ComicPageInfo>,
    private val screenWidth: Int
) : RecyclerView.Adapter<ComicPageAdapter.PageHolder>() {

    private val cache = object : android.util.LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.byteCount / 1024
    }

    private val executor = java.util.concurrent.Executors.newFixedThreadPool(2)

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int): Long =
        pages[position].name.hashCode().toLong()

    class PageHolder(val image: ZoomComicImageView) : RecyclerView.ViewHolder(image)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder {
        val image = ZoomComicImageView(parent.context).apply {
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            scaleType = ImageView.ScaleType.MATRIX
            setBackgroundColor(android.graphics.Color.BLACK)
        }
        return PageHolder(image)
    }

    override fun onBindViewHolder(holder: PageHolder, position: Int) {
        val info = pages[position]
        val width = max(1, screenWidth)
        val height = max(1, (width.toFloat() * info.height / info.width).toInt())
        holder.image.layoutParams = holder.image.layoutParams.apply {
            this.width = ViewGroup.LayoutParams.MATCH_PARENT
            this.height = height
        }
        holder.image.tag = info.name

        val cached = cache.get(info.name)
        if (cached != null) {
            holder.image.setImageBitmap(cached)
            holder.image.fitImage()
            return
        }

        holder.image.setImageDrawable(null)
        executor.execute {
            val bitmap = decodePage(info)
            if (bitmap != null) {
                cache.put(info.name, bitmap)
                holder.image.post {
                    if (holder.image.tag == info.name) {
                        holder.image.setImageBitmap(bitmap)
                        holder.image.fitImage()
                    }
                }
            }
        }
    }

    private fun decodePage(info: ComicPageInfo): Bitmap? {
        return try {
            ZipFile(archive).use { zip ->
                val entry = zip.getEntry(info.name) ?: return null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                zip.getInputStream(entry).use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }

                val targetWidth = (screenWidth * 2).coerceAtLeast(1)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2

                val options = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                zip.getInputStream(entry).use {
                    BitmapFactory.decodeStream(it, null, options)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun getItemCount(): Int = pages.size

    override fun onViewRecycled(holder: PageHolder) {
        holder.image.tag = null
        holder.image.setImageDrawable(null)
        holder.image.resetZoom()
        super.onViewRecycled(holder)
    }
}

private class ZoomComicImageView(context: android.content.Context) : ImageView(context) {
    private val imageMatrixValue = Matrix()
    private val savedMatrix = Matrix()
    private val start = PointF()
    private var currentScale = 1f
    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val next = (currentScale * detector.scaleFactor).coerceIn(1f, 5f)
                val factor = next / currentScale
                imageMatrixValue.postScale(factor, factor, detector.focusX, detector.focusY)
                currentScale = next
                imageMatrix = imageMatrixValue
                parent?.requestDisallowInterceptTouchEvent(currentScale > 1.01f)
                return true
            }
        }
    )

    init {
        scaleType = ScaleType.MATRIX
        isClickable = true
    }

    fun fitImage() {
        val drawable = drawable ?: return
        post {
            val vw = width.toFloat()
            val vh = height.toFloat()
            if (vw <= 0f || vh <= 0f) return@post
            val scale = min(vw / drawable.intrinsicWidth, vh / drawable.intrinsicHeight)
            val dx = (vw - drawable.intrinsicWidth * scale) / 2f
            val dy = (vh - drawable.intrinsicHeight * scale) / 2f
            imageMatrixValue.reset()
            imageMatrixValue.setScale(scale, scale)
            imageMatrixValue.postTranslate(dx, dy)
            currentScale = 1f
            imageMatrix = imageMatrixValue
        }
    }

    fun resetZoom() {
        currentScale = 1f
        imageMatrixValue.reset()
        imageMatrix = imageMatrixValue
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                savedMatrix.set(imageMatrixValue)
                start.set(event.x, event.y)
                parent?.requestDisallowInterceptTouchEvent(currentScale > 1.01f)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!scaleDetector.isInProgress && currentScale > 1.01f) {
                    imageMatrixValue.set(savedMatrix)
                    imageMatrixValue.postTranslate(event.x - start.x, event.y - start.y)
                    imageMatrix = imageMatrixValue
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}

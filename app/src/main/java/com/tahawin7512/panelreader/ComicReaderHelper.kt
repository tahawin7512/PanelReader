package com.tahawin7512.panelreader

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.File
import java.util.zip.ZipFile
import java.util.concurrent.Executors

fun MainActivity.openArchive(uri: Uri, historyPath: String?, page: Int = 0) {
    enterReaderMode()
    updateHistoryPage(historyPath, page)

    Thread {
        try {
            var file: File? = null
            if (!historyPath.isNullOrEmpty()) {
                val f = File(historyPath)
                if (f.exists()) file = f
            }
            if (file == null) {
                file = File(cacheDir, "temp_comic_${System.currentTimeMillis()}.cbz")
                contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }

            if (file == null || !file.exists()) {
                runOnUiThread { showMessage("Comic file not found") }
                return@Thread
            }

            val zipFile = ZipFile(file)
            val entries = zipFile.entries()
            val imageNames = mutableListOf<String>()

            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.isDirectory && isImageFile(entry.name)) {
                    imageNames.add(entry.name)
                }
            }
            imageNames.sort()
            zipFile.close()

            val validHistoryPath = historyPath ?: uri.toString()

            if (imageNames.isNotEmpty()) {
                runOnUiThread {
                    showComicPagesOptimized(file.absolutePath, validHistoryPath, imageNames, page)
                }
            } else {
                runOnUiThread {
                    showMessage("No images found in archive")
                }
            }

        } catch (error: Exception) {
            runOnUiThread {
                showMessage("Could not open archive: ${error.message}")
            }
        }
    }.start()
}

fun MainActivity.showComicPagesOptimized(cacheFilePath: String, historyPath: String, imageNames: List<String>, targetPage: Int) {
    contentArea.removeAllViews()

    val scrollView = ScrollView(this).apply {
        setBackgroundColor(Color.parseColor("#121212"))
    }
    
    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    val screenWidth = resources.displayMetrics.widthPixels
    val defaultPageHeight = (screenWidth * 1.45).toInt()

    val imageViews = mutableListOf<ImageView>()

    for ((index, imageName) in imageNames.withIndex()) {
        val imageView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                defaultPageHeight
            ).apply {
                bottomMargin = dp(4)
            }
            tag = imageName
        }
        imageViews.add(imageView)
        container.addView(imageView)
    }

    scrollView.addView(container)
    contentArea.addView(
        scrollView,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )

    var isReadyToSave = false
    var lastLoadedCenter = -1
    val loadExecutor = Executors.newSingleThreadExecutor()

    val loadWindow = { centerIndex: Int ->
        val start = (centerIndex - 10).coerceAtLeast(0)
        val end = (centerIndex + 15).coerceAtMost(imageNames.size)
        
        if (centerIndex != lastLoadedCenter) {
            lastLoadedCenter = centerIndex
            loadExecutor.submit {
                loadImagesBatch(cacheFilePath, imageNames, imageViews, start, end)
            }
        }
    }

    val safeTarget = if (targetPage in imageNames.indices) targetPage else 0
    loadWindow(safeTarget)

    scrollView.post {
        if (safeTarget > 0) {
            loadSingleImageSync(cacheFilePath, imageNames[safeTarget], imageViews[safeTarget])
            scrollView.post {
                val targetView = imageViews[safeTarget]
                scrollView.scrollTo(0, targetView.top)
                scrollView.postDelayed({
                    isReadyToSave = true
                }, 400)
            }
        } else {
            scrollView.postDelayed({
                isReadyToSave = true
            }, 400)
        }
    }

    scrollView.viewTreeObserver.addOnScrollChangedListener {
        if (!isReadyToSave || imageViews.isEmpty()) return@addOnScrollChangedListener

        val scrollY = scrollView.scrollY
        val totalHeight = container.height - scrollView.height
        
        val progress = if (totalHeight > 0) (scrollY.toFloat() / totalHeight).coerceIn(0f, 1f) else 0f
        val estimatedIndex = (progress * (imageNames.size - 1)).toInt().coerceIn(0, imageNames.size - 1)

        loadWindow(estimatedIndex)

        for ((index, view) in imageViews.withIndex()) {
            if (view.top <= scrollY + 400 && view.bottom >= scrollY - 200) {
                // استفاده از historyPath ثابت و اصلی برای ذخیره تاریخچه
                updateHistoryPage(historyPath, index)
                break
            }
        }
    }
}

private fun loadImagesBatch(zipFilePath: String, imageNames: List<String>, imageViews: List<ImageView>, start: Int, end: Int) {
    try {
        val zipFile = ZipFile(File(zipFilePath))
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
        }
        val density = Resources.getSystem().displayMetrics.density
        val marginPx = (4 * density).toInt()
        
        for (i in start until end) {
            if (i in imageViews.indices) {
                val imageView = imageViews[i]
                var needsLoad = false
                
                imageView.post {
                    needsLoad = (imageView.drawable == null)
                }
                
                Thread.sleep(2)

                if (needsLoad) {
                    val entry = zipFile.getEntry(imageNames[i])
                    if (entry != null) {
                        val input = zipFile.getInputStream(entry)
                        val bitmap = BitmapFactory.decodeStream(input, null, options)
                        input.close()
                        if (bitmap != null) {
                            imageView.post {
                                imageView.setImageBitmap(bitmap)
                                imageView.layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT
                                ).apply {
                                    bottomMargin = marginPx
                                }
                            }
                        }
                    }
                }
            }
        }
        zipFile.close()
    } catch (e: Exception) {
    }
}

private fun loadSingleImageSync(zipFilePath: String, imageName: String, imageView: ImageView) {
    try {
        val zipFile = ZipFile(File(zipFilePath))
        val entry = zipFile.getEntry(imageName)
        if (entry != null) {
            val input = zipFile.getInputStream(entry)
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
            }
            val bitmap = BitmapFactory.decodeStream(input, null, options)
            input.close()
            zipFile.close()
            if (bitmap != null) {
                val density = Resources.getSystem().displayMetrics.density
                val marginPx = (4 * density).toInt()
                imageView.post {
                    imageView.setImageBitmap(bitmap)
                    imageView.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        bottomMargin = marginPx
                    }
                }
            }
        }
    } catch (e: Exception) {
    }
}

private fun isImageFile(fileName: String): Boolean {
    val name = fileName.lowercase()
    return name.endsWith(".jpg") || name.endsWith(".jpeg") ||
           name.endsWith(".png") || name.endsWith(".webp")
}

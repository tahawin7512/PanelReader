package com.tahawin7512.panelreader

import android.graphics.BitmapFactory
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.concurrent.Executors

// باز کردن آرشیو به صورت آنی و بهینه
fun MainActivity.openArchive(uri: Uri, path: String?, page: Int = 0) {
    enterReaderMode()
    updateHistoryPage(path, page)

    if (path.isNullOrEmpty()) {
        showMessage("Invalid file path")
        return
    }

    Thread {
        try {
            val zipFile = ZipFile(File(path))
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

            if (imageNames.isNotEmpty()) {
                runOnUiThread {
                    showComicPagesOptimized(path, imageNames, page)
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

// نمایش بهینه صفحات با سیستم هوشمند ضد گیر کردن در اسکرول‌های سریع
fun MainActivity.showComicPagesOptimized(path: String, imageNames: List<String>, targetPage: Int) {
    contentArea.removeAllViews()

    val scrollView = ScrollView(this)
    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    val imageViews = mutableListOf<ImageView>()

    for ((index, imageName) in imageNames.withIndex()) {
        val imageView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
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
    
    // استفاده از یک ترد‌پول تک‌مقصد برای مدیریت صف بارگذاری بدون ایجاد تداخل
    val loadExecutor = Executors.newSingleThreadExecutor()

    val loadWindow = { centerIndex: Int ->
        // افزایش محدوده پیش‌بارگذاری برای پوشش اسکرول‌های سریع (۱۰ صفحه قبل و ۱۵ صفحه بعد)
        val start = (centerIndex - 10).coerceAtLeast(0)
        val end = (centerIndex + 15).coerceAtMost(imageNames.size)
        
        if (centerIndex != lastLoadedCenter) {
            lastLoadedCenter = centerIndex
            loadExecutor.submit {
                loadImagesBatch(path, imageNames, imageViews, start, end)
            }
        }
    }

    // بارگذاری اولیه اطراف صفحه هدف
    loadWindow(targetPage)

    // پرش مستقیم به صفحه ذخیره‌شده
    if (targetPage > 0 && targetPage < imageViews.size) {
        scrollView.post {
            val targetView = imageViews[targetPage]
            scrollView.scrollTo(0, targetView.top)
            
            scrollView.postDelayed({
                isReadyToSave = true
            }, 400)
        }
    } else {
        scrollView.post {
            isReadyToSave = true
        }
    }

    // رصد هوشمند موقعیت اسکرول
    scrollView.viewTreeObserver.addOnScrollChangedListener {
        if (imageViews.isEmpty()) return@addOnScrollChangedListener

        val scrollY = scrollView.scrollY
        val totalHeight = container.height - scrollView.height
        
        val progress = if (totalHeight > 0) (scrollY.toFloat() / totalHeight).coerceIn(0f, 1f) else 0f
        val estimatedIndex = (progress * (imageNames.size - 1)).toInt().coerceIn(0, imageNames.size - 1)

        // فراخوانی بازه جدید حتی با اسکرول‌های سریع و ناگهانی
        loadWindow(estimatedIndex)

        if (isReadyToSave) {
            for ((index, view) in imageViews.withIndex()) {
                if (view.top <= scrollY + 400 && view.bottom >= scrollY - 200) {
                    updateHistoryPage(path, index)
                    break
                }
            }
        }
    }
}

// تابع بارگذاری دسته‌ای بهینه شده برای واکنش سریع به جابجایی‌ها
private fun loadImagesBatch(zipFilePath: String, imageNames: List<String>, imageViews: List<ImageView>, start: Int, end: Int) {
    try {
        val zipFile = ZipFile(File(zipFilePath))
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
        }
        
        // اولویت‌بندی صفحات نزدیک‌تر به ایندکس فعلی
        for (i in start until end) {
            if (i in imageViews.indices) {
                val imageView = imageViews[i]
                var needsLoad = false
                
                imageView.post {
                    needsLoad = (imageView.drawable == null)
                }
                
                // وقفه‌ی بسیار ناچیز برای همگام‌سازی ترد اصلی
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

private fun isImageFile(fileName: String): Boolean {
    val name = fileName.lowercase()
    return name.endsWith(".jpg") || name.endsWith(".jpeg") ||
           name.endsWith(".png") || name.endsWith(".webp")
}


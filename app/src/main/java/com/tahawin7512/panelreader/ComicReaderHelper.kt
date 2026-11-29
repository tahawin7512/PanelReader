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

// نمایش بهینه صفحات بدون نیاز به کتابخانه‌های خارجی سنگین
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

    // ایجاد نمای خالی برای تمام صفحات به صورت آنی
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
            tag = imageName // ذخیره نام فایل برای لود بعدی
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

    // بارگذاری تصویر صفحه اول و صفحات اطراف به صورت آنی در پس‌زمینه
    loadImagesBatch(path, imageNames, imageViews, 0, imageNames.size.coerceAtMost(5))

    // پرش به صفحه ذخیره‌شده
    if (targetPage > 0 && targetPage < imageViews.size) {
        scrollView.post {
            val targetView = imageViews[targetPage]
            scrollView.smoothScrollTo(0, targetView.top)
            loadImagesBatch(path, imageNames, imageViews, (targetPage - 2).coerceAtLeast(0), (targetPage + 3).coerceAtMost(imageNames.size))
        }
    }

    // رصد اسکرول برای بارگذاری تصاویر هنگام رسیدن به آن‌ها و ذخیره تاریخچه
    scrollView.viewTreeObserver.addOnScrollChangedListener {
        val scrollY = scrollView.scrollY
        for ((index, view) in imageViews.withIndex()) {
            if (view.top <= scrollY + 1000 && view.bottom >= scrollY - 500) {
                // لود کردن تصویر در صورت خالی بودن
                if (view.drawable == null) {
                    loadSingleImage(path, imageNames[index], view)
                }
                if (view.top <= scrollY + 200 && view.bottom > scrollY + 200) {
                    updateHistoryPage(path, index)
                }
            }
        }
    }
}

// تابع بارگذاری دسته‌ای تصاویر برای سرعت بالا
private fun loadImagesBatch(zipFilePath: String, imageNames: List<String>, imageViews: List<ImageView>, start: Int, end: Int) {
    Thread {
        try {
            val zipFile = ZipFile(File(zipFilePath))
            val options = BitmapFactory.Options().apply {
                inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
            }
            for (i in start until end) {
                if (i in imageViews.indices && imageViews[i].drawable == null) {
                    val entry = zipFile.getEntry(imageNames[i])
                    if (entry != null) {
                        val input = zipFile.getInputStream(entry)
                        val bitmap = BitmapFactory.decodeStream(input, null, options)
                        input.close()
                        if (bitmap != null) {
                            imageViews[i].post {
                                imageViews[i].setImageBitmap(bitmap)
                            }
                        }
                    }
                }
            }
            zipFile.close()
        } catch (e: Exception) {
        }
    }.start()
}

// لود کردن تک تصویر هنگام اسکرول
private fun loadSingleImage(zipFilePath: String, imageName: String, imageView: ImageView) {
    Thread {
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
                    imageView.post {
                        imageView.setImageBitmap(bitmap)
                    }
                }
            }
        } catch (e: Exception) {
        }
    }.start()
}

private fun isImageFile(fileName: String): Boolean {
    val name = fileName.lowercase()
    return name.endsWith(".jpg") || name.endsWith(".jpeg") ||
           name.endsWith(".png") || name.endsWith(".webp")
}

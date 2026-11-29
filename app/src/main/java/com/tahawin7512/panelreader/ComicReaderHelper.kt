package com.tahawin7512.panelreader

import android.graphics.BitmapFactory
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.InputStream
import java.util.zip.ZipInputStream

fun MainActivity.openArchive(uri: Uri, path: String?, page: Int = 0) {
    enterReaderMode()
    updateHistoryPage(path, page)

    Thread {
        try {
            val imageEntries = mutableListOf<ByteArray>()
            val inputStream: InputStream? = contentResolver.openInputStream(uri)
            val zipInputStream = ZipInputStream(inputStream)

            var zipEntry = zipInputStream.nextEntry
            while (zipEntry != null) {
                if (!zipEntry.isDirectory && isImageFile(zipEntry.name)) {
                    val bytes = zipInputStream.readBytes()
                    if (bytes.isNotEmpty()) {
                        imageEntries.add(bytes)
                    }
                }
                zipInputStream.closeEntry()
                zipEntry = zipInputStream.nextEntry
            }
            zipInputStream.close()

            if (imageEntries.isNotEmpty()) {
                runOnUiThread {
                    showComicPages(imageEntries, path, page)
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

fun MainActivity.showComicPages(images: List<ByteArray>, path: String?, targetPage: Int) {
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

    // تنظیم گزینه‌های دیکد برای کاهش مصرف حافظه و افزایش سرعت
    val options = BitmapFactory.Options().apply {
        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 // مصرف حافظه رم را به نصف کاهش می‌دهد
    }

    for (imageBytes in images) {
        val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size, options)
        if (bitmap != null) {
            val imageView = ImageView(this).apply {
                setImageBitmap(bitmap)
                adjustViewBounds = true
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(4)
                }
            }
            imageViews.add(imageView)
            container.addView(imageView)
        }
    }

    scrollView.addView(container)
    contentArea.addView(
        scrollView,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )

    // پرش به صفحه ذخیره‌شده پس از رندر کامل
    if (targetPage > 0 && targetPage < imageViews.size) {
        scrollView.post {
            val targetView = imageViews[targetPage]
            scrollView.smoothScrollTo(0, targetView.top)
        }
    }

    // ردیابی تغییر صفحه برای به‌روزرسانی تاریخچه
    scrollView.viewTreeObserver.addOnScrollChangedListener {
        val scrollY = scrollView.scrollY
        for ((index, view) in imageViews.withIndex()) {
            if (view.top <= scrollY + 200 && view.bottom > scrollY + 200) {
                updateHistoryPage(path, index)
                break
            }
        }
    }
}

private fun isImageFile(fileName: String): Boolean {
    val name = fileName.lowercase()
    return name.endsWith(".jpg") || name.endsWith(".jpeg") ||
           name.endsWith(".png") || name.endsWith(".webp")
}

package com.tahawin7512.panelreader

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.File

// تابع اصلی برای باز کردن و آماده‌سازی فایل PDF با در نظر گرفتن آخرین صفحه خوانده‌شده
fun MainActivity.openPdf(uri: Uri, path: String?, page: Int = 0) {
    enterReaderMode()
    updateHistoryPage(path, page)

    if (path.isNullOrEmpty()) {
        showMessage("Invalid file path")
        return
    }

    Thread {
        try {
            val file = File(path)
            if (!file.exists()) {
                runOnUiThread { showMessage("PDF file not found") }
                return@Thread
            }

            val fileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val pdfRenderer = PdfRenderer(fileDescriptor)
            val pageCount = pdfRenderer.pageCount

            if (pageCount > 0) {
                runOnUiThread {
                    showPdfPagesOptimized(pdfRenderer, fileDescriptor, path, pageCount, page)
                }
            } else {
                pdfRenderer.close()
                fileDescriptor.close()
                runOnUiThread {
                    showMessage("PDF file is empty")
                }
            }

        } catch (error: Exception) {
            runOnUiThread {
                showMessage("Could not open PDF: ${error.message}")
            }
        }
    }.start()
}

// نمایش بهینه‌شده و روان صفحات PDF در داخل ScrollView همراه با ذخیره خودکار موقعیت
fun MainActivity.showPdfPagesOptimized(
    pdfRenderer: PdfRenderer,
    fileDescriptor: ParcelFileDescriptor,
    path: String,
    pageCount: Int,
    targetPage: Int
) {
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

    // ایجاد قاب برای تمام صفحات PDF به صورت ساختاریافته
    for (i in 0 until pageCount) {
        val imageView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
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

    // رندر کردن صفحات PDF در ترد پس‌زمینه برای جلوگیری از لگ زدن برنامه
    Thread {
        try {
            for (i in 0 until pageCount) {
                val page = pdfRenderer.openPage(i)
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                if (i in imageViews.indices) {
                    imageViews[i].post {
                        imageViews[i].setImageBitmap(bitmap)
                    }
                }
            }
            pdfRenderer.close()
            fileDescriptor.close()
        } catch (e: Exception) {
        }
    }.start()

    // پرش مستقیم و خودکار به آخرین صفحه خوانده‌شده پس از بارگذاری اولیه
    if (targetPage > 0 && targetPage < imageViews.size) {
        scrollView.post {
            val targetView = imageViews[targetPage]
            scrollView.scrollTo(0, targetView.top)

            scrollView.postDelayed({
                isReadyToSave = true
            }, 500)
        }
    } else {
        scrollView.post {
            isReadyToSave = true
        }
    }

    // رصد موقعیت اسکرول برای ثبت دقیق آخرین صفحه هنگام خروج یا مطالعه
    scrollView.viewTreeObserver.addOnScrollChangedListener {
        if (!isReadyToSave) return@addOnScrollChangedListener

        val scrollY = scrollView.scrollY
        for ((index, view) in imageViews.withIndex()) {
            if (view.top <= scrollY + 300 && view.bottom >= scrollY - 100) {
                updateHistoryPage(path, index)
                break
            }
        }
    }
}

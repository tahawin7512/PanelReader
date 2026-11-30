package com.tahawin7512.panelreader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.io.File

fun MainActivity.openPdf(uri: Uri, historyPath: String?, startPage: Int = 0) {
    enterReaderMode()
    updateHistoryPage(historyPath, startPage)

    if (historyPath.isNullOrEmpty()) {
        showMessage("Invalid file path")
        return
    }

    Thread {
        try {
            val file = File(historyPath)
            if (!file.exists()) {
                runOnUiThread { showMessage("PDF file not found") }
                return@Thread
            }

            val fileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val pdfRenderer = PdfRenderer(fileDescriptor)
            val pageCount = pdfRenderer.pageCount

            if (pageCount > 0) {
                runOnUiThread {
                    showPdfPagesOptimized(pdfRenderer, fileDescriptor, historyPath, pageCount, startPage)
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

fun MainActivity.showPdfPagesOptimized(
    pdfRenderer: PdfRenderer,
    fileDescriptor: ParcelFileDescriptor,
    path: String,
    pageCount: Int,
    targetPage: Int
) {
    contentArea.removeAllViews()

    val scrollView = ScrollView(this).apply {
        setBackgroundColor(Color.parseColor("#303030"))
    }
    
    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    val imageViews = mutableListOf<ImageView>()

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

    Thread {
        try {
            for (i in 0 until pageCount) {
                val page = pdfRenderer.openPage(i)
                val bitmap = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE) // رفع مشکل سیاهی پس‌زمینه PDF
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()

                if (i in imageViews.indices) {
                    imageViews[i].post {
                        imageViews[i].setImageBitmap(bitmap)
                        
                        if (i == targetPage && targetPage > 0) {
                            scrollView.post {
                                scrollView.scrollTo(0, imageViews[targetPage].top)
                                scrollView.postDelayed({
                                    isReadyToSave = true
                                }, 400)
                            }
                        }
                    }
                }
            }

            if (targetPage <= 0) {
                scrollView.post {
                    isReadyToSave = true
                }
            }

            pdfRenderer.close()
            fileDescriptor.close()
        } catch (e: Exception) {
        }
    }.start()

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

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

    Thread {
        try {
            var file: File? = null
            if (!historyPath.isNullOrEmpty()) {
                val f = File(historyPath)
                if (f.exists()) file = f
            }
            if (file == null) {
                file = File(cacheDir, "temp_pdf_${System.currentTimeMillis()}.pdf")
                contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }

            if (file == null || !file.exists()) {
                runOnUiThread { showMessage("PDF file not found") }
                return@Thread
            }

            val fileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val pdfRenderer = PdfRenderer(fileDescriptor)
            val pageCount = pdfRenderer.pageCount

            val validPath = historyPath ?: uri.toString()

            if (pageCount > 0) {
                runOnUiThread {
                    showPdfPagesOptimized(pdfRenderer, fileDescriptor, validPath, pageCount, startPage)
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

    Thread {
        try {
            var file: File? = null
            if (!historyPath.isNullOrEmpty()) {
                val f = File(historyPath)
                if (f.exists()) file = f
            }
            if (file == null) {
                file = File(cacheDir, "temp_pdf_${System.currentTimeMillis()}.pdf")
                contentResolver.openInputStream(uri)?.use { input ->
                    file.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }

            if (file == null || !file.exists()) {
                runOnUiThread { showMessage("PDF file not found") }
                return@Thread
            }

            val fileDescriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val pdfRenderer = PdfRenderer(fileDescriptor)
            val pageCount = pdfRenderer.pageCount

            val validPath = historyPath ?: uri.toString()

            if (pageCount > 0) {
                runOnUiThread {
                    showPdfPagesOptimized(pdfRenderer, fileDescriptor, validPath, pageCount, startPage)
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

                // افزایش کیفیت و وضوح رندر با ضریب 2 برابر
                val scale = 2.0f
                val bitmap = Bitmap.createBitmap(
                    (page.width * scale).toInt(),
                    (page.height * scale).toInt(),
                    Bitmap.Config.ARGB_8888
                )
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                canvas.scale(scale, scale)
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

    scrollView.post {
        val safeTarget = if (targetPage in imageViews.indices) targetPage else 0
        if (safeTarget > 0) {
            scrollView.postDelayed({
                val targetView = imageViews[safeTarget]
                scrollView.scrollTo(0, targetView.top)
                scrollView.postDelayed({
                    isReadyToSave = true
                }, 300)
            }, 300)
        } else {
            scrollView.postDelayed({
                isReadyToSave = true
            }, 300)
        }
    }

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

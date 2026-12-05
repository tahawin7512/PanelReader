
package com.tahawin7512.panelreader

import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.github.barteksc.pdfviewer.PDFView
import com.github.barteksc.pdfviewer.util.Constants
import com.github.barteksc.pdfviewer.util.FitPolicy
import java.io.File

fun MainActivity.openPdf(
    uri: Uri,
    historyPath: String?,
    startPage: Int = 0
) {
    enterReaderMode()

    val validPath = historyPath ?: uri.toString()

    Thread {
        try {
            var pdfFile: File? = null

            if (!historyPath.isNullOrEmpty()) {
                val savedFile = File(historyPath)
                if (savedFile.exists()) {
                    pdfFile = savedFile
                }
            }

            if (pdfFile == null) {
                val temporaryFile = File(
                    cacheDir,
                    "temp_pdf_${System.currentTimeMillis()}.pdf"
                )

                contentResolver.openInputStream(uri)?.use { input ->
                    temporaryFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }

                pdfFile = temporaryFile
            }

            val finalFile = pdfFile

            if (
                finalFile == null ||
                !finalFile.exists() ||
                finalFile.length() == 0L
            ) {
                runOnUiThread {
                    showMessage("PDF file not found or empty")
                }
                return@Thread
            }

            runOnUiThread {
                showPdfViewer(
                    finalFile,
                    validPath,
                    startPage
                )
            }

        } catch (error: Exception) {
            runOnUiThread {
                showMessage(
                    "Could not open PDF: ${error.message}"
                )
            }
        }
    }.start()
}

private fun MainActivity.showPdfViewer(
    file: File,
    historyPath: String,
    startPage: Int
) {
    // PDF rendering optimization
    Constants.PART_SIZE = 384f
    Constants.PRELOAD_OFFSET = 0

    // Release previous PDF viewer
    for (index in 0 until contentArea.childCount) {
        val oldView = contentArea.getChildAt(index)
        if (oldView is PDFView) {
            oldView.recycle()
        }
    }

    contentArea.removeAllViews()
    contentArea.setBackgroundColor(Color.BLACK)

    val container = FrameLayout(this).apply {
        setBackgroundColor(Color.BLACK)
    }

    val pdfView = PDFView(this, null)

    val loading = ProgressBar(this).apply {
        isIndeterminate = true
    }

    val pageIndicator = TextView(this).apply {
        text = "Loading..."
        textSize = 13f
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(
            dp(14),
            dp(8),
            dp(14),
            dp(8)
        )
        setBackgroundColor(Color.DKGRAY)
    }

    container.addView(
        pdfView,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )

    container.addView(
        loading,
        FrameLayout.LayoutParams(
            dp(44),
            dp(44),
            Gravity.CENTER
        )
    )

    container.addView(
        pageIndicator,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            bottomMargin = dp(18)
        }
    )

    contentArea.addView(
        container,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )

    val safePage = startPage.coerceAtLeast(0)

    pdfView.fromFile(file)
        .defaultPage(safePage)
        .enableSwipe(true)
        .swipeHorizontal(false)
        .enableDoubletap(true)
        .pageFitPolicy(FitPolicy.WIDTH)
        .spacing(dp(8))
        .onLoad { pageCount ->
            loading.visibility = View.GONE

            val currentPage = pdfView.currentPage + 1
            pageIndicator.text = "$currentPage / $pageCount"
        }
        .onPageChange { page, pageCount ->
            pageIndicator.text = "${page + 1} / $pageCount"

            updateHistoryPage(
                historyPath,
                page
            )
        }
        .onError { error ->
            loading.visibility = View.GONE

            showMessage(
                "PDF rendering error: ${error.message}"
            )
        }
        .load()
}

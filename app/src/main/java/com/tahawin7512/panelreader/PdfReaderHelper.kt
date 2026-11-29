package com.tahawin7512.panelreader

import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.github.barteksc.pdfviewer.PDFView
import java.io.File

// تابع کمکی برای باز کردن PDF در محیط جداگانه
fun MainActivity.openPdf(
    uri: Uri,
    historyPath: String? = null,
    startPage: Int = 0
) {
    try {
        enterReaderMode()
        contentArea.removeAllViews()

        val pdfView = PDFView(this, null)

        contentArea.addView(
            pdfView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        var currentPage = startPage.coerceAtLeast(0)
        var totalPages = 0

        val pageBar = TextView(this).apply {
            text = "TAP TO SHOW PAGE"
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = roundedBackground(
                Color.argb(210, 45, 45, 55),
                18
            )
            isClickable = true
            isFocusable = true
        }

        val pageBarParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(44),
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            bottomMargin = dp(16)
        }

        contentArea.addView(pageBar, pageBarParams)

        val hidePageInfo = Runnable {
            pageBar.text = "TAP TO SHOW PAGE"
        }

        fun showPageInfo() {
            pageBar.text = if (totalPages > 0) {
                "Page ${currentPage + 1} of $totalPages"
            } else {
                "Page ${currentPage + 1}"
            }

            pageBar.removeCallbacks(hidePageInfo)
            pageBar.postDelayed(hidePageInfo, 1500L)
        }

        pageBar.setOnClickListener {
            showPageInfo()
        }

        pdfView.fromUri(uri)
            .defaultPage(currentPage)
            .enableSwipe(true)
            .pageFling(false)
            .onPageChange { page, pageCount ->
                currentPage = page
                totalPages = pageCount
                updateHistoryPage(historyPath, page)
                showPageInfo()
            }
            .load()

    } catch (error: Exception) {
        showMessage(
            "Could not open PDF: ${error.message}"
        )
    }
}

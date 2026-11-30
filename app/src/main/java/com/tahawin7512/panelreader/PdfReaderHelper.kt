package com.tahawin7512.panelreader

import android.graphics.Color
import android.net.Uri
import android.view.ViewGroup
import com.github.barteksc.pdfviewer.PDFView
import java.io.File

private var activePdfView: PDFView? = null

fun MainActivity.openPdf(uri: Uri, historyPath: String?, startPage: Int = 0) {
    enterReaderMode()

    Thread {
        try {
            val sourceFile = historyPath
                ?.takeIf { it.isNotBlank() }
                ?.let { File(it).takeIf(File::exists) }

            val file = sourceFile ?: File(
                cacheDir,
                "temp_pdf_${System.currentTimeMillis()}.pdf"
            ).also { destination ->
                contentResolver.openInputStream(uri)?.use { input ->
                    destination.outputStream().use { output -> input.copyTo(output) }
                } ?: throw Exception("Could not read PDF file")
            }

            if (!file.exists() || file.length() == 0L) {
                throw Exception("PDF file is empty or missing")
            }

            runOnUiThread {
                showPdfDocument(file, historyPath ?: file.absolutePath, startPage)
            }
        } catch (error: Exception) {
            runOnUiThread {
                showMessage("Could not open PDF: ${error.message}")
            }
        }
    }.start()
}

private fun MainActivity.showPdfDocument(
    file: File,
    historyPath: String,
    startPage: Int
) {
    activePdfView?.recycle()
    activePdfView = null
    contentArea.removeAllViews()
    contentArea.setBackgroundColor(Color.BLACK)

    val pdfView = PDFView(this, null)
    activePdfView = pdfView

    contentArea.addView(
        pdfView,
        ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )

    pdfView.fromFile(file)
        .defaultPage(startPage.coerceAtLeast(0))
        .enableSwipe(true)
        .swipeHorizontal(false)
        .enableDoubletap(true)
        .enableAnnotationRendering(false)
        .spacing(dp(8))
        .onPageChange { page, _ ->
            updateHistoryPage(historyPath, page)
        }
        .onError { error ->
            runOnUiThread {
                if (activePdfView === pdfView) {
                    showMessage("Could not display PDF: ${error.message}")
                }
            }
        }
        .load()
}

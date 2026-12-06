package com.tahawin7512.panelreader.mhtml

import android.content.Intent
import android.net.Uri
import com.tahawin7512.panelreader.HistoryItem
import com.tahawin7512.panelreader.MainActivity
import com.tahawin7512.panelreader.addToHistory
import com.tahawin7512.panelreader.readHistory
import com.tahawin7512.panelreader.deleteHistoryItem
import java.io.File
import java.util.UUID

fun MainActivity.saveMhtmlToHistory(
    uri: Uri,
    name: String
) {
    Thread {
        try {
            val folder = File(
                filesDir,
                "reading_history"
            )

            if (!folder.exists() && !folder.mkdirs()) {
                throw Exception(
                    "Could not create history directory."
                )
            }

            val extension = name
                .substringAfterLast('.', "")
                .lowercase()
                .let {
                    if (it == "mht" || it == "mhtml") it
                    else "mhtml"
                }

            val history = readHistory()

            val existingItem = history.firstOrNull {
                it.name == name &&
                it.type == "mhtml" &&
                File(it.path).exists()
            }

            val destination = if (existingItem != null) {
                File(existingItem.path)
            } else {
                File(
                    folder,
                    "${UUID.randomUUID()}.$extension"
                )
            }

            val input = contentResolver.openInputStream(uri)
                ?: throw Exception(
                    "Could not read the selected MHTML file."
                )

            input.use { source ->
                destination.outputStream().use { output ->
                    source.copyTo(output)
                }
            }

            val item = HistoryItem(
                path = destination.absolutePath,
                name = name,
                type = "mhtml",
                page = 0,
                timestamp = System.currentTimeMillis()
            )

            runOnUiThread {
                addToHistory(item)
                openMhtmlFile(destination)
            }

        } catch (error: Exception) {
            runOnUiThread {
                showMessage(
                    "Could not save MHTML: ${error.message}"
                )
            }
        }
    }.start()
}

fun MainActivity.openMhtmlHistoryItem(
    item: HistoryItem
) {
    val file = File(item.path)

    if (!file.exists()) {
        deleteHistoryItem(item)
        showMessage(
            "This saved MHTML file is no longer available."
        )
        return
    }

    openMhtmlFile(file)
}

private fun MainActivity.openMhtmlFile(
    file: File
) {
    val intent = Intent(
        this,
        MhtmlReaderActivity::class.java
    ).apply {
        putExtra(
            MhtmlReaderActivity.EXTRA_URI,
            Uri.fromFile(file).toString()
        )

        putExtra(
            MhtmlReaderActivity.EXTRA_NAME,
            file.name
        )
    }

    startActivity(intent)
}

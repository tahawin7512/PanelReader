package com.tahawin7512.panelreader

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class HistoryItem(
    val path: String,
    val name: String,
    val type: String,
    var page: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

private val historyLock = Any()

fun Context.readHistory(): MutableList<HistoryItem> = synchronized(historyLock) {
    val result = mutableListOf<HistoryItem>()
    val file = File(filesDir, "reading_history.txt")
    if (!file.exists()) return@synchronized result

    try {
        file.forEachLine { line ->
            if (line.startsWith("v2|")) {
                val p = line.split("|")
                if (p.size >= 6) {
                    val path = decodeHistoryField(p[1])
                    val name = decodeHistoryField(p[2])
                    val type = decodeHistoryField(p[3])

                    if (path != null && name != null && type != null) {
                        result.add(
                            HistoryItem(
                                path = path,
                                name = name,
                                type = type,
                                page = p[4].toIntOrNull()?.coerceAtLeast(0) ?: 0,
                                timestamp = p[5].toLongOrNull()
                                    ?: System.currentTimeMillis()
                            )
                        )
                    }
                }
            } else {
                // پشتیبانی از فایل تاریخچه نسخه‌های قبلی
                val p = line.split("|")
                if (p.size >= 5) {
                    result.add(
                        HistoryItem(
                            path = p[0],
                            name = p[1],
                            type = p[2],
                            page = p[3].toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            timestamp = p[4].toLongOrNull()
                                ?: System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    } catch (_: Exception) {
    }

    result
}

private fun encodeHistoryField(value: String): String =
    Base64.encodeToString(
        value.toByteArray(Charsets.UTF_8),
        Base64.NO_WRAP
    )

private fun decodeHistoryField(value: String): String? =
    try {
        String(
            Base64.decode(value, Base64.NO_WRAP),
            Charsets.UTF_8
        )
    } catch (_: Exception) {
        null
    }

fun Context.saveHistory(historyList: List<HistoryItem>) =
    synchronized(historyLock) {
        try {
            val file = File(filesDir, "reading_history.txt")
            val temp = File(filesDir, "reading_history.tmp")

            temp.bufferedWriter(Charsets.UTF_8).use { writer ->
                historyList.forEach { item ->
                    writer.append(
                        "v2|${encodeHistoryField(item.path)}|" +
                            "${encodeHistoryField(item.name)}|" +
                            "${encodeHistoryField(item.type)}|" +
                            "${item.page.coerceAtLeast(0)}|${item.timestamp}\n"
                    )
                }
            }

            if (!temp.renameTo(file)) {
                file.writeText(
                    temp.readText(),
                    Charsets.UTF_8
                )
                temp.delete()
            }
        } catch (_: Exception) {
        }
    }

fun Context.addToHistory(item: HistoryItem) {
    synchronized(historyLock) {
        val history = readHistory()

        history.removeAll {
            it.path == item.path
        }

        history.add(0, item)
        saveHistory(history.take(50))
    }
}

fun Context.addToHistory(
    path: String,
    name: String,
    type: String,
    page: Int = 0
) {
    addToHistory(
        HistoryItem(path, name, type, page)
    )
}

fun MainActivity.updateHistoryPage(
    path: String?,
    page: Int
) {
    if (path.isNullOrBlank()) return

    synchronized(historyLock) {
        val history = readHistory()
        val item = history.firstOrNull {
            it.path == path
        } ?: return

        val safePage = page.coerceAtLeast(0)

        if (item.page != safePage) {
            item.page = safePage
            saveHistory(history)
        }
    }
}

fun MainActivity.deleteHistoryItem(item: HistoryItem) {
    synchronized(historyLock) {
        saveHistory(
            readHistory().filterNot {
                it.path == item.path
            }
        )
    }

    try {
        File(item.path).delete()
    } catch (_: Exception) {
    }

    showHomeContent()
}

fun MainActivity.clearHistory() {
    val items = readHistory()

    items.forEach {
        try {
            File(it.path).delete()
        } catch (_: Exception) {
        }
    }

    saveHistory(emptyList())
    showHomeContent()
}

fun MainActivity.openHistoryItem(item: HistoryItem) {
    val file = File(item.path)

    if (!file.exists()) {
        deleteHistoryItem(item)
        showMessage("This saved file is no longer available.")
        return
    }

    // انتقال فایل به ابتدای تاریخچه و ثبت زمان بازشدن مجدد
    val updatedItem = item.copy(
        timestamp = System.currentTimeMillis()
    )
    addToHistory(updatedItem)

    val uri = Uri.fromFile(file)

    when (item.type.lowercase()) {
        "pdf" -> openPdf(
            uri,
            item.path,
            item.page
        )

        "comic", "cbz" -> openArchive(
            uri,
            item.path,
            item.page
        )

        else -> showMessage("Unsupported history item.")
    }
}

fun MainActivity.saveFileToHistory(
    uri: Uri,
    name: String,
    type: String
) {
    Thread {
        try {
            val folder = File(
                filesDir,
                "reading_history"
            )

            if (!folder.exists() && !folder.mkdirs()) {
                throw Exception("Could not create history folder")
            }

            val normalizedType =
                if (
                    type.lowercase() == "cbz" ||
                    type.lowercase() == "comic"
                ) {
                    "comic"
                } else {
                    "pdf"
                }

            val extension =
                if (normalizedType == "pdf") "pdf" else "cbz"

            val oldItem = readHistory().firstOrNull {
                it.name == name &&
                    it.type == normalizedType &&
                    File(it.path).exists()
            }

            val destination = if (oldItem != null) {
                File(oldItem.path)
            } else {
                File(
                    folder,
                    "${UUID.randomUUID()}.$extension"
                )
            }

            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destination, false).use { output ->
                    input.copyTo(output)
                }
            } ?: throw Exception("Could not read the selected file")

            val targetPage = oldItem?.page ?: 0

            val item = HistoryItem(
                path = destination.absolutePath,
                name = name,
                type = normalizedType,
                page = targetPage,
                timestamp = System.currentTimeMillis()
            )

            runOnUiThread {
                addToHistory(item)

                val savedUri = Uri.fromFile(destination)

                if (normalizedType == "pdf") {
                    openPdf(
                        savedUri,
                        destination.absolutePath,
                        targetPage
                    )
                } else {
                    openArchive(
                        savedUri,
                        destination.absolutePath,
                        targetPage
                    )
                }
            }
        } catch (error: Exception) {
            runOnUiThread {
                showMessage(
                    "Could not save file: ${error.message}"
                )
            }
        }
    }.start()
}

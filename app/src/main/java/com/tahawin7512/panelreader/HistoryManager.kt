package com.tahawin7512.panelreader

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

// مدل داده‌ای برای ذخیره اطلاعات تاریخچه مطالعه
data class HistoryItem(
    val path: String,
    val name: String,
    val type: String, // "pdf" یا "comic"
    var page: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

// خواندن تاریخچه از حافظه داخلی
fun Context.readHistory(): MutableList<HistoryItem> {
    val list = mutableListOf<HistoryItem>()
    try {
        val file = File(filesDir, "reading_history.txt")
        if (file.exists()) {
            file.readLines().forEach { line ->
                val parts = line.split("|")
                if (parts.size >= 5) {
                    list.add(
                        HistoryItem(
                            path = parts[0],
                            name = parts[1],
                            type = parts[2],
                            page = parts[3].toIntOrNull() ?: 0,
                            timestamp = parts[4].toLongOrNull() ?: System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    } catch (e: Exception) {
    }
    return list
}

// ذخیره کردن تاریخچه در حافظه داخلی
fun Context.saveHistory(historyList: List<HistoryItem>) {
    try {
        val file = File(filesDir, "reading_history.txt")
        val sb = StringBuilder()
        for (item in historyList) {
            sb.append("${item.path}|${item.name}|${item.type}|${item.page}|${item.timestamp}\n")
        }
        file.writeText(sb.toString())
    } catch (e: Exception) {
    }
}

// افزودن یا به‌روزرسانی هوشمند آیتم در تاریخچه (جلوگیری از ایجاد رکورد تکراری)
fun Context.addToHistory(item: HistoryItem) {
    val history = readHistory()
    // حذف موارد مشابه بر اساس مسیر یا نام فایل تا تکرار نشوند
    history.removeAll { it.path == item.path || it.name == item.name }
    history.add(0, item)
    val limitedHistory = if (history.size > 50) history.subList(0, 50) else history
    saveHistory(limitedHistory)
}

fun Context.addToHistory(path: String, name: String, type: String, page: Int = 0) {
    addToHistory(HistoryItem(path = path, name = name, type = type, page = page))
}

// به‌روزرسانی شماره صفحه فعلی
fun MainActivity.updateHistoryPage(path: String?, page: Int) {
    if (path.isNullOrEmpty()) return
    Thread {
        val history = readHistory()
        val item = history.find { it.path == path }
        if (item != null && item.page != page) {
            item.page = page
            saveHistory(history)
        }
    }.start()
}

// حذف یک آیتم خاص از تاریخچه و حافظه
fun MainActivity.deleteHistoryItem(item: HistoryItem) {
    val items = readHistory()
    val updated = items.filter { it.path != item.path }
    saveHistory(updated)

    try {
        File(item.path).delete()
    } catch (_: Exception) {
    }

    showHomeContent()
}

// پاک کردن کل تاریخچه
fun MainActivity.clearHistory() {
    val items = readHistory()
    for (item in items) {
        try {
            File(item.path).delete()
        } catch (_: Exception) {
        }
    }
    saveHistory(emptyList())
    showHomeContent()
}

// باز کردن یک آیتم از تاریخچه
fun MainActivity.openHistoryItem(item: HistoryItem) {
    val file = File(item.path)

    if (!file.exists()) {
        deleteHistoryItem(item)
        showMessage("This saved file is no longer available.")
        return
    }

    val uri = Uri.fromFile(file)

    when (item.type.lowercase()) {
        "pdf" -> openPdf(uri, item.path, item.page)
        "comic", "cbz" -> openArchive(uri, item.path, item.page)
        else -> openArchive(uri, item.path, item.page)
    }
}

// ذخیره فایل جدید یا بازآفرینی هوشمند از فایل منیجر (حفظ صفحه آخر و جلوگیری از تکرار)
fun MainActivity.saveFileToHistory(
    uri: Uri,
    name: String,
    type: String
) {
    Thread {
        try {
            val folder = File(filesDir, "reading_history")
            if (!folder.exists()) {
                folder.mkdirs()
            }

            val normalizedType = if (type.lowercase() == "cbz" || type.lowercase() == "comic") "comic" else "pdf"
            val extension = if (normalizedType == "pdf") "pdf" else "cbz"

            // بررسی اینکه آیا این فایل قبلاً در تاریخچه بوده است یا نه
            val history = readHistory()
            val existingItem = history.find { it.name == name && it.type == normalizedType }

            val destination: File
            val targetPage: Int

            if (existingItem != null && File(existingItem.path).exists()) {
                // اگر فایل قبلاً وجود داشته، از همان مسیر قبلی استفاده می‌کنیم و صفحه ذخیره‌شده حفظ می‌شود!
                destination = File(existingItem.path)
                targetPage = existingItem.page

                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destination).use { output ->
                        input.copyTo(output)
                    }
                }
            } else {
                // اگر فایل کاملاً جدید است، یک مسیر جدید می‌سازیم و صفحه را صفر در نظر می‌گیریم
                destination = File(folder, "${UUID.randomUUID()}.$extension")
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destination).use { output ->
                        input.copyTo(output)
                    }
                } ?: throw Exception("Could not read the selected file")
                targetPage = 0
            }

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
                    openPdf(savedUri, destination.absolutePath, targetPage)
                } else {
                    openArchive(savedUri, destination.absolutePath, targetPage)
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

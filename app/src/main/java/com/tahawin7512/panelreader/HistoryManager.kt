package com.tahawin7512.panelreader

import android.content.Context
import java.io.File

// مدل داده‌ای برای ذخیره اطلاعات تاریخچه مطالعه
data class HistoryItem(
    val path: String,
    val name: String,
    val type: String, // "pdf", "comic", "image"
    var page: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

// تابع برای خواندن تاریخچه از حافظه داخلی (به صورت ساده و امن)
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
        // در صورت بروز خطا لیست خالی برمی‌گرداند
    }
    return list
}

// تابع برای ذخیره کردن تاریخچه در حافظه داخلی
fun Context.saveHistory(historyList: List<HistoryItem>) {
    try {
        val file = File(filesDir, "reading_history.txt")
        val sb = StringBuilder()
        for (item in historyList) {
            sb.append("${item.path}|${item.name}|${item.type}|${item.page}|${item.timestamp}\n")
        }
        file.writeText(sb.toString())
    } catch (e: Exception) {
        // مدیریت خطا
    }
}

// تابع برای افزودن یا به‌روزرسانی یک آیتم در تاریخچه
fun Context.addToHistory(path: String, name: String, type: String, page: Int = 0) {
    val history = readHistory()
    history.removeAll { it.path == path }
    history.add(0, HistoryItem(path = path, name = name, type = type, page = page))
    
    val limitedHistory = if (history.size > 50) history.subList(0, 50) else history
    saveHistory(limitedHistory)
}

// تابع برای به‌روزرسانی شماره صفحه فعلی در تاریخچه
fun MainActivity.updateHistoryPage(path: String?, page: Int) {
    if (path.isNullOrEmpty()) return
    
    val history = readHistory()
    val item = history.find { it.path == path }
    if (item != null) {
        item.page = page
        saveHistory(history)
    }
}


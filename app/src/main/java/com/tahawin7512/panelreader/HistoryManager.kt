package com.tahawin7512.panelreader

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

// مدل داده‌ای برای ذخیره اطلاعات تاریخچه مطالعه
data class HistoryItem(
    val path: String,
    val name: String,
    val type: String, // "pdf", "comic", "image"
    var page: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

// تابع برای خواندن تاریخچه از حافظه داخلی
fun Context.readHistory(): MutableList<HistoryItem> {
    returntry {
        val file = File(filesDir, "reading_history.json")
        if (!file.exists()) return mutableListOf()
        
        val jsonString = file.readText()
        val type = object : TypeToken<MutableList<HistoryItem>>() {}.type
        Gson().fromJson(jsonString, type) ?: mutableListOf()
    } catch (e: Exception) {
        mutableListOf()
    }
}

// تابع برای ذخیره کردن تاریخچه در حافظه داخلی
fun Context.saveHistory(historyList: List<HistoryItem>) {
    try {
        val file = File(filesDir, "reading_history.json")
        val jsonString = Gson().toJson(historyList)
        file.writeText(jsonString)
    } catch (e: Exception) {
        // مدیریت خطا در صورت نوشتن ناموفق
    }
}

// تابع برای افزودن یا به‌روزرسانی یک آیتم در تاریخچه (با قابلیت جابجایی به بالای لیست)
fun Context.addToHistory(path: String, name: String, type: String, page: Int = 0) {
    val history = readHistory()
    
    // اگر از قبل وجود داشت، آن را حذف می‌کنیم تا نسخه جدید به بالای لیست بیاید
    history.removeAll { it.path == path }
    
    // اضافه کردن آیتم جدید به ابتدای لیست
    history.add(0, HistoryItem(path = path, name = name, type = type, page = page))
    
    // محدود کردن تعداد تاریخچه‌ها به 50 مورد آخر برای جلوگیری از حجم زیاد فایل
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

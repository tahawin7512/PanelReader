package com.tahawin7512.panelreader

import android.graphics.BitmapFactory
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

// باز کردن آرشیو به صورت فوق‌سریع و آنی
fun MainActivity.openArchive(uri: Uri, path: String?, page: Int = 0) {
    enterReaderMode()
    updateHistoryPage(path, page)

    if (path.isNullOrEmpty()) {
        showMessage("Invalid file path")
        return
    }

    Thread {
        try {
            val zipFile = ZipFile(File(path))
            val entries = zipFile.entries()
            val imageNames = mutableListOf<String>()

            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.isDirectory && isImageFile(entry.name)) {
                    imageNames.add(entry.name)
                }
            }
            // مرتب‌سازی نام صفحات برای ترتیب صحیح نمایش
            imageNames.sort()

            zipFile.close()

            if (imageNames.isNotEmpty()) {
                runOnUiThread {
                    showComicRecyclerView(path, imageNames, page)
                }
            } else {
                runOnUiThread {
                    showMessage("No images found in archive")
                }
            }

        } catch (error: Exception) {
            runOnUiThread {
                showMessage("Could not open archive: ${error.message}")
            }
        }
    }.start()
}

// نمایش صفحات با استفاده از RecyclerView برای لود تنبل (Lazy Loading)
fun MainActivity.showComicRecyclerView(path: String, imageNames: List<String>, targetPage: Int) {
    contentArea.removeAllViews()

    val recyclerView = RecyclerView(this).apply {
        layoutManager = LinearLayoutManager(this@MainActivity)
        setHasFixedSize(true)
    }

    val adapter = ComicAdapter(path, imageNames) { index ->
        updateHistoryPage(path, index)
    }

    recyclerView.adapter = adapter

    contentArea.addView(
        recyclerView,
        ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )

    // پرش مستقیم به صفحه ذخیره‌شده
    if (targetPage > 0 && targetPage < imageNames.size) {
        recyclerView.scrollToPosition(targetPage)
    }
}

// آداپتور برای بارگذاری تصاویر فقط در زمان نمایش (جلوگیری از کندی و مصرف رم)
class ComicAdapter(
    private val zipFilePath: String,
    private val imageNames: List<String>,
    private val onPageScrolled: (Int) -> Int
) : RecyclerView.Adapter<ComicAdapter.ComicViewHolder>() {

    class ComicViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val imageView: ImageView = ImageView(view.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ComicViewHolder {
        val imageView = ImageView(parent.context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        return ComicViewHolder(imageView)
    }

    override fun onBindViewHolder(holder: ComicViewHolder, position: Int) {
        // خواندن و دیکد کردن تصویر تنها برای همین آیتم در پس‌زمینه
        Thread {
            try {
                val zipFile = ZipFile(File(zipFilePath))
                val entry = zipFile.getEntry(imageNames[position])
                if (entry != null) {
                    val inputStream: InputStream = zipFile.getInputStream(entry)
                    val options = BitmapFactory.Options().apply {
                        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    }
                    val bitmap = BitmapFactory.decodeStream(inputStream, null, options)
                    inputStream.close()
                    zipFile.close()

                    holder.itemView.post {
                        if (holder.adapterPosition == position) {
                            holder.imageView.setImageBitmap(bitmap)
                        }
                    }
                }
            } catch (e: Exception) {
                // مدیریت خطای احتمالی خواندن تصویر
            }
        }.start()

        onPageScrolled(position)
    }

    override fun getItemCount(): Int = imageNames.size
}

private fun isImageFile(fileName: String): Boolean {
    val name = fileName.lowercase()
    return name.endsWith(".jpg") || name.endsWith(".jpeg") ||
           name.endsWith(".png") || name.endsWith(".webp")
}

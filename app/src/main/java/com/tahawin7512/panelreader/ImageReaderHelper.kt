package com.tahawin7512.panelreader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView

fun MainActivity.openImage(uri: Uri) {
    enterReaderMode()

    Thread {
        try {
            val bitmap = contentResolver
                .openInputStream(uri)
                ?.use {
                    BitmapFactory.decodeStream(it)
                }
                ?: throw Exception("Image could not be decoded")

            runOnUiThread {
                showSingleImage(bitmap)
            }

        } catch (error: Exception) {
            runOnUiThread {
                showMessage(
                    "Could not open image: ${error.message}"
                )
            }
        }
    }.start()
}

fun MainActivity.showSingleImage(bitmap: Bitmap) {
    contentArea.removeAllViews()

    val scroll = ScrollView(this)

    val image = ImageView(this).apply {
        setImageBitmap(bitmap)
        scaleType = ImageView.ScaleType.FIT_CENTER
        adjustViewBounds = true
    }

    scroll.addView(
        image,
        ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    )

    contentArea.addView(
        scroll,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )
}

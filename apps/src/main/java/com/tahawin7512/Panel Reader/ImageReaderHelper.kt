package com.tahawin7512.panelreader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PointF
import android.net.Uri
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.sqrt

fun MainActivity.openImage(uri: Uri) {
    enterReaderMode()

    Thread {
        try {
            val bitmap = decodeImageForDisplay(uri)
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


/**
 * Decodes an image near the device's display resolution instead of allocating
 * a full-resolution bitmap for very large photos or scanned comic pages.
 */
private fun MainActivity.decodeImageForDisplay(uri: Uri): Bitmap? {
    val metrics = resources.displayMetrics
    val targetWidth = (contentArea.width.takeIf { it > 0 }
        ?: metrics.widthPixels).coerceAtLeast(1) * 3
    val targetHeight = (contentArea.height.takeIf { it > 0 }
        ?: metrics.heightPixels).coerceAtLeast(1) * 3
    val maxDecodedPixels = 12_000_000L

    val bounds = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
    }

    contentResolver.openInputStream(uri)?.use { input ->
        BitmapFactory.decodeStream(input, null, bounds)
    } ?: throw Exception("Could not read image file")

    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (true) {
        val sampledWidth = (bounds.outWidth / sampleSize).coerceAtLeast(1)
        val sampledHeight = (bounds.outHeight / sampleSize).coerceAtLeast(1)
        val exceedsTarget = sampledWidth > targetWidth || sampledHeight > targetHeight
        val exceedsPixelBudget =
            sampledWidth.toLong() * sampledHeight.toLong() > maxDecodedPixels

        if (!exceedsTarget && !exceedsPixelBudget) break
        sampleSize *= 2
    }

    val options = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }

    return contentResolver.openInputStream(uri)?.use { input ->
        BitmapFactory.decodeStream(input, null, options)
    }
}

fun MainActivity.showSingleImage(bitmap: Bitmap) {
    contentArea.removeAllViews()

    val imageView = ImageView(this).apply {
        setImageBitmap(bitmap)
        scaleType = ImageView.ScaleType.MATRIX
    }

    val matrix = Matrix()
    val savedMatrix = Matrix()
    var mode = 0 // 0 = NONE, 1 = DRAG, 2 = ZOOM
    val startPoint = PointF()
    val midPoint = PointF()
    var oldDist = 1f

    // تنظیم اندازه اولیه عکس متناسب با صفحه
    imageView.post {
        val viewWidth = imageView.width.toFloat()
        val viewHeight = imageView.height.toFloat()
        val bitmapWidth = bitmap.width.toFloat()
        val bitmapHeight = bitmap.height.toFloat()

        if (viewWidth > 0 && viewHeight > 0) {
            val scaleX = viewWidth / bitmapWidth
            val scaleY = viewHeight / bitmapHeight
            val scale = scaleX.coerceAtMost(scaleY)

            matrix.setScale(scale, scale)
            val redundantX = (viewWidth - (bitmapWidth * scale)) / 2f
            val redundantY = (viewHeight - (bitmapHeight * scale)) / 2f
            matrix.postTranslate(redundantX, redundantY)
            imageView.imageMatrix = matrix
        }
    }

    // اضافه کردن قابلیت زوم و جابجایی با لمس
    imageView.setOnTouchListener { v, event ->
        val view = v as ImageView
        when (event.action and MotionEvent.ACTION_MASK) {
            MotionEvent.ACTION_DOWN -> {
                savedMatrix.set(matrix)
                startPoint.set(event.x, event.y)
                mode = 1 // حالت جابجایی (Drag)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                oldDist = spacing(event)
                if (oldDist > 10f) {
                    savedMatrix.set(matrix)
                    midPoint(midPoint, event)
                    mode = 2 // حالت زوم (Zoom)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                mode = 0
            }
            MotionEvent.ACTION_MOVE -> {
                if (mode == 1) {
                    matrix.set(savedMatrix)
                    matrix.postTranslate(event.x - startPoint.x, event.y - startPoint.y)
                } else if (mode == 2) {
                    val newDist = spacing(event)
                    if (newDist > 10f) {
                        matrix.set(savedMatrix)
                        val scale = newDist / oldDist
                        matrix.postScale(scale, scale, midPoint.x, midPoint.y)
                    }
                }
            }
        }
        view.imageMatrix = matrix
        true
    }

    contentArea.addView(
        imageView,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )
}

// توابع کمکی برای محاسبات زوم دو انگشتی
private fun spacing(event: MotionEvent): Float {
    val x = event.getX(0) - event.getX(1)
    val y = event.getY(0) - event.getY(1)
    return sqrt((x * x + y * y).toDouble()).toFloat()
}

private fun midPoint(point: PointF, event: MotionEvent) {
    val x = event.getX(0) + event.getX(1)
    val y = event.getY(0) + event.getY(1)
    point.set(x / 2f, y / 2f)
}

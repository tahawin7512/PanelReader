package com.tahawin7512.panelreader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PointF
import android.net.Uri
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import kotlin.math.sqrt

private const val IMAGE_MAX_PIXELS = 12_000_000L

private fun MainActivity.showImageLoading() {
    contentArea.removeAllViews()
    contentArea.setBackgroundColor(android.graphics.Color.BLACK)

    val loadingLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
    }

    loadingLayout.addView(
        ProgressBar(this),
        LinearLayout.LayoutParams(
            dp(42),
            dp(42)
        ).apply {
            bottomMargin = dp(16)
        }
    )

    loadingLayout.addView(
        TextView(this).apply {
            text = "Loading image…"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
        }
    )

    contentArea.addView(
        loadingLayout,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
    )
}

fun MainActivity.openImage(uri: Uri) {
    enterReaderMode()
    showImageLoading()

    Thread {
        try {
            // مرحله اول: خواندن ابعاد تصویر بدون بارگذاری Bitmap
            val boundsOptions = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }

            contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(
                    input,
                    null,
                    boundsOptions
                )
            } ?: throw Exception("Image could not be opened")

            val originalWidth = boundsOptions.outWidth
            val originalHeight = boundsOptions.outHeight

            if (originalWidth <= 0 || originalHeight <= 0) {
                throw Exception("Invalid image dimensions")
            }

            // اندازه هدف متناسب با صفحه نمایش و امکان زوم
            val metrics = resources.displayMetrics

            val targetWidth = (metrics.widthPixels * 2)
                .coerceAtLeast(1600)

            val targetHeight = (metrics.heightPixels * 2)
                .coerceAtLeast(2400)

            val sampleSize = calculateImageSampleSize(
                originalWidth,
                originalHeight,
                targetWidth,
                targetHeight
            )

            // مرحله دوم: بارگذاری Bitmap با وضوح کنترل‌شده
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }

            val bitmap = contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(
                    input,
                    null,
                    decodeOptions
                )
            } ?: throw Exception("Image could not be decoded")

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

private fun calculateImageSampleSize(
    width: Int,
    height: Int,
    targetWidth: Int,
    targetHeight: Int
): Int {

    if (
        width <= 0 ||
        height <= 0 ||
        targetWidth <= 0 ||
        targetHeight <= 0
    ) {
        return 1
    }

    var sampleSize = 1

    while (true) {
        val nextSample = sampleSize * 2

        val sampledWidth = (width / nextSample).coerceAtLeast(1)
        val sampledHeight = (height / nextSample).coerceAtLeast(1)

        val sampledPixels =
            sampledWidth.toLong() * sampledHeight.toLong()

        val exceedsTarget =
            sampledWidth > targetWidth ||
            sampledHeight > targetHeight

        val exceedsMemoryLimit =
            sampledPixels > IMAGE_MAX_PIXELS

        if (!exceedsTarget && !exceedsMemoryLimit) {
            break
        }

        sampleSize = nextSample
    }

    return sampleSize
}

fun MainActivity.showSingleImage(bitmap: Bitmap) {
    contentArea.removeAllViews()

    val imageView = ImageView(this).apply {
        setImageBitmap(bitmap)
        scaleType = ImageView.ScaleType.MATRIX
        setBackgroundColor(android.graphics.Color.BLACK)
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

            val redundantX =
                (viewWidth - bitmapWidth * scale) / 2f

            val redundantY =
                (viewHeight - bitmapHeight * scale) / 2f

            matrix.postTranslate(redundantX, redundantY)

            imageView.imageMatrix = matrix
        }
    }

    // زوم دو انگشتی و جابه‌جایی تصویر
    imageView.setOnTouchListener { view, event ->

        val image = view as ImageView

        when (event.action and MotionEvent.ACTION_MASK) {

            MotionEvent.ACTION_DOWN -> {
                savedMatrix.set(matrix)

                startPoint.set(
                    event.x,
                    event.y
                )

                mode = 1
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                oldDist = spacing(event)

                if (oldDist > 10f) {
                    savedMatrix.set(matrix)

                    midPoint(
                        midPoint,
                        event
                    )

                    mode = 2
                }
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_POINTER_UP -> {
                mode = 0
            }

            MotionEvent.ACTION_MOVE -> {

                if (mode == 1) {

                    matrix.set(savedMatrix)

                    matrix.postTranslate(
                        event.x - startPoint.x,
                        event.y - startPoint.y
                    )

                } else if (mode == 2) {

                    val newDist = spacing(event)

                    if (newDist > 10f) {
                        matrix.set(savedMatrix)

                        val scale = newDist / oldDist

                        matrix.postScale(
                            scale,
                            scale,
                            midPoint.x,
                            midPoint.y
                        )
                    }
                }
            }
        }

        image.imageMatrix = matrix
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

// محاسبه فاصله دو انگشت
private fun spacing(event: MotionEvent): Float {
    val x = event.getX(0) - event.getX(1)
    val y = event.getY(0) - event.getY(1)

    return sqrt(
        (x * x + y * y).toDouble()
    ).toFloat()
}

// محاسبه نقطه مرکزی دو انگشت
private fun midPoint(
    point: PointF,
    event: MotionEvent
) {
    val x = event.getX(0) + event.getX(1)
    val y = event.getY(0) + event.getY(1)

    point.set(
        x / 2f,
        y / 2f
    )
}

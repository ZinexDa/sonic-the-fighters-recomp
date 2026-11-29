package com.stfxbla.app.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

private val decodedBitmapCache = ConcurrentHashMap<Long, ImageBitmap>()

/**
 * Decodes high-resolution launcher drawables off the main thread with bounded inSampleSize
 * downsampling and process-wide caching to avoid OOM or repeated disk decodes.
 */
suspend fun loadSampledImageBitmap(
    context: Context,
    @DrawableRes resId: Int,
    reqWidth: Int,
    reqHeight: Int,
): ImageBitmap? {
    val cacheKey = (resId.toLong() shl 32) xor ((reqWidth.toLong() and 0xFFFFL) shl 16) xor (reqHeight.toLong() and 0xFFFFL)
    decodedBitmapCache[cacheKey]?.let { return it }

    return withContext(Dispatchers.IO) {
        decodedBitmapCache[cacheKey]?.let { return@withContext it }
        val res = context.resources
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(res, resId, boundsOpts)

        val sampleSize = calculateInSampleSize(boundsOpts, reqWidth, reqHeight)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }
        BitmapFactory.decodeResource(res, resId, decodeOpts)?.asImageBitmap()?.also { bmp ->
            decodedBitmapCache.putIfAbsent(cacheKey, bmp)
        }
    }
}

private fun calculateInSampleSize(
    options: BitmapFactory.Options,
    reqWidth: Int,
    reqHeight: Int,
): Int {
    val height = options.outHeight
    val width = options.outWidth
    var inSampleSize = 1
    if (height > reqHeight || width > reqWidth) {
        val halfHeight = height / 2
        val halfWidth = width / 2
        while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
            inSampleSize *= 2
        }
    }
    return inSampleSize.coerceAtLeast(1)
}

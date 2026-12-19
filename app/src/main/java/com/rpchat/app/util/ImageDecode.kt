package com.rpchat.app.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** 图片解码工具：按目标尺寸降采样，避免大图全尺寸解码占用内存 */
object ImageDecode {
    fun decodeSampled(path: String, reqSizePx: Int): Bitmap? {
        return try {
            val f = File(path)
            if (!f.exists()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val target = reqSizePx.coerceAtLeast(64)
            var sample = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / (sample * 2) >= target) sample *= 2
            BitmapFactory.decodeFile(
                f.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
        } catch (_: Exception) {
            null
        }
    }
}

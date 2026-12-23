package com.grupopecuario.gpscamiones.checklist

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File

object ChecklistFotos {
    fun existe(path: String): Boolean = runCatching { File(path).let { it.isFile && it.length() > 0 } }.getOrDefault(false)

    fun abrir(path: String, maxSide: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    /** Endereza y reduce la foto. Si algo falla, conserva la original. */
    fun reducir(file: File): Boolean = runCatching {
        val degrees = when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
            3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f
        }
        val bitmap = abrir(file.absolutePath, 2048) ?: return@runCatching false
        val upright = if (degrees == 0f) bitmap
            else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
        val temporary = File(file.path + ".tmp")
        val written = temporary.outputStream().use { upright.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        (written && temporary.length() > 0 && temporary.renameTo(file)).also { if (!it) temporary.delete() }
    }.getOrDefault(false)
}

package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object ClinicLogoStore {
    private const val DIR_NAME = "branding"
    private const val FILE_NAME = "clinic_logo.png"

    fun customLogoFile(context: Context): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, FILE_NAME)
    }

    fun hasCustomLogo(context: Context): Boolean {
        val file = customLogoFile(context)
        return file.exists() && file.length() > 0L
    }

    suspend fun saveCustomLogo(context: Context, uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(IllegalArgumentException("Unable to read selected logo image"))
            val decoded = input.use { BitmapFactory.decodeStream(it) }
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid image format"))

            val maxDim = 512
            val scale = minOf(1f, maxDim.toFloat() / maxOf(decoded.width, decoded.height).coerceAtLeast(1))
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                decoded
            }

            val outFile = customLogoFile(context)
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }
            if (scaled !== decoded) decoded.recycle()
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun clearCustomLogo(context: Context) {
        val file = customLogoFile(context)
        if (file.exists()) file.delete()
    }

    fun loadLogoBitmap(context: Context): Bitmap? {
        val custom = customLogoFile(context)
        if (custom.exists() && custom.length() > 0L) {
            BitmapFactory.decodeFile(custom.absolutePath)?.let { return it }
        }
        return BitmapFactory.decodeResource(context.resources, R.drawable.img_clinic_logo_1796316603673)
    }
}

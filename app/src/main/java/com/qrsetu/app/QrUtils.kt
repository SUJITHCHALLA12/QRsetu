package com.qrsetu.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.io.FileOutputStream

/** Renders [content] as a QR bitmap (black on white, quiet zone included). */
fun qrBitmap(content: String, size: Int = 1024): Bitmap? {
    if (content.isEmpty()) return null
    return try {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        for (x in 0 until size) {
            for (y in 0 until size) {
                bmp.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        bmp
    } catch (_: Exception) {
        null
    }
}

/** White share card: QR plus payee / UPI ID / amount lines. */
fun shareCardBitmap(qr: Bitmap, pn: String, pa: String, am: String): Bitmap {
    val w = 1080
    val qrSize = 880
    val h = qrSize + 360
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    canvas.drawColor(Color.WHITE)
    canvas.drawBitmap(
        Bitmap.createScaledBitmap(qr, qrSize, qrSize, false),
        ((w - qrSize) / 2).toFloat(), 40f, null,
    )
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(15, 23, 42)
        textAlign = Paint.Align.CENTER
    }
    var y = qrSize + 120f
    if (pn.isNotBlank()) {
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = 54f
        canvas.drawText(pn, w / 2f, y, paint)
        y += 70f
    }
    paint.typeface = Typeface.DEFAULT
    paint.textSize = 44f
    canvas.drawText(pa, w / 2f, y, paint)
    y += 66f
    val displayAmount = formatAmountDisplay(am)
    if (displayAmount != null) {
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = 50f
        canvas.drawText("₹$displayAmount", w / 2f, y, paint)
    }
    return bmp
}

private fun writePngToCache(context: Context, bitmap: Bitmap): Uri? {
    return try {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "qrsetu-qr.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    } catch (_: Exception) {
        null
    }
}

fun shareQrImage(context: Context, bitmap: Bitmap) {
    val uri = writePngToCache(context, bitmap) ?: return
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share UPI QR"))
}

/**
 * Saves to Pictures/QRsetu. Returns true on success.
 *
 * On Android 10+ this goes through MediaStore (no permission needed).
 * DISPLAY_NAME / RELATIVE_PATH are API 29 columns, so they are only set
 * inside the Q guard — referencing them unguarded is a lint NewApi error
 * at minSdk 26. On older versions MediaStore inserts need
 * WRITE_EXTERNAL_STORAGE, so instead the PNG goes to the app-specific
 * Pictures directory (no permission) and is handed to the media scanner
 * so gallery apps can still find it.
 */
fun saveQrToGallery(context: Context, bitmap: Bitmap): Boolean {
    return try {
        val name = "qrsetu-${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/QRsetu",
                )
            }
            val uri = context.contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values,
            ) ?: return false
            context.contentResolver.openOutputStream(uri)?.use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            } ?: return false
        } else {
            val dir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
                "QRsetu",
            ).apply { mkdirs() }
            val file = File(dir, name)
            FileOutputStream(file).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            MediaScannerConnection.scanFile(
                context, arrayOf(file.absolutePath), arrayOf("image/png"), null,
            )
        }
        true
    } catch (_: Exception) {
        false
    }
}

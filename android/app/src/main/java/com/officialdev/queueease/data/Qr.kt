package com.officialdev.queueease.data

import android.graphics.Bitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/*
 * Qr.kt - turns text (like "QUEUEEASE:K7MP-29XQ") into a QR code picture.
 * ZXing works out the black and white squares; we paint them into a Bitmap.
 */
object Qr {
    fun bitmap(text: String, size: Int = 512, dark: Int = 0xFF221D3B.toInt(), light: Int = 0xFFFFFFFF.toInt()): Bitmap {
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
        val pixels = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) pixels[y * size + x] = if (matrix[x, y]) dark else light
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
}

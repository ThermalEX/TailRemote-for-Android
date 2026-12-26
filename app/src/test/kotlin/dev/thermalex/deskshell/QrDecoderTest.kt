package dev.thermalex.deskshell

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrDecoderTest {
    private val text = "https://my-pc.example.ts.net:7443"
    private val stride = 1984
    private val width = 1920
    private val height = 1080

    /** 深色窗口里一块不大的二维码，行尾有补齐字节，和相机给的格式一样。 */
    private fun frame(rotated: Boolean): ByteArray {
        val size = 260
        val code = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
        val out = ByteArray(stride * height) { 30 }
        for (y in 0 until size) for (x in 0 until size) {
            val dark = if (rotated) code[y, size - 1 - x] else code[x, y]
            out[(400 + y) * stride + 1100 + x] = if (dark) 40 else 220.toByte()
        }
        return out
    }

    @Test fun readsCodeInAnyRotation() {
        for (rotated in listOf(false, true)) assertEquals(text, QrDecoder().decode(frame(rotated), stride, width, height))
    }

    @Test fun ignoresFramesWithoutCode() = assertNull(QrDecoder().decode(ByteArray(stride * height) { 30 }, stride, width, height))
}

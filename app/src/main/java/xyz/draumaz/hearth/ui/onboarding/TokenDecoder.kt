package xyz.draumaz.hearth.ui.onboarding

import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.nio.ByteBuffer

/** Used on a single analysis worker. Read luminance before preview rotation or mirroring. */
internal class TokenDecoder {
    private val reader = QRCodeReader()
    private var pixels = ByteArray(0)

    fun decode(buffer: ByteBuffer, width: Int, height: Int, rowStride: Int): String? {
        if (pixels.size != width * height) pixels = ByteArray(width * height)
        val y = buffer.duplicate()
        val start = y.position()
        for (row in 0 until height) {
            y.position(start + row * rowStride)
            y.get(pixels, row * width, width)
        }
        val source = PlanarYUVLuminanceSource(pixels, width, height, 0, 0, width, height, false)
        return read(source) ?: read(source.invert())
    }

    private fun read(source: com.google.zxing.LuminanceSource): String? = try {
        reader.decode(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: ReaderException) {
        null // No complete QR code in this frame.
    }
}

package xyz.draumaz.hearth.ui.onboarding

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import xyz.draumaz.hearth.ha.TokenQrParser
import java.nio.ByteBuffer

class TokenDecoderTest {
    @Test fun readsDenseTokenFromRotatedPaddedFramesInBothPolarities() {
        val token = "header." + "aB_c-123".repeat(16) + ".signature"
        val text = """{"url":"https://ha.example","token":"$token"}"""
        val qr = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 400, 400)
        val decoder = TokenDecoder()
        val stride = 672
        val offset = 7
        val frame = ByteBuffer.allocateDirect(offset + stride * 480).apply { position(offset) }
        assertNull(decoder.decode(frame, 640, 480, stride))
        for (inverted in listOf(false, true)) {
            for (y in 0 until 480) for (x in 0 until 640) {
                val black = x in 120..519 && y in 40..439 && qr[y - 40, 519 - x]
                frame.put(offset + y * stride + x, if (black xor inverted) 0 else -1)
            }
            val decoded = decoder.decode(frame, 640, 480, stride)
            assertEquals(text, decoded)
            val parsed = TokenQrParser.parse(requireNotNull(decoded))
            assertEquals(token, parsed?.token)
            assertEquals("https://ha.example", parsed?.baseUrl)
            assertEquals(offset, frame.position())
        }
    }
}

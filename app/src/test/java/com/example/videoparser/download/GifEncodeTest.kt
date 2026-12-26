package com.example.videoparser.download

import com.example.videoparser.core.RustCore
import java.io.File
import java.util.concurrent.CancellationException
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadataNode
import org.junit.Assert.*
import org.junit.Test

class GifEncodeTest {
    @Test fun actualEncoderProducesIndependentFramesWithTimingAndInfiniteLoop() {
        val file = File.createTempFile("anim-", ".gif")
        val colors = intArrayOf(0xff0000, 0x00ff00, 0x0000ff)
        try {
            RustCore.encodeGif(file.absolutePath, 2, 2, 3, 10) { i -> IntArray(4) { colors[i] } }
            val reader = ImageIO.getImageReadersByFormatName("GIF").next()
            try {
                ImageIO.createImageInputStream(file).use { input ->
                    reader.input = input
                    assertEquals(3, reader.getNumImages(true))
                    val delays = colors.indices.map { i ->
                        assertEquals(colors[i], reader.read(i).getRGB(0, 0) and 0xffffff)
                        val root = reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0") as IIOMetadataNode
                        if (i == 0) {
                            val loop = root.getElementsByTagName("ApplicationExtension").item(0) as IIOMetadataNode
                            assertEquals("NETSCAPE", loop.getAttribute("applicationID"))
                            assertArrayEquals(byteArrayOf(1, 0, 0), loop.userObject as ByteArray)
                        }
                        (root.getElementsByTagName("GraphicControlExtension").item(0) as IIOMetadataNode).getAttribute("delayTime").toInt()
                    }
                    assertEquals(listOf(3, 3, 4), delays)
                }
            } finally { reader.dispose() }
        } finally { file.delete() }
    }

    @Test fun cancelledFrameProviderStopsNativeExportWithOriginalException() {
        val file = File.createTempFile("anim-cancel-", ".gif")
        val cancel = CancellationException("cancel")
        try {
            val thrown = assertThrows(CancellationException::class.java) {
                RustCore.encodeGif(file.absolutePath, 1, 1, 4, 20) { i -> if (i == 2) throw cancel else intArrayOf(i) }
            }
            assertSame(cancel, thrown)
        } finally { file.delete() }
    }
}

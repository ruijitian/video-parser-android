package com.example.videoparser.download


import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class MotionPhotoWriterTest {
    private fun segments(bytes: ByteArray): List<ByteArray> {
        val result = mutableListOf<ByteArray>()
        var offset = 2
        while (offset + 4 <= bytes.size && bytes[offset] == 0xff.toByte()) {
            val marker = bytes[offset + 1].toInt() and 255
            if (marker == 0xda || marker == 0xd9) break
            val length = (bytes[offset + 2].toInt() and 255) * 256 + (bytes[offset + 3].toInt() and 255)
            require(length >= 2 && offset + length + 2 <= bytes.size)
            if (marker == 0xe1) result += bytes.copyOfRange(offset + 4, offset + 2 + length)
            offset += length + 2
        }
        return result
    }
    private fun writeJpeg(file: File) {
        val imageType = Class.forName("java.awt.image.BufferedImage")
        val image = imageType.getConstructor(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).newInstance(8, 6, 1)
        Class.forName("javax.imageio.ImageIO").getMethod("write", Class.forName("java.awt.image.RenderedImage"), String::class.java, File::class.java).invoke(null, image, "jpeg", file)
    }
    private fun fixture(test: (File, File) -> Unit) {
        val jpeg = File.createTempFile("motion-cover-", ".jpg")
        val video = File.createTempFile("motion-video-", ".mp4")
        try {
            writeJpeg(jpeg)
            // Minimal ftyp box; the repository separately verifies a real video track before assembly.
            video.writeBytes(byteArrayOf(0, 0, 0, 20) + "ftypisom".toByteArray() + ByteArray(4) + "isom".toByteArray())
            test(jpeg, video)
        } finally { jpeg.delete(); video.delete() }
    }

    @Test fun jpegRemainsDecodableAndDirectoryLocatesExactOriginalVideo() = fixture { jpeg, video ->
        val output = ByteArrayOutputStream()
        writeMotionPhoto(jpeg, video, output)
        val bytes = output.toByteArray()
        val decoded = Class.forName("javax.imageio.ImageIO").getMethod("read", java.io.InputStream::class.java).invoke(null, ByteArrayInputStream(bytes))
        assertEquals(8, decoded.javaClass.getMethod("getWidth").invoke(decoded))
        assertEquals(6, decoded.javaClass.getMethod("getHeight").invoke(decoded))
        assertArrayEquals(byteArrayOf(-1, -40, -1, -31), bytes.copyOfRange(0, 4))
        val signature = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray()
        val app1 = segments(bytes)
        val xmp = app1.first { it.take(signature.size).toByteArray().contentEquals(signature) }
        val xml = xmp.copyOfRange(signature.size, xmp.size)
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xml))
        val cameraNamespace = "http://ns.google.com/photos/1.0/camera/"
        val description = doc.getElementsByTagNameNS("http://www.w3.org/1999/02/22-rdf-syntax-ns#", "Description")
            .item(0) as org.w3c.dom.Element
        assertEquals("0", description.getAttributeNS(cameraNamespace, "MotionPhotoPresentationTimestampUs"))
        assertEquals("0", description.getAttributeNS(cameraNamespace, "MicroVideoPresentationTimestampUs"))
        val items = doc.getElementsByTagNameNS("http://ns.google.com/photos/1.0/container/", "Item")
        assertEquals(2, items.length)
        val videoItem = items.item(1) as org.w3c.dom.Element
        val length = videoItem.getAttributeNS("http://ns.google.com/photos/1.0/container/item/", "Length").toInt()
        assertEquals(video.length().toInt(), length)
        assertArrayEquals(video.readBytes(), bytes.copyOfRange(bytes.size - length, bytes.size))
        // Removing the inserted EXIF/XMP and video recovers the untouched cover.
        val insertedLength = app1.sumOf { it.size + 4 }
        val restored = bytes.copyOfRange(0, 2) + bytes.copyOfRange(2 + insertedLength, bytes.size - length)
        assertArrayEquals(jpeg.readBytes(), restored)
    }

    @Test fun rejectsNonJpegCoverAndNonMp4Video() = fixture { jpeg, video ->
        jpeg.writeBytes("RIFFnotajpeg".toByteArray())
        assertThrows(IllegalArgumentException::class.java) { writeMotionPhoto(jpeg, video, ByteArrayOutputStream()) }
        writeJpeg(jpeg)
        video.writeBytes("not an mp4".toByteArray())
        assertThrows(IllegalArgumentException::class.java) { writeMotionPhoto(jpeg, video, ByteArrayOutputStream()) }
    }

    @Test fun cancellationPreventsPublishingPartialMotionPhoto() = fixture { jpeg, video ->
        assertThrows(CancellationException::class.java) {
            writeMotionPhoto(jpeg, video, ByteArrayOutputStream()) { throw CancellationException() }
        }
    }

    @Test fun rejectsTruncatedJpegBeforeWritingAnyOutput() = fixture { jpeg, video ->
        jpeg.writeBytes(jpeg.readBytes().dropLast(2).toByteArray())
        val output = ByteArrayOutputStream()
        assertThrows(IllegalArgumentException::class.java) { writeMotionPhoto(jpeg, video, output) }
        assertEquals(0, output.size())
    }

    @Test fun writesXiaomiLiveFlagThroughAValidExifIfdPointer() = fixture { jpeg, video ->
        val output = ByteArrayOutputStream()
        writeMotionPhoto(jpeg, video, output)
        val exif = segments(output.toByteArray()).firstOrNull { it.copyOfRange(0, 6).contentEquals("Exif\u0000\u0000".toByteArray()) }
        assertNotNull("缺少小米相册 MVIMG EXIF", exif)
        val tiff = java.nio.ByteBuffer.wrap(exif!!.copyOfRange(6, exif.size)).order(java.nio.ByteOrder.BIG_ENDIAN)
        assertEquals(0x4d4d, tiff.getShort(0).toInt() and 65535)
        val ifd = tiff.getInt(4)
        val pointer = (0 until tiff.getShort(ifd).toInt()).map { ifd + 2 + it * 12 }
            .first { (tiff.getShort(it).toInt() and 65535) == 0x8769 }
        val child = tiff.getInt(pointer + 8)
        val tag = child + 2
        assertEquals(0x8897, tiff.getShort(tag).toInt() and 65535)
        assertEquals(1, tiff.getShort(tag + 2).toInt())
        assertEquals(1, tiff.getInt(tag + 4))
        assertEquals(1, tiff.get(tag + 8).toInt())
    }
}

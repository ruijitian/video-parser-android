package com.example.videoparser.download

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LegacyWriteTest {
    @get:Rule val folder = TemporaryFolder()
    @Test fun registersCompleteFilesAndPreservesPreviousMotionPhoto() {
        val old = folder.newFile("photo.MP.jpg").also { it.writeText("first") }
        val saved = writeLegacyMedia(folder.root, old.name, { it.write("second".toByteArray()) }) { file ->
            assertEquals("second", file.readText()); file
        }
        assertEquals("photo (1).MP.jpg", saved.name)
        assertEquals("first", old.readText())
    }
    @Test fun failedWriteOrRegistrationLeavesNoPartialFile() {
        for (failWrite in listOf(true, false)) {
            assertThrows(IllegalStateException::class.java) {
                writeLegacyMedia(folder.root, "v.mp4", { it.write(1); check(!failWrite) }) { error("registration failed") }
            }
            assertTrue(folder.root.listFiles()!!.isEmpty())
        }
    }
}

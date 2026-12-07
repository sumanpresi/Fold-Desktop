package com.folddesk.os

import com.folddesk.os.files.BoundedStreamReader
import com.folddesk.os.files.FileTransferPolicy
import com.folddesk.os.files.FileTransferResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream

private class CountingStream(private val totalBytes: Int) : InputStream() {
    var bytesConsumed: Int = 0
        private set

    override fun read(): Int {
        if (bytesConsumed >= totalBytes) return -1
        bytesConsumed++
        return 'A'.code
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (bytesConsumed >= totalBytes) return -1
        val count = minOf(len, totalBytes - bytesConsumed)
        for (i in 0 until count) b[off + i] = 'A'.code.toByte()
        bytesConsumed += count
        return count
    }
}

class FileTransferAndStreamingTest {

    @Test
    fun boundedReaderStopsAtCapWithoutLoadingTwoMegabyteStream() {
        val stream = CountingStream(totalBytes = 2 * 1024 * 1024)
        val cap = 64 * 1024
        val result = BoundedStreamReader.readTextBounded(stream, maxBytes = cap)
        assertTrue(result.truncated)
        assertEquals(cap, result.bytesRead)
        assertTrue(stream.bytesConsumed <= cap + 1)
    }

    @Test
    fun regressionB05_checksumVerificationPassesOnIntactCopyAndFailsOnCorruptedDestination() = runTest {
        val payload = "Geological survey core log data 2026".toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        val copyMetrics = BoundedStreamReader.copyStreamWithChecksum(ByteArrayInputStream(payload), out)

        // Reopen intact destination
        val destVerify = BoundedStreamReader.verifyStreamChecksum(ByteArrayInputStream(out.toByteArray()))
        val okErr = FileTransferPolicy.verifyDestinationBeforeDelete(
            expectedSourceBytes = payload.size.toLong(),
            copiedBytes = copyMetrics.bytesCopied,
            sourceSha256 = copyMetrics.sha256Hex,
            destReopenedBytes = destVerify.readableBytes,
            destSha256 = destVerify.sha256Hex,
            sourceModifiedDuringTransfer = false
        )
        assertNull("Intact SHA-256 copy must pass verification", okErr)

        // Corrupt 1 byte in destination -> MUST fail verification so source is NEVER deleted!
        val corrupted = out.toByteArray().also { it[0] = (it[0].toInt() xor 0xFF).toByte() }
        val badVerify = BoundedStreamReader.verifyStreamChecksum(ByteArrayInputStream(corrupted))
        val failErr = FileTransferPolicy.verifyDestinationBeforeDelete(
            expectedSourceBytes = payload.size.toLong(),
            copiedBytes = copyMetrics.bytesCopied,
            sourceSha256 = copyMetrics.sha256Hex,
            destReopenedBytes = badVerify.readableBytes,
            destSha256 = badVerify.sha256Hex,
            sourceModifiedDuringTransfer = false
        )
        assertNotNull("Corrupted destination MUST block source deletion", failErr)
    }

    @Test
    fun regressionB05_moveWithUnknownCloudSourceSizeAndSourceModificationDetection() = runTest {
        val cloudBytes = "Cloud-backed SAF file with unknown metadata length".toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        val copyMetrics = BoundedStreamReader.copyStreamWithChecksum(ByteArrayInputStream(cloudBytes), out)
        val destVerify = BoundedStreamReader.verifyStreamChecksum(ByteArrayInputStream(out.toByteArray()))

        // Cloud SAF returns expectedSourceBytes = -1 or 0 -> verified cleanly via reopened bytes + SHA-256
        val cloudErr = FileTransferPolicy.verifyDestinationBeforeDelete(
            expectedSourceBytes = -1L,
            copiedBytes = copyMetrics.bytesCopied,
            sourceSha256 = copyMetrics.sha256Hex,
            destReopenedBytes = destVerify.readableBytes,
            destSha256 = destVerify.sha256Hex,
            sourceModifiedDuringTransfer = false
        )
        assertNull(cloudErr)

        // If source changed mid-transfer -> MUST abort!
        val modifiedErr = FileTransferPolicy.verifyDestinationBeforeDelete(
            expectedSourceBytes = -1L,
            copiedBytes = copyMetrics.bytesCopied,
            sourceSha256 = copyMetrics.sha256Hex,
            destReopenedBytes = destVerify.readableBytes,
            destSha256 = destVerify.sha256Hex,
            sourceModifiedDuringTransfer = true
        )
        assertNotNull(modifiedErr)

        // Partial success when verified copy succeeded but provider refused source delete
        val partial = FileTransferPolicy.evaluateVerifiedTransfer(
            isMove = true,
            copiedBytes = copyMetrics.bytesCopied,
            sha256Hex = destVerify.sha256Hex,
            targetName = "cloud.csv",
            sourceDeleted = false,
            renamedFromConflict = false
        )
        assertTrue(partial is FileTransferResult.PartialSuccess)
    }

    @Test
    fun resolvesDestinationNameConflictsCleanly() {
        val existing = setOf("report.pdf", "report (copy 1).pdf")
        assertEquals("report (copy 2).pdf", FileTransferPolicy.resolveUniqueFileName("report.pdf", existing))
        assertFalse(BoundedStreamReader.readTextBounded(ByteArrayInputStream("abc".toByteArray()), 100).truncated)
    }
}

package com.konnect.app.transfer

import com.konnect.app.transfer.FileChunks.toHex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlin.random.Random

class FileChunksTest {
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).toHex()

    private fun chunk(data: ByteArray, size: Int): Pair<List<ByteArray>, FileChunks.Streamed> = runBlocking {
        val out = mutableListOf<ByteArray>()
        val r = FileChunks.stream(ByteArrayInputStream(data), size) { _, d -> out += d; true }
        out to r!!
    }

    @Test
    fun chunksAreFullSizeExceptLast() {
        val data = Random(1).nextBytes(10_000)
        val (chunks, r) = chunk(data, 4096)
        assertEquals(listOf(4096, 4096, 1808), chunks.map { it.size })
        assertEquals(10_000L, r.bytes)
        assertEquals(sha(data), r.sha256)
    }

    @Test
    fun exactMultipleHasNoEmptyTail() {
        val (chunks, _) = chunk(ByteArray(8192) { 7 }, 4096)
        assertEquals(2, chunks.size)
    }

    @Test
    fun emptyFileHasNoChunksAndEmptyHash() {
        val (chunks, r) = chunk(ByteArray(0), 4096)
        assertEquals(0, chunks.size)
        assertEquals(sha(ByteArray(0)), r.sha256)
    }

    @Test
    fun defaultChunkFitsTheFrame() {
        assertEquals(256 * 1024, FileChunks.CHUNK_SIZE)
    }

    @Test
    fun abortStopsStreaming() = runBlocking {
        var calls = 0
        val r = FileChunks.stream(ByteArrayInputStream(ByteArray(100)), 10) { _, _ -> ++calls < 3 }
        assertNull(r)
        assertEquals(3, calls)
    }

    @Test
    fun reassemblyRoundTrips() {
        val data = Random(2).nextBytes(50_001)
        val (chunks, r) = chunk(data, 8192)
        val sink = ByteArrayOutputStream()
        val a = FileChunks.Assembler(sink, data.size.toLong())
        chunks.forEachIndexed { i, c -> a.accept(i, c) }
        assertEquals(FileChunks.Verdict.OK, a.verify(r.sha256.uppercase()))
        assertArrayEquals(data, sink.toByteArray())
    }

    @Test
    fun corruptedDataFailsHashCheck() {
        val data = Random(3).nextBytes(20_000)
        val (chunks, r) = chunk(data, 8192)
        val a = FileChunks.Assembler(ByteArrayOutputStream(), data.size.toLong())
        chunks.forEachIndexed { i, c ->
            a.accept(i, if (i == 1) c.copyOf().also { it[0] = (it[0] + 1).toByte() } else c)
        }
        assertEquals(FileChunks.Verdict.HASH_MISMATCH, a.verify(r.sha256))
    }

    @Test
    fun truncatedFileFailsSizeCheck() {
        val data = Random(4).nextBytes(20_000)
        val (chunks, r) = chunk(data, 8192)
        val a = FileChunks.Assembler(ByteArrayOutputStream(), data.size.toLong())
        a.accept(0, chunks[0])
        assertEquals(FileChunks.Verdict.SIZE_MISMATCH, a.verify(r.sha256))
    }

    @Test
    fun outOfOrderOrOversizeChunksAreRejected() {
        val a = FileChunks.Assembler(ByteArrayOutputStream(), 10)
        assertThrows(IOException::class.java) { a.accept(1, ByteArray(5)) }
        a.accept(0, ByteArray(8))
        assertThrows(IOException::class.java) { a.accept(1, ByteArray(5)) }
    }

    @Test
    fun uniqueNameAddsCounterBeforeExtension() {
        val taken = setOf("a.txt", "a (1).txt", "noext", "archive.tar.gz")
        assertEquals("b.txt", FileChunks.uniqueName("b.txt") { it in taken })
        assertEquals("a (2).txt", FileChunks.uniqueName("a.txt") { it in taken })
        assertEquals("noext (1)", FileChunks.uniqueName("noext") { it in taken })
        assertEquals("archive.tar (1).gz", FileChunks.uniqueName("archive.tar.gz") { it in taken })
    }

    @Test
    fun sanitizeNameDropsPathsAndJunk() {
        assertEquals("passwd", FileChunks.sanitizeName("../../etc/passwd"))
        assertEquals("x.txt", FileChunks.sanitizeName("C:\\dir\\x.txt"))
        assertEquals("file", FileChunks.sanitizeName("  "))
        assertEquals("hidden", FileChunks.sanitizeName(".hidden"))
    }
}

package com.konnect.app.transfer

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Pure (Android-free) chunking, reassembly and naming logic for file transfers. */
object FileChunks {
    /** Raw bytes per chunk; base64 makes this ~350 KB on the wire, well under the 4 MiB frame cap. */
    const val CHUNK_SIZE = 256 * 1024

    class Streamed(val bytes: Long, val sha256: String)

    /**
     * Reads [input] in [chunkSize] pieces (every one full except the last), hands each to [onChunk]
     * with its sequence number, and returns the byte count and SHA-256 (hex). If [onChunk]
     * returns false the stream is abandoned and null is returned.
     */
    suspend fun stream(
        input: InputStream,
        chunkSize: Int = CHUNK_SIZE,
        onChunk: suspend (seq: Int, data: ByteArray) -> Boolean,
    ): Streamed? {
        val digest = MessageDigest.getInstance("SHA-256")
        var seq = 0
        var total = 0L
        while (true) {
            val buf = ByteArray(chunkSize)
            var n = 0
            while (n < chunkSize) {
                val r = input.read(buf, n, chunkSize - n)
                if (r < 0) break
                n += r
            }
            if (n == 0) break
            val data = if (n == chunkSize) buf else buf.copyOf(n)
            digest.update(data)
            total += n
            if (!onChunk(seq++, data)) return null
            if (n < chunkSize) break
        }
        return Streamed(total, digest.digest().toHex())
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    enum class Verdict { OK, SIZE_MISMATCH, HASH_MISMATCH }

    /** Reassembles an incoming file into [sink], enforcing chunk order and verifying at the end. */
    class Assembler(private val sink: OutputStream, val expectedSize: Long) {
        private val digest = MessageDigest.getInstance("SHA-256")
        private var nextSeq = 0
        var received = 0L
            private set

        /** Appends the chunk. Throws [IOException] if it's out of order or the file grows past its size. */
        fun accept(seq: Int, data: ByteArray) {
            if (seq != nextSeq) throw IOException("Chunk $seq arrived, expected $nextSeq")
            if (received + data.size > expectedSize) throw IOException("More data than the announced size")
            sink.write(data)
            digest.update(data)
            received += data.size
            nextSeq++
        }

        fun verify(expectedSha256: String): Verdict = when {
            received != expectedSize -> Verdict.SIZE_MISMATCH
            !digest.digest().toHex().equals(expectedSha256, ignoreCase = true) -> Verdict.HASH_MISMATCH
            else -> Verdict.OK
        }
    }

    /** Strips folders and control characters from a name sent by the other device. */
    fun sanitizeName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
            .filter { !it.isISOControl() }.trim().trimStart('.')
        return base.take(120).ifBlank { "file" }
    }

    /** "name.ext" -> "name (1).ext", "name (2).ext", … until [exists] is false. */
    fun uniqueName(name: String, exists: (String) -> Boolean): String {
        if (!exists(name)) return name
        val dot = name.lastIndexOf('.')
        val (stem, ext) = if (dot > 0) name.substring(0, dot) to name.substring(dot) else name to ""
        var i = 1
        while (true) {
            val candidate = "$stem ($i)$ext"
            if (!exists(candidate)) return candidate
            i++
        }
    }
}

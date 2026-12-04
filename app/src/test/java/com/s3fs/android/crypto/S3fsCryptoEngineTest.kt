package com.s3fs.android.crypto

import com.s3fs.android.data.model.EncryptionAlgorithm
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class S3fsCryptoEngineTest {

    @Test
    fun roundTripStreamAllAlgorithms() {
        val key = S3fsCryptoEngine.generateKeyBytes()
        val fp = S3fsCryptoEngine.keyFingerprintHex(key)
        val plain = Random(42).nextBytes(2_500_000) // ~2.5 MB spanning 3 chunks

        for (algo in EncryptionAlgorithm.entries) {
            val encOut = ByteArrayOutputStream()
            val header = S3fsCryptoEngine.encryptStream(
                input = ByteArrayInputStream(plain),
                output = encOut,
                originalSize = plain.size.toLong(),
                algorithm = algo,
                keyBytes = key
            )
            val cipherBytes = encOut.toByteArray()
            assertEquals(
                S3fsCryptoEngine.encryptedTotalSize(plain.size.toLong(), algo),
                cipherBytes.size.toLong()
            )
            assertEquals(fp, header.keyFingerprintHex)

            val decOut = ByteArrayOutputStream()
            val decHeader = S3fsCryptoEngine.decryptStream(
                input = ByteArrayInputStream(cipherBytes),
                output = decOut,
                keyLookup = { requestedFp -> if (requestedFp == fp) key else null }
            )
            assertEquals(algo, decHeader.algorithm)
            assertArrayEquals(plain, decOut.toByteArray())
        }
    }

    @Test
    fun multipartChunkEncryptionMatchesStreamDecryption() {
        val key = S3fsCryptoEngine.generateKeyBytes()
        val fp = S3fsCryptoEngine.keyFingerprintHex(key)
        val chunkSize = 64 * 1024
        val plain = Random(99).nextBytes(200_000)

        val header = EncryptedHeader(
            version = S3fsCryptoEngine.VERSION_1,
            algorithm = EncryptionAlgorithm.AES_256_GCM,
            chunkSize = chunkSize,
            baseNonce = S3fsCryptoEngine.generateBaseNonce(),
            keyFingerprintHex = fp,
            originalSize = plain.size.toLong()
        )

        val split = 2 * chunkSize // 2 chunks in part 1, remainder in part 2
        val part1 = S3fsCryptoEngine.encryptChunks(
            plainData = plain.copyOfRange(0, split),
            plainLength = split,
            startChunkIndex = 0L,
            header = header,
            keyBytes = key,
            includeHeader = true
        )
        val part2 = S3fsCryptoEngine.encryptChunks(
            plainData = plain.copyOfRange(split, plain.size),
            plainLength = plain.size - split,
            startChunkIndex = 2L,
            header = header,
            keyBytes = key,
            includeHeader = false
        )

        val combined = part1 + part2
        val decOut = ByteArrayOutputStream()
        S3fsCryptoEngine.decryptStream(
            input = ByteArrayInputStream(combined),
            output = decOut,
            keyLookup = { key }
        )
        assertArrayEquals(plain, decOut.toByteArray())
    }

    @Test(expected = DecryptionKeyMismatchException::class)
    fun wrongFingerprintThrowsMismatch() {
        val key = S3fsCryptoEngine.generateKeyBytes()
        val plain = "S3FS secret payload".toByteArray()
        val encOut = ByteArrayOutputStream()
        S3fsCryptoEngine.encryptStream(
            input = ByteArrayInputStream(plain),
            output = encOut,
            originalSize = plain.size.toLong(),
            algorithm = EncryptionAlgorithm.CHACHA20_POLY1305,
            keyBytes = key
        )
        S3fsCryptoEngine.decryptStream(
            input = ByteArrayInputStream(encOut.toByteArray()),
            output = ByteArrayOutputStream(),
            keyLookup = { null }
        )
    }
}

package com.s3fs.android.crypto

import com.s3fs.android.data.model.EncryptionAlgorithm
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Security
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedHeader(
    val version: Byte,
    val algorithm: EncryptionAlgorithm,
    val chunkSize: Int,
    val baseNonce: ByteArray,
    val keyFingerprintHex: String,
    val originalSize: Long
) {
    fun encode(): ByteArray {
        val buf = ByteBuffer.allocate(S3fsCryptoEngine.HEADER_SIZE)
        buf.put(S3fsCryptoEngine.MAGIC)
        buf.put(version)
        buf.put(algorithm.id)
        buf.putInt(chunkSize)
        buf.put(baseNonce, 0, 12)
        val fpBytes = S3fsCryptoEngine.hexToBytes(keyFingerprintHex)
        buf.put(fpBytes, 0, 8)
        buf.putLong(originalSize)
        // Remaining 6 bytes stay zero
        return buf.array()
    }
}

class DecryptionKeyMismatchException(
    val expectedFingerprint: String,
    override val message: String
) : GeneralSecurityException(message)

object S3fsCryptoEngine {

    val MAGIC: ByteArray = "S3FSENC1".toByteArray(StandardCharsets.US_ASCII)
    const val HEADER_SIZE = 48
    const val VERSION_1: Byte = 1
    const val DEFAULT_CHUNK_SIZE = 1024 * 1024 // 1 MiB plaintext per chunk

    private val random = SecureRandom()

    init {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    fun generateKeyBytes(): ByteArray = ByteArray(32).also { random.nextBytes(it) }

    fun generateBaseNonce(): ByteArray = ByteArray(12).also { random.nextBytes(it) }

    fun keyFingerprintHex(keyBytes: ByteArray): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(keyBytes)
        return bytesToHex(hash.copyOfRange(0, 8))
    }

    fun tagSize(algorithm: EncryptionAlgorithm): Int = when (algorithm) {
        EncryptionAlgorithm.AES_256_GCM -> 16
        EncryptionAlgorithm.CHACHA20_POLY1305 -> 16
        EncryptionAlgorithm.AES_256_CTR_HMAC -> 32
    }

    fun totalChunks(originalSize: Long, chunkSize: Int = DEFAULT_CHUNK_SIZE): Long {
        if (originalSize <= 0L) return 0L
        return (originalSize + chunkSize - 1L) / chunkSize
    }

    fun encryptedTotalSize(
        originalSize: Long,
        algorithm: EncryptionAlgorithm,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ): Long {
        val chunks = totalChunks(originalSize, chunkSize)
        return HEADER_SIZE + originalSize + chunks * tagSize(algorithm)
    }

    fun encryptChunks(
        plainData: ByteArray,
        plainLength: Int,
        startChunkIndex: Long,
        header: EncryptedHeader,
        keyBytes: ByteArray,
        includeHeader: Boolean
    ): ByteArray {
        val tagLen = tagSize(header.algorithm)
        val chunkCount = if (plainLength == 0) 0 else (plainLength + header.chunkSize - 1) / header.chunkSize
        val estimatedOut = (if (includeHeader) HEADER_SIZE else 0) + plainLength + chunkCount * tagLen
        val out = java.io.ByteArrayOutputStream(estimatedOut)

        if (includeHeader) {
            out.write(header.encode())
        }

        var offset = 0
        var chunkIdx = startChunkIndex
        while (offset < plainLength) {
            val len = minOf(header.chunkSize, plainLength - offset)
            val cipherChunk = encryptSingleChunk(
                plain = plainData,
                offset = offset,
                length = len,
                chunkIndex = chunkIdx,
                baseNonce = header.baseNonce,
                algorithm = header.algorithm,
                keyBytes = keyBytes
            )
            out.write(cipherChunk)
            offset += len
            chunkIdx++
        }
        return out.toByteArray()
    }

    fun encryptStream(
        input: InputStream,
        output: OutputStream,
        originalSize: Long,
        algorithm: EncryptionAlgorithm,
        keyBytes: ByteArray,
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ): EncryptedHeader {
        val header = EncryptedHeader(
            version = VERSION_1,
            algorithm = algorithm,
            chunkSize = chunkSize,
            baseNonce = generateBaseNonce(),
            keyFingerprintHex = keyFingerprintHex(keyBytes),
            originalSize = originalSize
        )
        output.write(header.encode())
        val buf = ByteArray(chunkSize)
        var chunkIndex = 0L
        while (true) {
            val read = readFullyUpTo(input, buf, chunkSize)
            if (read <= 0) break
            val encryptedChunk = encryptSingleChunk(
                plain = buf,
                offset = 0,
                length = read,
                chunkIndex = chunkIndex,
                baseNonce = header.baseNonce,
                algorithm = algorithm,
                keyBytes = keyBytes
            )
            output.write(encryptedChunk)
            chunkIndex++
        }
        output.flush()
        return header
    }

    fun parseHeader(headerBytes: ByteArray): EncryptedHeader {
        if (headerBytes.size < HEADER_SIZE) {
            throw IOException("Invalid encrypted stream: header too short (${headerBytes.size} bytes)")
        }
        val magic = headerBytes.copyOfRange(0, 8)
        if (!magic.contentEquals(MAGIC)) {
            throw IOException("Not a valid S3FS encrypted file (missing S3FSENC1 magic)")
        }
        val buf = ByteBuffer.wrap(headerBytes)
        buf.position(8)
        val version = buf.get()
        if (version != VERSION_1) {
            throw IOException("Unsupported S3FS encryption version: $version")
        }
        val algo = EncryptionAlgorithm.fromId(buf.get())
        val chunkSize = buf.int
        require(chunkSize in 4096..(16 * 1024 * 1024)) { "Invalid chunk size: $chunkSize" }
        val baseNonce = ByteArray(12).also { buf.get(it) }
        val fpBytes = ByteArray(8).also { buf.get(it) }
        val origSize = buf.long
        return EncryptedHeader(
            version = version,
            algorithm = algo,
            chunkSize = chunkSize,
            baseNonce = baseNonce,
            keyFingerprintHex = bytesToHex(fpBytes),
            originalSize = origSize
        )
    }

    fun decryptStream(
        input: InputStream,
        output: OutputStream,
        keyLookup: (fingerprintHex: String) -> ByteArray?,
        onProgress: (Long) -> Unit = {}
    ): EncryptedHeader {
        val headerBuf = ByteArray(HEADER_SIZE)
        val headerRead = readFullyUpTo(input, headerBuf, HEADER_SIZE)
        if (headerRead < HEADER_SIZE) {
            throw EOFException("Truncated encrypted header ($headerRead/$HEADER_SIZE bytes)")
        }
        val header = parseHeader(headerBuf)
        val keyBytes = keyLookup(header.keyFingerprintHex)
            ?: throw DecryptionKeyMismatchException(
                expectedFingerprint = header.keyFingerprintHex,
                message = "No saved decryption key matches fingerprint ${header.keyFingerprintHex}. Restore the matching key in the Encryption tab."
            )

        val tagLen = tagSize(header.algorithm)
        var remainingPlain = header.originalSize
        var chunkIndex = 0L
        val cipherBuf = ByteArray(header.chunkSize + tagLen)

        while (remainingPlain > 0L) {
            val expectedPlainLen = minOf(header.chunkSize.toLong(), remainingPlain).toInt()
            val expectedCipherLen = expectedPlainLen + tagLen
            val actualRead = readFullyUpTo(input, cipherBuf, expectedCipherLen)
            if (actualRead != expectedCipherLen) {
                throw EOFException("Truncated encrypted chunk #$chunkIndex: expected $expectedCipherLen, got $actualRead")
            }
            val plainChunk = decryptSingleChunk(
                cipher = cipherBuf,
                offset = 0,
                cipherLength = expectedCipherLen,
                expectedPlainLength = expectedPlainLen,
                chunkIndex = chunkIndex,
                baseNonce = header.baseNonce,
                algorithm = header.algorithm,
                keyBytes = keyBytes
            )
            output.write(plainChunk)
            remainingPlain -= expectedPlainLen
            chunkIndex++
            onProgress(expectedPlainLen.toLong())
        }
        output.flush()
        return header
    }

    private fun encryptSingleChunk(
        plain: ByteArray,
        offset: Int,
        length: Int,
        chunkIndex: Long,
        baseNonce: ByteArray,
        algorithm: EncryptionAlgorithm,
        keyBytes: ByteArray
    ): ByteArray {
        val nonce = deriveChunkNonce(baseNonce, chunkIndex)
        val aad = buildAad(chunkIndex, length)
        return when (algorithm) {
            EncryptionAlgorithm.AES_256_GCM -> {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, nonce))
                cipher.updateAAD(aad)
                cipher.doFinal(plain, offset, length)
            }
            EncryptionAlgorithm.CHACHA20_POLY1305 -> {
                val cipher = getChaChaCipher()
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "ChaCha20"), IvParameterSpec(nonce))
                cipher.updateAAD(aad)
                cipher.doFinal(plain, offset, length)
            }
            EncryptionAlgorithm.AES_256_CTR_HMAC -> {
                val (encKey, macKey) = deriveCtrHmacKeys(keyBytes)
                val iv16 = ByteArray(16).apply { System.arraycopy(nonce, 0, this, 0, 12) }
                val cipher = Cipher.getInstance("AES/CTR/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(encKey, "AES"), IvParameterSpec(iv16))
                val cipherText = cipher.doFinal(plain, offset, length)
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(SecretKeySpec(macKey, "HmacSHA256"))
                mac.update(nonce)
                mac.update(aad)
                mac.update(cipherText)
                val tag = mac.doFinal()
                ByteArray(cipherText.size + tag.size).apply {
                    System.arraycopy(cipherText, 0, this, 0, cipherText.size)
                    System.arraycopy(tag, 0, this, cipherText.size, tag.size)
                }
            }
        }
    }

    private fun decryptSingleChunk(
        cipher: ByteArray,
        offset: Int,
        cipherLength: Int,
        expectedPlainLength: Int,
        chunkIndex: Long,
        baseNonce: ByteArray,
        algorithm: EncryptionAlgorithm,
        keyBytes: ByteArray
    ): ByteArray {
        val nonce = deriveChunkNonce(baseNonce, chunkIndex)
        val aad = buildAad(chunkIndex, expectedPlainLength)
        return when (algorithm) {
            EncryptionAlgorithm.AES_256_GCM -> {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, nonce))
                c.updateAAD(aad)
                c.doFinal(cipher, offset, cipherLength)
            }
            EncryptionAlgorithm.CHACHA20_POLY1305 -> {
                val c = getChaChaCipher()
                c.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "ChaCha20"), IvParameterSpec(nonce))
                c.updateAAD(aad)
                c.doFinal(cipher, offset, cipherLength)
            }
            EncryptionAlgorithm.AES_256_CTR_HMAC -> {
                val tagLen = 32
                val ctLen = cipherLength - tagLen
                if (ctLen < 0) throw GeneralSecurityException("Invalid CTR+HMAC chunk")
                val (encKey, macKey) = deriveCtrHmacKeys(keyBytes)
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(SecretKeySpec(macKey, "HmacSHA256"))
                mac.update(nonce)
                mac.update(aad)
                mac.update(cipher, offset, ctLen)
                val computedTag = mac.doFinal()
                val actualTag = cipher.copyOfRange(offset + ctLen, offset + cipherLength)
                if (!MessageDigest.isEqual(computedTag, actualTag)) {
                    throw GeneralSecurityException("HMAC verification failed on chunk #$chunkIndex (wrong key or corrupted data)")
                }
                val iv16 = ByteArray(16).apply { System.arraycopy(nonce, 0, this, 0, 12) }
                val c = Cipher.getInstance("AES/CTR/NoPadding")
                c.init(Cipher.DECRYPT_MODE, SecretKeySpec(encKey, "AES"), IvParameterSpec(iv16))
                c.doFinal(cipher, offset, ctLen)
            }
        }
    }

    private fun getChaChaCipher(): Cipher {
        return try {
            Cipher.getInstance("ChaCha20-Poly1305")
        } catch (_: Throwable) {
            Cipher.getInstance("ChaCha20-Poly1305", BouncyCastleProvider.PROVIDER_NAME)
        }
    }

    private fun deriveCtrHmacKeys(masterKey: ByteArray): Pair<ByteArray, ByteArray> {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(masterKey, "HmacSHA256"))
        val encKey = mac.doFinal("s3fs-ctr-enc-v1".toByteArray(StandardCharsets.UTF_8))
        mac.init(SecretKeySpec(masterKey, "HmacSHA256"))
        val macKey = mac.doFinal("s3fs-ctr-mac-v1".toByteArray(StandardCharsets.UTF_8))
        return encKey to macKey
    }

    private fun deriveChunkNonce(baseNonce: ByteArray, chunkIndex: Long): ByteArray {
        val out = baseNonce.copyOf(12)
        val idxBytes = ByteBuffer.allocate(8).putLong(chunkIndex).array()
        for (i in 0 until 8) {
            out[4 + i] = (out[4 + i].toInt() xor idxBytes[i].toInt()).toByte()
        }
        return out
    }

    private fun buildAad(chunkIndex: Long, plainLen: Int): ByteArray {
        return ByteBuffer.allocate(20)
            .put(MAGIC)
            .putLong(chunkIndex)
            .putInt(plainLen)
            .array()
    }

    private fun readFullyUpTo(input: InputStream, buffer: ByteArray, targetBytes: Int): Int {
        var total = 0
        while (total < targetBytes) {
            val read = input.read(buffer, total, targetBytes - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    fun bytesToHex(bytes: ByteArray): String {
        val hex = "0123456789ABCDEF"
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(hex[v ushr 4])
            sb.append(hex[v and 0x0F])
        }
        return sb.toString()
    }

    fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { "Invalid hex length" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

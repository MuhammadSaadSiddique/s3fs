package com.s3fs.android.s3

import com.s3fs.android.data.model.EncryptionAlgorithm
import com.s3fs.android.data.model.NetworkProfile
import com.s3fs.android.data.model.S3Connection
import com.s3fs.android.data.model.S3ObjectItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.source
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

class S3HttpException(
    val httpCode: Int,
    val s3Code: String?,
    override val message: String
) : IOException("S3 HTTP $httpCode${if (s3Code != null) " ($s3Code)" else ""}: $message")

data class HeadObjectResult(
    val contentLength: Long,
    val eTag: String,
    val contentType: String,
    val isEncrypted: Boolean,
    val algorithm: EncryptionAlgorithm?,
    val keyFingerprint: String?,
    val originalSize: Long?,
    val metadata: Map<String, String>
)

class S3Client {

    companion object {
        const val META_ENCRYPTED = "x-amz-meta-s3fs-enc"
        const val META_ALGO = "x-amz-meta-s3fs-algo"
        const val META_KEY_FP = "x-amz-meta-s3fs-keyfp"
        const val META_ORIG_SIZE = "x-amz-meta-s3fs-origsize"
        private val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
    }

    private val sharedDispatcher = Dispatcher().apply {
        maxRequests = 48
        maxRequestsPerHost = 24
    }

    private val sharedPool = ConnectionPool(24, 5, TimeUnit.MINUTES)

    private val baseClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(sharedDispatcher)
        .connectionPool(sharedPool)
        .retryOnConnectionFailure(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun clientForProfile(profile: NetworkProfile): OkHttpClient {
        return baseClient.newBuilder()
            .connectTimeout(profile.connectTimeoutSec, TimeUnit.SECONDS)
            .readTimeout(profile.readTimeoutSec, TimeUnit.SECONDS)
            .writeTimeout(profile.writeTimeoutSec, TimeUnit.SECONDS)
            .build()
    }

    private fun buildObjectUrl(
        connection: S3Connection,
        objectKey: String? = null,
        queryParams: Map<String, String?> = emptyMap()
    ): HttpUrl {
        val base = connection.baseUrl().toHttpUrl()
        val builder = base.newBuilder()

        if (connection.pathStyle) {
            builder.addPathSegment(connection.bucket)
        } else {
            builder.host("${connection.bucket}.${base.host}")
        }

        if (!objectKey.isNullOrEmpty()) {
            // Preserve leading/trailing structure by splitting on '/'
            val segments = objectKey.split("/")
            for (seg in segments) {
                builder.addPathSegment(seg)
            }
        }

        for ((k, v) in queryParams) {
            builder.addQueryParameter(k, v)
        }
        return builder.build()
    }

    suspend fun headBucket(connection: S3Connection, profile: NetworkProfile = NetworkProfile.WIFI_HIGH): Long =
        withContext(Dispatchers.IO) {
            val url = buildObjectUrl(connection)
            val req = AwsSigV4Signer.signRequest(
                requestBuilder = Request.Builder().url(url).head(),
                method = "HEAD",
                url = url,
                region = connection.region,
                accessKey = connection.accessKey,
                secretKey = connection.secretKey,
                payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
            )
            val startNs = System.nanoTime()
            clientForProfile(profile).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw buildS3Exception(resp)
                }
                (System.nanoTime() - startNs) / 1_000_000L
            }
        }

    suspend fun listObjects(
        connection: S3Connection,
        prefix: String = "",
        continuationToken: String? = null,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH
    ): ListObjectsResult = withContext(Dispatchers.IO) {
        val params = linkedMapOf<String, String?>(
            "list-type" to "2",
            "delimiter" to "/",
            "max-keys" to "1000"
        )
        if (prefix.isNotEmpty()) params["prefix"] = prefix
        if (!continuationToken.isNullOrBlank()) params["continuation-token"] = continuationToken

        val url = buildObjectUrl(connection, null, params)
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).get(),
            method = "GET",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw buildS3Exception(resp, bodyStr)
            S3XmlParser.parseListObjectsV2(bodyStr, prefix)
        }
    }

    suspend fun listAllObjects(
        connection: S3Connection,
        prefix: String = "",
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH
    ): List<S3ObjectItem> {
        val all = mutableListOf<S3ObjectItem>()
        var token: String? = null
        do {
            val page = listObjects(connection, prefix, token, profile)
            all.addAll(page.items)
            token = if (page.isTruncated) page.nextContinuationToken else null
        } while (token != null)
        return all
    }

    suspend fun headObject(
        connection: S3Connection,
        key: String,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH
    ): HeadObjectResult = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(connection, key)
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).head(),
            method = "HEAD",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw buildS3Exception(resp)
            val meta = linkedMapOf<String, String>()
            for (i in 0 until resp.headers.size) {
                val name = resp.headers.name(i).lowercase()
                if (name.startsWith("x-amz-meta-")) {
                    meta[name] = resp.headers.value(i)
                }
            }
            val encFlag = meta[META_ENCRYPTED]?.equals("true", ignoreCase = true) == true
            val algo = meta[META_ALGO]?.let { EncryptionAlgorithm.fromName(it) }
            val fp = meta[META_KEY_FP]
            val origSize = meta[META_ORIG_SIZE]?.toLongOrNull()
            HeadObjectResult(
                contentLength = resp.header("Content-Length")?.toLongOrNull() ?: 0L,
                eTag = resp.header("ETag")?.replace("\"", "") ?: "",
                contentType = resp.header("Content-Type") ?: "application/octet-stream",
                isEncrypted = encFlag,
                algorithm = algo,
                keyFingerprint = fp,
                originalSize = origSize,
                metadata = meta
            )
        }
    }

    suspend fun createFolder(connection: S3Connection, folderKey: String, profile: NetworkProfile = NetworkProfile.WIFI_HIGH) =
        withContext(Dispatchers.IO) {
            val normalized = if (folderKey.endsWith("/")) folderKey else "$folderKey/"
            val url = buildObjectUrl(connection, normalized)
            val emptyBody = ByteArray(0).toRequestBody("application/x-directory".toMediaType())
            val req = AwsSigV4Signer.signRequest(
                requestBuilder = Request.Builder().url(url).put(emptyBody),
                method = "PUT",
                url = url,
                region = connection.region,
                accessKey = connection.accessKey,
                secretKey = connection.secretKey,
                headers = mapOf("Content-Type" to "application/x-directory"),
                payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
            )
            clientForProfile(profile).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw buildS3Exception(resp)
            }
        }

    suspend fun putObjectBytes(
        connection: S3Connection,
        key: String,
        bytes: ByteArray,
        contentType: String = "application/octet-stream",
        userMetadata: Map<String, String> = emptyMap(),
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH,
        onBytesSent: (Long) -> Unit = {}
    ): String = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(connection, key)
        val headers = linkedMapOf("Content-Type" to contentType).apply { putAll(userMetadata) }
        val body = ProgressByteArrayRequestBody(bytes, contentType, onBytesSent)
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).put(body),
            method = "PUT",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            headers = headers,
            payloadHashHex = "UNSIGNED-PAYLOAD"
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            val respStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw buildS3Exception(resp, respStr)
            resp.header("ETag")?.replace("\"", "") ?: ""
        }
    }

    suspend fun createMultipartUpload(
        connection: S3Connection,
        key: String,
        contentType: String = "application/octet-stream",
        userMetadata: Map<String, String> = emptyMap(),
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH
    ): String = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(connection, key, mapOf("uploads" to null))
        val headers = linkedMapOf("Content-Type" to contentType).apply { putAll(userMetadata) }
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).post(ByteArray(0).toRequestBody(null)),
            method = "POST",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            headers = headers,
            payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            val bodyStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw buildS3Exception(resp, bodyStr)
            S3XmlParser.parseUploadId(bodyStr)
        }
    }

    suspend fun uploadPart(
        connection: S3Connection,
        key: String,
        uploadId: String,
        partNumber: Int,
        bytes: ByteArray,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH,
        onBytesSent: (Long) -> Unit = {}
    ): String = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(
            connection,
            key,
            linkedMapOf("partNumber" to partNumber.toString(), "uploadId" to uploadId)
        )
        val body = ProgressByteArrayRequestBody(bytes, "application/octet-stream", onBytesSent)
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).put(body),
            method = "PUT",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            payloadHashHex = "UNSIGNED-PAYLOAD"
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            val respStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw buildS3Exception(resp, respStr)
            resp.header("ETag")?.replace("\"", "") ?: ""
        }
    }

    suspend fun completeMultipartUpload(
        connection: S3Connection,
        key: String,
        uploadId: String,
        parts: List<Pair<Int, String>>,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH
    ) = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(connection, key, mapOf("uploadId" to uploadId))
        val xmlBytes = S3XmlParser.buildCompleteMultipartXml(parts).toByteArray(StandardCharsets.UTF_8)
        val body = xmlBytes.toRequestBody(XML_MEDIA_TYPE)
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).post(body),
            method = "POST",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            headers = mapOf("Content-Type" to "application/xml; charset=utf-8"),
            payloadHashHex = AwsSigV4Signer.sha256Hex(xmlBytes)
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            val respStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw buildS3Exception(resp, respStr)
        }
    }

    suspend fun abortMultipartUpload(
        connection: S3Connection,
        key: String,
        uploadId: String,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH
    ) = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(connection, key, mapOf("uploadId" to uploadId))
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).delete(),
            method = "DELETE",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 404) {
                throw buildS3Exception(resp)
            }
        }
    }

    suspend fun downloadToStream(
        connection: S3Connection,
        key: String,
        output: OutputStream,
        rangeStart: Long? = null,
        rangeEndInclusive: Long? = null,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH,
        onBytesRead: (Long) -> Unit = {}
    ): HeadObjectResult = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(connection, key)
        val headers = linkedMapOf<String, String>()
        if (rangeStart != null && rangeEndInclusive != null) {
            headers["Range"] = "bytes=$rangeStart-$rangeEndInclusive"
        } else if (rangeStart != null) {
            headers["Range"] = "bytes=$rangeStart-"
        }
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).get(),
            method = "GET",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            headers = headers,
            payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw buildS3Exception(resp)
            val body = resp.body ?: throw IOException("Empty response body")
            val meta = linkedMapOf<String, String>()
            for (i in 0 until resp.headers.size) {
                val name = resp.headers.name(i).lowercase()
                if (name.startsWith("x-amz-meta-")) {
                    meta[name] = resp.headers.value(i)
                }
            }
            val buffer = ByteArray(64 * 1024)
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    output.write(buffer, 0, read)
                    onBytesRead(read.toLong())
                }
            }
            output.flush()

            HeadObjectResult(
                contentLength = resp.header("Content-Length")?.toLongOrNull() ?: 0L,
                eTag = resp.header("ETag")?.replace("\"", "") ?: "",
                contentType = resp.header("Content-Type") ?: "application/octet-stream",
                isEncrypted = meta[META_ENCRYPTED]?.equals("true", ignoreCase = true) == true,
                algorithm = meta[META_ALGO]?.let { EncryptionAlgorithm.fromName(it) },
                keyFingerprint = meta[META_KEY_FP],
                originalSize = meta[META_ORIG_SIZE]?.toLongOrNull(),
                metadata = meta
            )
        }
    }

    suspend fun downloadRangeBytes(
        connection: S3Connection,
        key: String,
        rangeStart: Long,
        rangeEndInclusive: Long,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH,
        onBytesRead: (Long) -> Unit = {}
    ): ByteArray = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(connection, key)
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).get(),
            method = "GET",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            headers = mapOf("Range" to "bytes=$rangeStart-$rangeEndInclusive"),
            payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw buildS3Exception(resp)
            val body = resp.body ?: throw IOException("Empty body for range request")
            val expectedLen = (rangeEndInclusive - rangeStart + 1).toInt().coerceAtLeast(0)
            val out = java.io.ByteArrayOutputStream(expectedLen)
            val buf = ByteArray(64 * 1024)
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    out.write(buf, 0, read)
                    onBytesRead(read.toLong())
                }
            }
            out.toByteArray()
        }
    }

    suspend fun openObjectStream(
        connection: S3Connection,
        key: String,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH,
        block: suspend (HeadObjectResult, InputStream) -> Unit
    ) = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(connection, key)
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).get(),
            method = "GET",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw buildS3Exception(resp)
            val body = resp.body ?: throw IOException("Empty response body")
            val meta = linkedMapOf<String, String>()
            for (i in 0 until resp.headers.size) {
                val name = resp.headers.name(i).lowercase()
                if (name.startsWith("x-amz-meta-")) meta[name] = resp.headers.value(i)
            }
            val head = HeadObjectResult(
                contentLength = resp.header("Content-Length")?.toLongOrNull() ?: 0L,
                eTag = resp.header("ETag")?.replace("\"", "") ?: "",
                contentType = resp.header("Content-Type") ?: "application/octet-stream",
                isEncrypted = meta[META_ENCRYPTED]?.equals("true", ignoreCase = true) == true,
                algorithm = meta[META_ALGO]?.let { EncryptionAlgorithm.fromName(it) },
                keyFingerprint = meta[META_KEY_FP],
                originalSize = meta[META_ORIG_SIZE]?.toLongOrNull(),
                metadata = meta
            )
            body.byteStream().use { stream ->
                block(head, stream)
            }
        }
    }

    suspend fun deleteObject(
        connection: S3Connection,
        key: String,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH
    ) = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(connection, key)
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).delete(),
            method = "DELETE",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 204) throw buildS3Exception(resp)
        }
    }

    suspend fun copyObject(
        connection: S3Connection,
        sourceKey: String,
        destinationKey: String,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH
    ) = withContext(Dispatchers.IO) {
        val url = buildObjectUrl(connection, destinationKey)
        val encodedSource = "/${connection.bucket}/${AwsSigV4Signer.awsUriEncode(sourceKey).replace("%2F", "/")}"
        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).put(ByteArray(0).toRequestBody(null)),
            method = "PUT",
            url = url,
            region = connection.region,
            accessKey = connection.accessKey,
            secretKey = connection.secretKey,
            headers = mapOf("x-amz-copy-source" to encodedSource),
            payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0))
        )
        clientForProfile(profile).newCall(req).execute().use { resp ->
            val respStr = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw buildS3Exception(resp, respStr)
        }
    }

    suspend fun renameObject(
        connection: S3Connection,
        sourceKey: String,
        destinationKey: String,
        profile: NetworkProfile = NetworkProfile.WIFI_HIGH
    ) {
        copyObject(connection, sourceKey, destinationKey, profile)
        deleteObject(connection, sourceKey, profile)
    }

    private fun buildS3Exception(resp: Response, cachedBody: String? = null): S3HttpException {
        val bodyStr = cachedBody ?: try {
            resp.body?.string().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        val parsed = S3XmlParser.parseError(bodyStr)
        val msg = parsed?.message?.ifBlank { resp.message } ?: resp.message.ifBlank { "HTTP ${resp.code}" }
        return S3HttpException(resp.code, parsed?.code, msg)
    }

    private class ProgressByteArrayRequestBody(
        private val data: ByteArray,
        private val contentTypeStr: String,
        private val onBytesSent: (Long) -> Unit
    ) : RequestBody() {
        override fun contentType() = contentTypeStr.toMediaType()
        override fun contentLength(): Long = data.size.toLong()
        override fun writeTo(sink: BufferedSink) {
            var offset = 0
            val chunkSize = 64 * 1024
            while (offset < data.size) {
                val len = minOf(chunkSize, data.size - offset)
                sink.write(data, offset, len)
                offset += len
                onBytesSent(len.toLong())
            }
        }
    }
}

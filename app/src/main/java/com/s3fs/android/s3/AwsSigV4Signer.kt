package com.s3fs.android.s3

import okhttp3.HttpUrl
import okhttp3.Request
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object AwsSigV4Signer {

    private val AMZ_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", Locale.US)
    private val DATE_STAMP_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)

    fun signRequest(
        requestBuilder: Request.Builder,
        method: String,
        url: HttpUrl,
        region: String,
        accessKey: String,
        secretKey: String,
        headers: Map<String, String> = emptyMap(),
        payloadHashHex: String = "UNSIGNED-PAYLOAD",
        nowUtc: ZonedDateTime = ZonedDateTime.now(ZoneOffset.UTC)
    ): Request {
        val amzDate = nowUtc.format(AMZ_DATE_FORMAT)
        val dateStamp = nowUtc.format(DATE_STAMP_FORMAT)

        val hostHeader = buildHostHeader(url)
        val allHeaders = linkedMapOf<String, String>()
        allHeaders["host"] = hostHeader
        allHeaders["x-amz-content-sha256"] = payloadHashHex
        allHeaders["x-amz-date"] = amzDate
        headers.forEach { (k, v) ->
            allHeaders[k.lowercase(Locale.US).trim()] = v.trim().replace(Regex("\\s+"), " ")
        }

        val sortedHeaderKeys = allHeaders.keys.sorted()
        val canonicalHeaders = buildString {
            for (k in sortedHeaderKeys) {
                append(k).append(':').append(allHeaders[k]).append('\n')
            }
        }
        val signedHeaders = sortedHeaderKeys.joinToString(";")

        val canonicalUri = encodePathPreserveSlashes(url.encodedPath)
        val canonicalQuery = buildCanonicalQueryString(url)

        val canonicalRequest = buildString {
            append(method.uppercase(Locale.US)).append('\n')
            append(canonicalUri).append('\n')
            append(canonicalQuery).append('\n')
            append(canonicalHeaders).append('\n')
            append(signedHeaders).append('\n')
            append(payloadHashHex)
        }

        val scope = "$dateStamp/$region/s3/aws4_request"
        val stringToSign = buildString {
            append("AWS4-HMAC-SHA256\n")
            append(amzDate).append('\n')
            append(scope).append('\n')
            append(sha256Hex(canonicalRequest.toByteArray(StandardCharsets.UTF_8)))
        }

        val signingKey = getSignatureKey(secretKey, dateStamp, region, "s3")
        val signature = hmacSha256(signingKey, stringToSign).toHex()

        val authorization = "AWS4-HMAC-SHA256 " +
            "Credential=$accessKey/$scope, " +
            "SignedHeaders=$signedHeaders, " +
            "Signature=$signature"

        requestBuilder.header("Host", hostHeader)
        requestBuilder.header("x-amz-date", amzDate)
        requestBuilder.header("x-amz-content-sha256", payloadHashHex)
        headers.forEach { (k, v) ->
            requestBuilder.header(k, v)
        }
        requestBuilder.header("Authorization", authorization)

        return requestBuilder.build()
    }

    private fun buildHostHeader(url: HttpUrl): String {
        val defaultPort = (url.isHttps && url.port == 443) || (!url.isHttps && url.port == 80)
        return if (defaultPort) url.host else "${url.host}:${url.port}"
    }

    private fun encodePathPreserveSlashes(encodedPath: String): String {
        if (encodedPath.isEmpty() || encodedPath == "/") return "/"
        // Decode raw path segments from HttpUrl then apply strict AWS RFC3986 encoding
        val rawSegments = encodedPath.split("/")
        return rawSegments.joinToString("/") { seg ->
            val decoded = java.net.URLDecoder.decode(seg.replace("+", "%2B"), "UTF-8")
            awsUriEncode(decoded)
        }
    }

    private fun buildCanonicalQueryString(url: HttpUrl): String {
        val count = url.querySize
        if (count == 0) return ""
        val pairs = ArrayList<Pair<String, String>>(count)
        for (i in 0 until count) {
            val name = awsUriEncode(url.queryParameterName(i))
            val value = awsUriEncode(url.queryParameterValue(i) ?: "")
            pairs.add(name to value)
        }
        pairs.sortWith(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })
        return pairs.joinToString("&") { "${it.first}=${it.second}" }
    }

    fun awsUriEncode(input: String): String {
        if (input.isEmpty()) return ""
        val bytes = input.toByteArray(StandardCharsets.UTF_8)
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            val isUnreserved = (c in 'A'.code..'Z'.code) ||
                (c in 'a'.code..'z'.code) ||
                (c in '0'.code..'9'.code) ||
                c == '_'.code || c == '-'.code || c == '~'.code || c == '.'.code
            if (isUnreserved) {
                out.append(c.toChar())
            } else {
                out.append('%')
                out.append(HEX_CHARS[c ushr 4])
                out.append(HEX_CHARS[c and 0x0F])
            }
        }
        return out.toString()
    }

    fun sha256Hex(data: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(data)
        return digest.toHex()
    }

    private fun getSignatureKey(key: String, dateStamp: String, region: String, service: String): ByteArray {
        val kSecret = ("AWS4$key").toByteArray(StandardCharsets.UTF_8)
        val kDate = hmacSha256(kSecret, dateStamp)
        val kRegion = hmacSha256(kDate, region)
        val kService = hmacSha256(kRegion, service)
        return hmacSha256(kService, "aws4_request")
    }

    private fun hmacSha256(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray(StandardCharsets.UTF_8))
    }

    private fun ByteArray.toHex(): String {
        val sb = StringBuilder(size * 2)
        for (b in this) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_LOWER[v ushr 4])
            sb.append(HEX_LOWER[v and 0x0F])
        }
        return sb.toString()
    }

    private val HEX_CHARS = "0123456789ABCDEF".toCharArray()
    private val HEX_LOWER = "0123456789abcdef".toCharArray()
}

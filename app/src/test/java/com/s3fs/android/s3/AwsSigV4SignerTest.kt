package com.s3fs.android.s3

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

class AwsSigV4SignerTest {

    @Test
    fun signsCustomPortAndPathStyleDeterministically() {
        val url = "http://192.168.1.50:9000/my-bucket/folder/hello%20world.txt?uploads".toHttpUrl()
        val fixedTime = ZonedDateTime.of(2026, 12, 4, 8, 0, 0, 0, ZoneOffset.UTC)

        val req = AwsSigV4Signer.signRequest(
            requestBuilder = Request.Builder().url(url).post(okhttp3.RequestBody.create(null, ByteArray(0))),
            method = "POST",
            url = url,
            region = "us-east-1",
            accessKey = "minioadmin",
            secretKey = "minioadminsecret",
            payloadHashHex = AwsSigV4Signer.sha256Hex(ByteArray(0)),
            nowUtc = fixedTime
        )

        val auth = req.header("Authorization")!!
        assertEquals("192.168.1.50:9000", req.header("Host"))
        assertEquals("20261204T080000Z", req.header("x-amz-date"))
        assertTrue(auth.startsWith("AWS4-HMAC-SHA256 Credential=minioadmin/20261204/us-east-1/s3/aws4_request, "))
        assertTrue(auth.contains("SignedHeaders=host;x-amz-content-sha256;x-amz-date"))
        assertTrue(auth.contains("Signature="))
    }

    @Test
    fun uriEncodeFollowsRfc3986() {
        assertEquals("a-b_c.d~e%20f%2Bg", AwsSigV4Signer.awsUriEncode("a-b_c.d~e f+g"))
    }
}

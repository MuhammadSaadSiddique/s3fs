package com.s3fs.android.s3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class S3XmlParserTest {

    @Test
    fun parsesListObjectsV2WithFoldersAndFiles() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <ListBucketResult xmlns="http://s3.amazonaws.com/doc/2006-03-01/">
                <Name>backups</Name>
                <Prefix>docs/</Prefix>
                <IsTruncated>true</IsTruncated>
                <NextContinuationToken>tok-123</NextContinuationToken>
                <Contents>
                    <Key>docs/</Key>
                    <Size>0</Size>
                </Contents>
                <Contents>
                    <Key>docs/report.pdf</Key>
                    <LastModified>2026-12-01T10:15:30.000Z</LastModified>
                    <ETag>"abc123"</ETag>
                    <Size>2048</Size>
                </Contents>
                <CommonPrefixes>
                    <Prefix>docs/2026/</Prefix>
                </CommonPrefixes>
            </ListBucketResult>
        """.trimIndent()

        val result = S3XmlParser.parseListObjectsV2(xml, "docs/")
        assertTrue(result.isTruncated)
        assertEquals("tok-123", result.nextContinuationToken)
        assertEquals(2, result.items.size)
        assertTrue(result.items[0].isFolder)
        assertEquals("2026", result.items[0].name)
        assertEquals("report.pdf", result.items[1].name)
        assertEquals(2048L, result.items[1].size)
        assertEquals("abc123", result.items[1].eTag)
    }

    @Test
    fun parsesUploadIdAndBuildsCompleteXml() {
        val initXml = """
            <InitiateMultipartUploadResult>
                <Bucket>my-bucket</Bucket>
                <Key>archive.tar.zst</Key>
                <UploadId>upload-xyz-789</UploadId>
            </InitiateMultipartUploadResult>
        """.trimIndent()

        assertEquals("upload-xyz-789", S3XmlParser.parseUploadId(initXml))
        val completeXml = S3XmlParser.buildCompleteMultipartXml(listOf(2 to "etag2", 1 to "\"etag1\""))
        assertTrue(completeXml.indexOf("<PartNumber>1</PartNumber>") < completeXml.indexOf("<PartNumber>2</PartNumber>"))
        assertTrue(completeXml.contains("<ETag>\"etag1\"</ETag>"))
    }
}

package com.s3fs.android.s3

import com.s3fs.android.data.model.S3ObjectItem
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

data class ListObjectsResult(
    val items: List<S3ObjectItem>,
    val isTruncated: Boolean,
    val nextContinuationToken: String?
)

data class S3ErrorResponse(
    val code: String,
    val message: String
)

object S3XmlParser {

    private fun parseDoc(xml: String) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = false
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
    }.newDocumentBuilder().parse(InputSource(StringReader(xml))).documentElement

    fun parseListObjectsV2(xml: String, currentPrefix: String): ListObjectsResult {
        val root = parseDoc(xml)
        val items = mutableListOf<S3ObjectItem>()

        val isTruncated = childText(root, "IsTruncated")?.equals("true", ignoreCase = true) == true
        val nextToken = childText(root, "NextContinuationToken")?.takeIf { it.isNotBlank() }

        val contentsNodes = root.getElementsByTagName("Contents")
        for (i in 0 until contentsNodes.length) {
            val el = contentsNodes.item(i) as? Element ?: continue
            val key = childText(el, "Key").orEmpty()
            val size = childText(el, "Size")?.trim()?.toLongOrNull() ?: 0L
            val lastModified = childText(el, "LastModified").orEmpty()
            val eTag = childText(el, "ETag")?.replace("\"", "").orEmpty()
            val storageClass = childText(el, "StorageClass").orEmpty()

            if (key != currentPrefix && key.isNotEmpty()) {
                val displayName = key.removePrefix(currentPrefix).trimEnd('/')
                val isFolderMarker = key.endsWith("/") && size == 0L
                if (displayName.isNotEmpty()) {
                    items.add(
                        S3ObjectItem(
                            key = key,
                            name = displayName,
                            isFolder = isFolderMarker,
                            size = size,
                            lastModified = lastModified,
                            eTag = eTag,
                            storageClass = storageClass
                        )
                    )
                }
            }
        }

        val prefixNodes = root.getElementsByTagName("CommonPrefixes")
        for (i in 0 until prefixNodes.length) {
            val el = prefixNodes.item(i) as? Element ?: continue
            val prefix = childText(el, "Prefix").orEmpty()
            if (prefix.isNotEmpty() && prefix != currentPrefix) {
                val folderName = prefix.removePrefix(currentPrefix).trimEnd('/')
                if (folderName.isNotEmpty()) {
                    items.add(
                        S3ObjectItem(
                            key = prefix,
                            name = folderName,
                            isFolder = true,
                            size = 0L
                        )
                    )
                }
            }
        }

        val deduped = items
            .groupBy { it.key }
            .map { (_, group) -> group.firstOrNull { it.isFolder } ?: group.first() }
            .sortedWith(compareByDescending<S3ObjectItem> { it.isFolder }.thenBy { it.name.lowercase() })

        return ListObjectsResult(
            items = deduped,
            isTruncated = isTruncated,
            nextContinuationToken = nextToken
        )
    }

    fun parseUploadId(xml: String): String {
        val root = parseDoc(xml)
        return childText(root, "UploadId")?.trim().orEmpty()
    }

    fun parseError(xml: String): S3ErrorResponse? {
        if (!xml.contains("<Error")) return null
        return try {
            val root = parseDoc(xml)
            val code = childText(root, "Code").orEmpty().trim()
            val message = childText(root, "Message").orEmpty().trim()
            if (code.isNotBlank() || message.isNotBlank()) S3ErrorResponse(code, message) else null
        } catch (_: Throwable) {
            null
        }
    }

    fun buildCompleteMultipartXml(parts: List<Pair<Int, String>>): String {
        return buildString {
            append("<CompleteMultipartUpload>")
            for ((partNumber, eTag) in parts.sortedBy { it.first }) {
                val cleanTag = eTag.trim('"')
                append("<Part>")
                append("<PartNumber>").append(partNumber).append("</PartNumber>")
                append("<ETag>\"").append(cleanTag).append("\"</ETag>")
                append("</Part>")
            }
            append("</CompleteMultipartUpload>")
        }
    }

    private fun childText(parent: Element, tagName: String): String? {
        val list = parent.getElementsByTagName(tagName)
        if (list.length == 0) return null
        return list.item(0)?.textContent
    }
}

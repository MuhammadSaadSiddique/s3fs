package com.s3fs.android.data.repository

import android.content.Context
import android.os.Environment
import android.webkit.MimeTypeMap
import com.s3fs.android.data.model.LocalFileItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class LocalStorageRepository(private val context: Context) {

    fun defaultRootDirectory(): File {
        val ext = Environment.getExternalStorageDirectory()
        return if (ext != null && ext.exists() && ext.canRead()) {
            ext
        } else {
            context.getExternalFilesDir(null) ?: context.filesDir
        }
    }

    fun quickShortcuts(): List<Pair<String, File>> {
        val list = mutableListOf<Pair<String, File>>()
        val ext = Environment.getExternalStorageDirectory()
        if (ext != null && ext.exists()) {
            list.add("Internal Storage" to ext)
            val downloads = File(ext, Environment.DIRECTORY_DOWNLOADS)
            if (downloads.exists()) list.add("Downloads" to downloads)
            val docs = File(ext, Environment.DIRECTORY_DOCUMENTS)
            if (docs.exists()) list.add("Documents" to docs)
            val dcim = File(ext, Environment.DIRECTORY_DCIM)
            if (dcim.exists()) list.add("DCIM" to dcim)
        }
        val appDir = context.getExternalFilesDir(null) ?: context.filesDir
        list.add("App Workspace" to appDir)
        return list.distinctBy { it.second.absolutePath }
    }

    suspend fun listDirectory(dirPath: String): Result<List<LocalFileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(dirPath)
            if (!dir.exists() || !dir.isDirectory) {
                throw IllegalArgumentException("Directory does not exist: $dirPath")
            }
            val children = dir.listFiles()
                ?: throw SecurityException("Permission needed to list $dirPath. Grant All Files Access or choose an accessible folder.")

            children.map { file ->
                val ext = file.extension.lowercase()
                val mime = if (file.isDirectory) {
                    "inode/directory"
                } else {
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                }
                LocalFileItem(
                    name = file.name,
                    path = file.absolutePath,
                    isDirectory = file.isDirectory,
                    size = if (file.isDirectory) 0L else file.length(),
                    lastModified = file.lastModified(),
                    mimeType = mime,
                    canRead = file.canRead(),
                    canWrite = file.canWrite()
                )
            }.sortedWith(compareByDescending<LocalFileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    suspend fun createDirectory(parentPath: String, folderName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = folderName.trim().replace("/", "_")
            require(clean.isNotEmpty()) { "Folder name cannot be empty" }
            val target = File(parentPath, clean)
            if (!target.exists() && !target.mkdirs()) {
                throw IllegalStateException("Failed to create folder ${target.absolutePath}")
            }
            target
        }
    }

    suspend fun deletePath(path: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            if (file.exists()) {
                val ok = if (file.isDirectory) file.deleteRecursively() else file.delete()
                if (!ok) throw IllegalStateException("Could not delete ${file.name}")
            }
        }
    }
}

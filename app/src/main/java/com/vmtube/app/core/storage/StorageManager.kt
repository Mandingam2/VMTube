package com.vmtube.app.core.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager as AndroidStorageManager
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.vmtube.app.core.log.AppLogger
import com.vmtube.app.core.util.DownloadStoragePolicy
import com.vmtube.app.core.util.StorageDestination
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

class StorageManager(
    private val context: Context,
    private val logger: AppLogger
) {
    fun saveStagedFile(
        stagedFile: File,
        desiredDisplayName: String,
        mimeType: String,
        treeUriString: String?,
        isVideo: Boolean = true,
        isProtected: Boolean = false,
        title: String? = null,
        artist: String? = null,
        album: String? = null
    ): SavedFileResult {
        require(stagedFile.exists() && stagedFile.length() > 0L) {
            "Staged download file is missing or empty: ${stagedFile.absolutePath}"
        }
        val ext = stagedFile.extension.lowercase().ifBlank { "bin" }
        val cleanBase = sanitizeFileName(desiredDisplayName.ifBlank { stagedFile.nameWithoutExtension })
        val fullName = if (cleanBase.endsWith(".$ext", ignoreCase = true)) {
            cleanBase
        } else {
            "$cleanBase.$ext"
        }

        val destination = DownloadStoragePolicy.resolveDestination(
            isVideo = isVideo,
            protectVideo = isProtected,
            protectAudio = isProtected,
            treeUriString = treeUriString
        )

        return when (destination) {
            StorageDestination.PROTECTED_PRIVATE -> saveToProtectedStorage(stagedFile, fullName, isVideo)
            StorageDestination.PUBLIC_SAF -> {
                if (treeUriString?.startsWith("file://", ignoreCase = true) == true) {
                    val dirPath = Uri.parse(treeUriString).path
                    if (!dirPath.isNullOrBlank()) {
                        return saveToDirectDirectory(stagedFile, fullName, File(dirPath))
                    }
                }
                val savedViaSaf = runCatching {
                    saveToSafTree(stagedFile, fullName, mimeType, Uri.parse(treeUriString))
                }
                savedViaSaf.getOrElse { err ->
                    logger.warn("StorageManager", "SAF save failed, falling back to public MediaStore", err)
                    saveToPublicMediaStore(stagedFile, fullName, mimeType, isVideo, title, artist, album)
                }
            }
            StorageDestination.PUBLIC_MEDIA_STORE_VIDEO,
            StorageDestination.PUBLIC_MEDIA_STORE_AUDIO -> {
                saveToPublicMediaStore(stagedFile, fullName, mimeType, isVideo, title, artist, album)
            }
        }
    }

    private fun saveToProtectedStorage(
        stagedFile: File,
        desiredFileName: String,
        isVideo: Boolean
    ): SavedFileResult {
        val protectedRoot = File(context.filesDir, DownloadStoragePolicy.PROTECTED_MEDIA_SUBDIR)
        if (!protectedRoot.exists()) {
            protectedRoot.mkdirs()
        }
        val noMedia = File(protectedRoot, ".nomedia")
        if (!noMedia.exists()) {
            runCatching { noMedia.createNewFile() }
        }
        val targetDir = File(protectedRoot, if (isVideo) "video" else "audio")
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }
        val destFile = resolveUniqueLocalFile(targetDir, desiredFileName)
        try {
            FileInputStream(stagedFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, BUFFER_SIZE)
                }
            }
            return SavedFileResult(
                uriString = Uri.fromFile(destFile).toString(),
                fileName = destFile.name,
                sizeBytes = destFile.length().takeIf { it > 0L } ?: stagedFile.length()
            )
        } catch (t: Throwable) {
            runCatching { destFile.delete() }
            throw t
        }
    }

    private fun resolveUniqueLocalFile(dir: File, desiredName: String): File {
        val direct = File(dir, desiredName)
        if (!direct.exists()) return direct
        val dot = desiredName.lastIndexOf('.')
        val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var index = 2
        while (index < 999) {
            val candidate = File(dir, "$stem ($index)$ext")
            if (!candidate.exists()) return candidate
            index++
        }
        return File(dir, "${stem}_${System.currentTimeMillis()}$ext")
    }

    private fun saveToDirectDirectory(
        stagedFile: File,
        desiredFileName: String,
        targetDir: File
    ): SavedFileResult {
        if (!targetDir.exists()) {
            targetDir.mkdirs()
        }
        val destFile = resolveUniqueLocalFile(targetDir, desiredFileName)
        try {
            FileInputStream(stagedFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, BUFFER_SIZE)
                }
            }
            return SavedFileResult(
                uriString = Uri.fromFile(destFile).toString(),
                fileName = destFile.name,
                sizeBytes = destFile.length().takeIf { it > 0L } ?: stagedFile.length()
            )
        } catch (t: Throwable) {
            runCatching { destFile.delete() }
            throw t
        }
    }

    private fun saveToPublicMediaStore(
        stagedFile: File,
        desiredFileName: String,
        mimeType: String,
        isVideo: Boolean,
        title: String?,
        artist: String?,
        album: String?
    ): SavedFileResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val fallbackDir = context.getExternalFilesDir(
                if (isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_MUSIC
            )?.let { File(it, "VMTube") } ?: File(context.filesDir, "downloads")
            return saveToDirectDirectory(stagedFile, desiredFileName, fallbackDir)
        }
        val primary = if (isVideo) {
            runCatching { saveToMediaStoreVideo(stagedFile, desiredFileName, mimeType, title, artist) }
        } else {
            runCatching { saveToMediaStoreAudio(stagedFile, desiredFileName, mimeType, title, artist, album) }
        }
        return primary.getOrElse { err ->
            logger.warn(
                "StorageManager",
                "MediaStore ${if (isVideo) "Video" else "Audio"} insert failed for $desiredFileName ($mimeType), falling back to Downloads/VMTube",
                err
            )
            saveToMediaStoreDownloads(stagedFile, desiredFileName, mimeType)
        }
    }

    private fun saveToMediaStoreAudio(
        stagedFile: File,
        desiredFileName: String,
        mimeType: String,
        title: String?,
        artist: String?,
        album: String?
    ): SavedFileResult {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, desiredFileName)
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/VMTube")
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
            title?.trim()?.takeIf { it.isNotEmpty() }?.let { put(MediaStore.Audio.Media.TITLE, it) }
            artist?.trim()?.takeIf { it.isNotEmpty() }?.let { put(MediaStore.Audio.Media.ARTIST, it) }
            album?.trim()?.takeIf { it.isNotEmpty() }?.let { put(MediaStore.Audio.Media.ALBUM, it) }
        }
        val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Failed to insert MediaStore entry in Music/VMTube")

        try {
            resolver.openOutputStream(itemUri)?.use { out ->
                FileInputStream(stagedFile).use { input ->
                    input.copyTo(out, BUFFER_SIZE)
                }
            } ?: throw IOException("Failed to open MediaStore Audio output stream for $itemUri")

            val doneValues = ContentValues().apply {
                put(MediaStore.Audio.Media.IS_PENDING, 0)
            }
            resolver.update(itemUri, doneValues, null, null)
            val size = getFileSize(itemUri.toString()).takeIf { it > 0L } ?: stagedFile.length()
            return SavedFileResult(
                uriString = itemUri.toString(),
                fileName = desiredFileName,
                sizeBytes = size
            )
        } catch (t: Throwable) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw t
        }
    }

    private fun saveToMediaStoreVideo(
        stagedFile: File,
        desiredFileName: String,
        mimeType: String,
        title: String?,
        artist: String?
    ): SavedFileResult {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, desiredFileName)
            put(MediaStore.Video.Media.MIME_TYPE, mimeType)
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/VMTube")
            put(MediaStore.Video.Media.IS_PENDING, 1)
            title?.trim()?.takeIf { it.isNotEmpty() }?.let { put(MediaStore.Video.Media.TITLE, it) }
            artist?.trim()?.takeIf { it.isNotEmpty() }?.let { put(MediaStore.Video.Media.ARTIST, it) }
        }
        val itemUri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Failed to insert MediaStore entry in Movies/VMTube")

        try {
            resolver.openOutputStream(itemUri)?.use { out ->
                FileInputStream(stagedFile).use { input ->
                    input.copyTo(out, BUFFER_SIZE)
                }
            } ?: throw IOException("Failed to open MediaStore Video output stream for $itemUri")

            val doneValues = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
            }
            resolver.update(itemUri, doneValues, null, null)
            val size = getFileSize(itemUri.toString()).takeIf { it > 0L } ?: stagedFile.length()
            return SavedFileResult(
                uriString = itemUri.toString(),
                fileName = desiredFileName,
                sizeBytes = size
            )
        } catch (t: Throwable) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw t
        }
    }

    private fun saveToSafTree(
        stagedFile: File,
        desiredFileName: String,
        mimeType: String,
        treeUri: Uri
    ): SavedFileResult {
        val rootDir = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IOException("Cannot open destination folder URI: $treeUri")
        if (!rootDir.canWrite()) {
            throw IOException("No write permission for destination folder: $treeUri")
        }

        val uniqueName = resolveUniqueDocumentName(rootDir, desiredFileName)
        val created = rootDir.createFile(mimeType, uniqueName)
            ?: throw IOException("Failed to create file '$uniqueName' in SAF folder")

        context.contentResolver.openOutputStream(created.uri)?.use { out ->
            FileInputStream(stagedFile).use { input ->
                input.copyTo(out, BUFFER_SIZE)
            }
        } ?: throw IOException("Cannot open output stream for ${created.uri}")

        val size = getFileSize(created.uri.toString()).takeIf { it > 0L } ?: stagedFile.length()
        return SavedFileResult(
            uriString = created.uri.toString(),
            fileName = created.name ?: uniqueName,
            sizeBytes = size
        )
    }

    private fun resolveUniqueDocumentName(dir: DocumentFile, desiredName: String): String {
        val existingNames = dir.listFiles().mapNotNull { it.name?.lowercase() }.toHashSet()
        if (!existingNames.contains(desiredName.lowercase())) return desiredName

        val dot = desiredName.lastIndexOf('.')
        val stem = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var index = 2
        while (index < 999) {
            val candidate = "$stem ($index)$ext"
            if (!existingNames.contains(candidate.lowercase())) return candidate
            index++
        }
        return "${stem}_${System.currentTimeMillis()}$ext"
    }

    private fun saveToMediaStoreDownloads(
        stagedFile: File,
        desiredFileName: String,
        mimeType: String
    ): SavedFileResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val fallbackDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?.let { File(it, "VMTube") }
                ?: File(context.filesDir, "downloads")
            return saveToDirectDirectory(stagedFile, desiredFileName, fallbackDir)
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, desiredFileName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/VMTube")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("Failed to insert MediaStore entry in Downloads/VMTube")

        try {
            resolver.openOutputStream(itemUri)?.use { out ->
                FileInputStream(stagedFile).use { input ->
                    input.copyTo(out, BUFFER_SIZE)
                }
            } ?: throw IOException("Failed to open MediaStore output stream for $itemUri")

            val doneValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(itemUri, doneValues, null, null)
            val size = getFileSize(itemUri.toString()).takeIf { it > 0L } ?: stagedFile.length()
            return SavedFileResult(
                uriString = itemUri.toString(),
                fileName = desiredFileName,
                sizeBytes = size
            )
        } catch (t: Throwable) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw t
        }
    }

    fun exists(uriString: String?): Boolean {
        val raw = uriString?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val uri = Uri.parse(raw)
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).exists() } == true
        }
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
        }.getOrElse {
            runCatching {
                DocumentFile.fromSingleUri(context, uri)?.exists() == true
            }.getOrDefault(false)
        }
    }

    fun delete(uriString: String?): Boolean {
        val raw = uriString?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val uri = Uri.parse(raw)
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).delete() } == true
        }
        val deletedDoc = runCatching {
            DocumentFile.fromSingleUri(context, uri)?.delete() == true
        }.getOrDefault(false)
        if (deletedDoc) return true
        return runCatching {
            context.contentResolver.delete(uri, null, null) > 0
        }.getOrDefault(false)
    }

    fun getFileSize(uriString: String?): Long {
        val raw = uriString?.trim().orEmpty()
        if (raw.isEmpty()) return 0L
        val uri = Uri.parse(raw)
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).length() } ?: 0L
        }
        return runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { fd ->
                val len = fd.length
                if (len > 0L) len else 0L
            } ?: 0L
        }.getOrElse {
            runCatching {
                DocumentFile.fromSingleUri(context, uri)?.length() ?: 0L
            }.getOrDefault(0L)
        }
    }

    fun getFolderDisplayName(treeUri: Uri): String {
        if (treeUri.scheme == "file") {
            val path = treeUri.path.orEmpty()
            return File(path).name.ifBlank { "VMTube" }
        }
        val doc = DocumentFile.fromTreeUri(context, treeUri)
        val docName = doc?.name?.trim()
        if (!docName.isNullOrEmpty()) return docName
        val lastSeg = treeUri.lastPathSegment.orEmpty()
        return lastSeg.substringAfterLast(':').substringAfterLast('/').ifBlank { "VMTube" }
    }

    fun listAvailableDownloadVolumes(): List<DownloadStorageVolumeOption> {
        val results = mutableListOf<DownloadStorageVolumeOption>()
        val internalDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        results += DownloadStorageVolumeOption(
            id = "internal_default",
            label = "Downloads/VMTube",
            uriString = null,
            freeSpaceBytes = runCatching { internalDir.usableSpace }.getOrDefault(0L),
            isRemovable = false
        )
        val storageSvc = context.getSystemService(AndroidStorageManager::class.java)
        val dirs = runCatching { context.getExternalFilesDirs(Environment.DIRECTORY_DOWNLOADS) }.getOrDefault(emptyArray())
        val seenPaths = hashSetOf(runCatching { internalDir.canonicalPath }.getOrDefault(internalDir.absolutePath))
        for (dir in dirs) {
            if (dir == null) continue
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (!seenPaths.add(canonical)) continue
            runCatching { if (!dir.exists()) dir.mkdirs() }
            if (!dir.exists() && !dir.canWrite()) continue
            val vol = runCatching { storageSvc?.getStorageVolume(dir) }.getOrNull()
            val label = runCatching { vol?.getDescription(context)?.trim() }.getOrNull()
                ?.takeIf { it.isNotEmpty() }
                ?: dir.name.ifBlank { canonical }
            val removable = vol?.isRemovable ?: true
            val vmtubeDir = File(dir, "VMTube").apply { runCatching { mkdirs() } }
            results += DownloadStorageVolumeOption(
                id = vol?.uuid ?: canonical,
                label = label,
                uriString = Uri.fromFile(vmtubeDir).toString(),
                freeSpaceBytes = runCatching { vmtubeDir.usableSpace }.getOrDefault(dir.usableSpace),
                isRemovable = removable
            )
        }
        return results
    }

    data class DownloadStorageVolumeOption(
        val id: String,
        val label: String,
        val uriString: String?,
        val freeSpaceBytes: Long,
        val isRemovable: Boolean
    )

    data class SavedFileResult(
        val uriString: String,
        val fileName: String,
        val sizeBytes: Long
    )

    companion object {
        private const val BUFFER_SIZE = 64 * 1024
        private val INVALID_FILE_CHARS = Regex("""[\\/*?:"<>|\u0000-\u001F]""")
        private val WHITESPACE_REGEX = Regex("""\s+""")

        fun sanitizeFileName(raw: String, maxLength: Int = 140): String {
            val noInvalid = INVALID_FILE_CHARS.replace(raw, " ")
            val collapsed = WHITESPACE_REGEX.replace(noInvalid, " ").trim().trim('.', ' ')
            val safe = collapsed.ifBlank { "VMTube_Media" }
            return if (safe.length > maxLength) safe.substring(0, maxLength).trim() else safe
        }
    }
}

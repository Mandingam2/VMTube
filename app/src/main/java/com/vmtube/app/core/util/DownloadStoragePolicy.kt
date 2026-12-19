package com.vmtube.app.core.util

enum class StorageDestination {
    PROTECTED_PRIVATE,
    PUBLIC_SAF,
    PUBLIC_MEDIA_STORE_AUDIO,
    PUBLIC_MEDIA_STORE_VIDEO
}

object DownloadStoragePolicy {

    const val PROTECTED_MEDIA_SUBDIR = "protected_media"

    fun resolveDestination(
        isVideo: Boolean,
        protectVideo: Boolean,
        protectAudio: Boolean,
        treeUriString: String?
    ): StorageDestination {
        val isProtected = if (isVideo) protectVideo else protectAudio
        return when {
            isProtected -> StorageDestination.PROTECTED_PRIVATE
            !treeUriString.isNullOrBlank() -> StorageDestination.PUBLIC_SAF
            isVideo -> StorageDestination.PUBLIC_MEDIA_STORE_VIDEO
            else -> StorageDestination.PUBLIC_MEDIA_STORE_AUDIO
        }
    }

    fun isProtectedUri(uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        return uriString.startsWith("file://", ignoreCase = true) &&
            uriString.contains("/$PROTECTED_MEDIA_SUBDIR/")
    }
}

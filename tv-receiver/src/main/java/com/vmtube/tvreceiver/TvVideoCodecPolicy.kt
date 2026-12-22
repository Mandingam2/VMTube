package com.vmtube.tvreceiver

data class VideoDecoderCandidate(
    val name: String,
    val hardwareAccelerated: Boolean,
    val softwareOnly: Boolean
)

object TvVideoCodecPolicy {
    fun isSoftwareCodecName(name: String): Boolean {
        val lower = name.lowercase()
        return lower.startsWith("omx.google.") ||
            lower.startsWith("c2.android.") ||
            ".sw." in lower
    }

    fun <T> filterVideoDecoders(
        mimeType: String,
        decoders: List<T>,
        nameOf: (T) -> String,
        isHardware: (T) -> Boolean,
        isSoftwareOnly: (T) -> Boolean
    ): List<T> {
        val hardware = decoders.filter {
            isHardware(it) && !isSoftwareOnly(it) && !isSoftwareCodecName(nameOf(it))
        }
        return when {
            hardware.isNotEmpty() -> hardware
            // Block CPU software AV1 so ExoPlayer falls back to hardware H.264/VP9/HEVC tracks
            mimeType.equals("video/av01", ignoreCase = true) -> emptyList()
            else -> decoders
        }
    }

    fun resolveEffectiveTvMaxHeight(
        requestedMaxHeight: Int?,
        displayMaxDimensionPx: Int
    ): Int {
        if (requestedMaxHeight != null && requestedMaxHeight > 0) {
            return requestedMaxHeight
        }
        return displayMaxDimensionPx.coerceIn(1080, 2160)
    }

    fun shouldPrepareStandbyDeck(nextPlaybackMode: String): Boolean =
        !nextPlaybackMode.equals("VIDEO", ignoreCase = true)

    fun shouldRecreateActiveDeck(previousDeckUsedVideo: Boolean): Boolean =
        previousDeckUsedVideo
}

package com.vmtube.app.core.util

import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.model.QueueOrigin

data class QueueMutationResult(
    val queue: List<MediaItem>,
    val queueIndex: Int,
    val activeItemChanged: Boolean = false,
    val origins: List<QueueOrigin> = List(queue.size) { QueueOrigin.CONTEXT }
)

/**
 * Pure immutable queue editing operations preserving the active playback index and item origins.
 */
object QueueEditor {

    fun normalizeOrigins(queueSize: Int, origins: List<QueueOrigin>): List<QueueOrigin> {
        if (queueSize <= 0) return emptyList()
        if (origins.size == queueSize) return origins
        return List(queueSize) { idx -> origins.getOrElse(idx) { QueueOrigin.CONTEXT } }
    }

    fun moveItem(
        queue: List<MediaItem>,
        currentIndex: Int,
        fromIndex: Int,
        toIndex: Int,
        origins: List<QueueOrigin> = List(queue.size) { QueueOrigin.CONTEXT }
    ): QueueMutationResult? {
        if (queue.size <= 1) return null
        if (fromIndex !in queue.indices || toIndex !in queue.indices) return null
        if (fromIndex == toIndex) return null

        val mutable = queue.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)

        val mutableOrigins = normalizeOrigins(queue.size, origins).toMutableList()
        val movedOrigin = mutableOrigins.removeAt(fromIndex)
        mutableOrigins.add(toIndex, movedOrigin)

        val newCurrentIndex = when {
            currentIndex == fromIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }.coerceIn(0, mutable.lastIndex)

        return QueueMutationResult(
            queue = mutable,
            queueIndex = newCurrentIndex,
            activeItemChanged = false,
            origins = mutableOrigins
        )
    }

    fun removeItem(
        queue: List<MediaItem>,
        currentIndex: Int,
        removeIndex: Int,
        origins: List<QueueOrigin> = List(queue.size) { QueueOrigin.CONTEXT }
    ): QueueMutationResult? {
        if (queue.size <= 1) return null
        if (removeIndex !in queue.indices) return null

        val mutable = queue.toMutableList()
        mutable.removeAt(removeIndex)

        val mutableOrigins = normalizeOrigins(queue.size, origins).toMutableList()
        mutableOrigins.removeAt(removeIndex)

        return when {
            removeIndex < currentIndex -> QueueMutationResult(
                queue = mutable,
                queueIndex = (currentIndex - 1).coerceIn(0, mutable.lastIndex),
                activeItemChanged = false,
                origins = mutableOrigins
            )
            removeIndex > currentIndex -> QueueMutationResult(
                queue = mutable,
                queueIndex = currentIndex.coerceIn(0, mutable.lastIndex),
                activeItemChanged = false,
                origins = mutableOrigins
            )
            else -> QueueMutationResult(
                queue = mutable,
                queueIndex = removeIndex.coerceIn(0, mutable.lastIndex),
                activeItemChanged = true,
                origins = mutableOrigins
            )
        }
    }

    fun insertNext(
        queue: List<MediaItem>,
        currentIndex: Int,
        itemsToInsert: List<MediaItem>,
        origins: List<QueueOrigin> = List(queue.size) { QueueOrigin.CONTEXT },
        addedOrigin: QueueOrigin = QueueOrigin.USER_QUEUED
    ): QueueMutationResult {
        val cleanInsert = itemsToInsert.filter { it.id.isNotBlank() && !it.isPlaylist }
        val normOrigins = normalizeOrigins(queue.size, origins)
        if (cleanInsert.isEmpty()) {
            return QueueMutationResult(queue = queue, queueIndex = currentIndex, origins = normOrigins)
        }
        val addedOrigins = List(cleanInsert.size) { addedOrigin }
        if (queue.isEmpty()) {
            return QueueMutationResult(
                queue = cleanInsert,
                queueIndex = 0,
                activeItemChanged = true,
                origins = addedOrigins
            )
        }
        val safeCur = currentIndex.coerceIn(0, queue.lastIndex)
        val mutable = queue.toMutableList()
        val mutableOrigins = normOrigins.toMutableList()
        val insertPos = (safeCur + 1).coerceAtMost(mutable.size)
        mutable.addAll(insertPos, cleanInsert)
        mutableOrigins.addAll(insertPos, addedOrigins)
        return QueueMutationResult(
            queue = mutable,
            queueIndex = safeCur,
            activeItemChanged = false,
            origins = mutableOrigins
        )
    }

    fun appendToEnd(
        queue: List<MediaItem>,
        currentIndex: Int,
        itemsToAppend: List<MediaItem>,
        origins: List<QueueOrigin> = List(queue.size) { QueueOrigin.CONTEXT },
        addedOrigin: QueueOrigin = QueueOrigin.USER_QUEUED
    ): QueueMutationResult {
        val cleanAppend = itemsToAppend.filter { it.id.isNotBlank() && !it.isPlaylist }
        val normOrigins = normalizeOrigins(queue.size, origins)
        if (cleanAppend.isEmpty()) {
            return QueueMutationResult(queue = queue, queueIndex = currentIndex, origins = normOrigins)
        }
        val addedOrigins = List(cleanAppend.size) { addedOrigin }
        if (queue.isEmpty()) {
            return QueueMutationResult(
                queue = cleanAppend,
                queueIndex = 0,
                activeItemChanged = true,
                origins = addedOrigins
            )
        }
        val safeCur = currentIndex.coerceIn(0, queue.lastIndex)
        return QueueMutationResult(
            queue = queue + cleanAppend,
            queueIndex = safeCur,
            activeItemChanged = false,
            origins = normOrigins + addedOrigins
        )
    }

    /**
     * Inserts user-queued items before any trailing [QueueOrigin.AUTOPLAY] items
     * after [currentIndex], so user additions always play before automatic recommendations.
     */
    fun insertUserQueued(
        queue: List<MediaItem>,
        currentIndex: Int,
        itemsToInsert: List<MediaItem>,
        origins: List<QueueOrigin>
    ): QueueMutationResult {
        val cleanInsert = itemsToInsert.filter { it.id.isNotBlank() && !it.isPlaylist }
        val normOrigins = normalizeOrigins(queue.size, origins)
        if (cleanInsert.isEmpty()) {
            return QueueMutationResult(queue = queue, queueIndex = currentIndex, origins = normOrigins)
        }
        val addedOrigins = List(cleanInsert.size) { QueueOrigin.USER_QUEUED }
        if (queue.isEmpty()) {
            return QueueMutationResult(
                queue = cleanInsert,
                queueIndex = 0,
                activeItemChanged = true,
                origins = addedOrigins
            )
        }
        val safeCur = currentIndex.coerceIn(0, queue.lastIndex)
        var insertPos = queue.size
        while (insertPos > safeCur + 1 && normOrigins[insertPos - 1] == QueueOrigin.AUTOPLAY) {
            insertPos -= 1
        }
        val mutable = queue.toMutableList()
        val mutableOrigins = normOrigins.toMutableList()
        mutable.addAll(insertPos, cleanInsert)
        mutableOrigins.addAll(insertPos, addedOrigins)
        return QueueMutationResult(
            queue = mutable,
            queueIndex = safeCur,
            activeItemChanged = false,
            origins = mutableOrigins
        )
    }

    fun appendAutoplay(
        queue: List<MediaItem>,
        currentIndex: Int,
        candidates: List<MediaItem>,
        origins: List<QueueOrigin>,
        maxToAdd: Int = 8
    ): QueueMutationResult {
        val normOrigins = normalizeOrigins(queue.size, origins)
        val existingIds = queue.map { it.id }.toHashSet()
        val fresh = mutableListOf<MediaItem>()
        for (item in candidates) {
            if (item.id.isNotBlank() && !item.isPlaylist && existingIds.add(item.id)) {
                fresh.add(item)
                if (fresh.size >= maxToAdd) break
            }
        }
        if (fresh.isEmpty()) {
            return QueueMutationResult(queue = queue, queueIndex = currentIndex, origins = normOrigins)
        }
        val addedOrigins = List(fresh.size) { QueueOrigin.AUTOPLAY }
        if (queue.isEmpty()) {
            return QueueMutationResult(
                queue = fresh,
                queueIndex = 0,
                activeItemChanged = true,
                origins = addedOrigins
            )
        }
        val safeCur = currentIndex.coerceIn(0, queue.lastIndex)
        return QueueMutationResult(
            queue = queue + fresh,
            queueIndex = safeCur,
            activeItemChanged = false,
            origins = normOrigins + addedOrigins
        )
    }

    fun removeUpcomingAutoplay(
        queue: List<MediaItem>,
        currentIndex: Int,
        origins: List<QueueOrigin>
    ): QueueMutationResult {
        if (queue.isEmpty()) {
            return QueueMutationResult(queue = queue, queueIndex = currentIndex, origins = emptyList())
        }
        val normOrigins = normalizeOrigins(queue.size, origins)
        val safeCur = currentIndex.coerceIn(0, queue.lastIndex)
        val outQueue = mutableListOf<MediaItem>()
        val outOrigins = mutableListOf<QueueOrigin>()
        queue.forEachIndexed { idx, item ->
            val origin = normOrigins[idx]
            if (idx <= safeCur || origin != QueueOrigin.AUTOPLAY) {
                outQueue.add(item)
                outOrigins.add(origin)
            }
        }
        return QueueMutationResult(
            queue = outQueue,
            queueIndex = safeCur.coerceIn(0, outQueue.lastIndex),
            activeItemChanged = false,
            origins = outOrigins
        )
    }
}

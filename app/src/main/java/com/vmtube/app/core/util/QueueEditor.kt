package com.vmtube.app.core.util

import com.vmtube.app.core.model.MediaItem

data class QueueMutationResult(
    val queue: List<MediaItem>,
    val queueIndex: Int,
    val activeItemChanged: Boolean = false
)

/**
 * Pure immutable queue editing operations preserving the active playback index.
 */
object QueueEditor {

    fun moveItem(
        queue: List<MediaItem>,
        currentIndex: Int,
        fromIndex: Int,
        toIndex: Int
    ): QueueMutationResult? {
        if (queue.size <= 1) return null
        if (fromIndex !in queue.indices || toIndex !in queue.indices) return null
        if (fromIndex == toIndex) return null

        val mutable = queue.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)

        val newCurrentIndex = when {
            currentIndex == fromIndex -> toIndex
            fromIndex < currentIndex && toIndex >= currentIndex -> currentIndex - 1
            fromIndex > currentIndex && toIndex <= currentIndex -> currentIndex + 1
            else -> currentIndex
        }.coerceIn(0, mutable.lastIndex)

        return QueueMutationResult(
            queue = mutable,
            queueIndex = newCurrentIndex,
            activeItemChanged = false
        )
    }

    fun removeItem(
        queue: List<MediaItem>,
        currentIndex: Int,
        removeIndex: Int
    ): QueueMutationResult? {
        if (queue.size <= 1) return null
        if (removeIndex !in queue.indices) return null

        val mutable = queue.toMutableList()
        mutable.removeAt(removeIndex)

        return when {
            removeIndex < currentIndex -> QueueMutationResult(
                queue = mutable,
                queueIndex = (currentIndex - 1).coerceIn(0, mutable.lastIndex),
                activeItemChanged = false
            )
            removeIndex > currentIndex -> QueueMutationResult(
                queue = mutable,
                queueIndex = currentIndex.coerceIn(0, mutable.lastIndex),
                activeItemChanged = false
            )
            else -> QueueMutationResult(
                queue = mutable,
                queueIndex = removeIndex.coerceIn(0, mutable.lastIndex),
                activeItemChanged = true
            )
        }
    }

    fun insertNext(
        queue: List<MediaItem>,
        currentIndex: Int,
        itemsToInsert: List<MediaItem>
    ): QueueMutationResult {
        val cleanInsert = itemsToInsert.filter { it.id.isNotBlank() && !it.isPlaylist }
        if (cleanInsert.isEmpty()) {
            return QueueMutationResult(queue = queue, queueIndex = currentIndex)
        }
        if (queue.isEmpty()) {
            return QueueMutationResult(queue = cleanInsert, queueIndex = 0, activeItemChanged = true)
        }
        val safeCur = currentIndex.coerceIn(0, queue.lastIndex)
        val mutable = queue.toMutableList()
        val insertPos = (safeCur + 1).coerceAtMost(mutable.size)
        mutable.addAll(insertPos, cleanInsert)
        return QueueMutationResult(
            queue = mutable,
            queueIndex = safeCur,
            activeItemChanged = false
        )
    }

    fun appendToEnd(
        queue: List<MediaItem>,
        currentIndex: Int,
        itemsToAppend: List<MediaItem>
    ): QueueMutationResult {
        val cleanAppend = itemsToAppend.filter { it.id.isNotBlank() && !it.isPlaylist }
        if (cleanAppend.isEmpty()) {
            return QueueMutationResult(queue = queue, queueIndex = currentIndex)
        }
        if (queue.isEmpty()) {
            return QueueMutationResult(queue = cleanAppend, queueIndex = 0, activeItemChanged = true)
        }
        val safeCur = currentIndex.coerceIn(0, queue.lastIndex)
        return QueueMutationResult(
            queue = queue + cleanAppend,
            queueIndex = safeCur,
            activeItemChanged = false
        )
    }
}

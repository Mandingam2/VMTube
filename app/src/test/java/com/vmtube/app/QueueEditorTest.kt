package com.vmtube.app

import com.vmtube.app.core.model.MediaItem
import com.vmtube.app.core.util.QueueEditor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueEditorTest {

    private fun sampleQueue() = listOf("a", "b", "c", "d").map { id ->
        MediaItem(id = id, title = "Track $id", author = "Artist")
    }

    @Test
    fun moveActiveItemUpdatesQueueIndexToDestination() {
        val res = QueueEditor.moveItem(sampleQueue(), currentIndex = 1, fromIndex = 1, toIndex = 3)
        assertNotNull(res)
        assertEquals(listOf("a", "c", "d", "b"), res!!.queue.map { it.id })
        assertEquals(3, res.queueIndex)
        assertFalse(res.activeItemChanged)
    }

    @Test
    fun moveItemAcrossActiveIndexKeepsSameActiveTrack() {
        // Move item after active (3 -> 0) when active is index 1 ("b") -> "b" shifts to index 2
        val res1 = QueueEditor.moveItem(sampleQueue(), currentIndex = 1, fromIndex = 3, toIndex = 0)
        assertNotNull(res1)
        assertEquals("b", res1!!.queue[res1.queueIndex].id)
        assertEquals(2, res1.queueIndex)

        // Move item before active (0 -> 3) when active is index 2 ("c") -> "c" shifts to index 1
        val res2 = QueueEditor.moveItem(sampleQueue(), currentIndex = 2, fromIndex = 0, toIndex = 3)
        assertNotNull(res2)
        assertEquals("c", res2!!.queue[res2.queueIndex].id)
        assertEquals(1, res2.queueIndex)
    }

    @Test
    fun removeItemAdjustsIndexAndSignalsActiveChange() {
        val before = QueueEditor.removeItem(sampleQueue(), currentIndex = 2, removeIndex = 0)
        assertNotNull(before)
        assertEquals(listOf("b", "c", "d"), before!!.queue.map { it.id })
        assertEquals(1, before.queueIndex)
        assertFalse(before.activeItemChanged)

        val active = QueueEditor.removeItem(sampleQueue(), currentIndex = 3, removeIndex = 3)
        assertNotNull(active)
        assertEquals(listOf("a", "b", "c"), active!!.queue.map { it.id })
        assertEquals(2, active.queueIndex)
        assertTrue(active.activeItemChanged)

        val single = QueueEditor.removeItem(listOf(sampleQueue().first()), currentIndex = 0, removeIndex = 0)
        assertNull(single)
    }

    @Test
    fun insertNextAndAppendToEndPreserveActiveIndex() {
        val added = listOf(
            MediaItem(id = "x", title = "Next 1", author = "A"),
            MediaItem(id = "y", title = "Next 2", author = "B")
        )
        val nextRes = QueueEditor.insertNext(sampleQueue(), currentIndex = 1, itemsToInsert = added)
        assertEquals(listOf("a", "b", "x", "y", "c", "d"), nextRes.queue.map { it.id })
        assertEquals(1, nextRes.queueIndex)
        assertFalse(nextRes.activeItemChanged)

        val endRes = QueueEditor.appendToEnd(sampleQueue(), currentIndex = 2, itemsToAppend = added)
        assertEquals(listOf("a", "b", "c", "d", "x", "y"), endRes.queue.map { it.id })
        assertEquals(2, endRes.queueIndex)
        assertFalse(endRes.activeItemChanged)

        val fromEmpty = QueueEditor.insertNext(emptyList(), currentIndex = -1, itemsToInsert = added)
        assertEquals(listOf("x", "y"), fromEmpty.queue.map { it.id })
        assertEquals(0, fromEmpty.queueIndex)
        assertTrue(fromEmpty.activeItemChanged)
    }
}

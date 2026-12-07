package com.vmtube.app

import com.vmtube.app.core.model.SponsorBlockCategory
import com.vmtube.app.data.network.SponsorBlockClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorBlockParserTest {

    @Test
    fun parsesFiltersAndSortsSponsorSegments() {
        val raw = """
            [
              {"UUID":"u2","category":"outro","segment":[120.04,135.56],"actionType":"skip","votes":3},
              {"UUID":"u1","category":"sponsor","segment":[10.22,35.89],"actionType":"skip","votes":15},
              {"UUID":"u3","category":"sponsor","segment":[50.0,50.1],"actionType":"skip","votes":1},
              {"UUID":"u4","category":"sponsor","segment":[60.0,70.0],"actionType":"mute","votes":2}
            ]
        """.trimIndent()

        val result = SponsorBlockClient.parseSegmentsJson(
            rawJson = raw,
            enabledCategories = setOf(SponsorBlockCategory.SPONSOR)
        )

        assertEquals(2, result.size)
        assertEquals("u1", result[0].id)
        assertEquals(10.2, result[0].startSec, 0.01)
        assertEquals(35.9, result[0].endSec, 0.01)
        assertTrue(result[0].enabled)

        assertEquals("u2", result[1].id)
        assertEquals(SponsorBlockCategory.OUTRO, result[1].category)
        assertFalse(result[1].enabled)
    }

    @Test
    fun returnsEmptyListForBlankOrInvalidJson() {
        assertTrue(SponsorBlockClient.parseSegmentsJson("", emptySet()).isEmpty())
        assertTrue(SponsorBlockClient.parseSegmentsJson("not-json", emptySet()).isEmpty())
    }
}

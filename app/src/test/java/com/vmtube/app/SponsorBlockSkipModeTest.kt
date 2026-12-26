package com.vmtube.app

import com.vmtube.app.core.model.AppSettings
import com.vmtube.app.core.model.SponsorBlockSkipMode
import com.vmtube.app.core.model.VMTubePortableSettingsPayload
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class SponsorBlockSkipModeTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun defaultSkipModeIsAutoAndPortablePayloadPreservesPromptMode() {
        val defaults = AppSettings()
        assertEquals(SponsorBlockSkipMode.AUTO, defaults.sponsorBlockSkipMode)

        val promptSettings = defaults.copy(
            sponsorBlockEnabled = true,
            sponsorBlockSkipMode = SponsorBlockSkipMode.MANUAL_PROMPT
        )
        val payload = VMTubePortableSettingsPayload.fromAppSettings(promptSettings)
        assertEquals(SponsorBlockSkipMode.MANUAL_PROMPT.name, payload.sponsorBlockSkipMode)
    }

    @Test
    fun olderCloudPayloadWithoutSkipModeDefaultsCleanlyToAuto() {
        val legacyJson = """{"language":"fr","sponsorBlockEnabled":true,"sponsorBlockCategories":["sponsor"]}"""
        val decoded = json.decodeFromString<VMTubePortableSettingsPayload>(legacyJson)
        assertEquals(SponsorBlockSkipMode.AUTO.name, decoded.sponsorBlockSkipMode)
    }
}

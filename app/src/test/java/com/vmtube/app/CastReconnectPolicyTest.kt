package com.vmtube.app.player

import com.vmtube.cast.protocol.CastEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class CastReconnectPolicyTest {

    @Test
    fun idleTvPushesPhoneTrackOrStaysIdle() {
        val idleHello = CastEvent.Hello(deviceName = "Freebox", isIdle = true, activeTrackId = null)

        assertEquals(
            CastConnectAction.PUSH_PHONE_TRACK,
            CastReconnectPolicy.decideOnHello(
                hello = idleHello,
                phoneHasTrack = true,
                phoneTrackId = "track_1",
                phoneWasLocallyPlaying = true
            )
        )
        assertEquals(
            CastConnectAction.STAY_IDLE,
            CastReconnectPolicy.decideOnHello(
                hello = idleHello,
                phoneHasTrack = false,
                phoneTrackId = null,
                phoneWasLocallyPlaying = false
            )
        )
    }

    @Test
    fun playingTvAlwaysAdoptsSessionWithoutCuttingTv() {
        val playingHello = CastEvent.Hello(
            deviceName = "Freebox",
            isIdle = false,
            activeTrackId = "tv_track",
            activeIsPlaying = true
        )

        assertEquals(
            CastConnectAction.ADOPT_TV_SESSION,
            CastReconnectPolicy.decideOnHello(
                hello = playingHello,
                phoneHasTrack = true,
                phoneTrackId = "tv_track",
                phoneWasLocallyPlaying = false
            )
        )
        assertEquals(
            CastConnectAction.ADOPT_TV_SESSION,
            CastReconnectPolicy.decideOnHello(
                hello = playingHello,
                phoneHasTrack = true,
                phoneTrackId = "other_track",
                phoneWasLocallyPlaying = true
            )
        )
        assertEquals(
            CastConnectAction.ADOPT_TV_SESSION,
            CastReconnectPolicy.decideOnHello(
                hello = playingHello,
                phoneHasTrack = false,
                phoneTrackId = null,
                phoneWasLocallyPlaying = false
            )
        )
    }

    @Test
    fun pausedTvAdoptsUnlessPhoneWasActivelyPlayingDifferentTrack() {
        val pausedHello = CastEvent.Hello(
            deviceName = "Freebox",
            isIdle = false,
            activeTrackId = "tv_track",
            activeIsPlaying = false
        )

        assertEquals(
            CastConnectAction.ADOPT_TV_SESSION,
            CastReconnectPolicy.decideOnHello(
                hello = pausedHello,
                phoneHasTrack = false,
                phoneTrackId = null,
                phoneWasLocallyPlaying = false
            )
        )
        assertEquals(
            CastConnectAction.ADOPT_TV_SESSION,
            CastReconnectPolicy.decideOnHello(
                hello = pausedHello,
                phoneHasTrack = true,
                phoneTrackId = "tv_track",
                phoneWasLocallyPlaying = true
            )
        )
        assertEquals(
            CastConnectAction.ADOPT_TV_SESSION,
            CastReconnectPolicy.decideOnHello(
                hello = pausedHello,
                phoneHasTrack = true,
                phoneTrackId = "other_track",
                phoneWasLocallyPlaying = false
            )
        )
        assertEquals(
            CastConnectAction.PUSH_PHONE_TRACK,
            CastReconnectPolicy.decideOnHello(
                hello = pausedHello,
                phoneHasTrack = true,
                phoneTrackId = "other_track",
                phoneWasLocallyPlaying = true
            )
        )
    }
}

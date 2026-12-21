package com.vmtube.app.player

import com.vmtube.cast.protocol.CastEvent

enum class CastConnectAction {
    ADOPT_TV_SESSION,
    PUSH_PHONE_TRACK,
    STAY_IDLE
}

object CastReconnectPolicy {
    fun decideOnHello(
        hello: CastEvent.Hello,
        phoneHasTrack: Boolean,
        phoneTrackId: String?,
        phoneWasLocallyPlaying: Boolean
    ): CastConnectAction {
        if (hello.isIdle || hello.activeTrackId.isNullOrBlank()) {
            return if (phoneHasTrack) {
                CastConnectAction.PUSH_PHONE_TRACK
            } else {
                CastConnectAction.STAY_IDLE
            }
        }
        if (hello.activeIsPlaying) {
            // Never interrupt active playback on TV when reconnecting
            return CastConnectAction.ADOPT_TV_SESSION
        }
        return if (phoneWasLocallyPlaying && phoneHasTrack && phoneTrackId != hello.activeTrackId) {
            CastConnectAction.PUSH_PHONE_TRACK
        } else {
            CastConnectAction.ADOPT_TV_SESSION
        }
    }
}

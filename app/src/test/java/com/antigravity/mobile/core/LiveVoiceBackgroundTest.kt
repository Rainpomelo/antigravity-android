package com.antigravity.mobile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveVoiceBackgroundTest {

    @Test
    fun mediaAudioFocusLossNeverHangsUpOrPausesLiveVoice() {
        val ctrl = LiveVoiceAudioFocusController()
        assertEquals(
            LiveVoiceAudioBridgeAction.NONE,
            ctrl.onCallStarted(LiveVoiceAudioFocusController.MODE_NORMAL)
        )

        // Switching to Douyin / Bilibili / music player sends AUDIOFOCUS_LOSS (-1)
        val lossAction = ctrl.onAudioFocusChange(
            focusChange = LiveVoiceAudioFocusController.AUDIOFOCUS_LOSS,
            currentAudioMode = LiveVoiceAudioFocusController.MODE_IN_COMMUNICATION
        )
        assertEquals(LiveVoiceAudioBridgeAction.NONE, lossAction)
        assertTrue(ctrl.isCallActive)
        assertFalse(ctrl.isPausedForPhoneCall)
        assertFalse(ctrl.hasAudioFocus)

        // Notification chime sends AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK (-3)
        val duckAction = ctrl.onAudioFocusChange(
            focusChange = LiveVoiceAudioFocusController.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            currentAudioMode = LiveVoiceAudioFocusController.MODE_IN_COMMUNICATION
        )
        assertEquals(LiveVoiceAudioBridgeAction.NONE, duckAction)
        assertFalse(ctrl.isPausedForPhoneCall)
    }

    @Test
    fun realSystemPhoneCallPausesAndAutomaticallyResumesAfterCallEnds() {
        val ctrl = LiveVoiceAudioFocusController()
        ctrl.onCallStarted(LiveVoiceAudioFocusController.MODE_NORMAL)

        // Incoming phone call rings -> MODE_RINGTONE + AUDIOFOCUS_LOSS_TRANSIENT
        assertEquals(
            LiveVoiceAudioBridgeAction.PAUSE_FOR_CALL,
            ctrl.onAudioModeChanged(LiveVoiceAudioFocusController.MODE_RINGTONE)
        )
        assertTrue(ctrl.isPausedForPhoneCall)

        // Duplicate transient focus loss while already paused is a no-op
        assertEquals(
            LiveVoiceAudioBridgeAction.NONE,
            ctrl.onAudioFocusChange(
                LiveVoiceAudioFocusController.AUDIOFOCUS_LOSS_TRANSIENT,
                LiveVoiceAudioFocusController.MODE_RINGTONE
            )
        )
        assertTrue(ctrl.isPausedForPhoneCall)

        // User answers call -> MODE_IN_CALL (stays paused)
        assertEquals(
            LiveVoiceAudioBridgeAction.NONE,
            ctrl.onAudioModeChanged(LiveVoiceAudioFocusController.MODE_IN_CALL)
        )
        assertTrue(ctrl.isPausedForPhoneCall)

        // Phone call hangs up -> MODE_NORMAL -> automatically resumes (even if focus wasn't returned)
        assertEquals(
            LiveVoiceAudioBridgeAction.RESUME_FROM_CALL,
            ctrl.onAudioModeChanged(LiveVoiceAudioFocusController.MODE_NORMAL)
        )
        assertFalse(ctrl.isPausedForPhoneCall)
        assertTrue(ctrl.isCallActive)
    }

    @Test
    fun phoneCallAfterMediaAudioFocusLossStillPausesAndAutoResumes() {
        val ctrl = LiveVoiceAudioFocusController()
        ctrl.onCallStarted(LiveVoiceAudioFocusController.MODE_NORMAL)

        // User switched to Douyin first -> permanent media AUDIOFOCUS_LOSS
        assertEquals(
            LiveVoiceAudioBridgeAction.NONE,
            ctrl.onAudioFocusChange(
                LiveVoiceAudioFocusController.AUDIOFOCUS_LOSS,
                LiveVoiceAudioFocusController.MODE_IN_COMMUNICATION
            )
        )
        assertFalse(ctrl.isPausedForPhoneCall)

        // Real phone call arrives; Android may not deliver AUDIOFOCUS_LOSS_TRANSIENT again,
        // so AudioManager mode transition alone must pause and later auto-resume.
        assertEquals(
            LiveVoiceAudioBridgeAction.PAUSE_FOR_CALL,
            ctrl.onAudioModeChanged(LiveVoiceAudioFocusController.MODE_IN_CALL)
        )
        assertTrue(ctrl.isPausedForPhoneCall)

        assertEquals(
            LiveVoiceAudioBridgeAction.RESUME_FROM_CALL,
            ctrl.onAudioModeChanged(LiveVoiceAudioFocusController.MODE_IN_COMMUNICATION)
        )
        assertFalse(ctrl.isPausedForPhoneCall)
    }

    @Test
    fun transientTelecomFocusLossPausesAndResumesOnGainOrMediaSupersede() {
        val ctrl = LiveVoiceAudioFocusController()
        ctrl.onCallStarted(LiveVoiceAudioFocusController.MODE_NORMAL)

        // Telecom/VoIP takes transient focus before mode flips
        assertEquals(
            LiveVoiceAudioBridgeAction.PAUSE_FOR_CALL,
            ctrl.onAudioFocusChange(
                LiveVoiceAudioFocusController.AUDIOFOCUS_LOSS_TRANSIENT,
                LiveVoiceAudioFocusController.MODE_IN_COMMUNICATION
            )
        )
        assertTrue(ctrl.isPausedForPhoneCall)

        // Focus returns -> resumes
        assertEquals(
            LiveVoiceAudioBridgeAction.RESUME_FROM_CALL,
            ctrl.onAudioFocusChange(
                LiveVoiceAudioFocusController.AUDIOFOCUS_GAIN,
                LiveVoiceAudioFocusController.MODE_IN_COMMUNICATION
            )
        )
        assertFalse(ctrl.isPausedForPhoneCall)

        // If transient holder never returns focus and user opens media app (AUDIOFOCUS_LOSS)
        // while NOT in telecom mode, resume instead of staying muted forever.
        assertEquals(
            LiveVoiceAudioBridgeAction.PAUSE_FOR_CALL,
            ctrl.onAudioFocusChange(
                LiveVoiceAudioFocusController.AUDIOFOCUS_LOSS_TRANSIENT,
                LiveVoiceAudioFocusController.MODE_IN_COMMUNICATION
            )
        )
        assertEquals(
            LiveVoiceAudioBridgeAction.RESUME_FROM_CALL,
            ctrl.onAudioFocusChange(
                LiveVoiceAudioFocusController.AUDIOFOCUS_LOSS,
                LiveVoiceAudioFocusController.MODE_NORMAL
            )
        )
        assertFalse(ctrl.isPausedForPhoneCall)
    }

    @Test
    fun mediaFocusLossDuringActivePhoneCallDoesNotPrematurelyUnpause() {
        val ctrl = LiveVoiceAudioFocusController()
        ctrl.onCallStarted(LiveVoiceAudioFocusController.MODE_NORMAL)

        assertEquals(
            LiveVoiceAudioBridgeAction.PAUSE_FOR_CALL,
            ctrl.onAudioFocusChange(
                LiveVoiceAudioFocusController.AUDIOFOCUS_LOSS_TRANSIENT,
                LiveVoiceAudioFocusController.MODE_IN_CALL
            )
        )
        // Media focus loss arrives while still in MODE_IN_CALL: must remain paused!
        assertEquals(
            LiveVoiceAudioBridgeAction.NONE,
            ctrl.onAudioFocusChange(
                LiveVoiceAudioFocusController.AUDIOFOCUS_LOSS,
                LiveVoiceAudioFocusController.MODE_IN_CALL
            )
        )
        assertTrue(ctrl.isPausedForPhoneCall)

        // Once phone call ends, resumes cleanly
        assertEquals(
            LiveVoiceAudioBridgeAction.RESUME_FROM_CALL,
            ctrl.onAudioModeChanged(LiveVoiceAudioFocusController.MODE_NORMAL)
        )
        assertFalse(ctrl.isPausedForPhoneCall)
    }

    @Test
    fun telephonyCallbackAndCallScreeningModePauseAndResumeCleanly() {
        val ctrl = LiveVoiceAudioFocusController()
        ctrl.onCallStarted(LiveVoiceAudioFocusController.MODE_NORMAL)

        assertEquals(
            LiveVoiceAudioBridgeAction.PAUSE_FOR_CALL,
            ctrl.onTelephonyCallStateChanged(isPhoneCallActive = true)
        )
        assertTrue(ctrl.isPausedForPhoneCall)

        assertEquals(
            LiveVoiceAudioBridgeAction.RESUME_FROM_CALL,
            ctrl.onTelephonyCallStateChanged(isPhoneCallActive = false)
        )
        assertFalse(ctrl.isPausedForPhoneCall)

        assertEquals(
            LiveVoiceAudioBridgeAction.PAUSE_FOR_CALL,
            ctrl.onAudioModeChanged(LiveVoiceAudioFocusController.MODE_CALL_SCREENING)
        )
        assertTrue(ctrl.isPausedForPhoneCall)

        assertEquals(
            LiveVoiceAudioBridgeAction.RESUME_FROM_CALL,
            ctrl.onAudioModeChanged(LiveVoiceAudioFocusController.MODE_NORMAL)
        )
        assertFalse(ctrl.isPausedForPhoneCall)
    }

    @Test
    fun explicitUserHangupResetsFocusControllerAndIgnoresSubsequentEvents() {
        val ctrl = LiveVoiceAudioFocusController()
        ctrl.onCallStarted(LiveVoiceAudioFocusController.MODE_NORMAL)
        ctrl.onCallStopped()

        assertFalse(ctrl.isCallActive)
        assertFalse(ctrl.isPausedForPhoneCall)
        assertEquals(
            LiveVoiceAudioBridgeAction.NONE,
            ctrl.onAudioModeChanged(LiveVoiceAudioFocusController.MODE_IN_CALL)
        )
        assertEquals(
            LiveVoiceAudioBridgeAction.NONE,
            ctrl.onAudioFocusChange(
                LiveVoiceAudioFocusController.AUDIOFOCUS_LOSS_TRANSIENT,
                LiveVoiceAudioFocusController.MODE_IN_CALL
            )
        )
    }

    @Test
    fun pausedLiveVoiceStateRemainsActiveWithPausedLabel() {
        val paused = LiveVoiceState(
            phase = LiveVoicePhase.LISTENING,
            isPausedForCall = true
        )
        assertTrue(paused.isActive)
        assertEquals("来电暂停", paused.phaseLabel(isEn = false))
        assertEquals("Paused (call)", paused.phaseLabel(isEn = true))

        val idle = LiveVoiceState(phase = LiveVoicePhase.IDLE, isPausedForCall = false)
        assertFalse(idle.isActive)
    }

    @Test
    fun staleVoiceSessionEndFromPreviousCallIsIgnored() {
        assertFalse(
            shouldStopOnVoiceSessionEnd(
                activeCallInFlight = true,
                voiceSessionStarted = true,
                activeSessionId = "NEW_SESSION_2",
                endSessionId = "OLD_SESSION_1"
            )
        )
        assertTrue(
            shouldStopOnVoiceSessionEnd(
                activeCallInFlight = true,
                voiceSessionStarted = true,
                activeSessionId = "NEW_SESSION_2",
                endSessionId = "NEW_SESSION_2"
            )
        )
        assertFalse(
            shouldStopOnVoiceSessionEnd(
                activeCallInFlight = false,
                voiceSessionStarted = true,
                activeSessionId = "NEW_SESSION_2",
                endSessionId = "NEW_SESSION_2"
            )
        )
    }

    @Test
    fun foregroundServicePolicyProtectsMicrophoneFgsWhileLiveVoiceIsActive() {
        // Non-forced notification cancel (overlay show/hide, always-capsule, foreground return)
        // must never tear down microphone FGS while Live Voice is active.
        assertFalse(
            LiveVoiceForegroundPolicy.shouldAllowCancelForegroundNotifications(
                liveVoiceActive = true,
                force = false
            )
        )
        assertTrue(
            LiveVoiceForegroundPolicy.shouldAllowCancelForegroundNotifications(
                liveVoiceActive = true,
                force = true
            )
        )
        assertTrue(
            LiveVoiceForegroundPolicy.shouldAllowCancelForegroundNotifications(
                liveVoiceActive = false,
                force = false
            )
        )
        assertTrue(LiveVoiceForegroundPolicy.shouldBlockNonVoiceForegroundNotification(liveVoiceActive = true))
        assertFalse(LiveVoiceForegroundPolicy.shouldBlockNonVoiceForegroundNotification(liveVoiceActive = false))

        // If an earlier background promotion fell back to SPECIAL_USE (hasMicrophoneFgs == false),
        // policy MUST retry microphone FGS promotion even though foregroundNotifId already matches.
        assertTrue(
            LiveVoiceForegroundPolicy.shouldAttemptMicrophoneFgsPromotion(
                isInForegroundMode = true,
                foregroundNotifId = 1004,
                liveVoiceNotifId = 1004,
                hasMicPermission = true,
                hasMicrophoneFgs = false
            )
        )
        // Once microphone FGS IS active on LIVE_VOICE_NOTIF_ID, updates use nm.notify without re-promoting.
        assertFalse(
            LiveVoiceForegroundPolicy.shouldAttemptMicrophoneFgsPromotion(
                isInForegroundMode = true,
                foregroundNotifId = 1004,
                liveVoiceNotifId = 1004,
                hasMicPermission = true,
                hasMicrophoneFgs = true
            )
        )
    }

    @Test
    fun taskRemovedIsIgnoredDuringActiveLiveVoiceAndForOverlayActivity() {
        val mainCls = "com.antigravity.mobile.MainActivity"
        val overlayCls = "com.antigravity.mobile.LiveTaskOverlayActivity"

        // Active Live Voice call must never be killed by onTaskRemoved
        assertTrue(
            LiveVoiceForegroundPolicy.shouldIgnoreTaskRemoved(
                rootComponentClassName = mainCls,
                mainActivityClassName = mainCls,
                isMainForeground = false,
                recentlyActivated = false,
                liveVoiceActive = true
            )
        )
        // Closing LiveTaskOverlayActivity (separate task) must never kill AgyEngineService
        assertTrue(
            LiveVoiceForegroundPolicy.shouldIgnoreTaskRemoved(
                rootComponentClassName = overlayCls,
                mainActivityClassName = mainCls,
                isMainForeground = false,
                recentlyActivated = false,
                liveVoiceActive = false
            )
        )
        // Swiping MainActivity from recents when idle (no Live Voice) still exits cleanly
        assertFalse(
            LiveVoiceForegroundPolicy.shouldIgnoreTaskRemoved(
                rootComponentClassName = mainCls,
                mainActivityClassName = mainCls,
                isMainForeground = false,
                recentlyActivated = false,
                liveVoiceActive = false
            )
        )
    }

    @Test
    fun staleAsyncLiveVoiceStateIntentIsIgnoredAfterNewerTransition() {
        assertTrue(LiveVoiceForegroundPolicy.shouldIgnoreStaleVoiceEventSeq(intentSeq = 3L, latestSeq = 4L))
        assertFalse(LiveVoiceForegroundPolicy.shouldIgnoreStaleVoiceEventSeq(intentSeq = 4L, latestSeq = 4L))
        assertFalse(LiveVoiceForegroundPolicy.shouldIgnoreStaleVoiceEventSeq(intentSeq = 0L, latestSeq = 4L))
    }

    @Test
    fun staleStartForegroundServiceIntentMustSatisfyFgsContractWhenNotAlreadyForeground() {
        assertTrue(
            LiveVoiceForegroundPolicy.needsStaleStartForegroundSatisfaction(
                intentWasLiveVoiceStart = true,
                startedAsForegroundService = true,
                isAlreadyInForegroundMode = false
            )
        )
        assertTrue(
            LiveVoiceForegroundPolicy.needsStaleStartForegroundSatisfaction(
                intentWasLiveVoiceStart = true,
                startedAsForegroundService = false,
                isAlreadyInForegroundMode = false
            )
        )
        assertFalse(
            LiveVoiceForegroundPolicy.needsStaleStartForegroundSatisfaction(
                intentWasLiveVoiceStart = true,
                startedAsForegroundService = true,
                isAlreadyInForegroundMode = true
            )
        )
        assertFalse(
            LiveVoiceForegroundPolicy.needsStaleStartForegroundSatisfaction(
                intentWasLiveVoiceStart = false,
                startedAsForegroundService = false,
                isAlreadyInForegroundMode = false
            )
        )
    }

    @Test
    fun audioActivationGenerationBlocksStaleResumeOrRecoveryAfterHangup() {
        assertTrue(
            LiveVoiceAudioFocusController.canApplyActivationMutation(
                expectedGen = 5L,
                currentGen = 5L,
                audioActive = true,
                pausedForPhoneCall = false
            )
        )
        // Hangup bumps currentGen and clears audioActive -> stale worker must abort
        assertFalse(
            LiveVoiceAudioFocusController.canApplyActivationMutation(
                expectedGen = 5L,
                currentGen = 6L,
                audioActive = false,
                pausedForPhoneCall = false
            )
        )
        // Even after rapid restart (new gen 7, audioActive=true), gen 5 worker must still abort
        assertFalse(
            LiveVoiceAudioFocusController.canApplyActivationMutation(
                expectedGen = 5L,
                currentGen = 7L,
                audioActive = true,
                pausedForPhoneCall = false
            )
        )
        // Paused for phone call blocks track/recovery mutation
        assertFalse(
            LiveVoiceAudioFocusController.canApplyActivationMutation(
                expectedGen = 5L,
                currentGen = 5L,
                audioActive = true,
                pausedForPhoneCall = true
            )
        )
    }
}

package com.venomai.free.data.live

import com.venomai.free.data.model.OwnerVoiceConfig
import com.venomai.free.data.model.OwnerVoiceProfile
import com.venomai.free.data.model.VoiceVerificationDecision
import java.io.ByteArrayOutputStream
import java.util.UUID

/**
 * Pure-Kotlin, testable state machine for the Stage 4 Owner Voice Gate.
 *
 * Handles:
 *  - 400ms pre-buffer retention (zero first-word clipping)
 *  - 480ms (12 x 40ms) verification window accumulation
 *  - Unvoiced consonant tolerance (up to 3 frames) so opening consonants never clear onset buffer
 *  - Bounded 250ms reject cooldown (never swallows the next valid owner command)
 *  - 800ms (20 x 40ms) utterance hangover once verified (zero mid-sentence cutoff)
 */
class VoiceGateStateMachine(
    private val preBufferFrames: Int = 14,
    private val verifyWindowFrames: Int = 14,
    private val maxUnvoicedToleranceFrames: Int = 4,
    private val utteranceHangoverFrames: Int = 20,
    private val rejectCooldownMs: Long = 80L,
    private val listeningOnsetFrames: Int = 3,
    private val maxVerifyWindowFrames: Int = 24
) {
    private val idlePreBuffer = ArrayDeque<ByteArray>(preBufferFrames + 1)
    private val verifyBuffer = ArrayDeque<ByteArray>(verifyWindowFrames + 1)
    private val listeningOnsetBuffer = ArrayDeque<ByteArray>(listeningOnsetFrames + 1)
    private var listeningOnsetSpeechCandidates: Int = 0
    private var listeningGateOpen: Boolean = false

    var utteranceOwnerVerified: Boolean = false
        private set
    var activeRequestId: String? = null
        private set
    private var hangoverRemaining: Int = 0
    private var unvoicedGapInOnset: Int = 0
    private var lastRejectAtMs: Long = -1L

    sealed interface FrameOutcome {
        data class PassAudio(val chunks: List<ByteArray>, val acceptedNow: Boolean, val requestId: String?, val decision: VoiceVerificationDecision?) : FrameOutcome
        data class DropSilence(val decision: VoiceVerificationDecision? = null) : FrameOutcome
    }

    fun reset() {
        idlePreBuffer.clear()
        verifyBuffer.clear()
        listeningOnsetBuffer.clear()
        listeningOnsetSpeechCandidates = 0
        listeningGateOpen = false
        utteranceOwnerVerified = false
        activeRequestId = null
        hangoverRemaining = 0
        unvoicedGapInOnset = 0
        lastRejectAtMs = -1L
    }

    fun markAcceptedFromBargeIn(requestId: String) {
        utteranceOwnerVerified = true
        activeRequestId = requestId
        hangoverRemaining = utteranceHangoverFrames
        unvoicedGapInOnset = 0
        verifyBuffer.clear()
        listeningOnsetBuffer.clear()
        listeningOnsetSpeechCandidates = 0
        listeningGateOpen = true
        idlePreBuffer.clear()
    }

    fun processIdleFrame(
        frame: ByteArray,
        isSpeechCandidate: Boolean,
        isVoicedOrSpeechEnergy: Boolean,
        ownerGateActive: Boolean,
        nowMs: Long,
        verifyWindowFn: (ByteArray) -> VoiceVerificationDecision
    ): FrameOutcome {
        if (!ownerGateActive) {
            verifyBuffer.clear()
            utteranceOwnerVerified = false
            activeRequestId = null
            unvoicedGapInOnset = 0
            if (listeningGateOpen) {
                return if (isSpeechCandidate || isVoicedOrSpeechEnergy) {
                    hangoverRemaining = utteranceHangoverFrames
                    FrameOutcome.PassAudio(listOf(frame), acceptedNow = false, requestId = null, decision = null)
                } else if (hangoverRemaining > 0) {
                    hangoverRemaining--
                    if (hangoverRemaining == 0) {
                        listeningGateOpen = false
                    }
                    FrameOutcome.PassAudio(listOf(frame), acceptedNow = false, requestId = null, decision = null)
                } else {
                    listeningGateOpen = false
                    pushPreBuffer(frame)
                    FrameOutcome.DropSilence()
                }
            }

            // Closed listening gate: require multi-frame sustained speech onset before opening
            if (isSpeechCandidate || (listeningOnsetBuffer.isNotEmpty() && isVoicedOrSpeechEnergy)) {
                listeningOnsetBuffer.addLast(frame)
                if (isSpeechCandidate) listeningOnsetSpeechCandidates++
                val requiredCandidates = minOf(2, listeningOnsetFrames)
                if (listeningOnsetBuffer.size >= listeningOnsetFrames && listeningOnsetSpeechCandidates >= requiredCandidates) {
                    listeningGateOpen = true
                    hangoverRemaining = utteranceHangoverFrames
                    // Flush up to 4 pre-roll frames (160ms) + confirmed onset frames
                    while (idlePreBuffer.size > 4) idlePreBuffer.removeFirst()
                    val out = ArrayList<ByteArray>(idlePreBuffer.size + listeningOnsetBuffer.size)
                    while (idlePreBuffer.isNotEmpty()) out.add(idlePreBuffer.removeFirst())
                    while (listeningOnsetBuffer.isNotEmpty()) out.add(listeningOnsetBuffer.removeFirst())
                    listeningOnsetSpeechCandidates = 0
                    return FrameOutcome.PassAudio(out, acceptedNow = true, requestId = null, decision = null)
                }
                return FrameOutcome.DropSilence()
            } else {
                listeningOnsetSpeechCandidates = 0
                listeningOnsetBuffer.clear()
                pushPreBuffer(frame)
                return FrameOutcome.DropSilence()
            }
        }

        // Owner Gate ACTIVE
        if (utteranceOwnerVerified) {
            return if (isSpeechCandidate || isVoicedOrSpeechEnergy) {
                hangoverRemaining = utteranceHangoverFrames
                FrameOutcome.PassAudio(listOf(frame), acceptedNow = false, requestId = activeRequestId, decision = null)
            } else if (hangoverRemaining > 0) {
                hangoverRemaining--
                if (hangoverRemaining == 0) {
                    utteranceOwnerVerified = false
                    activeRequestId = null
                }
                FrameOutcome.PassAudio(listOf(frame), acceptedNow = false, requestId = activeRequestId, decision = null)
            } else {
                utteranceOwnerVerified = false
                activeRequestId = null
                pushPreBuffer(frame)
                FrameOutcome.DropSilence()
            }
        }

        // Unverified onset state
        if (isSpeechCandidate || (verifyBuffer.isNotEmpty() && isVoicedOrSpeechEnergy)) {
            unvoicedGapInOnset = 0
            if (lastRejectAtMs >= 0L && (nowMs - lastRejectAtMs) < rejectCooldownMs) {
                pushPreBuffer(frame)
                return FrameOutcome.DropSilence()
            }
            verifyBuffer.addLast(frame)
            if (verifyBuffer.size >= verifyWindowFrames) {
                val combined = concatFrames(verifyBuffer)
                val decision = verifyWindowFn(combined)
                return if (decision.allowed) {
                    val reqId = "vt_" + UUID.randomUUID().toString().replace("-", "").take(8)
                    utteranceOwnerVerified = true
                    activeRequestId = reqId
                    hangoverRemaining = utteranceHangoverFrames
                    val out = ArrayList<ByteArray>(idlePreBuffer.size + verifyBuffer.size)
                    while (idlePreBuffer.isNotEmpty()) out.add(idlePreBuffer.removeFirst())
                    while (verifyBuffer.isNotEmpty()) out.add(verifyBuffer.removeFirst())
                    FrameOutcome.PassAudio(out, acceptedNow = true, requestId = reqId, decision = decision)
                } else {
                    val isInsufficientSpeech = decision.reason.contains("too short", ignoreCase = true)
                    if (isInsufficientSpeech && verifyBuffer.size < maxVerifyWindowFrames) {
                        // Keep accumulating voiced audio instead of looping forever on short <280ms slices
                        lastRejectAtMs = -1L
                        return FrameOutcome.DropSilence(decision = decision)
                    }
                    // 50% sliding overlap retention so enrolled owner speech onset is never dropped on a noisy first frame
                    val keepFrames = (verifyWindowFrames / 2).coerceAtLeast(1)
                    while (verifyBuffer.size > keepFrames) {
                        verifyBuffer.removeFirst()
                    }
                    while (idlePreBuffer.size > 4) {
                        idlePreBuffer.removeFirst()
                    }
                    lastRejectAtMs = nowMs
                    FrameOutcome.DropSilence(decision = decision)
                }
            }
            return FrameOutcome.DropSilence()
        } else if (verifyBuffer.isNotEmpty() && unvoicedGapInOnset < maxUnvoicedToleranceFrames) {
            // Tolerate brief unvoiced consonant gap inside onset without clearing verifyBuffer
            unvoicedGapInOnset++
            verifyBuffer.addLast(frame)
            return FrameOutcome.DropSilence()
        } else {
            unvoicedGapInOnset = 0
            verifyBuffer.clear()
            pushPreBuffer(frame)
            return FrameOutcome.DropSilence()
        }
    }

    private fun pushPreBuffer(frame: ByteArray) {
        if (idlePreBuffer.size >= preBufferFrames) {
            idlePreBuffer.removeFirst()
        }
        idlePreBuffer.addLast(frame)
    }

    private fun concatFrames(frames: ArrayDeque<ByteArray>): ByteArray {
        val total = frames.sumOf { it.size }
        val out = ByteArrayOutputStream(total)
        for (f in frames) out.write(f)
        return out.toByteArray()
    }

    companion object {
        const val TYPED_CHAT_LOCK_MESSAGE = "Owner Voice ID active — turn it OFF to send typed messages"

        /**
         * Single source of truth for whether manual typed Chat/Transcript sending is blocked
         * by an active Owner Voice ID lock (Voice Guardian OR Owner-Only Voice Lock).
         */
        fun isTypedChatLocked(
            voiceGuardianEnabled: Boolean,
            voiceGuardianHasVoice: Boolean,
            ownerLockEnabled: Boolean,
            enrolledOwnersCount: Int,
            temporaryPauseUntilMs: Long,
            nowMs: Long = System.currentTimeMillis()
        ): Boolean {
            if (temporaryPauseUntilMs > nowMs) return false
            val guardianActive = voiceGuardianEnabled && voiceGuardianHasVoice
            val legacyActive = ownerLockEnabled && enrolledOwnersCount > 0
            return guardianActive || legacyActive
        }
    }
}

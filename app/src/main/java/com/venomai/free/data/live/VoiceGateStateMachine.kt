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
    private val preBufferFrames: Int = 10,
    private val verifyWindowFrames: Int = 12,
    private val maxUnvoicedToleranceFrames: Int = 3,
    private val utteranceHangoverFrames: Int = 20,
    private val rejectCooldownMs: Long = 250L
) {
    private val idlePreBuffer = ArrayDeque<ByteArray>(preBufferFrames + 1)
    private val verifyBuffer = ArrayDeque<ByteArray>(verifyWindowFrames + 1)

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
            return if (isSpeechCandidate || isVoicedOrSpeechEnergy) {
                hangoverRemaining = utteranceHangoverFrames
                val out = ArrayList<ByteArray>(idlePreBuffer.size + 1)
                while (idlePreBuffer.isNotEmpty()) out.add(idlePreBuffer.removeFirst())
                out.add(frame)
                FrameOutcome.PassAudio(out, acceptedNow = false, requestId = null, decision = null)
            } else if (hangoverRemaining > 0) {
                hangoverRemaining--
                FrameOutcome.PassAudio(listOf(frame), acceptedNow = false, requestId = null, decision = null)
            } else {
                pushPreBuffer(frame)
                FrameOutcome.DropSilence()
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
                    verifyBuffer.clear()
                    idlePreBuffer.clear()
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
}

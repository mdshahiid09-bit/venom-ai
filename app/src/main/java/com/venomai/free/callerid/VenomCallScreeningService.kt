package com.venomai.free.callerid

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import androidx.annotation.RequiresApi
import com.venomai.free.data.storage.SecurePreferences

/**
 * Native Android CallScreeningService for Venom AI Caller ID & Scam Shield.
 * Runs automatically in the background whenever an incoming phone call arrives
 * (once the user grants the Android Call Screening Role in Caller ID Shield screen).
 */
@RequiresApi(Build.VERSION_CODES.Q)
class VenomCallScreeningService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val config = CallerIdShieldStore.loadConfig(applicationContext)
        if (!config.enabled) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val rawNumber = callDetails.handle?.schemeSpecificPart.orEmpty()
        val isGirlfriendActive = runCatching {
            SecurePreferences(applicationContext).loadGirlfriendModeConfig().enabled
        }.getOrDefault(false)

        val eval = CallerIdShieldEvaluator.evaluateIncomingCall(
            context = applicationContext,
            rawNumber = rawNumber,
            config = config,
            isGirlfriendModeActive = isGirlfriendActive
        )

        val shouldReject = config.autoRejectScam && eval.riskLevel == CallerRiskLevel.HIGH_RISK_SCAM
        val shouldSilence = !shouldReject && config.autoSilenceSpam && eval.riskLevel == CallerRiskLevel.SPAM_TELEMARKETER

        val responseBuilder = CallResponse.Builder()
        if (shouldReject) {
            responseBuilder
                .setDisallowCall(true)
                .setRejectCall(true)
                .setSkipCallLog(false)
                .setSkipNotification(false)
        } else if (shouldSilence) {
            responseBuilder.setSilenceCall(true)
        }

        respondToCall(callDetails, responseBuilder.build())

        val actionTaken = when {
            shouldReject -> "Auto-Rejected Scam"
            shouldSilence -> "Auto-Silenced Spam"
            config.announceEnabled -> "Screened & Announced"
            else -> "Screened"
        }

        CallerIdShieldStore.appendLog(
            applicationContext,
            CallerShieldLogEntry(
                phoneNumber = eval.displayNumber,
                callerName = eval.callerName,
                riskLevel = eval.riskLevel,
                riskScore = eval.riskScore,
                reason = eval.reason,
                actionTaken = actionTaken
            )
        )

        val shouldAnnounce = config.announceEnabled && (
            !config.announceUnknownOnly || eval.riskLevel != CallerRiskLevel.SAFE
        )
        if (shouldAnnounce && !shouldReject) {
            CallerVoiceAnnouncer.announce(applicationContext, eval.announcementText, config)
        }
    }
}

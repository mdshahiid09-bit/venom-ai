package com.venomai.free.terminal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Auto-starts VenomBridgeService after device reboot or app update when user enabled 24/7 Keep-Alive.
 */
class VenomBridgeBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            if (VenomBridgeService.getSavedKeepAlive(context)) {
                VenomBridgeService.start(context, keepAlive24x7 = true)
            }
        }
    }
}

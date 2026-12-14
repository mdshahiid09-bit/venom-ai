package com.venomai.free.data.tools

import android.Manifest
import android.content.ContentProviderOperation
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * Phase 6: Communication, Notification Actions, Contacts Create/Search, SMS/WhatsApp Assist, & Emergency SOS.
 * 100% real Android SDK APIs wrapped in runCatching.
 */
object Phase6CommunicationSosTools {

    // ─── 1. CONTACTS CREATE & SEARCH ──────────────────────────────────────────────

    fun createContact(context: Context, name: String, phone: String, email: String = ""): JSONObject {
        return runCatching {
            val cleanName = name.trim()
            val cleanPhone = phone.trim()
            if (cleanName.isBlank() || cleanPhone.isBlank()) {
                return JSONObject().put("status", "error").put("message", "Both contact name and phone number are required.")
            }

            val hasWrite = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED

            if (hasWrite) {
                val ops = ArrayList<ContentProviderOperation>()
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                        .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                        .build()
                )
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, cleanName)
                        .build()
                )
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, cleanPhone)
                        .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE)
                        .build()
                )
                if (email.isNotBlank()) {
                    ops.add(
                        ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
                            .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                            .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email.trim())
                            .withValue(ContactsContract.CommonDataKinds.Email.TYPE, ContactsContract.CommonDataKinds.Email.TYPE_HOME)
                            .build()
                    )
                }
                context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
                return JSONObject()
                    .put("status", "success")
                    .put("name", cleanName)
                    .put("phone", cleanPhone)
                    .put("message", "Saved contact '$cleanName' ($cleanPhone) directly to your phonebook.")
            }

            // Fallback: open native Contacts insert screen pre-filled (BAL-safe on Android 14/15)
            val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                type = ContactsContract.RawContacts.CONTENT_TYPE
                putExtra(ContactsContract.Intents.Insert.NAME, cleanName)
                putExtra(ContactsContract.Intents.Insert.PHONE, cleanPhone)
                if (email.isNotBlank()) putExtra(ContactsContract.Intents.Insert.EMAIL, email.trim())
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (!VenomAccessibilityService.launchActivityFromBackground(intent)) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val opts = android.app.ActivityOptions.makeBasic()
                        .setPendingIntentBackgroundActivityStartMode(
                            android.app.ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                        )
                    val pi = android.app.PendingIntent.getActivity(
                        context.applicationContext,
                        (System.currentTimeMillis() and 0x7FFF).toInt(),
                        intent,
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                    )
                    pi.send(context.applicationContext, 0, null, null, null, null, opts.toBundle())
                } else {
                    context.startActivity(intent)
                }
            }
            JSONObject()
                .put("status", "opened_contacts")
                .put("name", cleanName)
                .put("message", "Opened Contacts with '$cleanName' pre-filled. Tap Save to confirm.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Could not create contact: ${e.message}")
        }
    }

    fun searchContacts(context: Context, query: String): JSONObject {
        return runCatching {
            val hasRead = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasRead) {
                return JSONObject()
                    .put("status", "permission_required")
                    .put("message", "Contacts permission is required to search your phonebook.")
            }

            val arr = JSONArray()
            val clean = query.trim()
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            )
            val selection = if (clean.isNotBlank()) {
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
            } else null
            val args = if (clean.isNotBlank()) arrayOf("%$clean%", "%$clean%") else null

            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                args,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { c ->
                var count = 0
                while (c.moveToNext() && count < 10) {
                    arr.put(
                        JSONObject()
                            .put("name", c.getString(0) ?: "")
                            .put("phone", c.getString(1) ?: "")
                    )
                    count++
                }
            }
            JSONObject()
                .put("status", "success")
                .put("count", arr.length())
                .put("contacts", arr)
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "Contact search failed: ${e.message}")
        }
    }

    // ─── 2. NOTIFICATIONS READER & DISMISSER ──────────────────────────────────────

    fun readNotifications(context: Context, filterApp: String = ""): JSONObject {
        if (!VenomNotificationListenerService.isNotificationAccessEnabled(context)) {
            return JSONObject()
                .put("status", "permission_required")
                .put("message", "Notification Access is disabled. Please enable it in Permission Manager so I can read notifications.")
        }
        val list = VenomNotificationListenerService.getRecentNotifications()
        val filtered = if (filterApp.isNotBlank()) {
            list.filter {
                it.appName.contains(filterApp, ignoreCase = true) ||
                    it.packageName.contains(filterApp, ignoreCase = true)
            }
        } else list

        val arr = JSONArray()
        filtered.forEach { n ->
            arr.put(
                JSONObject()
                    .put("key", n.key)
                    .put("app", n.appName)
                    .put("title", n.title)
                    .put("text", n.text)
                    .put("is_messaging", n.isMessagingApp)
            )
        }
        return JSONObject()
            .put("status", "success")
            .put("count", arr.length())
            .put("notifications", arr)
    }

    fun dismissNotification(context: Context, keyOrApp: String): JSONObject {
        if (!VenomNotificationListenerService.isNotificationAccessEnabled(context)) {
            return JSONObject()
                .put("status", "permission_required")
                .put("message", "Notification Access is disabled.")
        }
        val target = keyOrApp.trim()
        if (target.equals("all", ignoreCase = true)) {
            val ok = VenomNotificationListenerService.dismissAllNotifications()
            return JSONObject()
                .put("status", if (ok) "success" else "error")
                .put("message", if (ok) "Dismissed all clearable notifications." else "Notification service not connected yet.")
        }
        val list = VenomNotificationListenerService.getRecentNotifications()
        val match = list.firstOrNull {
            it.key == target ||
                it.appName.contains(target, ignoreCase = true) ||
                it.title.contains(target, ignoreCase = true)
        } ?: return JSONObject().put("status", "not_found").put("message", "No matching notification found for '$target'.")

        val ok = VenomNotificationListenerService.dismissNotification(match.key)
        return JSONObject()
            .put("status", if (ok) "success" else "error")
            .put("message", if (ok) "Dismissed notification from ${match.appName}." else "Could not dismiss notification.")
    }

    // ─── 3. SMS & WHATSAPP ASSIST ─────────────────────────────────────────────────

    fun sendSms(context: Context, phoneNumber: String, message: String, directSend: Boolean = false): JSONObject {
        return runCatching {
            val cleanNumber = phoneNumber.trim()
            val cleanMsg = message.trim()
            if (cleanNumber.isBlank() || cleanMsg.isBlank()) {
                return JSONObject().put("status", "error").put("message", "Phone number and SMS message are required.")
            }

            val hasSms = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
            if (directSend && hasSms) {
                val smsManager = context.getSystemService(SmsManager::class.java)
                    ?: @Suppress("DEPRECATION") SmsManager.getDefault()
                val parts = smsManager.divideMessage(cleanMsg)
                if (parts.size > 1) {
                    smsManager.sendMultipartTextMessage(cleanNumber, null, parts, null, null)
                } else {
                    smsManager.sendTextMessage(cleanNumber, null, cleanMsg, null, null)
                }
                return JSONObject()
                    .put("status", "success")
                    .put("phone", cleanNumber)
                    .put("message", "SMS sent directly to $cleanNumber.")
            }

            // Safe fallback: open SMS composer pre-filled
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(cleanNumber)}")).apply {
                putExtra("sms_body", cleanMsg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            JSONObject()
                .put("status", "opened_sms")
                .put("phone", cleanNumber)
                .put("message", "Opened SMS composer to $cleanNumber with your message pre-filled.")
        }.getOrElse { e ->
            JSONObject().put("status", "error").put("message", "SMS failed: ${e.message}")
        }
    }

    // ─── 4. EMERGENCY SOS (GPS + MAPS SMS + EMERGENCY CALL) ───────────────────────

    suspend fun triggerEmergencySos(
        context: Context,
        emergencyContactPhone: String = "",
        emergencyNumberToDial: String = "112",
        confirmed: Boolean = false
    ): JSONObject {
        val loc = Phase8WeatherTravelTools.getLastKnownLocation(context)
        val mapsLink = if (loc != null) {
            "https://maps.google.com/?q=${loc.first},${loc.second}"
        } else {
            "Location unavailable"
        }

        if (!confirmed) {
            return JSONObject()
                .put("status", "confirmation_required")
                .put("maps_link", mapsLink)
                .put(
                    "message",
                    "Emergency SOS ready. Please confirm explicitly if you want me to send your live GPS ($mapsLink) via SMS and dial $emergencyNumberToDial."
                )
        }

        var smsStatus = "skipped"
        if (emergencyContactPhone.isNotBlank()) {
            val smsText = "EMERGENCY SOS from Venom Ai! I need help urgently. My live location: $mapsLink"
            val smsRes = sendSms(context, emergencyContactPhone, smsText, directSend = true)
            smsStatus = smsRes.optString("status", "error")
        }

        val dialStatus = runCatching {
            val hasCall = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            val action = if (hasCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
            val intent = Intent(action, Uri.parse("tel:${Uri.encode(emergencyNumberToDial.ifBlank { "112" })}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            if (hasCall) "calling" else "dialer_opened"
        }.getOrElse { "call_failed" }

        return JSONObject()
            .put("status", "triggered")
            .put("maps_link", mapsLink)
            .put("sms_status", smsStatus)
            .put("dial_status", dialStatus)
            .put("message", "Emergency SOS activated! Location: $mapsLink, SMS: $smsStatus, Call ($emergencyNumberToDial): $dialStatus.")
    }
}

package com.venomai.free.data.contacts

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import java.net.URLEncoder

data class PickedContactResult(
    val name: String,
    val phoneNumber: String,
    val photoUri: String
)

object FavoriteContactsActions {

    fun hasReadContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun hasCallPhonePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    fun isWhatsAppInstalled(context: Context): Boolean {
        val pm = context.packageManager
        val packages = listOf("com.whatsapp", "com.whatsapp.w4b")
        return packages.any { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    /**
     * Reads display name, primary phone number, and photo URI from a user-picked contact URI.
     */
    fun extractFromPickedUri(context: Context, contactUri: Uri): PickedContactResult? {
        if (!hasReadContactsPermission(context)) {
            return null
        }
        val resolver = context.contentResolver
        var contactId: String? = null
        var displayName = ""
        var photoUri = ""

        resolver.query(
            contactUri,
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                ContactsContract.Contacts.PHOTO_URI
            ),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                contactId = cursor.getString(0)
                displayName = cursor.getString(1).orEmpty()
                photoUri = cursor.getString(2).orEmpty()
            }
        }

        val id = contactId ?: return null
        var phone = ""
        resolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(id),
            null
        )?.use { phoneCursor ->
            if (phoneCursor.moveToFirst()) {
                phone = phoneCursor.getString(0).orEmpty()
            }
        }

        return PickedContactResult(
            name = displayName.trim(),
            phoneNumber = phone.trim(),
            photoUri = photoUri.trim()
        )
    }

    fun launchCall(context: Context, phoneNumber: String): Result<String> {
        val digits = phoneNumber.filter { it.isDigit() || it == '+' }
        if (digits.count { it.isDigit() } < 7) {
            return Result.failure(IllegalArgumentException("Invalid phone number for calling."))
        }
        val useDirectCall = hasCallPhonePermission(context)
        val action = if (useDirectCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return try {
            val intent = Intent(action, Uri.parse("tel:$digits")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success(
                if (useDirectCall) "Calling $digits." else "Opened Phone dialer for $digits (grant Phone permission for direct calling)."
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Unable to open phone dialer: ${e.message}"))
        }
    }

    fun launchWhatsAppChat(context: Context, whatsappNumber: String, message: String = ""): Result<String> {
        val digitsOnly = whatsappNumber.filter { it.isDigit() }
        if (digitsOnly.length < 7) {
            return Result.failure(IllegalArgumentException("Invalid WhatsApp number."))
        }
        if (!isWhatsAppInstalled(context)) {
            return Result.failure(IllegalStateException("WhatsApp is not installed on this device."))
        }
        return try {
            val encodedMsg = if (message.isNotBlank()) "?text=${URLEncoder.encode(message, "UTF-8")}" else ""
            val url = "https://wa.me/$digitsOnly$encodedMsg"
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success("Opened WhatsApp chat.")
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Failed to open WhatsApp: ${e.message}"))
        }
    }

    fun launchSms(context: Context, phoneNumber: String, body: String = ""): Result<String> {
        val digits = phoneNumber.filter { it.isDigit() || it == '+' }
        if (digits.count { it.isDigit() } < 7) {
            return Result.failure(IllegalArgumentException("Invalid phone number for SMS."))
        }
        return try {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$digits")).apply {
                if (body.isNotBlank()) putExtra("sms_body", body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            Result.success("Opened SMS composer.")
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Unable to open SMS app: ${e.message}"))
        }
    }
}

package com.venomai.free.buildstudio.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat

data class BuildStudioStoragePermissionState(
    val isAllFilesAccessRequired: Boolean,
    val isAllFilesGranted: Boolean,
    val isLegacyStorageGranted: Boolean,
    val effectiveModeLabel: String,
    val explanationText: String
) {
    val hasDirectExternalAccess: Boolean
        get() = if (isAllFilesAccessRequired) isAllFilesGranted else isLegacyStorageGranted
}

object BuildStudioStoragePermissions {

    fun inspect(context: Context): BuildStudioStoragePermissionState {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val granted = Environment.isExternalStorageManager()
            BuildStudioStoragePermissionState(
                isAllFilesAccessRequired = true,
                isAllFilesGranted = granted,
                isLegacyStorageGranted = granted,
                effectiveModeLabel = if (granted) {
                    "All Files Access Granted"
                } else {
                    "Fallback Active (SAF & Internal Storage)"
                },
                explanationText = "All Files Access (MANAGE_EXTERNAL_STORAGE) lets Venom Build Studio save and export websites & Android ZIP projects directly to shared storage. Venom AI is distributed as a direct APK (non-Play Store). If denied, SAF folder picker and internal storage work smoothly without restrictions."
            )
        } else {
            val readOk = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writeOk = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
            val granted = readOk && writeOk
            BuildStudioStoragePermissionState(
                isAllFilesAccessRequired = false,
                isAllFilesGranted = granted,
                isLegacyStorageGranted = granted,
                effectiveModeLabel = if (granted) {
                    "Storage Permission Granted (Android 10 & below)"
                } else {
                    "Fallback Active (SAF & Internal Storage)"
                },
                explanationText = "Storage permission allows exporting generated websites and Android ZIPs directly into Downloads on Android 10 and below. If denied, SAF folder picker and internal app storage remain available."
            )
        }
    }

    fun createAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun legacyRuntimePermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        } else {
            emptyArray()
        }
    }
}

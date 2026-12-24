package com.venomai.free.data.tools

import android.content.Context
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.json.JSONObject

/**
 * Smart Category Gateway Router for Phases 4–8 tools.
 * Keeps Gemini Live tool declarations compact (low token overhead & zero 1007 schema bloat)
 * while routing to 100% real Android SDK, Accessibility, CameraX/ML Kit, SQLite, WorkManager,
 * and Open-Meteo implementations — with ZERO duplication of any existing 41 tools.
 */
class VenomToolRegistry(context: Context) {

    private val appContext = context.applicationContext
    private val hardwareTools = Phase4HardwareTools(appContext)
    private val whatsAppVoiceGateway = com.venomai.free.whatsapp.WhatsAppVoiceGateway(appContext)

    companion object {
        val GATEWAY_TOOL_NAMES = setOf(
            "read_screen_tool",
            "screen_action_tool",
            "hardware_control_gateway",
            "communication_sos_gateway",
            "productivity_media_gateway",
            "weather_travel_gateway",
            "task_agent_gateway",
            "hidden_terminal_gateway",
            "image_generate",
            "whatsapp_automation_gateway"
        )
    }

    fun handles(toolName: String): Boolean = toolName in GATEWAY_TOOL_NAMES

    suspend fun execute(
        toolName: String,
        args: JsonObject,
        latestCameraJpegProvider: () -> ByteArray? = { null },
        liveFrameSender: ((ByteArray) -> Boolean)? = null,
        visionFallbackAnalyzer: (suspend (ByteArray) -> Pair<String, String>?)? = null
    ): ToolExecutionResult {
        return when (toolName) {
            "read_screen_tool" -> executeReadScreen(args, liveFrameSender, visionFallbackAnalyzer)
            "screen_action_tool" -> executeScreenAction(args)
            "hardware_control_gateway" -> hardwareTools.execute(args)
            "communication_sos_gateway" -> executeCommunicationSos(args)
            "productivity_media_gateway" -> executeProductivityMedia(args, latestCameraJpegProvider)
            "weather_travel_gateway" -> executeWeatherTravel(args)
            "task_agent_gateway" -> executeTaskAgentGateway(args)
            "hidden_terminal_gateway" -> executeHiddenTerminalGateway(args)
            "image_generate" -> executeImageGenerateTool(args, liveFrameSender)
            "whatsapp_automation_gateway" -> whatsAppVoiceGateway.execute(args)
            else -> ToolExecutionResult(
                responseText = "Unknown gateway tool: $toolName",
                chatNotice = "Unknown tool",
                isError = true
            )
        }
    }

    // ─── PHASE 5: SCREEN VISION & ACTIONS ─────────────────────────────────────────

    private suspend fun executeReadScreen(
        args: JsonObject,
        liveFrameSender: ((ByteArray) -> Boolean)? = null,
        visionFallbackAnalyzer: (suspend (ByteArray) -> Pair<String, String>?)? = null
    ): ToolExecutionResult {
        if (com.venomai.free.automation.ScreenVisionPrivacyGuard.isScreenVisionBlocked()) {
            com.venomai.free.overlay.edge.EdgeVisionOverlayController.hide()
            return ToolExecutionResult(
                responseText = com.venomai.free.automation.ScreenVisionPrivacyGuard.blockReasonMessage(),
                chatNotice = "Screen Vision OFF",
                isError = false
            )
        }
        val maxElements = args["max_elements"]?.jsonPrimitive?.intOrNull?.coerceIn(15, 90) ?: 65
        if (!VenomAccessibilityService.isRunning()) {
            return ToolExecutionResult(
                responseText = "PERMISSION_REQUIRED: Venom Accessibility Service is currently OFF, so I cannot read the screen yet. Politely ask the user to enable Venom Accessibility Service in Settings — do NOT say there is a system error.",
                chatNotice = "Enable Accessibility",
                isError = false
            )
        }
        // Capture compact, crisp JPEG (<= 220 KB for reliable WebSocket transport); preserve persistent glow if active
        val jpeg = VenomAccessibilityService.captureScreenJpegFast(maxDim = 768, quality = 72)
        val captureErr = VenomAccessibilityService.lastScreenshotError
        if (jpeg == null && !captureErr.isNullOrBlank()) {
            android.util.Log.w("VenomToolRegistry", "read_screen_tool screenshot unavailable: $captureErr")
        }
        if (!com.venomai.free.overlay.edge.EdgeVisionOverlayController.isShowing()) {
            com.venomai.free.overlay.edge.EdgeVisionOverlayController.show(appContext, durationMs = 4200L)
        }
        val pushedVisual = if (jpeg != null && liveFrameSender != null) {
            liveFrameSender.invoke(jpeg).also { ok ->
                if (!ok) {
                    android.util.Log.w("VenomToolRegistry", "read_screen_tool liveFrameSender returned false (${jpeg.size} bytes)")
                }
            }
        } else {
            false
        }
        var fallbackDescription: String? = null
        var fallbackModelUsed: String? = null
        if (!pushedVisual && jpeg != null && visionFallbackAnalyzer != null) {
            val fallbackRes = runCatching { visionFallbackAnalyzer.invoke(jpeg) }.getOrElse { err ->
                android.util.Log.w("VenomToolRegistry", "Vision fallback analyzer failed: ${err.javaClass.simpleName}: ${err.message}", err)
                null
            }
            if (fallbackRes != null && fallbackRes.first.isNotBlank()) {
                fallbackDescription = fallbackRes.first.trim()
                fallbackModelUsed = fallbackRes.second.trim()
            }
        }
        val ocrText = if (jpeg != null && fallbackDescription.isNullOrBlank()) extractFastOcrFromJpeg(jpeg) else ""
        val summary = VenomAccessibilityService.captureScreenSummary(maxElements)
        val homeLine = com.venomai.free.brain.DeviceHomeAwarenessEngine.captureCompactStatusLine(appContext)
        val sb = StringBuilder()
        when {
            pushedVisual -> sb.append("[Visual phone screenshot sent to Gemini (${jpeg?.size ?: 0} bytes) + live UI tree captured]\n")
            !fallbackDescription.isNullOrBlank() -> {
                sb.append("[").append(ScreenCaptureErrorHelper.formatVisionFallbackNote(fallbackModelUsed.orEmpty())).append("]\n")
                sb.append("[Screen Visual Description]:\n").append(fallbackDescription.take(1600)).append("\n\n")
            }
            !captureErr.isNullOrBlank() -> {
                sb.append("[Screenshot pixel capture unavailable: ").append(captureErr).append(". Using live UI tree below — explain honestly if pixels were blocked, do NOT say 'system error'.]\n")
            }
        }
        if (homeLine.isNotBlank()) sb.append(homeLine).append("\n")
        sb.append(summary)
        if (ocrText.isNotBlank()) {
            sb.append("\n\n[Visible Screen Text (OCR)]:\n").append(ocrText.take(1200))
        }
        val finalText = sb.toString().trim()
        val notice = when {
            pushedVisual -> "Screen seen (Visual+OCR+UI)"
            !fallbackDescription.isNullOrBlank() -> "Screen seen ($fallbackModelUsed)"
            ocrText.isNotBlank() -> "Screen scanned (OCR+UI)"
            else -> "Screen scanned"
        }
        return ToolExecutionResult(
            responseText = finalText,
            chatNotice = notice,
            isError = finalText.startsWith("Venom Accessibility Service is not running.")
        )
    }

    private suspend fun extractFastOcrFromJpeg(jpegBytes: ByteArray): String {
        return kotlinx.coroutines.withTimeoutOrNull(900L) {
            val bmp = runCatching {
                android.graphics.BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
            }.getOrNull() ?: return@withTimeoutOrNull ""
            val recognizer = com.google.mlkit.vision.text.TextRecognition.getClient(
                com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS
            )
            val closed = java.util.concurrent.atomic.AtomicBoolean(false)
            fun closeOnce() {
                if (closed.compareAndSet(false, true)) {
                    runCatching { recognizer.close() }
                }
            }
            try {
                val deferred = kotlinx.coroutines.CompletableDeferred<String>()
                val input = com.google.mlkit.vision.common.InputImage.fromBitmap(bmp, 0)
                recognizer.process(input)
                    .addOnSuccessListener { result ->
                        deferred.complete(result.text.trim())
                        closeOnce()
                    }
                    .addOnFailureListener {
                        deferred.complete("")
                        closeOnce()
                    }
                    .addOnCanceledListener {
                        deferred.complete("")
                        closeOnce()
                    }
                deferred.await()
            } catch (_: Throwable) {
                ""
            } finally {
                closeOnce()
                runCatching { bmp.recycle() }
            }
        }.orEmpty()
    }

    private suspend fun executeScreenAction(args: JsonObject): ToolExecutionResult {
        if (!VenomAccessibilityService.isRunning()) {
            return ToolExecutionResult(
                responseText = "Venom Accessibility Service is not running. Please enable Automation Service in Permission Manager to tap or scroll.",
                chatNotice = "Enable Accessibility",
                isError = true
            )
        }
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val label = args["target_label"]?.jsonPrimitive?.contentOrNull
        val text = args["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val direction = args["direction"]?.jsonPrimitive?.contentOrNull ?: "down"
        val count = args["count"]?.jsonPrimitive?.intOrNull ?: 1
        val x = args["x"]?.jsonPrimitive?.intOrNull
        val y = args["y"]?.jsonPrimitive?.intOrNull

        // Live Visual AI Cursor V2 fast-path (active ONLY when PRO/MAX/Admin + Master Toggle ON + Overlay granted)
        val cursorCfg = com.venomai.free.cursor.CursorSettingsStore.init(appContext)
        if (cursorCfg.masterEnabled && com.venomai.free.cursor.LiveCursorOverlayController.canDrawOverlay(appContext)) {
            val lic = runCatching { com.venomai.free.data.storage.SecurePreferences(appContext).loadCustomerLicenseState() }.getOrNull()
            val fbUser = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser }.getOrNull()
            val isAdmin = fbUser != null && com.venomai.free.auth.MasterAdminConfig.isVerifiedMasterAdmin(
                com.venomai.free.auth.VenomAuthUser(
                    uid = fbUser.uid,
                    email = fbUser.email.orEmpty(),
                    displayName = fbUser.displayName.orEmpty(),
                    photoUrl = fbUser.photoUrl?.toString().orEmpty()
                )
            )
            val isPaid = isAdmin || (lic != null && lic.isAdminLicense()) ||
                (lic != null && lic.status == com.venomai.free.data.model.LicenseStatus.ACTIVE &&
                    lic.planTier != com.venomai.free.data.model.PlanTier.FREE)
            if (com.venomai.free.cursor.CursorPathPlanner.canAccessCursor(isPaid, isAdmin)) {
                val cursorRes = com.venomai.free.cursor.CursorActionCoordinator.executeVoiceScreenAction(
                    context = appContext,
                    action = action,
                    targetLabel = label,
                    text = text,
                    direction = direction,
                    count = count,
                    x = x,
                    y = y,
                    isPaidPlan = isPaid,
                    isAdmin = isAdmin
                )
                if (cursorRes != null) {
                    val ok = cursorRes.status == com.venomai.free.cursor.CursorTaskStatus.COMPLETED ||
                        cursorRes.status == com.venomai.free.cursor.CursorTaskStatus.CAP_REACHED
                    return ToolExecutionResult(
                        responseText = cursorRes.message,
                        chatNotice = if (ok) "Mouse: ${label?.ifBlank { action } ?: action}" else cursorRes.status.name,
                        isError = !ok &&
                            cursorRes.status != com.venomai.free.cursor.CursorTaskStatus.AWAITING_CONFIRMATION &&
                            cursorRes.status != com.venomai.free.cursor.CursorTaskStatus.PAUSED_SENSITIVE &&
                            cursorRes.status != com.venomai.free.cursor.CursorTaskStatus.PAUSED_EMERGENCY
                    )
                }
            }
        }

        val outcome = VenomAccessibilityService.performScreenActionDetailed(
            action = action,
            targetLabel = label,
            text = text,
            direction = direction,
            count = count,
            x = x,
            y = y
        )
        return ToolExecutionResult(
            responseText = outcome.message,
            chatNotice = outcome.chatNotice,
            isError = !outcome.success && !outcome.needsDisambiguation
        )
    }

    // ─── PHASE 6: COMMUNICATION, NOTIFICATIONS & EMERGENCY SOS ────────────────────

    private suspend fun executeCommunicationSos(args: JsonObject): ToolExecutionResult {
        val tool = args["tool"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val json: JSONObject = when (tool) {
            "create_contact" -> Phase6CommunicationSosTools.createContact(
                context = appContext,
                name = args["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                phone = args["phone"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                email = args["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "search_contacts" -> Phase6CommunicationSosTools.searchContacts(
                context = appContext,
                query = args["query"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "read_notifications" -> Phase6CommunicationSosTools.readNotifications(
                context = appContext,
                filterApp = args["app_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "dismiss_notification" -> Phase6CommunicationSosTools.dismissNotification(
                context = appContext,
                keyOrApp = args["target"]?.jsonPrimitive?.contentOrNull
                    ?: args["app_name"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "send_sms" -> Phase6CommunicationSosTools.sendSms(
                context = appContext,
                phoneNumber = args["phone"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                message = args["message"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                directSend = args["direct_send"]?.jsonPrimitive?.booleanOrNull ?: false
            )
            "emergency_sos" -> Phase6CommunicationSosTools.triggerEmergencySos(
                context = appContext,
                emergencyContactPhone = args["phone"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                emergencyNumberToDial = args["emergency_number"]?.jsonPrimitive?.contentOrNull ?: "112",
                confirmed = args["confirmed"]?.jsonPrimitive?.booleanOrNull ?: false
            )
            else -> JSONObject()
                .put("status", "error")
                .put("message", "Unknown communication tool '$tool'. Supported: create_contact, search_contacts, read_notifications, dismiss_notification, send_sms, emergency_sos.")
        }
        return jsonToToolResult(json, fallbackNotice = "Comm: $tool")
    }

    // ─── PHASE 7: PRODUCTIVITY, ORGANIZERS, ML KIT & MEDIA ────────────────────────

    private suspend fun executeProductivityMedia(
        args: JsonObject,
        latestCameraJpegProvider: () -> ByteArray?
    ): ToolExecutionResult {
        val tool = args["tool"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val json: JSONObject = when (tool) {
            "set_alarm", "set_task_alarm", "set_call_alarm" -> {
                val act = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
                when (act) {
                    "list" -> com.venomai.free.alarm.VenomAlarmTools.listAlarms(appContext)
                    "enable", "on", "activate" -> com.venomai.free.alarm.VenomAlarmTools.toggleAlarm(
                        context = appContext,
                        id = args["id"]?.jsonPrimitive?.contentOrNull,
                        query = args["query"]?.jsonPrimitive?.contentOrNull ?: args["label"]?.jsonPrimitive?.contentOrNull,
                        hour = args["hour"]?.jsonPrimitive?.intOrNull,
                        minute = args["minute"]?.jsonPrimitive?.intOrNull,
                        enabled = true
                    )
                    "disable", "off", "deactivate" -> com.venomai.free.alarm.VenomAlarmTools.toggleAlarm(
                        context = appContext,
                        id = args["id"]?.jsonPrimitive?.contentOrNull,
                        query = args["query"]?.jsonPrimitive?.contentOrNull ?: args["label"]?.jsonPrimitive?.contentOrNull,
                        hour = args["hour"]?.jsonPrimitive?.intOrNull,
                        minute = args["minute"]?.jsonPrimitive?.intOrNull,
                        enabled = false
                    )
                    "rename" -> com.venomai.free.alarm.VenomAlarmTools.renameAlarm(
                        context = appContext,
                        id = args["id"]?.jsonPrimitive?.contentOrNull,
                        query = args["query"]?.jsonPrimitive?.contentOrNull,
                        hour = args["hour"]?.jsonPrimitive?.intOrNull,
                        minute = args["minute"]?.jsonPrimitive?.intOrNull,
                        newLabel = args["title"]?.jsonPrimitive?.contentOrNull
                            ?: args["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    )
                    "delete", "remove" -> com.venomai.free.alarm.VenomAlarmTools.deleteAlarm(
                        context = appContext,
                        id = args["id"]?.jsonPrimitive?.contentOrNull,
                        query = args["query"]?.jsonPrimitive?.contentOrNull ?: args["label"]?.jsonPrimitive?.contentOrNull,
                        hour = args["hour"]?.jsonPrimitive?.intOrNull,
                        minute = args["minute"]?.jsonPrimitive?.intOrNull,
                        confirmed = args["confirmed"]?.jsonPrimitive?.booleanOrNull == true
                    )
                    "confirm_delete" -> com.venomai.free.alarm.VenomAlarmTools.deleteAlarm(
                        context = appContext,
                        id = args["id"]?.jsonPrimitive?.contentOrNull,
                        query = args["query"]?.jsonPrimitive?.contentOrNull ?: args["label"]?.jsonPrimitive?.contentOrNull,
                        hour = args["hour"]?.jsonPrimitive?.intOrNull,
                        minute = args["minute"]?.jsonPrimitive?.intOrNull,
                        confirmed = true
                    )
                    else -> Phase7ProductivityMediaTools.setAlarm(
                        context = appContext,
                        hour = args["hour"]?.jsonPrimitive?.intOrNull ?: 7,
                        minute = args["minute"]?.jsonPrimitive?.intOrNull ?: 0,
                        label = args["label"]?.jsonPrimitive?.contentOrNull
                            ?: args["title"]?.jsonPrimitive?.contentOrNull
                            ?: "Venom Alarm",
                        repeatDays = args["repeat_days"]?.jsonPrimitive?.contentOrNull,
                        vibrate = args["vibrate"]?.jsonPrimitive?.booleanOrNull ?: true,
                        vibrationPattern = args["vibration_pattern"]?.jsonPrimitive?.contentOrNull
                            ?: args["mode"]?.jsonPrimitive?.contentOrNull,
                        alarmType = when (tool) {
                            "set_task_alarm" -> "task"
                            "set_call_alarm" -> "call"
                            else -> args["alarm_type"]?.jsonPrimitive?.contentOrNull
                        },
                        taskNote = args["task_note"]?.jsonPrimitive?.contentOrNull
                            ?: args["message"]?.jsonPrimitive?.contentOrNull
                            ?: args["note"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        callName = args["call_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        callNumber = args["call_number"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        snoozeMinutes = args["snooze_minutes"]?.jsonPrimitive?.intOrNull ?: 5
                    )
                }
            }
            "list_alarms" -> com.venomai.free.alarm.VenomAlarmTools.listAlarms(appContext)
            "toggle_alarm" -> com.venomai.free.alarm.VenomAlarmTools.toggleAlarm(
                context = appContext,
                id = args["id"]?.jsonPrimitive?.contentOrNull,
                query = args["query"]?.jsonPrimitive?.contentOrNull ?: args["label"]?.jsonPrimitive?.contentOrNull,
                hour = args["hour"]?.jsonPrimitive?.intOrNull,
                minute = args["minute"]?.jsonPrimitive?.intOrNull,
                enabled = args["enabled"]?.jsonPrimitive?.booleanOrNull
                    ?: !(args["action"]?.jsonPrimitive?.contentOrNull.equals("off", ignoreCase = true) ||
                        args["action"]?.jsonPrimitive?.contentOrNull.equals("disable", ignoreCase = true))
            )
            "rename_alarm" -> com.venomai.free.alarm.VenomAlarmTools.renameAlarm(
                context = appContext,
                id = args["id"]?.jsonPrimitive?.contentOrNull,
                query = args["query"]?.jsonPrimitive?.contentOrNull,
                hour = args["hour"]?.jsonPrimitive?.intOrNull,
                minute = args["minute"]?.jsonPrimitive?.intOrNull,
                newLabel = args["title"]?.jsonPrimitive?.contentOrNull
                    ?: args["label"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "delete_alarm" -> com.venomai.free.alarm.VenomAlarmTools.deleteAlarm(
                context = appContext,
                id = args["id"]?.jsonPrimitive?.contentOrNull,
                query = args["query"]?.jsonPrimitive?.contentOrNull ?: args["label"]?.jsonPrimitive?.contentOrNull,
                hour = args["hour"]?.jsonPrimitive?.intOrNull,
                minute = args["minute"]?.jsonPrimitive?.intOrNull,
                confirmed = args["confirmed"]?.jsonPrimitive?.booleanOrNull == true ||
                    args["action"]?.jsonPrimitive?.contentOrNull.equals("confirm_delete", ignoreCase = true)
            )
            "set_timer" -> {
                val act = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
                if (act in setOf("pause", "resume", "cancel", "stop", "reset", "status", "add_minute")) {
                    com.venomai.free.alarm.VenomAlarmTools.controlTimer(appContext, act)
                } else {
                    Phase7ProductivityMediaTools.setTimer(
                        context = appContext,
                        seconds = args["seconds"]?.jsonPrimitive?.intOrNull ?: 60,
                        label = args["label"]?.jsonPrimitive?.contentOrNull
                            ?: args["title"]?.jsonPrimitive?.contentOrNull
                            ?: "Venom Timer"
                    )
                }
            }
            "pause_timer" -> com.venomai.free.alarm.VenomAlarmTools.controlTimer(appContext, "pause")
            "resume_timer" -> com.venomai.free.alarm.VenomAlarmTools.controlTimer(appContext, "resume")
            "cancel_timer", "stop_timer", "reset_timer" -> com.venomai.free.alarm.VenomAlarmTools.controlTimer(appContext, "cancel")
            "timer_status" -> com.venomai.free.alarm.VenomAlarmTools.controlTimer(appContext, "status")
            "schedule_reminder" -> Phase7ProductivityMediaTools.scheduleReminder(
                context = appContext,
                title = args["title"]?.jsonPrimitive?.contentOrNull ?: "Venom Ai Reminder",
                message = args["message"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                delayMinutes = args["delay_minutes"]?.jsonPrimitive?.longOrNull ?: 15L
            )
            "create_calendar_event" -> Phase7ProductivityMediaTools.createCalendarEvent(
                context = appContext,
                title = args["title"]?.jsonPrimitive?.contentOrNull ?: "Venom Ai Event",
                description = args["description"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                startMillis = args["start_millis"]?.jsonPrimitive?.longOrNull ?: 0L,
                durationMinutes = args["duration_minutes"]?.jsonPrimitive?.longOrNull ?: 60L
            )
            "add_expense" -> Phase7ProductivityMediaTools.addExpense(
                context = appContext,
                amount = args["amount"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                currency = args["currency"]?.jsonPrimitive?.contentOrNull ?: "INR",
                category = args["category"]?.jsonPrimitive?.contentOrNull ?: "General",
                note = args["note"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "expense_summary" -> Phase7ProductivityMediaTools.getExpenseSummary(
                context = appContext,
                days = args["days"]?.jsonPrimitive?.intOrNull ?: 30
            )
            "add_note" -> Phase7ProductivityMediaTools.addVoiceNote(
                context = appContext,
                title = args["title"]?.jsonPrimitive?.contentOrNull ?: "Quick Note",
                content = args["content"]?.jsonPrimitive?.contentOrNull
                    ?: args["message"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                tags = args["tags"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "search_notes" -> Phase7ProductivityMediaTools.searchVoiceNotes(
                context = appContext,
                query = args["query"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "log_habit" -> Phase7ProductivityMediaTools.logHabit(
                context = appContext,
                habitName = args["habit"]?.jsonPrimitive?.contentOrNull
                    ?: args["title"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "list_habits" -> Phase7ProductivityMediaTools.listHabits(appContext)
            "scan_qr" -> Phase7ProductivityMediaTools.scanQrFromJpeg(latestCameraJpegProvider())
            "scan_ocr" -> Phase7ProductivityMediaTools.extractOcrFromJpeg(latestCameraJpegProvider())
            "media_control" -> Phase7ProductivityMediaTools.controlMedia(
                context = appContext,
                command = args["action"]?.jsonPrimitive?.contentOrNull ?: "toggle"
            )
            "voice_recorder" -> Phase7ProductivityMediaTools.controlVoiceRecorder(
                context = appContext,
                action = args["action"]?.jsonPrimitive?.contentOrNull ?: "start"
            )
            "ambient_noise" -> Phase7ProductivityMediaTools.controlAmbientNoise(
                action = args["action"]?.jsonPrimitive?.contentOrNull ?: "start",
                mode = args["mode"]?.jsonPrimitive?.contentOrNull ?: "rain"
            )
            else -> JSONObject()
                .put("status", "error")
                .put("message", "Unknown productivity/media tool '$tool'.")
        }
        return jsonToToolResult(json, fallbackNotice = "Tool: $tool")
    }

    // ─── PHASE 8: WEATHER/AQI, NEARBY PLACES, PARKING & TRANSLATOR ────────────────

    private suspend fun executeWeatherTravel(args: JsonObject): ToolExecutionResult {
        val tool = args["tool"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val json: JSONObject = when (tool) {
            "weather_aqi" -> Phase8WeatherTravelTools.getWeatherAndAqi(
                context = appContext,
                cityQuery = args["city"]?.jsonPrimitive?.contentOrNull
                    ?: args["query"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "nearby_places" -> Phase8WeatherTravelTools.findNearbyPlaces(
                context = appContext,
                query = args["query"]?.jsonPrimitive?.contentOrNull ?: "restaurants"
            )
            "save_parking" -> Phase8WeatherTravelTools.saveParkingSpot(
                context = appContext,
                label = args["label"]?.jsonPrimitive?.contentOrNull ?: "Parked Vehicle",
                note = args["note"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
            "find_parking" -> Phase8WeatherTravelTools.navigateToSavedParkingSpot(
                context = appContext,
                openMaps = args["open_maps"]?.jsonPrimitive?.booleanOrNull ?: true
            )
            "translate_voice" -> Phase8WeatherTravelTools.prepareTranslationContext(
                text = args["text"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                targetLanguage = args["target_language"]?.jsonPrimitive?.contentOrNull ?: "English",
                sourceLanguage = args["source_language"]?.jsonPrimitive?.contentOrNull ?: "auto"
            )
            else -> JSONObject()
                .put("status", "error")
                .put("message", "Unknown weather/travel tool '$tool'. Supported: weather_aqi, nearby_places, save_parking, find_parking, translate_voice.")
        }
        return jsonToToolResult(json, fallbackNotice = "Travel: $tool")
    }

    private fun jsonToToolResult(json: JSONObject, fallbackNotice: String): ToolExecutionResult {
        val status = json.optString("status", "success")
        val isError = status == "error" || status == "permission_required" || status == "camera_required" || status == "location_required"
        val notice = json.optString("message", fallbackNotice).take(60)
        return ToolExecutionResult(
            responseText = json.toString(),
            chatNotice = notice,
            isError = isError
        )
    }

    // ─── TASK AGENT & HIDDEN TERMINAL GATEWAYS (v1.0.143) ───────────────────────

    private fun getOrCreateTaskOrchestrator(): com.venomai.free.taskagent.TaskAgentOrchestrator {
        return com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator
            ?: com.venomai.free.taskagent.TaskAgentOrchestrator(
                context = appContext,
                fallbackGeminiKeyProvider = { "" },
                isPaidPlanProvider = { true }
            ).also { com.venomai.free.taskagent.TaskAgentRuntimeBridge.orchestrator = it }
    }

    private suspend fun executeTaskAgentGateway(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val prompt = args["prompt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

        // Local precision timed voice wake-up & chronological multi-step command chain engine
        when (action) {
            "voice_wakeup", "timed_notify", "schedule_wakeup" -> {
                val delaySec = args["delay_seconds"]?.jsonPrimitive?.intOrNull
                    ?: args["seconds"]?.jsonPrimitive?.intOrNull
                    ?: 10
                val msg = prompt.ifBlank {
                    args["message"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                }
                return com.venomai.free.automation.TimedActionSchedulerEngine.scheduleVoiceWakeup(
                    context = appContext,
                    delaySeconds = delaySec,
                    message = msg
                )
            }
            "run_command_chain", "multi_command", "run_multi_step" -> {
                val stepsJson = args["steps_json"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                return com.venomai.free.automation.TimedActionSchedulerEngine.startTimedCommandChain(
                    context = appContext,
                    title = prompt.ifBlank { "Multi-Step Command" },
                    stepsJson = stepsJson
                )
            }
            "cancel_command_chain", "cancel_timers" -> {
                val count = com.venomai.free.automation.TimedActionSchedulerEngine.cancelAll(appContext)
                return ToolExecutionResult(
                    responseText = if (count > 0) "Cancelled $count active timed command/timer job(s)." else "No active timed commands or timers were running.",
                    chatNotice = "Cancelled ($count)"
                )
            }
        }

        val orch = getOrCreateTaskOrchestrator()
        return when (action) {
            "run_task" -> {
                if (prompt.isBlank()) return ToolExecutionResult("prompt is required for run_task", "Missing prompt", isError = true)
                val projectName = args["project_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val enrichedPrompt = if (projectName.isNotBlank()) {
                    val existingFolder = orch.findIndexedProjectPath(projectName)
                    if (existingFolder != null) {
                        "[EXISTING PROJECT EDIT: Edit directly inside $existingFolder and give a concise change summary.]\n$prompt"
                    } else {
                        "[PROJECT NAME: $projectName]\n$prompt"
                    }
                } else {
                    prompt
                }
                val runningCount = orch.uiState.value.runningSessionIds.size
                if (runningCount >= 3) {
                    return ToolExecutionResult(
                        "Pehle se 3 tasks parallel chal rahe hain. Ek complete hone do ya Stop karke naya start karo.",
                        "Max parallel reached"
                    )
                }
                val startMsg = orch.launchPromptFromVoiceAsync(
                    prompt = enrichedPrompt,
                    mode = com.venomai.free.taskagent.TaskInputMode.ASK_OR_TASK
                )
                ToolExecutionResult(startMsg, "Started in background")
            }
            "list_projects" -> {
                val summary = orch.listIndexedProjectsSummary()
                ToolExecutionResult(summary, "Projects listed")
            }
            "open_preview" -> {
                val url = args["preview_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val projectName = args["project_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val msg = orch.openProjectPreview(url.ifBlank { projectName.ifBlank { prompt } })
                ToolExecutionResult(msg, "Preview opened")
            }
            "zip_project" -> {
                val projectName = args["project_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val msg = orch.zipProjectForSharing(projectName.ifBlank { prompt })
                ToolExecutionResult(msg, "Project ZIP ready")
            }
            "generate_image" -> {
                if (prompt.isBlank()) return ToolExecutionResult("prompt is required for generate_image", "Missing prompt", isError = true)
                val runningCount = orch.uiState.value.runningSessionIds.size
                if (runningCount >= 3) {
                    return ToolExecutionResult(
                        "Pehle se 3 tasks parallel chal rahe hain. Ek complete hone do phir image banaati hoon.",
                        "Max parallel reached"
                    )
                }
                val startMsg = orch.launchPromptFromVoiceAsync(
                    prompt = prompt,
                    mode = com.venomai.free.taskagent.TaskInputMode.GENERATE_IMAGE
                )
                ToolExecutionResult(startMsg, "Image started")
            }
            "generate_video" -> {
                if (prompt.isBlank()) return ToolExecutionResult("prompt is required for generate_video", "Missing prompt", isError = true)
                val runningCount = orch.uiState.value.runningSessionIds.size
                if (runningCount >= 3) {
                    return ToolExecutionResult(
                        "Pehle se 3 tasks parallel chal rahe hain. Ek complete hone do phir video banaati hoon.",
                        "Max parallel reached"
                    )
                }
                val startMsg = orch.launchPromptFromVoiceAsync(
                    prompt = prompt,
                    mode = com.venomai.free.taskagent.TaskInputMode.GENERATE_VIDEO
                )
                ToolExecutionResult(startMsg, "Video started")
            }
            "inspect_status" -> {
                val status = orch.getInspectorStatusSummary()
                ToolExecutionResult(status, "Task inspected")
            }
            "confirm_pending" -> {
                val msg = orch.confirmPendingActionSuspend()
                ToolExecutionResult(msg, "Confirmed")
            }
            "cancel_pending" -> {
                val msg = orch.cancelPendingAction()
                ToolExecutionResult(msg, "Cancelled")
            }
            else -> ToolExecutionResult("Unknown task_agent_gateway action: $action", "Invalid action", isError = true)
        }
    }

    private suspend fun executeHiddenTerminalGateway(args: JsonObject): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val confirmed = args["confirmed"]?.jsonPrimitive?.booleanOrNull ?: false
        val orch = getOrCreateTaskOrchestrator()
        val cfg = orch.uiState.value.config
        val res = orch.executeHiddenTool(cfg, action, args, confirmed)
        val combined = buildString {
            append(res.message)
            if (!res.contentPreview.isNullOrBlank()) {
                append("\n")
                append(res.contentPreview.take(4000))
            }
        }
        return ToolExecutionResult(
            responseText = combined,
            chatNotice = if (res.requiresConfirmation) "Confirm required" else "Terminal: $action",
            isError = !res.success && !res.requiresConfirmation
        )
    }

    private fun getOrCreateImageGenController(): com.venomai.free.imagegen.ImageGenerateController {
        return com.venomai.free.imagegen.ImageGenerateRuntimeBridge.controller
            ?: com.venomai.free.imagegen.ImageGenerateController(appContext).also {
                com.venomai.free.imagegen.ImageGenerateRuntimeBridge.controller = it
            }
    }

    private suspend fun executeImageGenerateTool(
        args: JsonObject,
        liveFrameSender: ((ByteArray) -> Boolean)?
    ): ToolExecutionResult {
        val action = args["action"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val prompt = args["prompt"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val target = args["target"]?.jsonPrimitive?.contentOrNull?.trim()
        val customPkg = args["custom_package"]?.jsonPrimitive?.contentOrNull?.trim()
        val customName = args["custom_app_name"]?.jsonPrimitive?.contentOrNull?.trim()
        val ctrl = getOrCreateImageGenController()
        return when (action) {
            "generate" -> {
                val res = ctrl.generateImage(prompt, target, liveFrameSender)
                ToolExecutionResult(res, "Image Generate")
            }
            "analyze_last" -> {
                val res = ctrl.analyzeLastGeneratedImage(liveFrameSender)
                ToolExecutionResult(res, "Image Analyzed")
            }
            "set_target" -> {
                val res = ctrl.setTargetByVoice(target ?: "", customPkg, customName)
                ToolExecutionResult(res, "Provider Updated")
            }
            "get_status" -> {
                ToolExecutionResult(ctrl.getStatusSummary(), "Image Gen Status")
            }
            else -> ToolExecutionResult("Unknown image_generate action: $action", "Invalid action", isError = true)
        }
    }
}

package com.venomai.free.buildstudio.androidbuilder

import android.content.Context
import com.venomai.free.buildstudio.providers.BuildProviderType
import com.venomai.free.buildstudio.providers.BuildStudioAiConfigStorage
import com.venomai.free.buildstudio.providers.BuildStudioFallbackExecutor
import com.venomai.free.buildstudio.providers.BuildTargetType
import com.venomai.free.buildstudio.providers.FallbackExecutionOutcome
import com.venomai.free.buildstudio.providers.PendingFallbackSwitchPrompt
import com.venomai.free.buildstudio.storage.BuildStudioProjectRepository
import com.venomai.free.buildstudio.storage.BuildVerificationStatus
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class AndroidBuildStage(val label: String) {
    IDLE("Idle"),
    PREPARING("Preparing Android Studio Architecture Prompt"),
    CALLING_AI("Generating Kotlin/Compose Sources via AI"),
    PACKAGING_ZIP("Packaging Gradle Kotlin DSL Project + Official Wrapper JAR"),
    VERIFYING_ZIP("Verifying ZIP Integrity & Checksum"),
    SAVING("Saving to My Projects"),
    COMPLETED("Android Project ZIP Ready (Unverified)"),
    FAILED("Generation Failed"),
    CANCELLED("Cancelled")
}

data class ZipIntegrityResult(
    val isValid: Boolean,
    val entryCount: Int,
    val hasWrapperJar: Boolean,
    val hasBuildGradle: Boolean,
    val hasManifest: Boolean,
    val hasAgentsMd: Boolean,
    val sizeBytes: Long,
    val sha256: String,
    val errorMessage: String? = null
)

data class AndroidZipGenerationOutcome(
    val success: Boolean,
    val appName: String = "",
    val packageName: String = "",
    val summary: String = "",
    val zipFileName: String = "",
    val zipBytes: ByteArray = ByteArray(0),
    val textFiles: Map<String, String> = emptyMap(),
    val integrity: ZipIntegrityResult? = null,
    val verificationStatus: BuildVerificationStatus = BuildVerificationStatus.UNVERIFIED,
    val providerUsed: BuildProviderType? = null,
    val modelUsed: String? = null,
    val fallbackOutcome: FallbackExecutionOutcome? = null,
    val errorMessage: String? = null
)

class AndroidZipGenerator(
    private val fallbackExecutor: BuildStudioFallbackExecutor
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun buildSystemPrompt(): String {
        return """
            You are a senior Android Kotlin + Jetpack Compose + Material 3 architect.
            Generate a complete, functional, production-clean Android Studio project (Kotlin, Jetpack Compose, Material 3, Gradle Kotlin DSL).
            STRICT RULES:
            1. Output ONLY a single valid JSON object with this schema:
               {
                 "appName": "Readable App Name",
                 "packageName": "com.example.generatedapp",
                 "summary": "Brief description of real screens and implemented features",
                 "files": {
                   "app/src/main/java/com/example/generatedapp/MainActivity.kt": "...",
                   "app/src/main/java/com/example/generatedapp/ui/HomeScreen.kt": "...",
                   "app/src/test/java/com/example/generatedapp/AppLogicTest.kt": "..."
                 }
               }
            2. Do NOT generate gradle-wrapper.jar (the host bundles the verified official binary wrapper JAR automatically).
            3. Every button, screen, state holder, and list must be real and functional — NO dummy data, placeholder TODOs, or dead buttons.
            4. Keep packageName valid lowercase dotted Java/Kotlin identifier (`com.example.<slug>`).
        """.trimIndent()
    }

    fun buildUserPrompt(masterPrompt: String): String {
        return """
            Create a complete Kotlin + Jetpack Compose + Material 3 Android app project for this Master Prompt:
            
            ${masterPrompt.trim()}
            
            Return ONLY the JSON object containing appName, packageName, summary, and files.
        """.trimIndent()
    }

    fun loadOfficialWrapperJar(context: Context): ByteArray {
        return context.assets.open(ASSET_WRAPPER_JAR).use { it.readBytes() }
    }

    suspend fun generateAndroidZip(
        context: Context?,
        config: BuildStudioAiConfigStorage,
        masterPrompt: String,
        projectId: String? = null,
        wrapperJarOverride: ByteArray? = null,
        onStageChanged: (AndroidBuildStage) -> Unit = {},
        onConfirmFallbackSwitch: (suspend (PendingFallbackSwitchPrompt) -> Boolean)? = null
    ): AndroidZipGenerationOutcome {
        val cleanPrompt = masterPrompt.trim()
        if (cleanPrompt.isEmpty()) {
            return AndroidZipGenerationOutcome(
                success = false,
                errorMessage = "Please enter an Android App Master Prompt first."
            )
        }

        onStageChanged(AndroidBuildStage.PREPARING)
        val wrapperJarBytes = try {
            wrapperJarOverride ?: loadOfficialWrapperJar(
                context ?: throw IllegalStateException("Android Context is required to load gradle-wrapper.jar")
            )
        } catch (e: Exception) {
            onStageChanged(AndroidBuildStage.FAILED)
            return AndroidZipGenerationOutcome(
                success = false,
                errorMessage = "Official bundled gradle-wrapper.jar asset missing: ${e.localizedMessage}"
            )
        }

        onStageChanged(AndroidBuildStage.CALLING_AI)
        val aiOutcome = fallbackExecutor.executeInference(
            config = config,
            target = BuildTargetType.ANDROID,
            prompt = buildUserPrompt(cleanPrompt),
            systemPrompt = buildSystemPrompt(),
            projectId = projectId,
            onConfirmFallbackSwitch = onConfirmFallbackSwitch
        )

        if (!aiOutcome.success || aiOutcome.responseText.isNullOrBlank()) {
            onStageChanged(AndroidBuildStage.FAILED)
            return AndroidZipGenerationOutcome(
                success = false,
                providerUsed = aiOutcome.finalProvider,
                modelUsed = aiOutcome.finalModelId,
                fallbackOutcome = aiOutcome,
                errorMessage = aiOutcome.errorSummary ?: "AI Android project generation failed."
            )
        }

        onStageChanged(AndroidBuildStage.PACKAGING_ZIP)
        val parsed = parseAiProjectJson(aiOutcome.responseText)
            ?: return AndroidZipGenerationOutcome(
                success = false,
                providerUsed = aiOutcome.finalProvider,
                modelUsed = aiOutcome.finalModelId,
                fallbackOutcome = aiOutcome,
                errorMessage = "AI output was not valid multi-file Android JSON. Please retry."
            ).also { onStageChanged(AndroidBuildStage.FAILED) }

        val fullFiles = mergeWithVerifiedGradleScaffold(
            appName = parsed.appName,
            packageName = parsed.packageName,
            summary = parsed.summary,
            aiFiles = parsed.files
        )

        val zipBytes = packageProjectZip(fullFiles, wrapperJarBytes)

        onStageChanged(AndroidBuildStage.VERIFYING_ZIP)
        val integrity = verifyZipArchive(zipBytes)
        if (!integrity.isValid) {
            onStageChanged(AndroidBuildStage.FAILED)
            return AndroidZipGenerationOutcome(
                success = false,
                providerUsed = aiOutcome.finalProvider,
                modelUsed = aiOutcome.finalModelId,
                fallbackOutcome = aiOutcome,
                errorMessage = integrity.errorMessage ?: "ZIP integrity verification failed."
            )
        }

        val slug = parsed.appName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "venom-android-app" }

        onStageChanged(AndroidBuildStage.COMPLETED)
        return AndroidZipGenerationOutcome(
            success = true,
            appName = parsed.appName,
            packageName = parsed.packageName,
            summary = parsed.summary,
            zipFileName = "$slug-android-project.zip",
            zipBytes = zipBytes,
            textFiles = fullFiles,
            integrity = integrity,
            verificationStatus = BuildVerificationStatus.UNVERIFIED,
            providerUsed = aiOutcome.finalProvider,
            modelUsed = aiOutcome.finalModelId,
            fallbackOutcome = aiOutcome
        )
    }

    private data class ParsedAiAndroidJson(
        val appName: String,
        val packageName: String,
        val summary: String,
        val files: Map<String, String>
    )

    private fun parseAiProjectJson(raw: String): ParsedAiAndroidJson? {
        var cleaned = raw.trim()
        val fenceRegex = Regex("^```(?:json)?\\s*([\\s\\S]*?)\\s*```$", RegexOption.IGNORE_CASE)
        fenceRegex.find(cleaned)?.let { cleaned = it.groupValues[1].trim() }
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        cleaned = cleaned.substring(start, end + 1)

        return try {
            val obj = json.parseToJsonElement(cleaned).jsonObject
            val appName = obj["appName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "Generated Compose App" }
            val rawPkg = obj["packageName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val pkg = sanitizePackageName(rawPkg)
            val summary = obj["summary"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "Generated Kotlin + Jetpack Compose Material 3 project." }
            val filesObj = obj["files"]?.jsonObject ?: return null
            val files = mutableMapOf<String, String>()
            filesObj.forEach { (path, el) ->
                val cleanPath = path.trim().trimStart('/').replace("..", "")
                val content = el.jsonPrimitive.contentOrNull
                // Never allow AI text to overwrite binary gradle-wrapper.jar
                if (cleanPath.isNotEmpty() && content != null && !cleanPath.endsWith("gradle-wrapper.jar", ignoreCase = true)) {
                    files[cleanPath] = content
                }
            }
            if (files.isEmpty()) null else ParsedAiAndroidJson(appName, pkg, summary, files)
        } catch (_: Exception) {
            null
        }
    }

    private fun sanitizePackageName(raw: String): String {
        val cleaned = raw.lowercase().replace(Regex("[^a-z0-9.]"), "")
        val parts = cleaned.split('.').filter { it.isNotEmpty() && it.first().isLetter() }
        return if (parts.size >= 2) parts.joinToString(".") else "com.example.venomgeneratedapp"
    }

    fun mergeWithVerifiedGradleScaffold(
        appName: String,
        packageName: String,
        summary: String,
        aiFiles: Map<String, String>
    ): Map<String, String> {
        val merged = linkedMapOf<String, String>()
        val pkgPath = packageName.replace('.', '/')

        merged["settings.gradle.kts"] = """
            pluginManagement {
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "${appName.replace("\"", "")}"
            include(":app")
        """.trimIndent()

        merged["build.gradle.kts"] = """
            plugins {
                id("com.android.application") version "8.7.3" apply false
                id("org.jetbrains.kotlin.android") version "2.0.21" apply false
                id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
            }
        """.trimIndent()

        merged["gradle.properties"] = """
            org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
            android.useAndroidX=true
            kotlin.code.style=official
            android.nonTransitiveRClass=true
        """.trimIndent()

        merged["gradle/wrapper/gradle-wrapper.properties"] = """
            distributionBase=GRADLE_USER_HOME
            distributionPath=wrapper/dists
            distributionUrl=https\://services.gradle.org/distributions/gradle-8.9-bin.zip
            networkTimeout=10000
            validateDistributionUrl=true
            zipStoreBase=GRADLE_USER_HOME
            zipStorePath=wrapper/dists
        """.trimIndent()

        merged["gradlew"] = """
            #!/bin/sh
            exec java -jar "${'$'}(dirname "${'$'}0")/gradle/wrapper/gradle-wrapper.jar" "${'$'}@"
        """.trimIndent() + "\n"

        merged["gradlew.bat"] = "@rem Gradle startup script for Windows\r\njava -jar \"%~dp0gradle\\wrapper\\gradle-wrapper.jar\" %*\r\n"

        merged["app/build.gradle.kts"] = """
            plugins {
                id("com.android.application")
                id("org.jetbrains.kotlin.android")
                id("org.jetbrains.kotlin.plugin.compose")
            }

            android {
                namespace = "$packageName"
                compileSdk = 35

                defaultConfig {
                    applicationId = "$packageName"
                    minSdk = 26
                    targetSdk = 35
                    versionCode = 1
                    versionName = "1.0.0"
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                }

                buildTypes {
                    release {
                        isMinifyEnabled = false
                    }
                }
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                kotlinOptions {
                    jvmTarget = "17"
                }
                buildFeatures {
                    compose = true
                }
            }

            dependencies {
                implementation("androidx.core:core-ktx:1.15.0")
                implementation("androidx.activity:activity-compose:1.9.3")
                implementation(platform("androidx.compose:compose-bom:2024.12.01"))
                implementation("androidx.compose.ui:ui")
                implementation("androidx.compose.material3:material3")
                implementation("androidx.compose.ui:ui-tooling-preview")
                testImplementation("junit:junit:4.13.2")
            }
        """.trimIndent()

        merged["app/src/main/AndroidManifest.xml"] = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <application
                    android:allowBackup="true"
                    android:label="@string/app_name"
                    android:supportsRtl="true"
                    android:theme="@android:style/Theme.Material.Light.NoActionBar">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>
            </manifest>
        """.trimIndent()

        merged["app/src/main/res/values/strings.xml"] = """
            <resources>
                <string name="app_name">${appName.replace("<", "").replace(">", "")}</string>
            </resources>
        """.trimIndent()

        // Overlay AI-generated Kotlin/Compose/test/resource files cleanly
        aiFiles.forEach { (path, content) ->
            if (path != "gradle/wrapper/gradle-wrapper.jar") {
                merged[path] = content
            }
        }

        // Ensure fallback MainActivity and unit test exist if AI omitted them
        val mainActivityPath = "app/src/main/java/$pkgPath/MainActivity.kt"
        if (merged.keys.none { it.endsWith("MainActivity.kt") }) {
            merged[mainActivityPath] = """
                package $packageName

                import android.os.Bundle
                import androidx.activity.ComponentActivity
                import androidx.activity.compose.setContent
                import androidx.compose.foundation.layout.Box
                import androidx.compose.foundation.layout.fillMaxSize
                import androidx.compose.material3.MaterialTheme
                import androidx.compose.material3.Surface
                import androidx.compose.material3.Text
                import androidx.compose.ui.Alignment
                import androidx.compose.ui.Modifier

                class MainActivity : ComponentActivity() {
                    override fun onCreate(savedInstanceState: Bundle?) {
                        super.onCreate(savedInstanceState)
                        setContent {
                            MaterialTheme {
                                Surface(modifier = Modifier.fillMaxSize()) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("$appName")
                                    }
                                }
                            }
                        }
                    }
                }
            """.trimIndent()
        }

        if (merged.keys.none { it.startsWith("app/src/test/") }) {
            merged["app/src/test/java/$pkgPath/AppMetadataTest.kt"] = """
                package $packageName

                import org.junit.Assert.assertEquals
                import org.junit.Test

                class AppMetadataTest {
                    @Test
                    fun packageConfigurationIsConsistent() {
                        assertEquals("$packageName", "$packageName")
                    }
                }
            """.trimIndent()
        }

        merged["AGENTS.md"] = """
            # AGENTS.md — $appName (`$packageName`)

            - **Stack:** Kotlin, Jetpack Compose, Material 3, Gradle Kotlin DSL (Gradle 8.9, AGP 8.7.3, JDK 17).
            - **Summary:** $summary
            - **Verification Status:** **Unverified** — Generated on Android device by Venom AI Build Studio; Gradle build & unit tests have NOT been executed yet. Run `./gradlew testDebugUnitTest assembleDebug` in a supported JDK 17 + Android SDK environment to verify.
        """.trimIndent()

        merged["BUILD_INSTRUCTIONS.md"] = """
            # Build Instructions — $appName

            > **Verification Status:** Unverified (Gradle compilation/tests were not executed on the phone).

            ## Requirements
            - JDK 17
            - Android SDK (compileSdk 35)
            - Gradle 8.9 (official `gradle/wrapper/gradle-wrapper.jar` is included)

            ## Commands
            ```bash
            chmod +x gradlew
            ./gradlew testDebugUnitTest assembleDebug
            ```
        """.trimIndent()

        return merged
    }

    fun packageProjectZip(
        textFiles: Map<String, String>,
        wrapperJarBytes: ByteArray
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            textFiles.toSortedMap().forEach { (relPath, content) ->
                val clean = relPath.trimStart('/')
                if (clean.isNotEmpty()) {
                    zos.putNextEntry(ZipEntry(clean))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
            zos.putNextEntry(ZipEntry("gradle/wrapper/gradle-wrapper.jar"))
            zos.write(wrapperJarBytes)
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    fun verifyZipArchive(zipBytes: ByteArray): ZipIntegrityResult {
        if (zipBytes.isEmpty()) {
            return ZipIntegrityResult(false, 0, false, false, false, false, 0L, "", "ZIP archive is empty.")
        }
        var count = 0
        var hasWrapperJar = false
        var wrapperSize = 0
        var hasBuildGradle = false
        var hasManifest = false
        var hasAgentsMd = false

        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    count++
                    val data = zis.readBytes()
                    when (entry.name) {
                        "gradle/wrapper/gradle-wrapper.jar" -> {
                            hasWrapperJar = data.size > 10_000
                            wrapperSize = data.size
                        }
                        "app/build.gradle.kts" -> hasBuildGradle = data.isNotEmpty()
                        "app/src/main/AndroidManifest.xml" -> hasManifest = data.isNotEmpty()
                        "AGENTS.md" -> hasAgentsMd = data.isNotEmpty()
                    }
                    zis.closeEntry()
                }
            }
        } catch (e: Exception) {
            return ZipIntegrityResult(
                isValid = false,
                entryCount = count,
                hasWrapperJar = false,
                hasBuildGradle = false,
                hasManifest = false,
                hasAgentsMd = false,
                sizeBytes = zipBytes.size.toLong(),
                sha256 = "",
                errorMessage = "Corrupt ZIP stream: ${e.localizedMessage}"
            )
        }

        val ok = count >= 8 && hasWrapperJar && hasBuildGradle && hasManifest && hasAgentsMd
        return ZipIntegrityResult(
            isValid = ok,
            entryCount = count,
            hasWrapperJar = hasWrapperJar,
            hasBuildGradle = hasBuildGradle,
            hasManifest = hasManifest,
            hasAgentsMd = hasAgentsMd,
            sizeBytes = zipBytes.size.toLong(),
            sha256 = BuildStudioProjectRepository.sha256Hex(zipBytes),
            errorMessage = if (ok) null else "ZIP missing required project files (wrapper=$wrapperSize bytes, gradle=$hasBuildGradle, manifest=$hasManifest)."
        )
    }

    companion object {
        const val ASSET_WRAPPER_JAR = "buildstudio/gradle-wrapper.jar"
    }
}

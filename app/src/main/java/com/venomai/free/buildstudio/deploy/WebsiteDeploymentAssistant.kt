package com.venomai.free.buildstudio.deploy

import com.venomai.free.buildstudio.storage.BuildStudioProject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

enum class HostingProviderOption(
    val id: String,
    val displayName: String,
    val officialDocsUrl: String
) {
    FIREBASE_HOSTING("firebase", "Firebase Hosting", "https://firebase.google.com/docs/hosting"),
    GITHUB_PAGES("github_pages", "GitHub Pages", "https://docs.github.com/pages"),
    NETLIFY("netlify", "Netlify", "https://docs.netlify.com"),
    CLOUDFLARE_PAGES("cloudflare_pages", "Cloudflare Pages", "https://developers.cloudflare.com/pages")
}

data class HostingQuotaInfo(
    val freeTierLimits: String,
    val paidRequirements: String
)

data class DeploymentGuideBundle(
    val provider: HostingProviderOption,
    val projectName: String,
    val detectedEntryFile: String,
    val quotaInfo: HostingQuotaInfo,
    val mobileSteps: List<String>,
    val desktopSteps: List<String>,
    val termuxFirebaseSteps: List<String>,
    val commonErrors: List<String>
)

data class LiveUrlVerificationResult(
    val isLive: Boolean,
    val httpCode: Int,
    val latencyMs: Long,
    val message: String
)

object WebsiteDeploymentAssistant {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun quotaInfoFor(provider: HostingProviderOption): HostingQuotaInfo {
        return when (provider) {
            HostingProviderOption.FIREBASE_HOSTING -> HostingQuotaInfo(
                freeTierLimits = "Spark Free Plan: 10 GB storage, 360 MB/day (~10 GB/month) data transfer, free SSL & *.web.app / *.firebaseapp.com domains.",
                paidRequirements = "Blaze (Pay-as-you-go) required if exceeding Spark transfer/storage quotas or when attaching Cloud Functions / SSR backends."
            )
            HostingProviderOption.GITHUB_PAGES -> HostingQuotaInfo(
                freeTierLimits = "Free for public repositories: 1 GB published site limit, 100 GB/month soft bandwidth limit, up to 10 builds/hour, free HTTPS.",
                paidRequirements = "GitHub Pro / Team / Enterprise required to publish GitHub Pages from private repositories."
            )
            HostingProviderOption.NETLIFY -> HostingQuotaInfo(
                freeTierLimits = "Starter Free: 100 GB/month bandwidth, 300 build minutes/month, instant static deploys & HTTPS.",
                paidRequirements = "Pro / Team plan required for higher bandwidth, team seats, or commercial SLA limits."
            )
            HostingProviderOption.CLOUDFLARE_PAGES -> HostingQuotaInfo(
                freeTierLimits = "Free tier: Unlimited static bandwidth, 500 builds/month, 25 MB max single file size, global CDN + HTTPS.",
                paidRequirements = "Paid Workers / Pages plan required for higher concurrent builds (>1) and >500 builds/month."
            )
        }
    }

    fun generateGuide(
        provider: HostingProviderOption,
        project: BuildStudioProject?,
        files: Map<String, String>
    ): DeploymentGuideBundle {
        val projectName = project?.name ?: "my-website"
        val slug = projectName.lowercase().replace(Regex("[^a-z0-9-]+"), "-").trim('-').ifBlank { "venom-site" }
        val hasIndexHtml = files.containsKey("index.html")
        val entryFile = if (hasIndexHtml) "index.html" else (files.keys.firstOrNull() ?: "index.html")
        val quota = quotaInfoFor(provider)

        val mobileSteps = when (provider) {
            HostingProviderOption.FIREBASE_HOSTING -> listOf(
                "1. Export '$entryFile' from Venom Build Studio into a folder (e.g. ~/websites/$slug/public/index.html) using Downloads or SAF.",
                "2. Follow the dedicated Mobile + Termux Firebase Hosting guide below to run firebase init hosting & firebase deploy.",
                "3. Copy your deployed https://<project-id>.web.app URL back into 'Save & Verify Live URL' below."
            )
            HostingProviderOption.GITHUB_PAGES -> listOf(
                "1. Export '$entryFile' via Downloads or SAF.",
                "2. Open GitHub Mobile / Chrome -> create public repo '$slug' -> Add file -> Upload '$entryFile' (ensure file is named index.html at root).",
                "3. Open Repo Settings -> Pages -> Source: Deploy from branch (main / root) -> Save.",
                "4. Wait ~1-2 mins, then paste https://<username>.github.io/$slug/ below and tap Verify Live URL."
            )
            HostingProviderOption.NETLIFY -> listOf(
                "1. Export your website folder containing '$entryFile' (must be named index.html) using Downloads or SAF.",
                "2. Open https://app.netlify.com/drop in Chrome (enable Desktop site if needed).",
                "3. Upload/select the exported folder/ZIP, copy the generated https://...netlify.app URL, and verify below."
            )
            HostingProviderOption.CLOUDFLARE_PAGES -> listOf(
                "1. Export '$entryFile' and push it to a GitHub repo or compress a folder containing index.html into a ZIP.",
                "2. Open Cloudflare Dashboard (dash.cloudflare.com) -> Workers & Pages -> Create -> Pages -> Direct Upload (or Connect Git).",
                "3. Upload your assets, copy the *.pages.dev URL, and verify live HTTP 200 status below."
            )
        }

        val desktopSteps = when (provider) {
            HostingProviderOption.FIREBASE_HOSTING -> listOf(
                "1. Install Node.js LTS & Firebase CLI: npm install -g firebase-tools",
                "2. Place '$entryFile' inside ./public/index.html inside folder '$slug'.",
                "3. Run: firebase login && firebase init hosting (choose public directory: public, single-page rewrite: No).",
                "4. Run: firebase deploy --only hosting",
                "5. Verify the printed Hosting URL opens cleanly with HTTP 200."
            )
            HostingProviderOption.GITHUB_PAGES -> listOf(
                "1. Create folder '$slug', place '$entryFile' at root as index.html.",
                "2. Run: git init && git add index.html && git commit -m 'Deploy $projectName'",
                "3. Push to GitHub main branch, then enable Settings -> Pages -> Branch: main / (root).",
                "4. Verify https://<username>.github.io/$slug/ returns HTTP 200."
            )
            HostingProviderOption.NETLIFY -> listOf(
                "1. Install Netlify CLI: npm install -g netlify-cli",
                "2. Place '$entryFile' in ./site/index.html and run: netlify login",
                "3. Run: netlify deploy --dir=./site --prod",
                "4. Verify the returned https://...netlify.app URL."
            )
            HostingProviderOption.CLOUDFLARE_PAGES -> listOf(
                "1. Install Wrangler CLI: npm install -g wrangler",
                "2. Place '$entryFile' in ./dist/index.html and run: wrangler login",
                "3. Run: wrangler pages project create $slug && wrangler pages deploy ./dist --project-name=$slug",
                "4. Verify the *.pages.dev URL."
            )
        }

        val termuxFirebaseSteps = listOf(
            "1. Account & Project Setup: Create a Firebase project at https://console.firebase.google.com (Spark Free plan, no card required).",
            "2. Termux Setup: Open Termux and update packages:\n   pkg update && pkg upgrade -y",
            "3. Install Node.js & Firebase CLI:\n   pkg install -y nodejs-lts\n   npm install -g firebase-tools\n   firebase --version",
            "4. Export Website: Export '$entryFile' from Venom Build Studio to Downloads/VenomBuildStudio/ and copy it:\n   mkdir -p ~/$slug/public\n   cp /sdcard/Download/VenomBuildStudio/*index.html ~/$slug/public/index.html\n   cd ~/$slug",
            "5. Login inside Termux (use --no-localhost):\n   firebase login --no-localhost",
            "6. Select Project:\n   firebase projects:list\n   firebase use --add",
            "7. Initialize Hosting & Website Directory:\n   firebase init hosting\n   (Public directory: public | Configure as single-page app: No | Overwrite index.html: No)",
            "8. Deploy Live:\n   firebase deploy --only hosting",
            "9. Verify Live URL: Open https://<project-id>.web.app and tap 'Verify Live URL' in Venom Build Studio.",
            "10. Update / Redeploy: Replace ~/$slug/public/index.html after AI edits and run:\n   firebase deploy --only hosting"
        )

        val commonErrors = listOf(
            "EACCES / permission denied on npm -g: Use Termux's native pkg install nodejs-lts (never sudo in Termux).",
            "firebase login localhost refused in Termux: Always pass --no-localhost (`firebase login --no-localhost`) and paste the auth code.",
            "Firebase Welcome page shows instead of your site: Ensure your file is saved at `public/index.html` and you answered `No` to 'Overwrite index.html?'.",
            "404 on Netlify / GitHub Pages: Entry file MUST be named `index.html` (all lowercase) at the root of the upload folder.",
            "Spark quota exceeded: Free Spark Hosting allows 360 MB/day transfer; upgrade to Blaze only if traffic exceeds daily limits."
        )

        return DeploymentGuideBundle(
            provider = provider,
            projectName = projectName,
            detectedEntryFile = entryFile,
            quotaInfo = quota,
            mobileSteps = mobileSteps,
            desktopSteps = desktopSteps,
            termuxFirebaseSteps = termuxFirebaseSteps,
            commonErrors = commonErrors
        )
    }

    suspend fun verifyLiveUrl(url: String): LiveUrlVerificationResult = withContext(Dispatchers.IO) {
        val clean = url.trim()
        if (!clean.startsWith("https://") && !clean.startsWith("http://")) {
            return@withContext LiveUrlVerificationResult(false, 0, 0L, "URL must start with https:// or http://")
        }
        val start = System.currentTimeMillis()
        try {
            val req = Request.Builder().url(clean).get().build()
            httpClient.newCall(req).execute().use { resp ->
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                if (resp.isSuccessful) {
                    LiveUrlVerificationResult(true, resp.code, latency, "Verified live (HTTP ${resp.code}, ${latency}ms)")
                } else {
                    LiveUrlVerificationResult(false, resp.code, latency, "Site returned HTTP ${resp.code} — not verified live.")
                }
            }
        } catch (e: Exception) {
            val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            LiveUrlVerificationResult(false, 0, latency, "Verification failed: ${e.localizedMessage ?: "Network unreachable"}")
        }
    }
}

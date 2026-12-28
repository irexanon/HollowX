package com.hollow.app.isolation.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.hollow.app.BuildConfig
import com.hollow.app.isolation.mount.MountManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class GithubReleaseInfo(
    val tagName: String,
    val cleanVersion: String,
    val releaseName: String,
    val releaseNotes: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val isUpdateAvailable: Boolean,
    val apkSha256Url: String = "",
    val expectedSha256: String = ""
)

enum class ChangelogIconKind {
    IDENTITY,
    REGION,
    LOCATION,
    SHIELD,
    LOCK,
    INFO
}

data class ChangelogHighlightItem(
    val title: String,
    val summary: String,
    val iconKind: ChangelogIconKind = ChangelogIconKind.INFO
)

data class GithubReleaseChangelog(
    val versionTag: String,
    val releaseTitle: String,
    val publishedAt: String,
    val highlights: List<ChangelogHighlightItem>,
    val isFromGithub: Boolean = true
)

sealed interface DynamicChangelogState {
    data class Ready(
        val changelog: GithubReleaseChangelog,
        val isSyncing: Boolean = false
    ) : DynamicChangelogState
}

sealed interface ReleaseUpdateState {
    data object Idle : ReleaseUpdateState
    data object Checking : ReleaseUpdateState
    data class Checked(val info: GithubReleaseInfo) : ReleaseUpdateState
    data class Downloading(val info: GithubReleaseInfo, val progressPercent: Int) : ReleaseUpdateState
    data class Installing(val info: GithubReleaseInfo) : ReleaseUpdateState
    data class Error(val message: String) : ReleaseUpdateState
}

object GithubReleaseUpdater {
    const val PUBLIC_REPO_OWNER = "iArshman"
    const val PUBLIC_REPO_NAME = "HollowX"
    const val PUBLIC_REPO_SLUG = "$PUBLIC_REPO_OWNER/$PUBLIC_REPO_NAME"
    const val PUBLIC_REPO_URL = "https://github.com/$PUBLIC_REPO_SLUG"
    const val PUBLIC_RELEASES_URL = "$PUBLIC_REPO_URL/releases"
    private const val LATEST_API_URL = "https://api.github.com/repos/$PUBLIC_REPO_SLUG/releases/latest"
    const val ACTIVE_CHANGELOG_REPO_SLUG = "irexanon/HollowX"
    private const val CHANGELOG_PREFS_NAME = "hollowx_changelog_cache"
    private const val KEY_CACHED_APP_VERSION = "cached_app_version"
    private const val KEY_CACHED_VERSION_TAG = "cached_version_tag"
    private const val KEY_CACHED_RELEASE_TITLE = "cached_release_title"
    private const val KEY_CACHED_PUBLISHED_AT = "cached_published_at"
    private const val KEY_CACHED_HIGHLIGHTS_JSON = "cached_highlights_json"
    private val MARKDOWN_LINK_REGEX = Regex("\\[([^\\]]+)\\]\\([^)]+\\)")

    private val SHA256_REGEX = Regex("\\b([0-9a-fA-F]{64})\\b")

    /**
     * Ordered HTTPS download mirror prefixes used ONLY as fallback if direct GitHub download
     * fails. Every downloaded APK is locally verified via SHA-256 checksum (when published)
     * AND strict signing-certificate self-match against the currently installed HollowX APK,
     * so an untrusted mirror can never substitute a tampered binary.
     */
    internal val DOWNLOAD_MIRROR_PREFIXES: List<String> = listOf(
        "https://ghfast.top/",
        "https://gh-proxy.com/"
    )

    internal fun buildDownloadCandidateUrls(directUrl: String): List<String> {
        val clean = directUrl.trim()
        if (clean.isBlank()) return emptyList()
        val parsed = runCatching { URL(clean) }.getOrNull() ?: return emptyList()
        if (!parsed.protocol.equals("https", ignoreCase = true)) return emptyList()
        val out = LinkedHashSet<String>()
        out.add(clean)
        val host = parsed.host.lowercase()
        if (host == "github.com" || host == "objects.githubusercontent.com") {
            for (prefix in DOWNLOAD_MIRROR_PREFIXES) {
                val mirrorUrl = prefix + clean
                val mp = runCatching { URL(mirrorUrl) }.getOrNull()
                if (mp != null && mp.protocol.equals("https", ignoreCase = true)) {
                    out.add(mirrorUrl)
                }
            }
        }
        return out.toList()
    }

    internal fun sha256BytesHex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    internal fun extractSignerSha256Digests(packageInfo: PackageInfo?): Set<String> {
        if (packageInfo == null) return emptySet()
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = packageInfo.signingInfo
            if (info != null) {
                if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            } else {
                packageInfo.signatures
            }
        } else {
            packageInfo.signatures
        }
        if (signatures.isNullOrEmpty()) return emptySet()
        return signatures.mapNotNull { sig ->
            runCatching { sha256BytesHex(sig.toByteArray()) }.getOrNull()
        }.toSet()
    }

    internal fun doSignerDigestsMatch(
        installedDigests: Set<String>,
        candidateDigests: Set<String>
    ): Boolean {
        if (installedDigests.isEmpty() || candidateDigests.isEmpty()) return false
        return installedDigests == candidateDigests
    }

    @Suppress("DEPRECATION")
    internal fun getInstalledSignerDigests(context: Context): Set<String> {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> pm.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                else -> pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
        return extractSignerSha256Digests(pkgInfo)
    }

    @Suppress("DEPRECATION")
    internal fun verifyApkSigningCertMatchesSelf(context: Context, apkFile: File): Boolean {
        val installedDigests = getInstalledSignerDigests(context)
        val pm = context.packageManager
        val archiveInfo = runCatching {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                else -> pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull()
        val candidateDigests = extractSignerSha256Digests(archiveInfo)
        return doSignerDigestsMatch(installedDigests, candidateDigests)
    }

    fun currentVersionName(): String = BuildConfig.VERSION_NAME

    fun upToDateFallback(): GithubReleaseInfo = GithubReleaseInfo(
        tagName = "v${BuildConfig.VERSION_NAME}",
        cleanVersion = normalizeVersion(BuildConfig.VERSION_NAME),
        releaseName = "HollowX v${BuildConfig.VERSION_NAME} — Phantom Core",
        releaseNotes = "",
        publishedAt = "",
        htmlUrl = PUBLIC_RELEASES_URL,
        apkDownloadUrl = "",
        apkFileName = "",
        apkSizeBytes = 0L,
        isUpdateAvailable = false
    )

    fun cleanPlainNotes(markdown: String): String {
        if (markdown.isBlank()) return ""
        return markdown
            .substringBefore("### Verification")
            .substringBefore("### Requirements")
            .lines()
            .map { line ->
                line.trim()
                    .replace(Regex("^#{1,6}\\s*"), "")
                    .replace("**", "")
                    .replace("`", "")
                    .replace(Regex("^[-*]\\s+"), "• ")
            }
            .filter { it.isNotBlank() && !it.startsWith("HollowX v", ignoreCase = true) }
            .take(5)
            .joinToString("\n")
    }

    internal fun sanitizeApkFileName(raw: String, fallbackTag: String): String {
        val base = File(raw.trim()).name
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .trim('.')
        val candidate = if (base.endsWith(".apk", ignoreCase = true) && base.length > 4) {
            base
        } else {
            val safeTag = fallbackTag.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "update" }
            "HollowX-$safeTag.apk"
        }
        return candidate.take(120)
    }

    internal fun parseSha256Text(raw: String, expectedFileName: String? = null): String? {
        if (raw.isBlank()) return null
        val cleanName = expectedFileName?.takeIf { it.isNotBlank() }
        if (cleanName != null) {
            for (line in raw.lineSequence()) {
                if (line.contains(cleanName, ignoreCase = true)) {
                    SHA256_REGEX.find(line)?.groupValues?.getOrNull(1)?.let { return it.lowercase() }
                }
            }
        }
        return SHA256_REGEX.find(raw)?.groupValues?.getOrNull(1)?.lowercase()
    }

    internal fun computeSha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(32 * 1024).use { input ->
            val buf = ByteArray(16 * 1024)
            var read: Int
            while (input.read(buf).also { read = it } != -1) {
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    internal fun parseReleaseJson(body: String, localVersion: String = BuildConfig.VERSION_NAME): GithubReleaseInfo {
        val json = JSONObject(body)
        val tagName = json.optString("tag_name", "").trim()
        if (tagName.isBlank()) {
            throw IllegalStateException("Release metadata is missing a version tag.")
        }
        val cleanRemote = normalizeVersion(tagName)
        val cleanLocal = normalizeVersion(localVersion)
        val releaseName = json.optString("name", "HollowX $tagName").ifBlank { "HollowX $tagName" }
        val rawBody = json.optString("body", "").trim()
        val releaseNotes = cleanPlainNotes(rawBody)
        val publishedAt = json.optString("published_at", "").take(10)
        val htmlUrl = json.optString("html_url", PUBLIC_RELEASES_URL).ifBlank { PUBLIC_RELEASES_URL }

        var apkUrl = ""
        var apkName = ""
        var apkSize = 0L
        var sha256Url = ""
        val assets = json.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                if (apkUrl.isEmpty() && name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url", "")
                    apkName = name
                    apkSize = asset.optLong("size", 0L)
                } else if (
                    sha256Url.isEmpty() &&
                    (name.endsWith(".sha256", ignoreCase = true) ||
                        name.endsWith(".sha256sum", ignoreCase = true) ||
                        name.equals("checksums.txt", ignoreCase = true) ||
                        name.equals("SHA256SUMS", ignoreCase = true))
                ) {
                    sha256Url = asset.optString("browser_download_url", "")
                }
            }
        }

        val sanitizedName = sanitizeApkFileName(apkName, tagName)
        val bodyExpectedSha = parseSha256Text(rawBody, sanitizedName).orEmpty()
        val isNewer = compareVersions(cleanRemote, cleanLocal) > 0
        return GithubReleaseInfo(
            tagName = tagName,
            cleanVersion = cleanRemote,
            releaseName = releaseName,
            releaseNotes = releaseNotes,
            publishedAt = publishedAt,
            htmlUrl = htmlUrl,
            apkDownloadUrl = apkUrl,
            apkFileName = sanitizedName,
            apkSizeBytes = apkSize,
            isUpdateAvailable = isNewer,
            apkSha256Url = sha256Url,
            expectedSha256 = bodyExpectedSha
        )
    }

    suspend fun checkLatestRelease(): Result<GithubReleaseInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(LATEST_API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "HollowX-Android/${BuildConfig.VERSION_NAME}")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    val reason = when (code) {
                        403, 429 -> "GitHub API rate limit exceeded (HTTP $code). Please try again later."
                        404 -> "No published GitHub releases found yet (HTTP 404)."
                        else -> "Update check failed with HTTP $code."
                    }
                    throw IllegalStateException(reason)
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                parseReleaseJson(body, BuildConfig.VERSION_NAME)
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun fetchSha256Sidecar(urlStr: String, fileName: String): String? {
        if (urlStr.isBlank()) return null
        val parsed = URL(urlStr)
        if (!parsed.protocol.equals("https", ignoreCase = true)) {
            throw SecurityException("Non-HTTPS checksum URL rejected")
        }
        val conn = (parsed.openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", "HollowX-Android/${BuildConfig.VERSION_NAME}")
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            parseSha256Text(text, fileName)
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        info: GithubReleaseInfo,
        onProgress: (Int) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val downloadUrl = info.apkDownloadUrl.trim()
            if (downloadUrl.isBlank()) {
                throw IllegalStateException("No APK asset attached to release ${info.tagName}")
            }
            val parsedUrl = URL(downloadUrl)
            if (!parsedUrl.protocol.equals("https", ignoreCase = true)) {
                throw SecurityException("Update URL must use HTTPS")
            }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeFileName = sanitizeApkFileName(info.apkFileName, info.tagName)
            val outFile = File(updatesDir, safeFileName)
            if (!outFile.canonicalPath.startsWith(updatesDir.canonicalPath + File.separator)) {
                throw SecurityException("Invalid update file path")
            }
            if (outFile.exists()) outFile.delete()

            val sidecarSha = if (info.apkSha256Url.isNotBlank()) {
                buildDownloadCandidateUrls(info.apkSha256Url).firstNotNullOfOrNull { cand ->
                    runCatching { fetchSha256Sidecar(cand, safeFileName) }.getOrNull()
                } ?: throw SecurityException("Release SHA-256 checksum asset could not be verified")
            } else {
                info.expectedSha256.takeIf { it.length == 64 }
            }

            val candidates = buildDownloadCandidateUrls(downloadUrl)
            var lastError: Throwable? = null
            var downloadedOk = false
            for (candidateUrl in candidates) {
                val candParsed = URL(candidateUrl)
                if (!candParsed.protocol.equals("https", ignoreCase = true)) continue
                if (outFile.exists()) outFile.delete()
                val conn = (candParsed.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 12_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "HollowX-Android/${BuildConfig.VERSION_NAME}")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        lastError = IllegalStateException("Download failed with HTTP $code")
                        continue
                    }
                    val totalBytes = conn.contentLengthLong.takeIf { it > 0 } ?: info.apkSizeBytes
                    conn.inputStream.use { input ->
                        FileOutputStream(outFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var downloaded = 0L
                            var read: Int
                            var lastReported = -1
                            while (input.read(buffer).also { read = it } != -1) {
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (totalBytes > 0) {
                                    val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    if (pct != lastReported) {
                                        lastReported = pct
                                        onProgress(pct)
                                    }
                                }
                            }
                            output.flush()
                        }
                    }
                    downloadedOk = true
                    break
                } catch (e: Throwable) {
                    lastError = e
                } finally {
                    conn.disconnect()
                }
            }
            if (!downloadedOk) {
                if (outFile.exists()) outFile.delete()
                throw (lastError ?: IllegalStateException("All update download mirrors failed"))
            }

            if (sidecarSha != null) {
                val actualSha = computeSha256Hex(outFile)
                if (!actualSha.equals(sidecarSha, ignoreCase = true)) {
                    outFile.delete()
                    throw SecurityException("APK SHA-256 mismatch — aborted installation")
                }
            }

            @Suppress("DEPRECATION")
            val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    outFile.absolutePath,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0L)
                )
            } else {
                context.packageManager.getPackageArchiveInfo(outFile.absolutePath, 0)
            }
            if (archiveInfo == null || archiveInfo.packageName != context.packageName) {
                outFile.delete()
                throw SecurityException("Downloaded APK package mismatch or corrupted archive")
            }
            if (!verifyApkSigningCertMatchesSelf(context, outFile)) {
                outFile.delete()
                throw SecurityException("APK signing certificate mismatch — installation blocked")
            }

            if (MountManager.isRootAvailable()) {
                val tmpRootApk = "/data/local/tmp/hollowx_update.apk"
                val qOut = ShellUtils.quoteSingle(outFile.absolutePath)
                val qTmp = ShellUtils.quoteSingle(tmpRootApk)
                val res = MountManager.runAsRoot(
                    "cp -f $qOut $qTmp && chmod 644 $qTmp && pm install -r $qTmp; rm -f $qTmp"
                )
                outFile.delete()
                if (res.exitCode == 0 && res.output.contains("Success", ignoreCase = true)) {
                    return@runCatching "Installed ${info.tagName} via Root Package Manager"
                }
            }

            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
            "Opened $safeFileName installer"
        }
    }

    internal fun inferChangelogIconKind(text: String): ChangelogIconKind {
        val lower = text.lowercase()
        return when {
            listOf("fingerprint", "identity", "imei", "meid", "imsi", "iccid", "android id", "serial", "hardware", "device model", "mac").any { it in lower } ->
                ChangelogIconKind.IDENTITY
            listOf("vpn", "proxy", "region", "carrier", "timezone", "locale", "xray", "dns", "network", "country").any { it in lower } ->
                ChangelogIconKind.REGION
            listOf("gps", "location", "map", "drift", "coordinate").any { it in lower } ->
                ChangelogIconKind.LOCATION
            listOf("pin", "lock", "security", "biometric", "guard", "checksum", "sha-256", "leak").any { it in lower } ->
                ChangelogIconKind.LOCK
            listOf("amoled", "theme", "ui", "stealth", "hide", "disguise", "banner", "dashboard", "shield", "settings", "onboarding", "cold-start", "motion").any { it in lower } ->
                ChangelogIconKind.SHIELD
            else -> ChangelogIconKind.INFO
        }
    }

    private fun defaultTitleForIcon(kind: ChangelogIconKind): String = when (kind) {
        ChangelogIconKind.IDENTITY -> "Identity & Hardware"
        ChangelogIconKind.REGION -> "Region & Network"
        ChangelogIconKind.LOCATION -> "Location & Map"
        ChangelogIconKind.LOCK -> "Security & Guard"
        ChangelogIconKind.SHIELD -> "Interface & Stealth"
        ChangelogIconKind.INFO -> "Release Highlight"
    }

    internal fun parseChangelogHighlights(markdown: String, maxItems: Int = 5): List<ChangelogHighlightItem> {
        if (markdown.isBlank()) return emptyList()
        val trimmedSection = markdown
            .substringBefore("### Requirements")
            .substringBefore("## Requirements")
            .substringBefore("### Verification")
            .substringBefore("## Verification")
            .substringBefore("### Installation")
            .substringBefore("**Full Changelog**")

        val items = mutableListOf<ChangelogHighlightItem>()
        var inCodeBlock = false
        for (rawLine in trimmedSection.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                inCodeBlock = !inCodeBlock
                continue
            }
            if (inCodeBlock || trimmed.isBlank()) continue
            if (trimmed.startsWith("#") || trimmed == "---" || trimmed == "***") continue
            if (trimmed.startsWith("Full Changelog", ignoreCase = true)) continue

            val strippedBullet = trimmed
                .replace(Regex("^[-*•]\\s+"), "")
                .replace(Regex("^\\d+[.)]\\s+"), "")
                .let { MARKDOWN_LINK_REGEX.replace(it, "$1") }
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .replace(Regex("\\s+"), " ")
                .trim()

            if (strippedBullet.length < 6) continue

            val colonIdx = strippedBullet.indexOf(':')
            val dashIdx = strippedBullet.indexOf(" — ").takeIf { it > 0 } ?: strippedBullet.indexOf(" - ")

            val (title, summary) = when {
                colonIdx in 3..58 &&
                    !strippedBullet.substring(0, colonIdx).contains("http", ignoreCase = true) &&
                    strippedBullet.substring(colonIdx + 1).trim().isNotEmpty() -> {
                    strippedBullet.substring(0, colonIdx).trim().trimEnd('-', ' ') to
                        strippedBullet.substring(colonIdx + 1).trim()
                }
                dashIdx in 3..58 && strippedBullet.substring(dashIdx + 3).trim().isNotEmpty() -> {
                    strippedBullet.substring(0, dashIdx).trim() to
                        strippedBullet.substring(dashIdx + 3).trim()
                }
                else -> {
                    val iconKind = inferChangelogIconKind(strippedBullet)
                    defaultTitleForIcon(iconKind) to strippedBullet
                }
            }

            if (title.isNotBlank() && summary.isNotBlank()) {
                val iconKind = inferChangelogIconKind("$title $summary")
                items += ChangelogHighlightItem(
                    title = title,
                    summary = summary,
                    iconKind = iconKind
                )
                if (items.size >= maxItems) break
            }
        }
        return items
    }

    internal fun extractReleaseSubtitle(releaseName: String, tagName: String): String {
        val cleanName = releaseName.trim()
        if (cleanName.isBlank()) return ""
        val separators = listOf(" — ", " - ", ": ")
        for (sep in separators) {
            val idx = cleanName.indexOf(sep)
            if (idx >= 0 && idx + sep.length < cleanName.length) {
                return cleanName.substring(idx + sep.length).trim()
            }
        }
        return cleanName
            .removePrefix("HollowX")
            .trim()
            .removePrefix(tagName)
            .trim()
    }

    internal fun parseReleaseChangelogFromArray(
        jsonArrayBody: String,
        localVersion: String = BuildConfig.VERSION_NAME
    ): GithubReleaseChangelog? {
        val array = runCatching { JSONArray(jsonArrayBody) }.getOrNull() ?: return null
        val cleanLocal = normalizeVersion(localVersion)

        data class Candidate(
            val tagName: String,
            val cleanVer: String,
            val releaseName: String,
            val publishedAt: String,
            val highlights: List<ChangelogHighlightItem>,
            val isPrerelease: Boolean
        )

        val candidates = mutableListOf<Candidate>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            val tag = obj.optString("tag_name", "").trim()
            if (tag.isBlank()) continue
            val body = obj.optString("body", "")
            val highlights = parseChangelogHighlights(body)
            if (highlights.isEmpty()) continue
            val relName = obj.optString("name", "HollowX $tag").ifBlank { "HollowX $tag" }
            val publishedAt = obj.optString("published_at", "").take(10)
            candidates += Candidate(
                tagName = tag,
                cleanVer = normalizeVersion(tag),
                releaseName = relName,
                publishedAt = publishedAt,
                highlights = highlights,
                isPrerelease = obj.optBoolean("prerelease", false)
            )
        }
        if (candidates.isEmpty()) return null

        val chosen = candidates.firstOrNull { it.cleanVer == cleanLocal }
            ?: candidates.firstOrNull { !it.isPrerelease }
            ?: candidates.first()

        return GithubReleaseChangelog(
            versionTag = if (chosen.tagName.startsWith("v", ignoreCase = true)) chosen.tagName else "v${chosen.tagName}",
            releaseTitle = extractReleaseSubtitle(chosen.releaseName, chosen.tagName),
            publishedAt = chosen.publishedAt,
            highlights = chosen.highlights,
            isFromGithub = true
        )
    }

    internal fun saveCachedChangelog(
        context: Context,
        changelog: GithubReleaseChangelog,
        localVersion: String = BuildConfig.VERSION_NAME
    ) {
        val arr = JSONArray()
        for (item in changelog.highlights) {
            arr.put(
                JSONObject()
                    .put("title", item.title)
                    .put("summary", item.summary)
                    .put("icon", item.iconKind.name)
            )
        }
        context.getSharedPreferences(CHANGELOG_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CACHED_APP_VERSION, normalizeVersion(localVersion))
            .putString(KEY_CACHED_VERSION_TAG, changelog.versionTag)
            .putString(KEY_CACHED_RELEASE_TITLE, changelog.releaseTitle)
            .putString(KEY_CACHED_PUBLISHED_AT, changelog.publishedAt)
            .putString(KEY_CACHED_HIGHLIGHTS_JSON, arr.toString())
            .apply()
    }

    fun loadCachedOrDefaultChangelog(
        context: Context,
        fallbackHighlights: List<ChangelogHighlightItem>,
        localVersion: String = BuildConfig.VERSION_NAME
    ): GithubReleaseChangelog {
        val prefs = context.getSharedPreferences(CHANGELOG_PREFS_NAME, Context.MODE_PRIVATE)
        val cachedForVer = prefs.getString(KEY_CACHED_APP_VERSION, "").orEmpty()
        val cleanLocal = normalizeVersion(localVersion)
        if (cachedForVer == cleanLocal) {
            val rawJson = prefs.getString(KEY_CACHED_HIGHLIGHTS_JSON, "").orEmpty()
            if (rawJson.isNotBlank()) {
                val parsed = runCatching {
                    val arr = JSONArray(rawJson)
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val title = obj.optString("title", "").trim()
                            val summary = obj.optString("summary", "").trim()
                            val iconName = obj.optString("icon", ChangelogIconKind.INFO.name)
                            val kind = ChangelogIconKind.entries.firstOrNull { it.name == iconName }
                                ?: ChangelogIconKind.INFO
                            if (title.isNotBlank() && summary.isNotBlank()) {
                                add(ChangelogHighlightItem(title = title, summary = summary, iconKind = kind))
                            }
                        }
                    }
                }.getOrDefault(emptyList())
                if (parsed.isNotEmpty()) {
                    val tag = prefs.getString(KEY_CACHED_VERSION_TAG, "v$cleanLocal").orEmpty()
                        .ifBlank { "v$cleanLocal" }
                    return GithubReleaseChangelog(
                        versionTag = tag,
                        releaseTitle = prefs.getString(KEY_CACHED_RELEASE_TITLE, "").orEmpty(),
                        publishedAt = prefs.getString(KEY_CACHED_PUBLISHED_AT, "").orEmpty(),
                        highlights = parsed,
                        isFromGithub = true
                    )
                }
            }
        }
        return GithubReleaseChangelog(
            versionTag = "v$cleanLocal",
            releaseTitle = "",
            publishedAt = "",
            highlights = fallbackHighlights,
            isFromGithub = false
        )
    }

    suspend fun fetchDynamicReleaseChangelog(
        context: Context,
        fallbackHighlights: List<ChangelogHighlightItem>,
        localVersion: String = BuildConfig.VERSION_NAME
    ): Result<GithubReleaseChangelog> = withContext(Dispatchers.IO) {
        runCatching {
            val repoSlugs = linkedSetOf(ACTIVE_CHANGELOG_REPO_SLUG, PUBLIC_REPO_SLUG)
            var lastError: Throwable? = null
            for (slug in repoSlugs) {
                val url = "https://api.github.com/repos/$slug/releases?per_page=8"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "HollowX-Android/${BuildConfig.VERSION_NAME}")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        lastError = IllegalStateException("GitHub releases returned HTTP $code")
                        continue
                    }
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val parsed = parseReleaseChangelogFromArray(body, localVersion)
                    if (parsed != null && parsed.highlights.isNotEmpty()) {
                        saveCachedChangelog(context, parsed, localVersion)
                        return@runCatching parsed
                    }
                } catch (e: Throwable) {
                    lastError = e
                } finally {
                    conn.disconnect()
                }
            }
            throw (lastError ?: IllegalStateException("No published GitHub release notes found"))
        }
    }

    private fun normalizeVersion(raw: String): String {
        return raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore("-")
            .trim()
    }

    private fun compareVersions(remote: String, local: String): Int {
        val rParts = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val lParts = local.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r != l) return r.compareTo(l)
        }
        return 0
    }
}

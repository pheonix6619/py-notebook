package com.pynb.app.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.pynb.app.domain.model.OtaReleaseInfo
import com.pynb.app.domain.model.OtaStatus
import com.pynb.app.domain.repository.OtaUpdateRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

@Singleton
class OtaUpdateRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notificationPublisher: OtaNotificationPublisher,
    private val updateScheduler: OtaUpdateScheduler,
) : OtaUpdateRepository {

    private val _status = MutableStateFlow<OtaStatus>(OtaStatus.Idle)
    override val status: StateFlow<OtaStatus> = _status.asStateFlow()
    private val checkMutex = Mutex()

    override fun getInstalledVersionName(): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return info.versionName ?: "1.0.0"
    }

    override fun syncBackgroundSchedule(enabled: Boolean) {
        updateScheduler.syncSchedule(enabled)
    }

    override fun canPostNotifications(): Boolean = notificationPublisher.canPostNotifications()

    override fun notifyUpdateAvailable(release: OtaReleaseInfo): Boolean =
        notificationPublisher.showUpdateAvailableNotification(release)

    override fun cancelUpdateNotification() {
        notificationPublisher.cancelUpdateNotification()
    }

    override suspend fun checkForUpdate(repoSlugOrManifestUrl: String): OtaStatus = withContext(Dispatchers.IO) {
        checkMutex.withLock {
            val existing = _status.value
            if (existing is OtaStatus.Downloading) {
                return@withLock existing
            }
            _status.update { current -> if (current is OtaStatus.Downloading) current else OtaStatus.Checking }
            val currentVersion = getInstalledVersionName()
            var conn: HttpURLConnection? = null
            try {
                val endpoint = resolveEndpoint(repoSlugOrManifestUrl)
                conn = openHttpsConnection(
                    urlString = endpoint,
                    connectTimeoutMs = 10_000,
                    readTimeoutMs = 15_000,
                    accept = "application/vnd.github+json",
                    userAgent = "py-nb-android/$currentVersion",
                )
                val code = conn.responseCode
                val resolved = if (code == 404) {
                    OtaStatus.UpToDate(currentVersion)
                } else if (code !in 200..299) {
                    OtaStatus.Error("Update check failed (HTTP $code)")
                } else {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val release = parseReleasePayload(body)
                    if (release == null) {
                        OtaStatus.Error("No valid HTTPS .apk asset found in latest release")
                    } else if (OtaVersionComparator.isNewer(release.versionName, currentVersion)) {
                        OtaStatus.UpdateAvailable(release)
                    } else {
                        OtaStatus.UpToDate(currentVersion)
                    }
                }
                if (resolved is OtaStatus.UpToDate) {
                    notificationPublisher.cancelUpdateNotification()
                }
                var finalStatus: OtaStatus = resolved
                _status.update { current ->
                    finalStatus = if (current is OtaStatus.Downloading) current else resolved
                    finalStatus
                }
                finalStatus
            } catch (cancel: CancellationException) {
                _status.update { state -> if (state is OtaStatus.Checking) OtaStatus.Idle else state }
                throw cancel
            } catch (err: Exception) {
                val error = OtaStatus.Error(err.message ?: "Unable to check for updates")
                var finalStatus: OtaStatus = error
                _status.update { current ->
                    finalStatus = if (current is OtaStatus.Downloading) current else error
                    finalStatus
                }
                finalStatus
            } finally {
                conn?.disconnect()
            }
        }
    }

    override fun downloadUpdate(release: OtaReleaseInfo): Flow<OtaStatus> = flow {
        val initial = OtaStatus.Downloading(0f, 0L, release.sizeBytes)
        var started = false
        _status.update { current ->
            if (current is OtaStatus.Downloading) {
                started = false
                current
            } else {
                started = true
                initial
            }
        }
        if (!started) return@flow
        emit(initial)
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val targetApk = File(updatesDir, "py-nb-update.apk")
        val tempApk = File(updatesDir, "py-nb-update.apk.tmp")

        var conn: HttpURLConnection? = null
        try {
            conn = openHttpsConnection(
                urlString = release.apkDownloadUrl,
                connectTimeoutMs = 15_000,
                readTimeoutMs = 30_000,
                accept = null,
                userAgent = "py-nb-android/${getInstalledVersionName()}",
            )
            val code = conn.responseCode
            if (code !in 200..299) {
                val error = OtaStatus.Error("Download failed (HTTP $code)")
                _status.update { error }
                emit(error)
                return@flow
            }
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: release.sizeBytes
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            var lastEmitBytes = 0L

            conn.inputStream.use { input ->
                tempApk.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        if (downloaded - lastEmitBytes >= 128 * 1024 || downloaded == total) {
                            lastEmitBytes = downloaded
                            val fraction = if (total > 0) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            val progress = OtaStatus.Downloading(fraction, downloaded, total)
                            _status.update { progress }
                            emit(progress)
                        }
                    }
                }
            }

            val computedSha = digest.digest().joinToString("") { "%02x".format(it) }
            val expected = release.expectedSha256?.lowercase()
            if (expected != null && computedSha != expected) {
                tempApk.delete()
                val error = OtaStatus.Error("APK SHA-256 verification failed")
                _status.update { error }
                emit(error)
                return@flow
            }

            if (!verifyApkSignatureMatchesInstalled(tempApk)) {
                tempApk.delete()
                val error = OtaStatus.Error("APK package or signing certificate verification failed")
                _status.update { error }
                emit(error)
                return@flow
            }

            if (targetApk.exists()) targetApk.delete()
            if (!tempApk.renameTo(targetApk)) {
                tempApk.copyTo(targetApk, overwrite = true)
                tempApk.delete()
            }
            val ready = OtaStatus.ReadyToInstall(targetApk.absolutePath)
            _status.update { ready }
            emit(ready)
        } catch (cancel: CancellationException) {
            tempApk.delete()
            _status.update { state ->
                if (state is OtaStatus.Downloading) OtaStatus.UpdateAvailable(release) else state
            }
            throw cancel
        } catch (err: Exception) {
            tempApk.delete()
            val error = OtaStatus.Error(err.message ?: "APK download failed")
            _status.update { error }
            emit(error)
        } finally {
            conn?.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    private fun openHttpsConnection(
        urlString: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        accept: String?,
        userAgent: String,
    ): HttpURLConnection {
        var currentUrl = urlString.trim()
        repeat(5) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) {
                throw SecurityException("Only HTTPS update URLs are allowed")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                if (accept != null) setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", userAgent)
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (location.isBlank()) {
                    throw IllegalStateException("Redirect missing Location header")
                }
                currentUrl = URL(parsed, location).toString()
                return@repeat
            }
            return conn
        }
        throw IllegalStateException("Too many redirects while fetching update")
    }

    @Suppress("DEPRECATION")
    private fun verifyApkSignatureMatchesInstalled(apkFile: File): Boolean {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val installedInfo = pm.getPackageInfo(context.packageName, flags)
        val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return false
        if (archiveInfo.packageName != context.packageName) return false

        val installedDigests = signingCertDigests(installedInfo)
        val archiveDigests = signingCertDigests(archiveInfo)
        if (installedDigests.isEmpty() || archiveDigests.isEmpty()) return false
        return installedDigests == archiveDigests
    }

    @Suppress("DEPRECATION")
    private fun signingCertDigests(info: PackageInfo): Set<String> {
        val rawSigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
        } else {
            info.signatures
        } ?: return emptySet()
        return rawSigs.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun resolveEndpoint(raw: String): String {
        val trimmed = raw.trim().ifBlank { "pheonix6619/py-notebook" }
        return if (trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true)) {
            if (!trimmed.startsWith("https://", ignoreCase = true)) {
                throw SecurityException("Update source URL must use HTTPS")
            }
            trimmed
        } else {
            "https://api.github.com/repos/$trimmed/releases/latest"
        }
    }

    private fun parseReleasePayload(rawJson: String): OtaReleaseInfo? {
        val root = JSONObject(rawJson)
        if (root.has("apk_url")) {
            val ver = root.optString("version").ifBlank { return null }
            val apkUrl = root.optString("apk_url").trim()
            if (!apkUrl.startsWith("https://", ignoreCase = true)) return null
            return OtaReleaseInfo(
                versionName = ver.removePrefix("v").removePrefix("V"),
                tagName = ver,
                releaseNotes = root.optString("notes", ""),
                apkDownloadUrl = apkUrl,
                sizeBytes = root.optLong("size_bytes", 0L),
                expectedSha256 = root.optString("sha256").ifBlank { null },
            )
        }
        val tagName = root.optString("tag_name").ifBlank { return null }
        val notes = root.optString("body", "")
        val assets = root.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val apkUrl = asset.optString("browser_download_url").trim()
            if (!apkUrl.startsWith("https://", ignoreCase = true)) continue
            val rawDigest = asset.optString("digest")
            val sha = rawDigest.removePrefix("sha256:").takeIf { it.length == 64 }
                ?: extractSha256FromNotes(notes)
            return OtaReleaseInfo(
                versionName = tagName.removePrefix("v").removePrefix("V"),
                tagName = tagName,
                releaseNotes = notes,
                apkDownloadUrl = apkUrl,
                sizeBytes = asset.optLong("size", 0L),
                expectedSha256 = sha,
            )
        }
        return null
    }

    private fun extractSha256FromNotes(notes: String): String? {
        val match = Regex("sha256[:\\s]+([0-9a-fA-F]{64})").find(notes)
        return match?.groupValues?.getOrNull(1)?.lowercase()
    }
}

object OtaVersionComparator {
    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remote = parseVersion(remoteVersion)
        val current = parseVersion(currentVersion)
        val maxLen = maxOf(remote.numbers.size, current.numbers.size)
        for (i in 0 until maxLen) {
            val r = remote.numbers.getOrElse(i) { 0 }
            val c = current.numbers.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        // Stable release (no pre-release suffix) ranks newer than pre-release of same core version.
        return when {
            remote.preRelease == null && current.preRelease != null -> true
            remote.preRelease != null && current.preRelease == null -> false
            remote.preRelease != null && current.preRelease != null -> remote.preRelease > current.preRelease
            else -> false
        }
    }

    private data class ParsedVersion(val numbers: List<Int>, val preRelease: String?)

    private fun parseVersion(version: String): ParsedVersion {
        val cleaned = version.trim().removePrefix("v").removePrefix("V")
        val core = cleaned.substringBefore('-')
        val pre = if (cleaned.contains('-')) cleaned.substringAfter('-').ifBlank { null } else null
        val nums = core.split('.').map { it.toIntOrNull() ?: 0 }
        return ParsedVersion(nums, pre)
    }
}

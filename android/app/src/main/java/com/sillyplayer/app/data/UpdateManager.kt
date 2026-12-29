package com.sillyplayer.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * v3.5 in-app updater, homelab-hosted (the owner chose homelab over GitHub
 * Dec 18). The app checks a small JSON manifest on the player domain —
 * the same nginx container that serves the web player — and downloads
 * the APK from next to it:
 *
 *   personal flavor: <player-origin>/updates/latest.json (homelab)
 *   public flavor: GitHub Releases latest/download/latest.json, or a
 *                  user-set update-server URL (Settings > Updates)
 *
 * Plain HTTPS GETs only: no credentials, no Subsonic auth params, nothing
 * about the user leaves the device. Before the system installer is ever
 * offered the file, the download must pass three checks — SHA-256 matches
 * the manifest, the APK's package name matches this app, and its signing
 * certificate matches the installed app's. Any mismatch is UPD-017 and
 * the file is deleted, never installed.
 *
 * Publish procedure for future versions: see README "Publishing an
 * update" (publish-update.sh does the whole thing).
 */

data class UpdateManifest(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val releaseNotes: String,
    /** Installed versions below this must update: banner can't be snoozed. 0 = never mandatory. */
    val minVersionCode: Int = 0
) {
    /** "1.0.0-v3.5" -> "v3.5"; anything else shown as-is. */
    val displayVersion: String get() = UpdateLogic.displayVersion(versionName)
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val manifest: UpdateManifest, val snoozed: Boolean = false) : UpdateState
    data class Downloading(
        val manifest: UpdateManifest,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateState
    data class Ready(val manifest: UpdateManifest) : UpdateState
    data class NeedsPermission(val manifest: UpdateManifest) : UpdateState
    data class Failed(val error: AppError, val manifest: UpdateManifest? = null) : UpdateState
}

/**
 * Pure update logic — no Android types, so the JVM harness can exercise
 * manifest parsing, version comparison, and hash verification against
 * the real compiled classes.
 */
object UpdateLogic {
    val MANIFEST_URL: String get() = AppConfig.defaultUpdateManifestUrl
    const val AUTO_CHECK_THROTTLE_MS = 6L * 60 * 60 * 1000      // launch check at most every 6h
    const val SNOOZE_MS = 24L * 60 * 60 * 1000                  // "Later" hides the banner for a day

    fun displayVersion(versionName: String): String {
        val idx = versionName.lastIndexOf("-v")
        return if (idx >= 0 && idx + 2 < versionName.length) {
            "v" + versionName.substring(idx + 2)
        } else {
            versionName
        }
    }

    /**
     * Parses and validates latest.json. Returns null on anything
     * malformed — a broken manifest must look like "no update", never
     * like an installable file. The APK URL may be a bare filename
     * (resolved next to the manifest) or an absolute URL, but either
     * way it must be HTTPS on the manifest's own host: the manifest
     * can never point the installer at some other server.
     */
    fun parseManifest(json: String, manifestUrl: String = MANIFEST_URL): UpdateManifest? {
        return runCatching {
            val root = JsonParser.parseString(json).asJsonObject
            val versionCode = root.get("versionCode")?.asInt ?: return null
            val versionName = root.get("versionName")?.asString?.trim().orEmpty()
            val apk = root.get("apk")?.asString?.trim().orEmpty()
            val sha256 = root.get("sha256")?.asString?.trim()?.lowercase().orEmpty()
            val sizeBytes = root.get("sizeBytes")?.asLong ?: 0L
            val notes = root.get("releaseNotes")?.asString?.trim().orEmpty()
            val minVersionCode = root.get("minVersionCode")?.asInt ?: 0
            if (versionCode <= 0 || versionName.isEmpty() || apk.isEmpty()) return null
            if (!Regex("[0-9a-f]{64}").matches(sha256)) return null
            if (sizeBytes < 0) return null

            val base = URI(manifestUrl)
            val resolved = base.resolve(apk)
            if (resolved.scheme != "https") return null
            if (!resolved.host.equals(base.host, ignoreCase = true)) return null
            if (!resolved.path.endsWith(".apk", ignoreCase = true)) return null

            UpdateManifest(
                versionCode = versionCode,
                versionName = versionName,
                apkUrl = resolved.toString(),
                sha256 = sha256,
                sizeBytes = sizeBytes,
                releaseNotes = notes,
                minVersionCode = minVersionCode
            )
        }.getOrNull()
    }

    fun isNewer(manifest: UpdateManifest, currentVersionCode: Int): Boolean =
        manifest.versionCode > currentVersionCode

    /** Mandatory when the installed build is older than the manifest's floor. */
    fun isMandatory(manifest: UpdateManifest, currentVersionCode: Int): Boolean =
        manifest.minVersionCode > 0 && currentVersionCode < manifest.minVersionCode

    fun shouldAutoCheck(lastCheckMs: Long, nowMs: Long): Boolean =
        lastCheckMs <= 0L || nowMs - lastCheckMs >= AUTO_CHECK_THROTTLE_MS

    fun isSnoozed(
        snoozedVersionCode: Int,
        snoozeUntilMs: Long,
        manifest: UpdateManifest,
        currentVersionCode: Int,
        nowMs: Long
    ): Boolean =
        !isMandatory(manifest, currentVersionCode) &&
            snoozedVersionCode == manifest.versionCode &&
            nowMs < snoozeUntilMs

    fun sha256Hex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(file: File): String = file.inputStream().use { sha256Hex(it) }

    fun verifyHash(file: File, expectedSha256: String): Boolean =
        runCatching { sha256Hex(file).equals(expectedSha256.trim(), ignoreCase = true) }
            .getOrDefault(false)

    /** Cert-digest sets (SHA-256 hex of each signing cert) must overlap. */
    fun signerMatches(installedDigests: Set<String>, apkDigests: Set<String>): Boolean =
        installedDigests.isNotEmpty() && apkDigests.isNotEmpty() &&
            installedDigests.intersect(apkDigests).isNotEmpty()
}

class UpdateManager(private val context: Context) {
    /** Manifest actually checked: a user-set update server wins in the
     *  public flavor; personal always uses its baked homelab manifest. */
    val manifestUrl: String
        get() {
            if (!AppConfig.publicVariant) return AppConfig.defaultUpdateManifestUrl
            val custom = context.getSharedPreferences("navidrome_settings", Context.MODE_PRIVATE)
                .getString("update_server_url", "")?.trim().orEmpty()
            return custom.takeIf { it.startsWith("https://") }
                ?: AppConfig.defaultUpdateManifestUrl
        }

    private val prefs = context.getSharedPreferences("navidrome_updates", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** Update dialog visibility — banner and Settings both open it. */
    private val _dialogOpen = MutableStateFlow(false)
    val dialogOpen: StateFlow<Boolean> = _dialogOpen.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    val currentVersionCode: Int
        get() = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode.toInt()
            } else {
                @Suppress("DEPRECATION") info.versionCode
            }
        }.getOrDefault(0)

    val currentVersionName: String
        get() = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "unknown"

    val currentDisplayVersion: String get() = UpdateLogic.displayVersion(currentVersionName)

    init {
        // Restore the last known available update so the banner survives
        // restarts without waiting for the next throttled check. If the
        // app was updated since, the cached manifest is no longer newer
        // and is dropped.
        val cached = prefs.getString(KEY_MANIFEST_JSON, null)
            ?.let { UpdateLogic.parseManifest(it, manifestUrl) }
        if (cached != null && UpdateLogic.isNewer(cached, currentVersionCode)) {
            _state.value = UpdateState.Available(cached, snoozed = isSnoozed(cached))
        }
    }

    fun openDialog() { _dialogOpen.value = true }
    fun closeDialog() { _dialogOpen.value = false }

    /**
     * Launch/resume check: throttled to once per 6 hours, completely
     * silent on failure (offline, homelab down, bad manifest) — an
     * update check must never nag or error-dialog over music.
     */
    fun checkAuto() {
        if (checkJob?.isActive == true || downloadJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!UpdateLogic.shouldAutoCheck(prefs.getLong(KEY_LAST_CHECK_MS, 0L), now)) return
        check(manual = false)
    }

    /** Settings > Check for updates: always runs, always reports. */
    fun checkManual() {
        if (downloadJob?.isActive == true) {
            openDialog()
            return
        }
        openDialog()
        check(manual = true)
    }

    /** Set when the user taps Check while a silent auto-check is already
     *  running: that in-flight check must report like a manual one
     *  instead of the tap no-opping into a false "up to date" dialog
     *  (Edwin, Dec 29: VPN/no-route auto-check + manual tap = Idle
     *  rendered as up-to-date, server never saw a request). */
    @Volatile private var manualRequested = false

    private fun check(manual: Boolean) {
        if (checkJob?.isActive == true) {
            if (manual) {
                manualRequested = true
                _state.value = UpdateState.Checking
            }
            return
        }
        val previous = _state.value
        if (manual) _state.value = UpdateState.Checking
        checkJob = scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val request = Request.Builder()
                        .url(manifestUrl)
                        .header("Cache-Control", "no-cache")
                        .build()
                    http.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IllegalStateException("HTTP ${response.code}")
                        }
                        val raw = response.body ?: throw IllegalStateException("Empty manifest")
                        if (raw.contentLength() > 256 * 1024) {
                            throw IllegalStateException("Manifest too large")
                        }
                        val body = raw.byteStream().use { input ->
                            val out = java.io.ByteArrayOutputStream()
                            val buf = ByteArray(8192)
                            while (true) {
                                val read = input.read(buf)
                                if (read < 0) break
                                out.write(buf, 0, read)
                                if (out.size() > 256 * 1024) {
                                    throw IllegalStateException("Manifest too large")
                                }
                            }
                            String(out.toByteArray(), Charsets.UTF_8)
                        }
                        val manifest = UpdateLogic.parseManifest(body, manifestUrl)
                            ?: throw IllegalStateException("Manifest did not parse")
                        body to manifest
                    }
                }
            }
            prefs.edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply()
            val reportManual = manual || manualRequested
            manualRequested = false
            result.onSuccess { (json, manifest) ->
                if (UpdateLogic.isNewer(manifest, currentVersionCode)) {
                    prefs.edit().putString(KEY_MANIFEST_JSON, json).apply()
                    // A download already in flight keeps its state; a
                    // fresh Available replaces anything else.
                    if (_state.value !is UpdateState.Downloading &&
                        _state.value !is UpdateState.Ready &&
                        _state.value !is UpdateState.NeedsPermission
                    ) {
                        _state.value = UpdateState.Available(manifest, snoozed = isSnoozed(manifest))
                    }
                } else {
                    prefs.edit().remove(KEY_MANIFEST_JSON).apply()
                    cleanupDownloads()
                    _state.value = UpdateState.UpToDate
                }
            }.onFailure { e ->
                if (reportManual) {
                    val error = AppError(
                        "UPD-015",
                        "Could not check for updates. Check your connection and try again.",
                        sanitizeForLog("${e.javaClass.simpleName}: ${e.message ?: ""}")
                    )
                    ErrorLog.log(error)
                    _state.value = UpdateState.Failed(error)
                } else {
                    // Silent: keep whatever we already knew.
                    _state.value = previous
                }
            }
        }
    }

    /** "Later": hide the banner for this version for a day. */
    fun snooze() {
        val available = _state.value as? UpdateState.Available ?: return
        if (UpdateLogic.isMandatory(available.manifest, currentVersionCode)) return
        prefs.edit()
            .putInt(KEY_SNOOZED_VERSION, available.manifest.versionCode)
            .putLong(KEY_SNOOZE_UNTIL_MS, System.currentTimeMillis() + UpdateLogic.SNOOZE_MS)
            .apply()
        _state.value = available.copy(snoozed = true)
        closeDialog()
    }

    private fun isSnoozed(manifest: UpdateManifest): Boolean = UpdateLogic.isSnoozed(
        snoozedVersionCode = prefs.getInt(KEY_SNOOZED_VERSION, -1),
        snoozeUntilMs = prefs.getLong(KEY_SNOOZE_UNTIL_MS, 0L),
        manifest = manifest,
        currentVersionCode = currentVersionCode,
        nowMs = System.currentTimeMillis()
    )

    private fun updateDir(): File = File(context.filesDir, "updates").apply { mkdirs() }

    private fun apkFile(manifest: UpdateManifest): File =
        File(updateDir(), "navidrome-player-v${manifest.versionCode}.apk")

    private fun cleanupDownloads() {
        runCatching { updateDir().listFiles()?.forEach { it.delete() } }
    }

    /**
     * Downloads the APK streamed to disk (head unit has 2 GB RAM — the
     * file never lives in memory), then verifies hash + package +
     * signer before moving to Ready. Progress is reported as a
     * fraction; unknown total falls back to the manifest size.
     */
    fun startDownload() {
        val manifest = when (val s = _state.value) {
            is UpdateState.Available -> s.manifest
            is UpdateState.Failed -> s.manifest ?: return
            else -> return
        }
        if (downloadJob?.isActive == true) return
        openDialog()
        _state.value = UpdateState.Downloading(manifest, 0f, 0L, manifest.sizeBytes)
        downloadJob = scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val target = apkFile(manifest)
                    val part = File(updateDir(), target.name + ".part")
                    val request = Request.Builder().url(manifest.apkUrl).build()
                    http.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw DownloadException("UPD-016", "HTTP ${response.code}")
                        }
                        val body = response.body
                            ?: throw DownloadException("UPD-016", "Empty response")
                        val total = when {
                            body.contentLength() > 0 -> body.contentLength()
                            manifest.sizeBytes > 0 -> manifest.sizeBytes
                            else -> 0L
                        }
                        var downloaded = 0L
                        var lastReportMs = 0L
                        val hardCap = maxOf(manifest.sizeBytes, 200L * 1024 * 1024)
                        if (total > hardCap) {
                            throw DownloadException("UPD-016", "Update is larger than the safety cap")
                        }
                        body.byteStream().use { input ->
                            part.outputStream().use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read < 0) break
                                    downloaded += read
                                    if (downloaded > hardCap) {
                                        throw DownloadException(
                                            "UPD-016", "Update is larger than the safety cap"
                                        )
                                    }
                                    output.write(buffer, 0, read)
                                    val nowMs = System.currentTimeMillis()
                                    if (nowMs - lastReportMs >= 200) {
                                        lastReportMs = nowMs
                                        val progress =
                                            if (total > 0) downloaded.toFloat() / total else 0f
                                        withContext(Dispatchers.Main) {
                                            _state.value = UpdateState.Downloading(
                                                manifest, progress.coerceIn(0f, 1f),
                                                downloaded, total
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (manifest.sizeBytes > 0 && downloaded != manifest.sizeBytes) {
                            part.delete()
                            throw DownloadException(
                                "UPD-017",
                                "Size mismatch: got $downloaded bytes, manifest says ${manifest.sizeBytes}"
                            )
                        }
                    }
                    if (!part.renameTo(target)) {
                        part.copyTo(target, overwrite = true)
                        part.delete()
                    }
                    verifyDownloadedApk(manifest, target)
                    target
                }
            }
            outcome.onSuccess {
                _state.value = UpdateState.Ready(manifest)
            }.onFailure { e ->
                if (e is kotlinx.coroutines.CancellationException) {
                    _state.value = UpdateState.Available(manifest, snoozed = isSnoozed(manifest))
                    return@onFailure
                }
                runCatching { apkFile(manifest).delete() }
                val (code, detail) = when (e) {
                    is DownloadException -> e.code to e.message
                    else -> "UPD-016" to sanitizeForLog(
                        "${e.javaClass.simpleName}: ${e.message ?: ""}"
                    )
                }
                val error = AppError(
                    code,
                    when (code) {
                        "UPD-017" ->
                            "The downloaded update did not pass its safety checks, so it was not installed. Try again."
                        else ->
                            "The update download failed. Check your connection and try again."
                    },
                    detail
                )
                ErrorLog.log(error)
                _state.value = UpdateState.Failed(error, manifest)
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    private class DownloadException(val code: String, message: String) : Exception(message)

    /**
     * The three gates before the installer ever sees the file:
     * SHA-256 vs manifest, package name vs this app, signing cert vs
     * the installed app. Throws DownloadException(UPD-017) on any miss.
     */
    private fun verifyDownloadedApk(manifest: UpdateManifest, file: File) {
        if (!UpdateLogic.verifyHash(file, manifest.sha256)) {
            file.delete()
            throw DownloadException("UPD-017", "SHA-256 mismatch for ${manifest.displayVersion}")
        }
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(
            file.absolutePath,
            PackageManager.GET_SIGNING_CERTIFICATES
        ) ?: run {
            file.delete()
            throw DownloadException("UPD-017", "Downloaded file is not a readable APK")
        }
        if (archive.packageName != context.packageName) {
            file.delete()
            throw DownloadException(
                "UPD-017",
                "Package mismatch: ${archive.packageName} != ${context.packageName}"
            )
        }
        val archiveVersion = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archive.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION") archive.versionCode
        }
        if (archiveVersion != manifest.versionCode) {
            file.delete()
            throw DownloadException(
                "UPD-017",
                "Version mismatch: APK is $archiveVersion, manifest says ${manifest.versionCode}"
            )
        }
        val installedDigests = signerDigests(context.packageName, archive = false)
        val apkDigests = signerDigests(file.absolutePath, archive = true)
        if (!UpdateLogic.signerMatches(installedDigests, apkDigests)) {
            file.delete()
            throw DownloadException("UPD-017", "Signing certificate does not match the installed app")
        }
    }

    /** SHA-256 hex digests of an APK's (or the installed app's) signing certs. */
    private fun signerDigests(target: String, archive: Boolean): Set<String> {
        val pm = context.packageManager
        val info = runCatching {
            if (archive) {
                pm.getPackageArchiveInfo(target, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(target, PackageManager.GET_SIGNING_CERTIFICATES)
            }
        }.getOrNull() ?: return emptySet()
        val certs: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            val signers = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            signers?.map { it.toByteArray() } ?: emptyList()
        } else {
            @Suppress("DEPRECATION")
            val legacy = runCatching {
                if (archive) {
                    pm.getPackageArchiveInfo(target, PackageManager.GET_SIGNATURES)
                } else {
                    pm.getPackageInfo(target, PackageManager.GET_SIGNATURES)
                }
            }.getOrNull()
            @Suppress("DEPRECATION")
            legacy?.signatures?.map { it.toByteArray() } ?: emptyList()
        }
        return certs.map { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            context.packageManager.canRequestPackageInstalls()

    /**
     * Hands the verified APK to the system installer. If this app
     * isn't allowed to install packages yet, moves to NeedsPermission
     * so the UI can explain and deep-link to the system toggle.
     * Cancelling the system installer is graceful: state stays Ready
     * and the user can tap Install again.
     */
    fun install() {
        val manifest = when (val s = _state.value) {
            is UpdateState.Ready -> s.manifest
            is UpdateState.NeedsPermission -> s.manifest
            else -> return
        }
        val file = apkFile(manifest)
        if (!file.exists()) {
            val error = AppError(
                "UPD-018",
                "The downloaded update is missing. Download it again.",
                "APK file not found for ${manifest.displayVersion}"
            )
            ErrorLog.log(error)
            _state.value = UpdateState.Failed(error, manifest)
            return
        }
        if (!canInstallPackages()) {
            _state.value = UpdateState.NeedsPermission(manifest)
            openDialog()
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure { e ->
            val error = AppError(
                "UPD-018",
                "Could not open the installer. Try again, or install the APK manually.",
                sanitizeForLog("${e.javaClass.simpleName}: ${e.message ?: ""}")
            )
            ErrorLog.log(error)
            _state.value = UpdateState.Failed(error, manifest)
        }
        // On success the system installer takes over; state stays Ready
        // so backing out of the installer lands on "Install" again.
    }

    /** Deep link to the per-app "install unknown apps" toggle. */
    fun openInstallPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Called when the UI resumes: permission may have just been granted. */
    fun onResumed() {
        if (_state.value is UpdateState.NeedsPermission && canInstallPackages()) {
            val manifest = (_state.value as UpdateState.NeedsPermission).manifest
            _state.value = UpdateState.Ready(manifest)
        }
    }

    private companion object {
        const val KEY_LAST_CHECK_MS = "last_check_ms"
        const val KEY_MANIFEST_JSON = "last_manifest_json"
        const val KEY_SNOOZED_VERSION = "snoozed_version"
        const val KEY_SNOOZE_UNTIL_MS = "snooze_until_ms"
    }
}

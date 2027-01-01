package com.sillyplayer.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import retrofit2.HttpException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Stable error codes for troubleshooting.
 * Every failure the user sees carries one of these codes plus a plain-language message.
 * The user can read the code to Muse and it maps to the exact failure area.
 *
 *   SRV-001  Server unreachable (connection refused / timeout / DNS)
 *   AUTH-002 Login failed (wrong username or password)
 *   NET-003  No network on the device
 *   PLAY-004 Stream / playback failed
 *   PLST-005 Playlist load / save failed
 *   ART-006  Artwork search failed
 *   AUTO-007 Android Auto connection issue
 *   SRV-008  Server returned an error (Subsonic error response)
 *   DL-009   Download failed
 *   CRASH-010 The app crashed (uncaught exception, recorded for Diagnostics)
 *   SYNC-011 Listen Together relay unreachable (socket failed / dropped)
 *   SYNC-012 Listen Together create/join refused by the relay
 *   SYNC-013 Listen Together session ended / rejoin refused
 *   SYNC-014 Listen Together protocol error (bad relay message)
 *   UPD-015  Update check failed (manifest unreachable / unparsable)
 *   UPD-016  Update download failed
 *   UPD-017  Update verification failed (hash / package / signer mismatch)
 *   UPD-018  Update install could not start
 *   SHRD-019 Shared playlists / covers / order / radio API failed
 *   RADIO-020 Free Radio station could not load or play
 *   LYR-021  Lyrics could not load (karaoke view)
 *   DUET-022 Duet Stats could not load / opt-out toggle failed
 *   SMART-023 Smart Radio could not build a station
 *   WID-024  Home-screen widget action could not run
 *   DL-001..DL-018  Add-music downloader (relay contract, see
 *             DOWNLOAD_API.md): DL-001 not configured, DL-002 bad
 *             input/link, DL-003 Soulseek unavailable, DL-004 below
 *             quality floor (confirm), DL-005 result expired,
 *             DL-006 YouTube unavailable, DL-007 download failed,
 *             DL-008 filing failed, DL-010 already in library
 *             (confirm), DL-011 not your job, DL-012 interrupted,
 *             DL-013 rate limited, DL-014 job not found, DL-015
 *             scan/playlist warning, DL-016 timeout, DL-018 queue full
 *   GEN-000  Unexpected error
 */
data class AppError(
    val code: String,
    val message: String,
    val detail: String? = null,
    val timestamp: Long = System.currentTimeMillis()
) {
    val timeText: String
        get() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestamp))

    /** Safe to copy/share: code, message, timestamp, and host only — never credentials. */
    fun copyText(serverHost: String? = null): String {
        val sb = StringBuilder()
        sb.append("Code: ").append(code).append('\n')
        sb.append("Message: ").append(message).append('\n')
        sb.append("Time: ").append(timeText)
        if (!serverHost.isNullOrBlank()) sb.append('\n').append("Server: ").append(serverHost)
        if (!detail.isNullOrBlank()) sb.append('\n').append("Detail: ").append(detail)
        return sb.toString()
    }
}

/** In-memory + persisted log of recent errors (max 50), shown in Settings > Diagnostics. */
object ErrorLog {
    private const val PREFS = "navidrome_error_log"
    private const val KEY = "errors_json"
    private const val MAX = 50
    private val gson = Gson()

    private val _entries = MutableStateFlow<List<AppError>>(emptyList())
    val entries: StateFlow<List<AppError>> = _entries.asStateFlow()

    private var prefs: android.content.SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val json = prefs!!.getString(KEY, "[]") ?: "[]"
        val list = runCatching {
            gson.fromJson<List<AppError>>(json, object : TypeToken<List<AppError>>() {}.type)
        }.getOrDefault(emptyList())
        _entries.value = list
    }

    fun log(error: AppError) {
        val list = (listOf(error) + _entries.value).distinctBy { it.code + it.message + it.timestamp }.take(MAX)
        _entries.value = list
        prefs?.edit()?.putString(KEY, gson.toJson(list))?.apply()
    }

    fun log(code: String, message: String, detail: String? = null) = log(AppError(code, message, detail))

    /**
     * Synchronous variant for the crash handler: the process is about to
     * die, so the async apply() in [log] might never reach disk. commit()
     * blocks until the entry is written.
     */
    fun logSync(error: AppError) {
        val list = (listOf(error) + _entries.value).distinctBy { it.code + it.message + it.timestamp }.take(MAX)
        _entries.value = list
        runCatching { prefs?.edit()?.putString(KEY, gson.toJson(list))?.commit() }
    }

    fun clear() {
        _entries.value = emptyList()
        prefs?.edit()?.remove(KEY)?.apply()
    }
}

fun isOnline(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val net = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(net) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

/** True on a metered connection (mobile data / metered hotspot). Used to
 *  keep downloads from quietly eating the data plan (v2.6). */
fun isMetered(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    return runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
}

/** Maps any failure to a stable (code, plain message) pair. */
fun mapError(context: Context, e: Throwable, defaultCode: String = "SRV-001"): AppError {
    return when (e) {
        is HttpException -> when (e.code()) {
            401, 403 -> AppError("AUTH-002", "Login failed — wrong username or password. Check your login in Settings > Server.")
            404 -> AppError("SRV-008", "Server answered but the requested item was not found (HTTP 404).")
            in 500..599 -> AppError("SRV-008", "The server had an internal error (HTTP ${e.code()}). Try again in a bit.")
            else -> AppError("SRV-008", "The server answered with an unexpected error (HTTP ${e.code()}).")
        }
        is UnknownHostException -> if (!isOnline(context)) {
            AppError("NET-003", "No network connection. Check Wi-Fi or mobile data and try again.")
        } else {
            AppError("SRV-001", "Could not reach the server — the address may be wrong or the server may be down.")
        }
        is ConnectException -> AppError("SRV-001", "Could not connect to the server. It may be down or the address may be wrong.")
        is SocketTimeoutException -> AppError("SRV-001", "The server took too long to respond. Check your connection and try again.")
        is java.io.IOException -> AppError("SRV-001", "Could not reach the server. Check your connection and try again.")
        else -> AppError(defaultCode, e.message ?: "Something went wrong. Try again.")
    }
}

/** Maps a Subsonic error payload to a code/message. */
fun mapSubsonicError(code: Int?, message: String?): AppError {
    return when (code) {
        40, 41 -> AppError("AUTH-002", "Login failed — wrong username or password. Check your login in Settings > Server.")
        50 -> AppError("AUTH-002", "Login failed — the server rejected these credentials.")
        70 -> AppError("SRV-008", "The server is busy. Try again in a bit.")
        else -> AppError("SRV-008", message ?: "The server returned an error.")
    }
}

/**
 * Strips anything credential-shaped out of free text (exception messages can
 * embed request URLs carrying the Subsonic u/t/s auth params). Used before
 * anything is written to the diagnostics log or shown in Copy details.
 */
fun sanitizeForLog(text: String): String {
    var out = text
    out = out.replace(Regex("""([?&])(u|t|s|c|v|f)=[^&\s]*"""), "$1$2=…")
    out = out.replace(Regex("""https?://[^\s]*\?[^\s]*"""), "[url]")
    return out
}

/**
 * Records uncaught exceptions in the Diagnostics log (CRASH-010) so a hard
 * crash leaves a code + details the owner can send, instead of the app just
 * vanishing with nothing to report (Dec 14: crashed while browsing Artists,
 * no error code). Recording only — the previous default handler still runs,
 * so crash behaviour (process death, system dialog) is unchanged.
 *
 * The detail carries the app version, thread name, exception type/message,
 * and the top stack frames (class.method(File.kt:line)) — sanitized, capped
 * in length, and never containing credentials or full URLs.
 */
fun installCrashLogger(context: Context) {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    val version = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "unknown"
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        runCatching {
            val frames = throwable.stackTrace.take(8).joinToString("\n") { f ->
                "  at ${f.className}.${f.methodName}(${f.fileName ?: "?"}:${f.lineNumber})"
            }
            val cause = throwable.cause?.let { c ->
                "\nCaused by: ${c.javaClass.name}: ${c.message ?: ""}"
            } ?: ""
            val detail = sanitizeForLog(
                "App v$version · thread ${thread.name}\n" +
                    "${throwable.javaClass.name}: ${throwable.message ?: ""}$cause\n$frames"
            ).take(1500)
            ErrorLog.logSync(
                AppError(
                    "CRASH-010",
                    "The app crashed. Copy these details and send them to Muse.",
                    detail
                )
            )
        }
        // Never swallow the crash: hand off to whatever was there before
        // (the system handler kills the process and shows the dialog).
        if (previous != null) {
            previous.uncaughtException(thread, throwable)
        } else {
            android.os.Process.killProcess(android.os.Process.myPid())
            kotlin.system.exitProcess(10)
        }
    }
}

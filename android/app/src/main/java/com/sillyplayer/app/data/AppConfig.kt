package com.sillyplayer.app.data

import com.sillyplayer.app.BuildConfig
import java.net.URI

/**
 * Build-variant configuration (personal vs public flavor, same codebase).
 *
 * The personal flavor bakes in the owner's own server/origin/names from
 * `local.properties` at build time — those values never live in source.
 * The public flavor ships blank defaults: the user types their own
 * Navidrome server, shared-playlist/Listen Together endpoints are derived
 * from that server's origin (the self-hosting docs put the web player,
 * relay and Navidrome behind one domain), and updates come from GitHub
 * Releases unless the user sets their own update-server URL in Settings.
 */
object AppConfig {
    val publicVariant: Boolean = BuildConfig.PUBLIC_VARIANT

    /** Display name baked into the personal build; empty in public. */
    val ownerName: String = BuildConfig.OWNER_NAME

    /** Partner display name baked into the personal build; empty in public. */
    val partnerName: String = BuildConfig.PARTNER_NAME

    /** Baked partner name in the personal build, generic wording in public. */
    val partnerLabel: String get() = partnerName.ifBlank { "your partner" }

    /** Prefilled Navidrome server (personal) or blank (public). */
    val defaultServerUrl: String = BuildConfig.DEFAULT_SERVER_URL

    /** Prefilled username (personal) or blank (public). */
    val defaultUsername: String = BuildConfig.DEFAULT_USERNAME

    /** Default update manifest: homelab (personal) or GitHub Releases (public). */
    val defaultUpdateManifestUrl: String = BuildConfig.UPDATE_MANIFEST_URL

    /**
     * Origin serving the web player + relay (`/shared/v1`, `/sync`,
     * `/updates`). Personal builds bake it in; public builds derive it
     * from the user's Navidrome server URL, so a self-hoster who puts
     * everything behind one domain needs no extra setting.
     */
    fun playerOrigin(serverUrl: String): String {
        val baked = BuildConfig.PLAYER_ORIGIN.trim().trimEnd('/')
        if (baked.isNotEmpty()) return baked
        return runCatching {
            val uri = URI(serverUrl.trim())
            if (uri.scheme.isNullOrBlank() || uri.host.isNullOrBlank()) ""
            else buildString {
                append(uri.scheme).append("://").append(uri.host)
                if (uri.port > 0) append(':').append(uri.port)
            }
        }.getOrDefault("")
    }

    fun sharedApiBase(serverUrl: String): String = playerOrigin(serverUrl) + "/shared/v1"

    /** wss://…/sync on the player origin (ws:// for plain-http origins). */
    fun syncRelayUrl(serverUrl: String): String {
        val origin = playerOrigin(serverUrl)
        return when {
            origin.startsWith("https://") -> "wss://" + origin.removePrefix("https://") + "/sync"
            origin.startsWith("http://") -> "ws://" + origin.removePrefix("http://") + "/sync"
            else -> ""
        }
    }
}

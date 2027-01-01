# Navidrome Player — Error Codes

Every failure the app shows carries a short stable code plus a plain-language
message, so the user can read the code to Muse and it maps to the exact
failure area. The error dialog has a **Copy details** action that copies the
code, message, timestamp, and server host only — never the password or full
credentials. Recent errors are listed in **Settings > Diagnostics**.

| Code | Area | Meaning | What to do |
|------|------|---------|------------|
| SRV-001 | Server | Server unreachable — connection refused, timed out, or DNS failed | Check the server is up and the address in Settings > Server is right |
| AUTH-002 | Login | Login failed — wrong username or password | Re-enter the username/password in Settings > Server |
| NET-003 | Network | No network on the device | Check Wi-Fi or mobile data |
| PLAY-004 | Playback | Stream / playback failed | Check connection, try another song; if it repeats, the file may be bad. Detail now carries the Media3 error name + code, the HTTP status when the cause chain has one, and the deepest cause type — e.g. `ERROR_CODE_IO_NETWORK_CONNECTION_FAILED (2004) · HTTP 502 · cause: InvalidResponseCodeException`. Never contains a URL or token. |
| PLST-005 | Playlists | Playlist load / save failed | Retry; if it persists, the playlist may have been changed on the server |
| ART-006 | Artwork | Artwork search failed or found nothing | Try "Add artwork" and pick an image from the device instead |
| AUTO-007 | Android Auto | Android Auto could not load a list or connect | Reconnect the phone to the car; check the app is up to date |
| SRV-008 | Server | Server returned an error (Subsonic error response) | See the message; usually a server-side problem |
| DL-009 | Downloads | A download failed (song, album, or playlist) | Check connection and retry the download |
| CRASH-010 | Crash | The app crashed (uncaught exception). Recorded automatically in Settings > Diagnostics with the exception type, top stack frames, app version, and time — sanitized, never credentials | Copy the details from Diagnostics and send them to Muse |
| SYNC-011 | Listen Together | Relay unreachable — the sync socket failed to connect or dropped and could not reconnect | Check connection; the lobby retries on its own, an in-session drop auto-reconnects and rejoins |
| SYNC-012 | Listen Together | Create/join refused by the relay (e.g. unknown or expired session code) | Check the code, or pick a live session from the lobby list |
| SYNC-013 | Listen Together | Session ended while disconnected, or rejoin was refused repeatedly (v3.8: a single refusal — e.g. relay rate limit — retries with backoff instead of ending the session) | Start or join a new session; local playback control is restored |
| SYNC-014 | Listen Together | Protocol error — an undecodable or unexpected relay message, a transient in-session relay error, or a failed state send (ignored/throttled; logged in Diagnostics; session stays up) | Usually harmless; if sync misbehaves, leave and rejoin |
| UPD-015 | Updates | Update check failed — manifest unreachable or unparsable (manual check only; launch check is silent) | Check connection; homelab may be down. Retry from Settings > Check for updates |
| UPD-016 | Updates | Update download failed | Check connection and tap Try again |
| UPD-017 | Updates | Downloaded update failed verification (SHA-256, package name, version, or signing cert mismatch) — file deleted, never installed | Retry; if it repeats, the published file/manifest on the homelab is wrong — tell Muse |
| UPD-018 | Updates | Installer could not be opened, or the downloaded APK went missing | Tap Install again, or re-download |
| SHRD-019 | Shared | Shared playlists / custom covers / playlist order / Free Radio list failed (shared backend unreachable or refused the request; the server's plain message is shown when it sent one) | Check connection; the rest of the app keeps working. Retry from Home or Library > Playlists |
| RADIO-020 | Radio | A Free Radio station could not load or play (offline, or the station stream is down) | Check connection and tap the station again, or try another station |
| LYR-021 | Lyrics | Karaoke lyrics could not load (server unreachable; "no lyrics for this song" is a normal empty state, not this code) | Check connection and tap Retry in the lyrics view |
| DUET-022 | Duet Stats | Duet Stats could not load, or the opt-in/out toggle failed (heartbeat/action reports are quiet and never show this) | Check connection and retry from Listen Together > Duet Stats |
| SMART-023 | Smart Radio | Smart Radio could not build a station (library unreachable and nothing downloaded) | Check connection, or download songs for offline stations |
| WID-024 | Widgets | A home-screen widget action could not run (not signed in / offline / nothing queued) | Open the app and check sign-in and connection |
| DL-001 | Add music | Downloader not configured on this server (self-host without the relay downloader) | Nothing to fix in the app; the server owner enables it on the relay. The rest of the app keeps working |
| DL-002 | Add music | Bad input or unsupported link | Paste a YouTube/Spotify/Apple track link, or search by song/artist |
| DL-003 | Add music | Soulseek (slskd) unreachable | Retry later; the YouTube fallback may still work |
| DL-004 | Add music | Result is below the quality floor (default 192 kbps) | Confirm in the dialog to download anyway, or pick a better result |
| DL-005 | Add music | Search result expired (30 min) | Search again |
| DL-006 | Add music | YouTube fallback unavailable/failed | Pick a Soulseek result instead |
| DL-007 | Add music | Soulseek peer failed/rejected the download (shown on the job) | Pick another result |
| DL-008 | Add music | Could not file the download into the library (job) | Check server disk/permissions |
| DL-010 | Add music | Already in the library | Confirm in the dialog to download another copy |
| DL-011 | Add music | Cancelling someone else's job | Only your own downloads can be cancelled |
| DL-012 | Add music | Job interrupted by a server restart (job) | Start it again |
| DL-013 | Add music | Rate limited | Wait a minute and retry |
| DL-014 | Add music | Job not found | Refresh the downloads list |
| DL-015 | Add music | Warning: scan/shared-playlist add pending or failed; song still downloaded | It should appear in the library shortly |
| DL-016 | Add music | Download timed out (30 min, job) | Pick another result |
| DL-018 | Add music | Download queue full (20 jobs) | Wait for some to finish |
| GEN-000 | General | Unexpected error | Copy the details and send them to Muse |

Notes:
- Codes are stable across versions; new codes get added here, never reused.
- The Diagnostics log keeps the last 50 errors on the device only.
- Copy details never includes the password, token, or full server URL —
  only the host (e.g. `music.example.com`).

## Incident log

### 2026-11-30 07:32 CST — PLAY-004 "Source error" (v1)
- Field report: playback worked earlier in the session ("enough for you" played
  0:20 → 1:01), then stopped; Copy details showed PLAY-004 with detail "Source error".
- Server verified healthy ~07:40 CST: the stream endpoint answers properly
  (GET /rest/stream.view with no auth → Subsonic "missing parameter: u", HTTP 200,
  Navidrome 0.64.2), so the server/proxy path was fine by then.
- Most likely cause: the same transient proxy failure that produced the Library
  502 at ~07:26 hit a stream request at 07:32. The v1 detail ("Source error") was
  the generic Media3 message and could not prove it — hence the v2 detail format.
- Session check (code inspection): player-style switches do NOT recreate the
  player, MediaSession, or MediaController — `setPlayerStyle` only writes a pref
  + a StateFlow; the session is built once in `MusicService.onCreate` around the
  app-scoped ExoPlayer. A dead session is ruled out.
- Token/salt check: `StableAuth` caches one salt per credential set; Subsonic
  token auth has no expiry, so a cached salt cannot go stale. The stream URL
  itself is well-formed (host + /rest/stream + id + u/t/s params).
- v2 hardening for this class of failure:
  1. PLAY-004 detail now includes Media3 error name/code + HTTP status + cause
     type (see row above).
  2. On any playback error the media cache entry for that song is evicted
     (`SimpleCache.removeResource`) — with stable v2 URLs the cache key is
     stable, so a bad cached response (e.g. Navidrome answering HTTP 200 with a
     Subsonic JSON error body, which CacheDataSource stores as "audio") would
     otherwise poison every later play of that song.
  3. One automatic retry (1.5 s delay) for IO errors only, after eviction.
  4. Stream requests are logged with host + path + song id only — never the
     u/t/s token params.

### 2026-12-14 01:45 CST — SRV-001 "The coroutine scope left the composition" (v2.2)
- Field report: Artists list blank (Library > Artists, tab row rendered,
  body empty), app closing after a while in the background, phone laggy with
  background playback, and a pasted error: SRV-001 / "The coroutine scope
  left the composition".
- Server verified up ~01:50 CST (ping.view HTTP 200 in 0.78s, Navidrome
  0.64.2) — app-side.
- Root causes (all fixed in v2.3): (1) every repository method caught
  `Exception` and mapped it to a code, so `CancellationException` from
  composition-scoped loads cancelled by tab switches surfaced as SRV-001
  with its raw message — cancellation is now rethrown everywhere and never
  reported; (2) the getArtists model didn't match the Subsonic shape
  (`artists.index[].artist[]`), so the Artists list always parsed empty;
  (3) background churn: Home recomposing on every 500 ms position tick via
  an unused state collect, backgrounded polling/animation, sequential
  per-album fetches in Discovery/Songs re-run per visit, oversized Coil
  memory cache, and no ExoPlayer wake mode.

### 2026-12-14 ~02:05 CST — hard crash browsing Artists, no error code (v2.3)
- Field report: Artists list renders now (v2.3 fix confirmed), but the app
  crashed while he was scrolling/browsing Artists and tapping into one-album
  artists, music playing. No error code — a hard crash or process kill, not a
  handled error, so Diagnostics had nothing.
- Prime suspects (code inspection; no device to reproduce on): (1) duplicate
  keys in lazy lists — keys were derived from nullable ids/names
  (`id ?: name ?: ""`) over a library full of one-album junk artists, and a
  duplicate key is an `IllegalArgumentException` hard crash while scrolling;
  (2) memory pressure — Coil's memory cache was a heap percentage (15% of the
  memory class is 75+ MB of bitmaps on a flagship), loader-wide crossfade
  kept two bitmaps alive per row, and cover decode size was only bounded by
  the server `size` param, which custom/downloaded art ignores.
- v2.4 hardening: every lazy-list key carries its index (collisions
  impossible) and getArtists dedupes by id; CoverImage decodes are hard-capped
  per call site (rows 200px, cards 400px, player 800px) whatever the art
  source; crossfade only for large player art; Coil memory cache capped at
  min(12% of memory class, 72 MB). And CRASH-010: an uncaught-exception
  handler now records the next crash in Diagnostics (synchronously, before
  the process dies) without changing crash behaviour.

### 2026-12-14 02:17 CST — CRASH-010 ForegroundServiceDidNotStartInTimeException (v2.4)
- Field report: crashed while listening to a song (Monitor style, 0:20
  into the track), then the identical crash twice more at 02:19:04 and
  02:19:48 — essentially every play action. CRASH-010 captured it exactly:
  `android.app.RemoteServiceException$ForegroundServiceDidNotStartInTimeException:
  Context.startForegroundService() did not then call
  Service.startForeground(): ... MusicService`.
- Root cause (verified against media3-session 1.4.1 bytecode):
  `ensureServiceRunning()` (v2.1) calls `startForegroundService()` on every
  playQueue/playSong/resume, obliging `startForeground()` within ~5 s.
  `MediaSessionService.onStartCommand` never promotes; Media3's
  `MediaNotificationManager` only re-promotes when a listened player event
  (timeline / playback state / playWhenReady / media metadata) drives its
  async notification chain to the startForeground branch — otherwise it
  updates via `notify()` or demotes. Play actions producing no such event
  after the start request (tap a queued song while already playing: seek +
  `play()` no-op, media-item transition is not a listened event; resume;
  cold start before the manager's internal controller connects) left the
  obligation unmet and Android killed the process ~5 s after the tap.
- v2.5 fix: `MusicService.onStartCommand` promotes synchronously under
  Media3's own notification id (1001) and channel (`default_channel_id`),
  then asks Media3 to refresh its full notification over the placeholder
  (or demote if nothing is playing — correct, and crash-free because the
  obligation was already met). If promotion is refused, the service stops
  itself to cancel the obligation instead of letting the deadline kill the
  process. Every start request is now satisfied by construction:
  first play, play while playing, resume, Auto/media-button, notification
  permission denied (startForeground still succeeds; the notification is
  just hidden from the shade).

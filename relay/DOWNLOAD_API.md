# Download API contract (`/shared/v1/download/*`)

Backend for the in-app music downloader: Soulseek search/download via
slskd, YouTube fallback via yt-dlp, filing into the Navidrome library,
optional add to a shared playlist. Implemented in `download-api.js`,
served by the relay process next to the shared-playlists/Duet API.

**Base URL:** same origin as the rest of `/shared/v1` —
`https://player.example.com/shared/v1/download/...`
(web player: same-origin; Android: call that URL directly, exactly
like shared playlists). No new proxy route is needed (`/shared/` is
already proxied to the relay).

**Auth:** identical to every `/shared/v1` endpoint. Send the Navidrome
username + Subsonic token/salt the client already holds:

```http
X-Navidrome-User: <username>
X-Navidrome-Token: <token>
X-Navidrome-Salt: <salt>
```

(`u`/`t`/`s` query params also work.) Missing/invalid login →
`401 {"error":{"code":"unauthorized","message":"..."}}`.
Cross-origin browser requests → `403 forbidden`. slskd credentials
never leave the server and appear in no response.

**Errors:** download-specific failures use DL codes:

```jsonc
{ "error": { "code": "DL-004", "name": "quality_below_floor", "message": "human text" } }
```

| Code | HTTP | Name | Meaning / UI handling |
|---|---|---|---|
| DL-001 | 503 | download_disabled | Not configured on this server. Hide/disable the feature (check `/status` first). |
| DL-002 | 400 | invalid_request | Bad input or unsupported link. Show message. |
| DL-003 | 502 | soulseek_unavailable | slskd unreachable/rejected. Retry later; YouTube fallback may still work. |
| DL-004 | 422 | quality_below_floor | Lossy file under the floor (default 192 kbps). Confirm with user, resend `allowLowQuality:true`. |
| DL-005 | 404 | result_expired | `resultId`/`searchId` older than 30 min. Search again. |
| DL-006 | 502 | youtube_unavailable | yt-dlp missing or YouTube lookup/download failed. |
| DL-007 | 502 | download_failed | Soulseek peer failed/rejected. Suggest another result. (Job error) |
| DL-008 | 500 | filing_failed | Could not file into the library. (Job error) |
| DL-009 | 422 | locked_file | Reserved; locked files are already excluded from results. |
| DL-010 | 409 | already_in_library | Duplicate. Response also carries `libraryMatches`. Confirm, resend `allowDuplicate:true`. |
| DL-011 | 403 | forbidden | Cancelling someone else's job. |
| DL-012 | 500 | interrupted | Job was active across a server restart. (Job error) |
| DL-013 | 429 | rate_limited | Slow down (limits below). |
| DL-014 | 404 | job_not_found | Unknown `jobId`. |
| DL-015 | — | scan_or_playlist_pending | Warning only, inside `job.warnings[]`; job still completed. |
| DL-016 | 504 | timeout | Download exceeded the job timeout (30 min). (Job error) |
| DL-018 | 429 | queue_full | 20 jobs already queued. |

**Rate limits (per user):** search 12/min, start 6/min, jobs 60/min,
cancel 30/min. Max 2 downloads run at once server-wide; the rest queue.

---

## `GET /download/status`

Call on opening the downloader screen; hide the feature when
`enabled` is false, hide the YouTube button when `youtube.enabled`
is false, etc. Also mirrored unauthenticated in
`GET /shared/v1/health` as `download`.

```jsonc
{ "enabled": true,
  "soulseek": { "configured": true, "connected": true },   // connected: null when unconfigured
  "youtube": { "enabled": true, "version": "2026.01.01" },
  "qualityFloorKbps": 192,
  "maxConcurrent": 2,
  "musicDirWritable": true,
  "activeJobs": 0, "queuedJobs": 0 }
```

## `POST /download/search`

Body: `{ "query": "Clairo Heaven" }` **or** `{ "link": "<url>" }`.
Links: YouTube / YouTube Music, Spotify track, Apple Music track.
Title/artist/album/cover are extracted via oEmbed / the iTunes
Lookup API (no scraping), then Soulseek is searched for
`"<artist> <title>"`. The request waits for the Soulseek search to
collect responses (up to ~30 s) — show a searching state. If
Soulseek is unconfigured, `results` is empty but `metadata` is still
returned so the UI can offer the YouTube fallback.

```jsonc
{ "searchId": "s_…",
  "query": "Clairo Heaven",              // effective Soulseek query
  "metadata": null,                       // or, for links:
  // { "source": "youtube|spotify|apple", "link": "…", "title": "…",
  //   "artist": "…", "album": "…", "durationSec": 122|null,
  //   "coverUrl": "https://…|null" }
  "alreadyInLibrary": false,              // any library match for this song
  "libraryMatches": [ { "id": "…", "title": "…", "artist": "…",
      "album": "…", "albumId": "…", "artistId": "…", "coverArt": "…",
      "duration": 122, "suffix": "flac", "bitRate": 900 } ],
  "libraryCheckAvailable": true,
  "youtubeAvailable": true,
  "qualityFloorKbps": 192,
  "soulseekState": "Completed",
  "stats": { "responses": 12, "files": 340, "lockedFiles": 5, "returned": 42 },
  "results": [ /* flat, FLAC/lossless first, then score desc, max 100 */ ],
  "groups": [ /* same results grouped by guessed song */ ] }
```

Result object:

```jsonc
{ "resultId": "r_…",              // pass to /start; valid 30 min
  "filename": "01 Heaven.flac",
  "directory": "Heaven - Single", // remote parent folder
  "remotePath": "@@abc\\Music\\Clairo\\Heaven - Single\\01 Heaven.flac",
  "username": "peer1",            // Soulseek peer
  "sizeBytes": 18234567,
  "format": "flac",               // flac|mp3|m4a|aac|ogg|opus|wav|aiff|alac|wma
  "lossless": true,
  "bitrateKbps": 900,             // null when unknown
  "bitDepth": 16, "sampleRate": 44100,   // null when unknown
  "durationSec": 122,             // null when unknown
  "hasFreeUploadSlot": true,
  "queueLength": 0,
  "uploadSpeedBps": 2097152,      // null when unknown
  "titleGuess": "Heaven", "artistGuess": "Clairo",
  "score": 87,                    // 0–100 likely-match
  "qualityOk": true,              // false = below floor; null = unknown bitrate
  "belowQualityFloor": false,
  "alreadyInLibrary": false }
```

Group object: `{ key, titleGuess, artistGuess, bestResultId,
alreadyInLibrary, results: [result, …] }` — use either the flat list
or groups for the picker. Locked files and non-audio files are
excluded (`stats.lockedFiles` counts them).

## `GET /download/search/:searchId`

Re-fetch results for a search (fresh `resultId`s) — e.g. a Refresh
button, or when the first response came back while Soulseek was
still collecting. Same response shape as `POST /search`.
Expired → DL-005.

## `POST /download/start`

Soulseek (from a search result):

```jsonc
{ "resultId": "r_…",
  "allowLowQuality": false,        // required true to accept < floor
  "allowDuplicate": false,         // required true if already in library
  "addToSharedPlaylistId": "sp_…", // optional; must exist
  "title": "…", "artist": "…", "album": "…" }  // optional tag overrides
```

YouTube fallback:

```jsonc
{ "source": "youtube",
  "query": "Clairo Heaven",        // …or "link": "<youtube url>"
  "addToSharedPlaylistId": "sp_…",
  "title": "…", "artist": "…", "album": "…" }
```

A Spotify/Apple `link` with `source:"youtube"` also works (metadata
is extracted, then YouTube is searched for that track).
Aliases `youtubeQuery` / `youtubeLink` are accepted.

Response `202 { "job": { … } }` (job shape below). The job queues
behind at most 2 concurrent downloads. On completion the track is
tagged (missing title/artist/album filled; square cover embedded
when available — YouTube thumbnail center-cropped), filed to
`Music/<Artist>/<Album>/<Title>.<ext>` (album defaults to the song
title for singles), Navidrome rescan is triggered, and the song is
added to the shared playlist with `addedBy` credit when requested.
Existing library files are never overwritten. Beets is never run on
single tracks (partial-album import would endanger existing tracks).

YouTube audio: native m4a when available; opus/webm is converted to
MP3 320 kbps so cover art embeds reliably.

## `GET /download/jobs`

Shared queue — everyone's jobs, newest first (max 100), so both
users see each other's downloads and who added them. Poll every
2–3 s while any job is `queued|downloading|filing|scanning` or
`playlistAdd:"pending"`.

```jsonc
{ "jobs": [ {
  "id": "job_…",
  "source": "soulseek",            // or "youtube"
  "status": "downloading",         // queued|downloading|filing|scanning|
                                   // completed|failed|cancelled
  "progress": { "percent": 42.5,   // null when unknown
                "bytesTransferred": 123, "totalBytes": 456,
                "speedBps": 789 },
  "title": "Heaven", "artist": "Clairo", "album": "Heaven",
  "filename": "01 Heaven.flac", "peerUsername": "peer1",
  "format": "flac", "bitrateKbps": 900,
  "addedBy": "alice",              // Navidrome username
  "createdAt": "ISO", "updatedAt": "ISO",
  "startedAt": "ISO|null", "completedAt": "ISO|null",
  "error": null,                   // or {code:"DL-007",name,message}
  "warnings": [],                  // [{code:"DL-015",name,message}]
  "alreadyInLibrary": false,
  "filedPath": "Clairo/Heaven/Heaven.flac",  // relative to Music; null until filed
  "librarySongId": "…|null",       // Navidrome song id once seen after scan
  "addToSharedPlaylistId": "sp_…|null",
  "playlistAdd": "none"            // none|pending|added|failed
} ] }
```

Job history persists across relay restarts (last 200); jobs active
across a restart are marked `failed` with DL-012.

## `POST /download/cancel`

Body `{ "jobId": "job_…" }` → `200 { "job": … }`. Own jobs only
(DL-011 otherwise). Queued jobs cancel immediately; active Soulseek
jobs stop within one poll cycle (≤3 s) and the transfer is removed
from slskd; YouTube jobs are killed. Cancelling a finished job is a
no-op returning the job.

---

## Server configuration (self-hosters)

Env on the relay (see `.env.example` / `docker-compose.yml`):
`SLSKD_URL`, `SLSKD_API_KEY` (server-side only), `MUSIC_HOST_DIR`,
`DOWNLOADS_HOST_DIR` (bind mounts; writable by container uid 1000),
`YTDLP_ENABLED`, `DOWNLOAD_ENABLED`, `DOWNLOAD_MIN_BITRATE_KBPS`
(192), `DOWNLOAD_MAX_CONCURRENT` (2), optional
`NAVIDROME_ADMIN_USER/_TOKEN/_SALT` (only to trigger `startScan`;
without it the requesting user's token is used and Navidrome's
watcher/schedule is the fallback). Unconfigured → `enabled:false`
in `/status`, DL-001 from the other endpoints; the rest of the relay
is unaffected.

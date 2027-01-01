# Self-hosting Silly Player

Silly Player has three pieces. The Android app works against any
Navidrome/Subsonic server on its own; the web player + relay add the
browser/PWA experience, Listen Together, shared playlists and radio.

```
                 ┌─────────────── one domain (recommended) ───────────────┐
  browser / PWA ─┤  /            web player (static, nginx)               │
  Android app  ──┤  /rest/…      → Navidrome (Subsonic API)              │
                 │  /shared/…    → relay (shared playlists/covers/radio) │
                 │  /sync        → relay (Listen Together WebSocket)     │
                 │  /updates/…   → optional: your own update server      │
                 └────────────────────────────────────────────────────────┘
```

Putting everything behind **one domain** is the configuration the
clients assume by default: the web player calls `/rest`, `/shared`
and `/sync` same-origin (no CORS), and the Android app derives the
shared-playlist/Listen Together origin from the server URL you type.
HTTPS is strongly recommended (PWA install, service worker, and
mixed-content rules all want it). Any reverse proxy works — the
examples below use plain nginx; Nginx Proxy Manager, Caddy, Traefik
etc. are equivalent.

## 1. Navidrome

Run [Navidrome](https://www.navidrome.org/) however you like and make
sure each listener has their own account. Note its URL, e.g.
`http://navidrome:4533` on your container network or
`http://192.168.1.10:4533` on your LAN.

## 2. Relay (Listen Together + shared playlists)

```bash
cd relay
cp .env.example .env        # set NAVIDROME_URL to your Navidrome
mkdir -p data && chown 1000:1000 data
docker compose up -d --build
curl http://localhost:8091/health
```

Env: `PORT` (8080 in-container), `DATA_DIR` (`/data`),
`NAVIDROME_URL` (where logins are verified), optional `GRACE_MS` /
`IDLE_MS`. Shared playlists, covers and per-user order persist in
`./data`. See `relay/README.md` for the protocol and API.

### Optional: Add music downloader

Off by default — the apps hide/disable it gracefully (DL-001) until
the relay is configured, and the rest of the relay is unaffected.
To enable Soulseek search/download into your library:

1. Run [slskd](https://github.com/slskd/slskd) and create a web API
   key in its config. (Put Soulseek traffic behind a VPN if that's
   your setup; the relay only talks to slskd's local API.)
2. In `relay/.env` set `SLSKD_URL` (e.g.
   `http://host.docker.internal:5030`), `SLSKD_API_KEY`
   (server-side only — never sent to clients),
   `MUSIC_HOST_DIR` (your Navidrome library root) and
   `DOWNLOADS_HOST_DIR` (slskd's completed-downloads folder).
   Both folders must be writable by uid 1000 (the container user),
   e.g. `chown` or POSIX ACLs.
3. `docker compose up -d --build` in `relay/`, then check
   `curl http://localhost:8091/shared/v1/health` — `download`
   should show `enabled: true` and Soulseek `connected: true`.

YouTube fallback uses yt-dlp + ffmpeg, already in the relay Docker
image; disable it with `YTDLP_ENABLED=false`. Lossy Soulseek files
under `DOWNLOAD_MIN_BITRATE_KBPS` (default 192) ask for confirmation
in the apps. Finished tracks are tagged, filed to
`Music/<Artist>/<Album>/` (existing files are never overwritten),
a Navidrome rescan is triggered (optional
`NAVIDROME_ADMIN_USER/_TOKEN/_SALT` if regular users can't scan),
and the song can be added to a shared playlist with who-added
credit. Full client contract: `relay/DOWNLOAD_API.md`.

## 3. Web player

```bash
python3 scripts/make-icons.py   # PWA icons (generated, not committed)
cd web/deploy
# edit nginx.conf: point /rest/ at your Navidrome, /shared/ at the relay
docker compose up -d
```

The compose file serves `web/` (as `www/`) on port 8090 — copy or
symlink the `web/` contents into `deploy/www/`, or adjust the volume.
Then put your reverse proxy in front:

| Path       | Goes to                              |
|------------|--------------------------------------|
| `/`        | web nginx container (:8090)          |
| `/rest/`   | Navidrome (or let web nginx proxy it, as in `deploy/nginx.conf`) |
| `/shared/` | relay (:8091)                        |
| `/sync`    | relay (:8091), WebSocket upgrade on  |
| `/updates/`| optional, see below                  |

`web/js/config.js` holds the public defaults (renamed themes, server
= this site's origin). To customize a deployment — original theme
names, a prefilled different server, a partner's name in shared-
playlist headings, a separate relay URL — overwrite `js/config.js`
in the **served copy only** with your own `window.PLAYER_CONFIG`
(the file documents the fields). Never commit personal values.

Bump the `?v=` asset strings in `index.html` and `CACHE` in `sw.js`
on each deploy so PWAs pick up the new shell.

## 4. Android app

Install the APK from GitHub Releases, or build it:

```bash
cd android
gradle :app:assemblePublicDebug      # quick test build
gradle :app:assemblePublicRelease    # signed if keystore.properties exists
```

Needs JDK 17, Android SDK 34, Gradle 8.7. Two flavors, one codebase:

- **public** (`com.sillyplayer.app`, "Silly Player"): blank server,
  renamed themes, updates from GitHub Releases or your own update
  server (Settings > Updates > Own update-server URL).
- **personal**: the original household build. Identity, prefilled
  server/names and its homelab update manifest come from
  `local.properties` (see `local.properties.example`) — that file is
  never committed, so a fresh clone builds it with placeholders.

Release signing: create `android/keystore.properties` (never commit
it) pointing at a keystore you keep outside the repo:

```properties
storeFile=/path/to/your-release.keystore
storePassword=…
keyAlias=…
keyPassword=…
```

Keep that keystore safe: Android only installs an update over an
existing app if the signing key matches.

In the app, type your Navidrome server URL (the one-domain URL above
if you want shared playlists/Listen Together) and log in.

## 5. Your own update server (optional)

The public app checks GitHub Releases by default. To serve updates
yourself, host two files over HTTPS and paste the manifest URL into
Settings > Updates > Own update-server URL:

```
https://example.com/updates/latest.json
https://example.com/updates/silly-player-v41.apk
```

`latest.json`:

```json
{
  "versionCode": 23,
  "versionName": "4.1.0",
  "apk": "silly-player-v41.apk",
  "sha256": "<sha-256 of the apk, hex>",
  "sizeBytes": 23833577,
  "releaseNotes": "What changed, in plain words.",
  "minVersionCode": 0
}
```

Rules the app enforces before installing anything: the APK URL must
be HTTPS on the **same host** as the manifest (a bare filename
resolves next to it), the download's SHA-256 must match, and the
APK's package + signing certificate must match the installed app.
`minVersionCode` above the installed version makes the update
mandatory (banner can't be snoozed); 0 = never mandatory. Serve
`/updates/` with `Cache-Control: no-cache` and a real 404 for
missing files (see `web/deploy/nginx.conf`).

Publishing a GitHub release instead: build `assemblePublicRelease`,
then create a release tagged `vX.Y.Z` with the APK and a matching
`latest.json` as assets. The app reads
`releases/latest/download/latest.json`, so asset names must stay
exactly `latest.json` and whatever filename the manifest names.

# Silly Player — Relay

Tiny Node service (only dependency: `ws`, plus image helpers) that
powers, for the Android + web players:

- **Listen Together** — synced group listening over WebSocket
  (`/sync`): live sessions list, join mid-song, shared control
  (anyone can skip/seek/queue), private code-only sessions, host
  rejoin grace. Only track ids/metadata cross the relay; each client
  streams from Navidrome itself.
- **Shared playlists / covers / order / radio** — HTTP API under
  `/shared/v1`: playlists two users both add to, custom covers,
  per-user playlist order + favorites, free-radio station list.
  Logins are verified against your Navidrome (`NAVIDROME_URL`) with
  Subsonic md5-token auth; passwords never reach the relay.
- **Add music downloader (optional)** — `/shared/v1/download/*`:
  Soulseek search/download via slskd (FLAC-first grouped results,
  duplicate check, 192 kbps lossy floor), YouTube fallback via
  yt-dlp (in the Docker image with ffmpeg), filing into
  `Music/<Artist>/<Album>/`, Navidrome rescan, optional
  shared-playlist add with who-added credit, DL-xxx error codes.
  Unconfigured = disabled gracefully (DL-001). Contract:
  `DOWNLOAD_API.md`; config: `.env.example` + root
  `docs/SELF_HOSTING.md` ("Optional: Add music downloader").

Run it (see root `docs/SELF_HOSTING.md`):

```bash
cp .env.example .env   # set NAVIDROME_URL
mkdir -p data && chown 1000:1000 data
docker compose up -d --build
curl http://localhost:8091/health
```

Env: `PORT`, `DATA_DIR`, `NAVIDROME_URL`, optional `GRACE_MS`,
`IDLE_MS`, downloader vars in `.env.example`. Tests:
`node test-shared.js`, `node test-playlists.js`,
`node test-duet.js`, `node test-download.js`,
`node test-client.js [ws://localhost:8091/sync]`.

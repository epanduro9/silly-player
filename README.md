# Silly Player

A silly little music player for your own [Navidrome](https://www.navidrome.org/)
server — Android app, web/PWA player, and a small relay for listening
together and shared playlists. Forty animated themes, because why not.

## The story

This app was **entirely made by AI** (Muse). The person who asked for it
is not an app creator — he just wanted a music player for himself and
his girlfriend: something cute, animated, and theirs, that plays music
from their home server, works in the car, and lets them listen to the
same song at the same time from different phones.

So Muse built it, feature by feature, bug by bug, screenshot by
screenshot. Then it seemed a shame to keep it private, so here it is:
the same player, with the personal bits taken out, for anyone with a
Navidrome server who wants a sillier way to listen to their music.

Take it, change anything, make it yours. That's the point.

## What's inside

- **`android/`** — native Android app (Kotlin + Jetpack Compose +
  Media3). Android Auto browsing, car/head-unit landscape layout,
  offline downloads, Moods, Discovery, lyrics, artwork search/add,
  Listen Together, shared playlists, free radio, sleep timer,
  Duet Stats, karaoke lyrics, Smart Radio, home-screen widgets,
  in-app updates.
- **`web/`** — web/PWA player with the same themes and features
  (the iPhone path: Add to Home Screen). Plain HTML/CSS/JS, no build
  step.
- **`relay/`** — tiny Node service behind the web player: Listen
  Together sync (WebSocket), shared playlists/covers/order, Duet
  Stats, the free-radio station list, and the optional Add music
  downloader (Soulseek via slskd + YouTube fallback via yt-dlp;
  off until you configure it — see docs/SELF_HOSTING.md). Verifies logins against your Navidrome;
  credentials never pass through it.

Highlights:

- **40 animated themes + 38 player styles**, all drawn in code —
  Tiny Bear, Blue Cat Pal, Camphor Forest, Lantern Bathhouse, Retro
  Time Monitor, Frutiger Aero, Vaporwave, and friends. Animated song
  bars and progress lines to match; scenes calm down when you pause.
- **Listen Together**: live sessions list, join mid-song in sync,
  anyone in the session can skip/seek/queue, private code-only mode.
- **Shared playlists** two people can both add to, with custom covers.
- **Moods** (Energetic, Calm, Night Drive…), Surprise me, more-like-this,
  artist shuffle, free radio stations.
- **Sleep timer** with fade-out and optional dimming, **Duet Stats**
  (per-pair listening-together totals with opt-out, no leaderboard),
  **karaoke lyrics**, **Smart Radio** (endless similar tracks from your
  own library, thumbs steer it), and Android **home-screen widgets**
  (now playing + a paging Moods/Smart Radio strip).
- **Add music** (optional, self-hosted): search Soulseek by
  name/artist or paste a YouTube/Spotify/Apple Music link, pick a
  result (FLAC first), and it downloads into your library with a
  YouTube fallback — needs the relay downloader configured
  (slskd + yt-dlp); without it the button calmly says so.
  Plus **Recently Added** songs on Home.
- **In-app updates** from GitHub Releases — or point the app at your
  own update server in Settings.
- **Error codes** (PLAY-004, SRV-001…) with a Diagnostics screen, so a
  failure tells you something instead of just dying.

## Get it

- **Android**: grab the APK from
  [GitHub Releases](https://github.com/epanduro9/silly-player/releases)
  and install it (you'll need to allow installs from your browser/files
  app once). The app then updates itself from GitHub Releases; you can
  switch it to your own update server under Settings > Updates.
- **Web**: self-host it next to your Navidrome — see
  [docs/SELF_HOSTING.md](docs/SELF_HOSTING.md). It takes one nginx
  container, the relay container, and a reverse proxy.
- **Build it yourself**: Android needs JDK 17, Android SDK 34 and
  Gradle 8.7 (`gradle :app:assemblePublicRelease` in `android/`).
  Release signing uses a `keystore.properties` you create locally —
  see SELF_HOSTING.md. There are two build flavors from one codebase:
  `public` (this) and `personal` (the original household build, with
  its own server/names/update feed baked in from a local, uncommitted
  config). Public theme names are a display-name map over the same
  theme ids, so settings survive renames.

## Latest changes

- **4.4.0** — Add music downloader (optional/self-hosted: Soulseek
  search via slskd, FLAC-first grouped results, duplicate +
  low-quality confirmations, YouTube fallback via yt-dlp, shared
  download queue, files into your library + optional shared-playlist
  add), Recently Added songs on Home, repeat-one fix (Next always
  escapes a looping song; a new queue clears repeat-one), all-40
  theme polish, artwork/Android Auto fixes. Web player v13.

- **4.3.0** — fix: theme seek-bar scenes could draw giant/oversized
  and cover the player (a playhead coordinate was passed where a
  scale unit belonged); scenes now stay sized to the screen. Web
  player scene-safety pass too (reduced-motion first frame, scene
  art positioning, landscape column spacing). Plus the 4.2
  update-check honesty fix.
- **4.1.0** — sleep timer, Duet Stats, karaoke lyrics, Smart Radio,
  home-screen widgets.

## Notes

- You need your own Navidrome (or other Subsonic-API) server and an
  account on it. Silly Player ships with no server and no music.
- Themes are original code-drawn scenes inspired by cute things; no
  copied artwork or logos.
- No tracking, no accounts with us, nothing phones home except your
  own server and (for updates) GitHub.

## License

MIT — see [LICENSE](LICENSE). Change anything.

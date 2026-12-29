# Silly Player — Web / PWA

Plain HTML/CSS/JS web player (no build step) with the Android app's
themes and features; Add to Home Screen on iPhone/Android for the
PWA. See `docs/SELF_HOSTING.md` at the repo root for deployment
(one domain: `/` web, `/rest/` Navidrome, `/shared/` + `/sync`
relay).

- `js/config.js` — deployment config (public defaults; overwrite in
  the served copy only for personal values).
- `js/themes.js` — 40 animated themes + 38 player styles, display-
  name map by variant.
- `js/app.js` — the player. `js/listen-sync.js` — Listen Together
  sync math. `sw.js` — app-shell cache (bump `CACHE` + `?v=` strings
  in `index.html` per deploy).
- `deploy/` — nginx + compose example.
- `tests/web-harness.js` — Node harness: `node tests/web-harness.js`.
- `icons/` — PWA icons are generated, not committed:
  `python3 ../scripts/make-icons.py` from the repo root.

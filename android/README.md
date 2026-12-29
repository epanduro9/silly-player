# Silly Player — Android

Native Android app (Kotlin + Jetpack Compose + Media3) for a
Navidrome/Subsonic server. See the repo root README and
`docs/SELF_HOSTING.md` for the full picture.

Build (JDK 17, Android SDK 34, Gradle 8.7):

```bash
gradle :app:assemblePublicDebug     # public flavor, debug signing
gradle :app:assemblePublicRelease   # signed via keystore.properties
gradle :app:assemblePersonalDebug   # household flavor (local.properties)
```

One codebase, two flavors (`app/build.gradle.kts`): **public**
(`com.sillyplayer.app`, blank server, renamed themes, GitHub
Releases updates or your own update server) and **personal** (own
application id/server/names/homelab updates from the uncommitted
`local.properties` — see `local.properties.example`). Theme renames
are a display-name map in `ui/Theme.kt` over stable enum ids.

Error codes are documented in `ERROR_CODES.md`; the app's
Diagnostics screen shows recent ones with details to copy.

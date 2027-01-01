import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Personal values (the owner's server, names, application id) live ONLY in
// local.properties, which is never committed/published. Without it the
// personal flavor builds with blank placeholders; the public flavor never
// reads it. See local.properties.example.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun local(key: String, fallback: String = ""): String =
    localProps.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() } ?: fallback
fun quoted(v: String) = "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// Public release signing: keystore.properties (never committed) points at a
// keystore kept outside the repo. Absent = release builds stay unsigned.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.sillyplayer.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sillyplayer.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 26
        versionName = "4.4.0"
    }

    // One codebase, two flavors:
    //  - personal: the owner's build — own application id, prefilled
    //    server/names, homelab update manifest, original theme names.
    //  - public: Silly Player — com.sillyplayer.app, blank server,
    //    renamed themes, GitHub Releases updates (or a user-set
    //    update-server URL in Settings).
    flavorDimensions += "variant"
    productFlavors {
        create("personal") {
            dimension = "variant"
            applicationId = local("personal.applicationId", "com.sillyplayer.app.personal")
            versionName = "1.0.0-v4.4"
            manifestPlaceholders["appLabel"] = "Navidrome Player"
            buildConfigField("boolean", "PUBLIC_VARIANT", "false")
            buildConfigField("String", "OWNER_NAME", quoted(local("personal.ownerName")))
            buildConfigField("String", "PARTNER_NAME", quoted(local("personal.partnerName")))
            buildConfigField("String", "DEFAULT_SERVER_URL", quoted(local("personal.serverUrl")))
            buildConfigField("String", "DEFAULT_USERNAME", quoted(local("personal.username")))
            buildConfigField("String", "PLAYER_ORIGIN", quoted(local("personal.playerOrigin")))
            buildConfigField("String", "UPDATE_MANIFEST_URL", quoted(local("personal.updateManifestUrl")))
        }
        create("public") {
            dimension = "variant"
            applicationId = "com.sillyplayer.app"
            manifestPlaceholders["appLabel"] = "Silly Player"
            buildConfigField("boolean", "PUBLIC_VARIANT", "true")
            buildConfigField("String", "OWNER_NAME", quoted(""))
            buildConfigField("String", "PARTNER_NAME", quoted(""))
            buildConfigField("String", "DEFAULT_SERVER_URL", quoted(""))
            buildConfigField("String", "DEFAULT_USERNAME", quoted(""))
            buildConfigField("String", "PLAYER_ORIGIN", quoted(""))
            buildConfigField(
                "String", "UPDATE_MANIFEST_URL",
                quoted("https://github.com/epanduro9/silly-player/releases/latest/download/latest.json")
            )
        }
    }

    signingConfigs {
        // Pin the debug signing key to a keystore in the project dir when
        // present (the owner's machine): the default debug keystore can be
        // wiped/regenerated, and a changed key forces an uninstall before
        // a new APK installs over the old one. The keystore file itself is
        // never committed/published; without it, Gradle's default debug
        // key is used.
        getByName("debug") {
            val pinned = file("../debug.keystore")
            if (pinned.exists()) {
                storeFile = pinned
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        create("publicRelease") {
            val store = keystoreProps.getProperty("storeFile")
            if (!store.isNullOrBlank()) {
                storeFile = file(store)
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (!keystoreProps.getProperty("storeFile").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("publicRelease")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = "2024.09.00"
    implementation(platform("androidx.compose:compose-bom:$composeBom"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("androidx.navigation:navigation-compose:2.7.0")

    // Media3 (ExoPlayer + MediaSession for Android Auto)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    // MediaStyle for the foreground placeholder notification (v2.5);
    // also the source of MediaSessionCompat.Token in Media3's public API.
    implementation("androidx.media:media:1.7.0")

    // Networking (Subsonic API)
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("com.google.code.gson:gson:2.11.0")

    // Image loading
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Encrypted storage for credentials
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Guava futures for MediaLibraryService callbacks
    implementation("com.google.guava:guava:33.3.1-android")

    testImplementation("junit:junit:4.13.2")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

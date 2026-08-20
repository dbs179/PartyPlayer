import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Spotify Client ID is read from (in order): -PSPOTIFY_CLIENT_ID, the
// SPOTIFY_CLIENT_ID gradle property (gradle.properties / ~/.gradle), or
// a local `spotify.properties` file in the project root. Never hard-coded.
val spotifyClientId: String = run {
    val fromProp = (project.findProperty("SPOTIFY_CLIENT_ID") as String?)?.takeIf { it.isNotBlank() }
    if (fromProp != null) return@run fromProp
    val f = rootProject.file("spotify.properties")
    if (f.exists()) {
        val p = Properties().apply { f.inputStream().use { load(it) } }
        (p.getProperty("SPOTIFY_CLIENT_ID") ?: "").trim()
    } else ""
}

android {
    namespace = "com.swinefeld.partyplayer"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.swinefeld.partyplayer"
        minSdk = 26
        targetSdk = 34
        versionCode = 10
        versionName = "1.2.4"

        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"$spotifyClientId\"")
        buildConfigField("String", "SPOTIFY_REDIRECT_URI", "\"com.swinefeld.partyplayer://callback\"")

        // AppAuth uses these to register the redirect intent-filter.
        manifestPlaceholders["appAuthRedirectScheme"] = "com.swinefeld.partyplayer"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    val composeBom = platform("androidx.compose:compose-bom:2024.09.02")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.0")

    // Networking + JSON
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.1")
    implementation("com.jakewharton.retrofit:retrofit2-kotlinx-serialization-converter:1.0.0")

    // OAuth (Authorization Code + PKCE) + encrypted token storage
    implementation("net.openid:appauth:0.11.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.browser:browser:1.8.0")

    // Image loading
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Spotify App Remote (local AAR placed in app/libs) + its required runtime dep
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.aar"))))
    implementation("com.google.code.gson:gson:2.11.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

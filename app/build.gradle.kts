plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val buildRunNumber = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1).coerceAtLeast(1)
val computedVersionCode = (System.getenv("APP_VERSION_CODE")?.toIntOrNull() ?: buildRunNumber).coerceAtLeast(1)
val computedVersionName = System.getenv("APP_VERSION_NAME")?.trim()?.takeIf { it.isNotBlank() }
    ?: "${buildRunNumber / 100}.${(buildRunNumber / 10) % 10}.${buildRunNumber % 10}"
val defaultUpdateRepo = System.getenv("GITHUB_REPOSITORY")?.trim().orEmpty()
val officialCertSha256 = System.getenv("OFFICIAL_CERT_SHA256")?.replace(":", "")?.trim()?.uppercase().orEmpty()
val reportWebhookUrl = System.getenv("REPORT_WEBHOOK_URL")?.trim().orEmpty()
val rawBuildChangelog = System.getenv("BUILD_CHANGELOG")?.trim().orEmpty().take(900)
val escapedBuildChangelog = rawBuildChangelog
    .replace("\\", "\\\\")
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "\\\"")
    .replace("'", "\\'")
    .replace("\r\n", "\n")
    .replace("\n", "\\n")

// Parse root app_defaults.txt so user-edited key=value defaults compile directly into BuildConfig
val appDefaultsMap: Map<String, String> = run {
    val file = rootProject.file("app_defaults.txt")
    val parsed = linkedMapOf<String, String>()
    if (file.exists()) {
        file.readLines(Charsets.UTF_8).forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx > 0) {
                val k = trimmed.substring(0, eqIdx).trim()
                val v = trimmed.substring(eqIdx + 1).trim()
                if (k.isNotEmpty()) parsed[k] = v
            }
        }
    }
    parsed
}

fun defaultString(key: String, fallback: String): String {
    val raw = appDefaultsMap[key]
    return if (raw != null && (raw.isNotEmpty() || fallback.isEmpty())) raw else fallback
}

fun defaultBool(key: String, fallback: Boolean): Boolean {
    return when (appDefaultsMap[key]?.lowercase()) {
        "true", "1", "yes", "on" -> true
        "false", "0", "no", "off" -> false
        else -> fallback
    }
}

fun defaultInt(key: String, fallback: Int): Int {
    return appDefaultsMap[key]?.toIntOrNull() ?: fallback
}

fun escapeKotlinString(value: String): String {
    return value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\r", "")
        .replace("\n", "\\n")
}

val defaultCustomThemesPacked = listOf(
    appDefaultsMap["customTheme0"].orEmpty(),
    appDefaultsMap["customTheme1"].orEmpty(),
    appDefaultsMap["customTheme2"].orEmpty(),
    appDefaultsMap["customTheme3"].orEmpty()
).joinToString(";;")

val releaseKeystorePath = System.getenv("RELEASE_KEYSTORE_PATH")
val releaseKeystorePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
val releaseKeyAlias = System.getenv("RELEASE_KEY_ALIAS")
val releaseKeyPassword = System.getenv("RELEASE_KEY_PASSWORD")
val hasCustomReleaseKeystore = !releaseKeystorePath.isNullOrBlank() &&
    file(releaseKeystorePath).exists() &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank()
val buildAllAbis = System.getenv("BUILD_ALL_ABIS")?.equals("true", ignoreCase = true) == true
val resolvedNdkVersion = System.getenv("ANDROID_NDK_VERSION")?.takeIf { it.isNotBlank() } ?: "26.3.11579264"
val resolvedCmakeVersion = System.getenv("ANDROID_CMAKE_VERSION")?.takeIf { it.isNotBlank() } ?: "3.22.1"

android {
    namespace = "com.lumenscan.app"
    compileSdk = 35
    ndkVersion = resolvedNdkVersion

    defaultConfig {
        applicationId = "shree.lumenscan"
        minSdk = 24
        targetSdk = 35
        versionCode = computedVersionCode
        versionName = computedVersionName
        resValue("string", "default_update_repo", defaultUpdateRepo)
        resValue("string", "official_cert_sha256", officialCertSha256)
        resValue("string", "report_webhook_url", reportWebhookUrl)
        resValue("string", "build_changelog", escapedBuildChangelog)

        buildConfigField("boolean", "DEFAULT_DARK_THEME", defaultBool("darkTheme", false).toString())
        buildConfigField("boolean", "DEFAULT_GRADIENT_THEMES", defaultBool("gradientThemesEnabled", true).toString())
        buildConfigField("String", "DEFAULT_GLOSS_THEME_STYLE", "\"${escapeKotlinString(defaultString("glossThemeStyle", "ROYAL_AMETHYST"))}\"")
        buildConfigField("int", "DEFAULT_ACTIVE_CUSTOM_THEME_SLOT", defaultInt("activeCustomThemeSlot", -1).toString())
        buildConfigField("String", "DEFAULT_CUSTOM_THEMES_PACKED", "\"${escapeKotlinString(defaultCustomThemesPacked)}\"")
        buildConfigField("String", "DEFAULT_FILTER_MODE", "\"${escapeKotlinString(defaultString("defaultFilter", "PRINTER"))}\"")
        buildConfigField("String", "DEFAULT_PDF_QUALITY", "\"${escapeKotlinString(defaultString("defaultQuality", "HIGH"))}\"")
        buildConfigField("boolean", "DEFAULT_FLATBED_DEWARP", defaultBool("flatbedDewarp", true).toString())
        buildConfigField("boolean", "DEFAULT_AUTO_DETECT_EDGES", defaultBool("autoDetectEdges", false).toString())
        buildConfigField("boolean", "DEFAULT_MAGNET_SNAP", defaultBool("magnetSnapEnabled", true).toString())
        buildConfigField("String", "DEFAULT_DOC_PREFIX", "\"${escapeKotlinString(defaultString("defaultDocPrefix", "Scanned Document"))}\"")
        buildConfigField("String", "DEFAULT_WATERMARK", "\"${escapeKotlinString(appDefaultsMap["defaultWatermark"].orEmpty())}\"")
        buildConfigField("String", "DEFAULT_PAGE_SIZE", "\"${escapeKotlinString(defaultString("pageSize", "A4"))}\"")
        buildConfigField("String", "DEFAULT_PAGE_ORIENTATION", "\"${escapeKotlinString(defaultString("pageOrientation", "AUTO"))}\"")
        buildConfigField("String", "DEFAULT_PAGE_MARGIN", "\"${escapeKotlinString(defaultString("pageMargin", "NARROW"))}\"")
        buildConfigField("String", "DEFAULT_CUSTOM_FOLDERS", "\"${escapeKotlinString(appDefaultsMap["customFolders"] ?: "Imports")}\"")
        buildConfigField("int", "DEFAULT_BIN_VALIDITY_DAYS", defaultInt("binValidityDays", 30).coerceIn(0, 365).toString())
        buildConfigField("boolean", "DEFAULT_LIBRARY_GRID_VIEW", defaultBool("libraryGridView", false).toString())
        buildConfigField("boolean", "DEFAULT_IMPORTANT_LOCK", defaultBool("importantLockEnabled", false).toString())
        buildConfigField("String", "DEFAULT_CAPTURE_RESOLUTION_ID", "\"${escapeKotlinString(appDefaultsMap["captureResolutionId"].orEmpty())}\"")
        buildConfigField("boolean", "DEFAULT_EXPIRY_REMINDERS", defaultBool("expiryRemindersEnabled", false).toString())
        buildConfigField("String", "DEFAULT_UPDATE_CHANNEL", "\"${escapeKotlinString(defaultString("updateChannel", "STABLE"))}\"")
        buildConfigField("String", "DEFAULT_UPDATE_REPO_SLUG", "\"${escapeKotlinString(appDefaultsMap["updateRepoSlug"].orEmpty())}\"")

        externalNativeBuild {
            cmake {
                cppFlags += listOf("-std=c++17", "-O3", "-ffast-math")
                arguments += listOf("-DOFFICIAL_CERT_SHA256=$officialCertSha256")
            }
        }

        ndk {
            if (buildAllAbis) {
                abiFilters += listOf("arm64-v8a", "armeabi-v7a")
            } else {
                abiFilters += listOf("arm64-v8a")
            }
        }
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (hasCustomReleaseKeystore) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasCustomReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debugConfig")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            signingConfig = signingConfigs.getByName("debugConfig")
        }
    }

    splits {
        abi {
            isEnable = buildAllAbis
            if (buildAllAbis) {
                reset()
                include("arm64-v8a", "armeabi-v7a")
                isUniversalApk = true
            }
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
        resValues = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = resolvedCmakeVersion
        }
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            )
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Lightweight CameraX
    val cameraXVersion = "1.4.0"
    implementation("androidx.camera:camera-core:$cameraXVersion")
    implementation("androidx.camera:camera-camera2:$cameraXVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraXVersion")
    implementation("androidx.camera:camera-view:$cameraXVersion")

    // Lightweight Google OAuth token client for cloud Drive REST API v3
    implementation("com.google.android.gms:play-services-auth:21.2.0")

    // EXIF auto-rotation for gallery and shared photo imports
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    // Thin Play-Services-hosted OCR client for text copy, Word conversion, and line-angle deskew assist
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")

    // Lightweight Play-Services-hosted AI Document Scanner client (~300 KB client) for optional AI Quick Scan
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")

    // Play-Services-hosted Neural Subject Segmentation (~200 KB client) for real pixel-accurate document contour masks
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}

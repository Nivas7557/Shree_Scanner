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

//eng Parse root app_defaults.txt using normalized keys so both friendly interactive names
//eng (e.g. "Dark Mode = 2") and legacy camelCase keys (e.g. "darkTheme=true") work seamlessly.
fun normalizeDefaultKey(rawKey: String): String {
    return rawKey.trim().lowercase().replace(Regex("[\\s_-]+"), "")
}

val appDefaultsMap: Map<String, String> = run {
    val file = rootProject.file("app_defaults.txt")
    val parsed = linkedMapOf<String, String>()
    if (file.exists()) {
        file.readLines(Charsets.UTF_8).forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val eqIdx = trimmed.indexOf('=')
            if (eqIdx > 0) {
                val rawKey = trimmed.substring(0, eqIdx).trim()
                val rawValue = trimmed.substring(eqIdx + 1).trim()
                val normalized = normalizeDefaultKey(rawKey)
                if (normalized.isNotEmpty()) parsed[normalized] = rawValue
            }
        }
    }
    parsed
}

//eng Look up the first matching key alias from app_defaults.txt.
fun rawDefault(vararg keys: String): String? {
    for (key in keys) {
        val normalized = normalizeDefaultKey(key)
        if (appDefaultsMap.containsKey(normalized)) {
            return appDefaultsMap[normalized]
        }
    }
    return null
}

//eng Read a string setting across one or more key aliases with safe blank fallback.
fun defaultString(fallback: String, vararg keys: String): String {
    val raw = rawDefault(*keys)
    return if (raw != null && (raw.isNotEmpty() || fallback.isEmpty())) raw else fallback
}

//eng Read an interactive boolean setting where 1 = OFF (false) and 2 = ON (true).
//eng Also accepts true/false/yes/no/on/off for backward compatibility with older configs.
fun defaultBool(fallback: Boolean, vararg keys: String): Boolean {
    return when (rawDefault(*keys)?.trim()?.lowercase()) {
        "2", "true", "yes", "on" -> true
        "1", "0", "false", "no", "off" -> false
        else -> fallback
    }
}

//eng Read an integer setting across one or more key aliases.
fun defaultInt(fallback: Int, vararg keys: String): Int {
    return rawDefault(*keys)?.trim()?.toIntOrNull() ?: fallback
}

//eng Map a numbered interactive choice (e.g. "1".."8") or raw enum name (e.g. "PRINTER")
//eng to the exact uppercase BuildConfig enum identifier expected by AppDefaults.kt.
fun defaultChoice(
    fallback: String,
    options: Map<String, String>,
    vararg keys: String
): String {
    val raw = rawDefault(*keys)?.trim()?.takeIf { it.isNotEmpty() } ?: return fallback
    options[raw]?.let { return it }
    val upper = raw.uppercase()
    if (options.values.contains(upper)) return upper
    return fallback
}

//eng Parse active custom theme slot: friendly "Active Custom Theme" uses 0 = Built-in (-1),
//eng 1..4 = Custom Theme 1..4 (slots 0..3). Legacy "activeCustomThemeSlot" keeps -1..3 directly.
fun defaultActiveCustomThemeSlot(): Int {
    rawDefault("Active Custom Theme", "activeCustomTheme")?.trim()?.toIntOrNull()?.let { n ->
        return when (n) {
            in 1..4 -> n - 1
            else -> -1
        }
    }
    rawDefault("activeCustomThemeSlot")?.trim()?.toIntOrNull()?.let { n ->
        return if (n in 0..3) n else -1
    }
    return -1
}

//eng Escape strings safely before embedding them into generated Kotlin/Java BuildConfig constants.
fun escapeKotlinString(value: String): String {
    return value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\r", "")
        .replace("\n", "\\n")
}

val themeStyleOptions = mapOf(
    "1" to "ROYAL_AMETHYST",
    "2" to "LIQUID_GLASS",
    "3" to "NEON_CYBER",
    "4" to "AURORA_EMERALD",
    "5" to "SAND_LINEN",
    "6" to "LAVENDER_MIST",
    "7" to "SUNSET_APRICOT",
    "8" to "MATCHA_STONE"
)

val filterModeOptions = mapOf(
    "1" to "PRINTER",
    "2" to "MAGIC",
    "3" to "BW",
    "4" to "GRAYSCALE",
    "5" to "ECO",
    "6" to "ORIGINAL"
)

val pdfQualityOptions = mapOf(
    "1" to "HIGH",
    "2" to "MEDIUM",
    "3" to "COMPACT"
)

val pageSizeOptions = mapOf(
    "1" to "AUTO",
    "2" to "A4",
    "3" to "LETTER",
    "4" to "LEGAL"
)

val pageOrientationOptions = mapOf(
    "1" to "AUTO",
    "2" to "PORTRAIT",
    "3" to "LANDSCAPE"
)

val pageMarginOptions = mapOf(
    "1" to "BORDERLESS",
    "2" to "NARROW",
    "3" to "STANDARD"
)

val updateChannelOptions = mapOf(
    "1" to "STABLE",
    "2" to "BETA",
    "3" to "OFF"
)

val defaultCustomThemesPacked = listOf(
    rawDefault("Custom Theme 1", "customTheme0").orEmpty(),
    rawDefault("Custom Theme 2", "customTheme1").orEmpty(),
    rawDefault("Custom Theme 3", "customTheme2").orEmpty(),
    rawDefault("Custom Theme 4", "customTheme3").orEmpty()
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

//eng Detect NDK and CMake dynamically so GitHub Actions / Android Studio compile the C++ engine while containers without NDK skip it cleanly.
val sdkRootDir: File? = listOfNotNull(
    System.getenv("ANDROID_SDK_ROOT"),
    System.getenv("ANDROID_HOME")
).firstOrNull { it.isNotBlank() }?.let { file(it) }?.takeIf { it.isDirectory }
val installedNdkVersion: String? = sdkRootDir?.resolve("ndk")?.listFiles()
    ?.filter { it.isDirectory && it.resolve("source.properties").exists() }
    ?.map { it.name }
    ?.sorted()
    ?.lastOrNull()
val installedCmakeVersion: String? = sdkRootDir?.resolve("cmake")?.listFiles()
    ?.filter { it.isDirectory && it.resolve("bin/cmake").exists() }
    ?.map { it.name }
    ?.sorted()
    ?.lastOrNull()
val enableNativeBuild = installedNdkVersion != null && installedCmakeVersion != null

android {
    //eng Unified Android namespace and applicationId under shree.lumenscan.
    namespace = "shree.lumenscan"
    compileSdk = 35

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

        //eng Configure CMake/ABI flags only when NDK and CMake are installed on the build machine.
        if (enableNativeBuild) {
            externalNativeBuild {
                cmake {
                    arguments += listOf("-DOFFICIAL_CERT_SHA256=$officialCertSha256")
                    cppFlags += listOf("-std=c++17", "-O3")
                }
            }
            ndk {
                abiFilters += if (buildAllAbis) {
                    listOf("arm64-v8a", "armeabi-v7a")
                } else {
                    listOf("arm64-v8a")
                }
            }
        }

        //eng Compile interactive app_defaults.txt options into BuildConfig constants with identical field names and types.
        buildConfigField("boolean", "DEFAULT_DARK_THEME", defaultBool(true, "Dark Mode", "darkTheme").toString())
        buildConfigField("boolean", "DEFAULT_GRADIENT_THEMES", defaultBool(true, "Gradient Themes", "gradientThemesEnabled").toString())
        buildConfigField("String", "DEFAULT_GLOSS_THEME_STYLE", "\"${escapeKotlinString(defaultChoice("ROYAL_AMETHYST", themeStyleOptions, "Theme Style", "glossThemeStyle"))}\"")
        buildConfigField("int", "DEFAULT_ACTIVE_CUSTOM_THEME_SLOT", defaultActiveCustomThemeSlot().toString())
        buildConfigField("String", "DEFAULT_CUSTOM_THEMES_PACKED", "\"${escapeKotlinString(defaultCustomThemesPacked)}\"")
        buildConfigField("String", "DEFAULT_FILTER_MODE", "\"${escapeKotlinString(defaultChoice("PRINTER", filterModeOptions, "Default Filter", "defaultFilter"))}\"")
        buildConfigField("String", "DEFAULT_PDF_QUALITY", "\"${escapeKotlinString(defaultChoice("HIGH", pdfQualityOptions, "PDF Quality", "defaultQuality"))}\"")
        buildConfigField("boolean", "DEFAULT_FLATBED_DEWARP", defaultBool(true, "Flatbed Dewarp", "flatbedDewarp").toString())
        buildConfigField("boolean", "DEFAULT_AUTO_DETECT_EDGES", defaultBool(false, "Auto Detect Edges", "autoDetectEdges").toString())
        buildConfigField("boolean", "DEFAULT_MAGNET_SNAP", defaultBool(true, "Magnet Snap", "magnetSnapEnabled").toString())
        buildConfigField("String", "DEFAULT_DOC_PREFIX", "\"${escapeKotlinString(defaultString("Scanned Document", "Document Prefix", "defaultDocPrefix"))}\"")
        buildConfigField("String", "DEFAULT_WATERMARK", "\"${escapeKotlinString(rawDefault("Default Watermark", "defaultWatermark").orEmpty())}\"")
        buildConfigField("String", "DEFAULT_PAGE_SIZE", "\"${escapeKotlinString(defaultChoice("A4", pageSizeOptions, "Page Size", "pageSize"))}\"")
        buildConfigField("String", "DEFAULT_PAGE_ORIENTATION", "\"${escapeKotlinString(defaultChoice("AUTO", pageOrientationOptions, "Page Orientation", "pageOrientation"))}\"")
        buildConfigField("String", "DEFAULT_PAGE_MARGIN", "\"${escapeKotlinString(defaultChoice("NARROW", pageMarginOptions, "Page Margin", "pageMargin"))}\"")
        buildConfigField("String", "DEFAULT_CUSTOM_FOLDERS", "\"${escapeKotlinString(rawDefault("Custom Folders", "customFolders") ?: "Imports")}\"")
        buildConfigField("int", "DEFAULT_BIN_VALIDITY_DAYS", defaultInt(30, "Bin Validity Days", "binValidityDays").coerceIn(0, 365).toString())
        buildConfigField("boolean", "DEFAULT_LIBRARY_GRID_VIEW", defaultBool(false, "Library Layout", "libraryGridView").toString())
        buildConfigField("boolean", "DEFAULT_IMPORTANT_LOCK", defaultBool(false, "Important Vault Lock", "importantLockEnabled").toString())
        buildConfigField("String", "DEFAULT_CAPTURE_RESOLUTION_ID", "\"${escapeKotlinString(rawDefault("Capture Resolution", "captureResolutionId").orEmpty())}\"")
        buildConfigField("boolean", "DEFAULT_EXPIRY_REMINDERS", defaultBool(false, "Expiry Reminders", "expiryRemindersEnabled").toString())
        buildConfigField("String", "DEFAULT_UPDATE_CHANNEL", "\"${escapeKotlinString(defaultChoice("STABLE", updateChannelOptions, "Update Channel", "updateChannel"))}\"")
        buildConfigField("String", "DEFAULT_UPDATE_REPO_SLUG", "\"${escapeKotlinString(rawDefault("Update Repo Slug", "updateRepoSlug").orEmpty())}\"")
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

    //eng Attach CMakeLists.txt only when both NDK and CMake exist in the Android SDK directory.
    if (enableNativeBuild && installedNdkVersion != null && installedCmakeVersion != null) {
        ndkVersion = installedNdkVersion
        externalNativeBuild {
            cmake {
                path = file("src/main/cpp/CMakeLists.txt")
                version = installedCmakeVersion
            }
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

    // Real on-device ONNX Runtime for executing downloaded open-source AI Brain packs (UVDoc, PP-LCNet)
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}

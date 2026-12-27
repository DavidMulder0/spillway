import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.util.Properties
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

val releaseStorePath = keystoreProperties.getProperty("storeFile")
    ?: System.getenv("SPILLWAY_KEYSTORE_PATH")
val releaseStorePassword = keystoreProperties.getProperty("storePassword")
    ?: System.getenv("SPILLWAY_STORE_PASSWORD")
val releaseKeyAlias = keystoreProperties.getProperty("keyAlias")
    ?: System.getenv("SPILLWAY_KEY_ALIAS")
val releaseKeyPassword = keystoreProperties.getProperty("keyPassword")
    ?: System.getenv("SPILLWAY_KEY_PASSWORD")
val hasReleaseSigning = !releaseStorePath.isNullOrBlank()
    && !releaseStorePassword.isNullOrBlank()
    && !releaseKeyAlias.isNullOrBlank()
    && !releaseKeyPassword.isNullOrBlank()
    && rootProject.file(releaseStorePath).exists()

android {
    namespace = "com.spillway"
    compileSdk {
        version = release(37) {
            minorApiLevel = 0
        }
    }

    defaultConfig {
        applicationId = "com.spillway"
        minSdk = 36
        targetSdk = 36
        versionCode = 8
        versionName = "1.7"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseStorePath!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

        create("fast") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
            isProfileable = false
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        aidl = false
        buildConfig = false
        shaders = false
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    val composeBom = platform(libs.androidx.compose.bom)
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
}

private data class GoogleFontSpec(
    val resKey: String,
    val family: String,
    val weights: List<Int>,
    val licenseDir: String
)

private val bundledGoogleFonts = listOf(
    GoogleFontSpec("syne", "Syne", listOf(400, 700), "syne"),
    GoogleFontSpec("syne_mono", "Syne Mono", listOf(400), "synemono"),
    GoogleFontSpec("syne_tactile", "Syne Tactile", listOf(400), "synetactile"),
    GoogleFontSpec("inter", "Inter", listOf(400, 700), "inter"),
    GoogleFontSpec("vt323", "VT323", listOf(400), "vt323"),
    GoogleFontSpec("cormorant_sc", "Cormorant SC", listOf(400, 700), "cormorantsc"),
    GoogleFontSpec("fraunces", "Fraunces", listOf(400, 700), "fraunces"),
    GoogleFontSpec("fredoka", "Fredoka", listOf(400, 700), "fredoka")
)

private val widgetFontFamilyEntries = listOf(
    "serif" to "serif",
    "monospace" to "monospace",
    "sans_condensed" to "sans-serif-condensed",
    "sans_light" to "sans-serif-light"
)

abstract class GenerateWidgetFontLayoutsTask : DefaultTask() {
    @get:InputDirectory
    abstract val templateLayoutDir: DirectoryProperty

    @get:Input
    abstract val fontEntries: ListProperty<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val outRoot = outputDir.get().asFile
        outRoot.deleteRecursively()
        val valuesDir = File(outRoot, "values").apply { mkdirs() }
        val layoutsDir = File(outRoot, "layout").apply { mkdirs() }

        val parsedFonts = fontEntries.get().map { entry ->
            val parts = entry.split("=", limit = 2)
            parts[0] to parts[1]
        }

        val baseStyles = listOf(
            "WidgetLabel.WhiteBlack",
            "WidgetLabel.WhiteNoShadow",
            "WidgetLabel.BlackWhite",
            "WidgetLabel.BlackNoShadow",
            "WidgetNotif.WhiteBlack",
            "WidgetNotif.WhiteNoShadow",
            "WidgetNotif.BlackWhite",
            "WidgetNotif.BlackNoShadow"
        )

        val stylesXml = buildString {
            appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
            appendLine("<!-- Auto-generated by generateWidgetFontLayouts. Do not edit manually. -->")
            appendLine("<resources>")
            for ((key, fontRef) in parsedFonts) {
                for (baseStyle in baseStyles) {
                    appendLine("""    <style name="$baseStyle.$key" parent="$baseStyle">""")
                    appendLine("""        <item name="android:fontFamily">$fontRef</item>""")
                    appendLine("""    </style>""")
                }
            }
            appendLine("</resources>")
        }
        File(valuesDir, "styles_widget_fonts.xml").writeText(stylesXml, StandardCharsets.UTF_8)

        val templateFiles = templateLayoutDir.get().asFile.listFiles { file ->
            file.isFile &&
                file.extension == "xml" &&
                (file.name.startsWith("widget_item_app_") ||
                    file.name.startsWith("widget_item_notif_") ||
                    file.name.startsWith("widget_item_status_"))
        }.orEmpty().sortedBy { it.name }

        val stylePattern = Regex("""style="@style/(Widget(?:Label|Notif)\.[A-Za-z]+)"""")
        for (template in templateFiles) {
            val rawXml = template.readText(StandardCharsets.UTF_8)
            val baseName = template.nameWithoutExtension
            for ((key, _) in parsedFonts) {
                val rewritten = stylePattern.replace(rawXml) { match ->
                    """style="@style/${match.groupValues[1]}.$key""""
                }
                File(layoutsDir, "${baseName}__f_${key}.xml").writeText(rewritten, StandardCharsets.UTF_8)
            }
        }
    }
}

val generateWidgetFontLayouts = tasks.register<GenerateWidgetFontLayoutsTask>("generateWidgetFontLayouts") {
    group = "build"
    description = "Generates RemoteViews font-variant layout XMLs and style overrides from base widget item templates."
    templateLayoutDir.set(layout.projectDirectory.dir("src/main/res/layout"))
    fontEntries.set(widgetFontFamilyEntries.map { (k, v) -> "$k=$v" })
    outputDir.set(layout.buildDirectory.dir("generated/res/widgetFonts"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.res?.addGeneratedSourceDirectory(
            generateWidgetFontLayouts,
            GenerateWidgetFontLayoutsTask::outputDir
        )
    }
}

tasks.register("fetchFonts") {
    group = "assets"
    description = "Downloads bundled Google Fonts (static TTFs + OFL licenses) into app/src/main/res/font/ and docs/font-licenses/."
    val fontDir = layout.projectDirectory.dir("src/main/res/font").asFile
    val licenseDir = rootProject.layout.projectDirectory.dir("docs/font-licenses").asFile
    val specs = bundledGoogleFonts

    doLast {
        fontDir.mkdirs()
        licenseDir.mkdirs()
        val client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()

        var totalBytes = 0L
        val fontFaceRegex = Regex("""@font-face\s*\{([^}]*)\}""", RegexOption.DOT_MATCHES_ALL)
        val weightRegex = Regex("""font-weight:\s*(\d+)""")
        val urlRegex = Regex("""src:\s*url\((https://[^)]+\.ttf)\)""")

        for (spec in specs) {
            val encodedFamily = URLEncoder.encode(spec.family, StandardCharsets.UTF_8)
                .replace("+", "+")
            val cssUrl = if (spec.weights.size == 1) {
                "https://fonts.googleapis.com/css2?family=$encodedFamily"
            } else {
                "https://fonts.googleapis.com/css2?family=$encodedFamily:wght@${spec.weights.joinToString(";")}"
            }

            val cssReq = HttpRequest.newBuilder(URI.create(cssUrl))
                // Older / non-woff2 UA instructs Google Fonts CSS2 to serve static TTFs.
                .header("User-Agent", "curl/7.81.0")
                .GET()
                .build()
            val cssResp = client.send(cssReq, HttpResponse.BodyHandlers.ofString())
            if (cssResp.statusCode() !in 200..299) {
                error("Failed to fetch CSS for ${spec.family} ($cssUrl): HTTP ${cssResp.statusCode()}")
            }

            val weightUrls = linkedMapOf<Int, String>()
            for (block in fontFaceRegex.findAll(cssResp.body())) {
                val body = block.groupValues[1]
                val w = weightRegex.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: continue
                val url = urlRegex.find(body)?.groupValues?.get(1) ?: continue
                if (w in spec.weights) {
                    weightUrls[w] = url
                }
            }

            val xmlEntries = mutableListOf<String>()
            for (weight in spec.weights) {
                val ttfUrl = weightUrls[weight]
                    ?: error("Weight $weight TTF not found for ${spec.family}. CSS response:\n${cssResp.body()}")
                val suffix = if (weight >= 700) "bold" else "regular"
                val outFile = File(fontDir, "${spec.resKey}_$suffix.ttf")

                val fontReq = HttpRequest.newBuilder(URI.create(ttfUrl)).GET().build()
                val fontResp = client.send(fontReq, HttpResponse.BodyHandlers.ofByteArray())
                if (fontResp.statusCode() !in 200..299) {
                    error("Failed to download TTF for ${spec.family} ($weight): HTTP ${fontResp.statusCode()}")
                }
                val bytes = fontResp.body()
                check(bytes.size > 1000) { "Downloaded TTF for ${spec.family} ($weight) is unexpectedly small (${bytes.size} bytes)" }
                outFile.writeBytes(bytes)
                totalBytes += bytes.size
                println("  ${outFile.name}: ${bytes.size / 1024} KB")
                xmlEntries += """    <font android:fontStyle="normal" android:fontWeight="$weight" android:font="@font/${spec.resKey}_$suffix" />"""
            }

            val familyXml = buildString {
                appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
                appendLine("""<font-family xmlns:android="http://schemas.android.com/apk/res/android">""")
                xmlEntries.forEach { appendLine(it) }
                appendLine("""</font-family>""")
            }
            File(fontDir, "${spec.resKey}.xml").writeText(familyXml, StandardCharsets.UTF_8)

            val oflUrl = "https://raw.githubusercontent.com/google/fonts/main/ofl/${spec.licenseDir}/OFL.txt"
            val oflReq = HttpRequest.newBuilder(URI.create(oflUrl)).GET().build()
            val oflResp = client.send(oflReq, HttpResponse.BodyHandlers.ofString())
            if (oflResp.statusCode() in 200..299) {
                File(licenseDir, "${spec.resKey}_OFL.txt").writeText(oflResp.body(), StandardCharsets.UTF_8)
            } else {
                println("  [WARN] Could not fetch OFL.txt for ${spec.family} (HTTP ${oflResp.statusCode()})")
            }
        }
        println("Fetched ${specs.size} Google Fonts (${totalBytes / 1024} KB total).")
    }
}

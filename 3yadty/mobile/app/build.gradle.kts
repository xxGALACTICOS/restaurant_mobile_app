
import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val localConfig = Properties().apply {
    val configFile = file("local.properties")
    if (configFile.exists()) {
        configFile.inputStream().use(::load)
    }
}

val supabaseUrl = providers.gradleProperty("SUPABASE_URL")
    .orElse(providers.environmentVariable("SUPABASE_URL"))
    .orElse(localConfig.getProperty("supabase.url") ?: "")

val supabasePublishableKey = providers.gradleProperty("SUPABASE_PUBLISHABLE_KEY")
    .orElse(providers.environmentVariable("SUPABASE_PUBLISHABLE_KEY"))
    .orElse(localConfig.getProperty("supabase.publishableKey") ?: "")

val agentApiUrl = providers.gradleProperty("AGENT_API_URL")
    .orElse(providers.environmentVariable("AGENT_API_URL"))
    .orElse(localConfig.getProperty("agent.apiUrl") ?: "http://10.0.2.2:8000")

android {
    namespace = "com.example.myapplication"

    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.myapplication"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
            isUniversalApk = false
        }
    }

    buildTypes {
        debug {
            // Isolate staging sessions and never fall back to release credentials.
            applicationIdSuffix = ".staging"
            versionNameSuffix = "-staging"
            val staging = Properties().apply {
                val config = rootProject.file("staging.properties")
                if (config.isFile) config.inputStream().use { load(it) }
            }
            val url = staging.getProperty("supabase.url", "").trim().trimEnd('/')
            val key = staging.getProperty("supabase.publishableKey", "").trim()
            val validUrl = url.matches(Regex("https://[a-z0-9]{20}[.]supabase[.]co")) &&
                url != "https://xdgikrkenolebjqwkygq.supabase.co" &&
                !url.equals(supabaseUrl.get().trim().trimEnd('/'), ignoreCase = true)
            val validKey = key.matches(Regex("sb_publishable_[A-Za-z0-9_-]+")) &&
                key != supabasePublishableKey.get().trim()
            buildConfigField("String", "SUPABASE_URL", "\"${if (validUrl) url else ""}\"")
            buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${if (validKey) key else ""}\"")
            // Keep Flutter off the existing assistant backend until staging has one.
            val assistant = staging.getProperty("agent.apiUrl", "").trim().trimEnd('/')
            val stagingEndpoint = if (providers.gradleProperty("usbStaging").orNull == "true") {
                "https://127.0.0.1:18443"
            } else if (assistant.isEmpty()) "https://staging.invalid" else {
                require(assistant.matches(Regex("https://[A-Za-z0-9.-]+(:[0-9]+)?(/[A-Za-z0-9._~-]+)*")) &&
                    uri(assistant).host != null && !uri(assistant).host.equals(uri(agentApiUrl.get()).host, ignoreCase = true)) {
                    "Use a separate HTTPS staging host for agent.apiUrl"
                }
                assistant
            }
            buildConfigField("String", "AGENT_API_URL", "\"${stagingEndpoint}\"")
            tasks.matching { it.name == "preDebugBuild" }.configureEach {
                doFirst {
                    check(validUrl && validKey) {
                        "Set a separate staging URL and publishable key in mobile/staging.properties."
                    }
                }
            }
        }

        release {
            buildConfigField("String", "SUPABASE_URL", "\"${supabaseUrl.get()}\"")
            buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${supabasePublishableKey.get()}\"")
            buildConfigField("String", "AGENT_API_URL", "\"${agentApiUrl.get()}\"")

            optimization {
                enable = true
                packageScope = setOf(
                    "androidx.**",
                    "kotlin.**",
                    "kotlinx.**"
                )
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":flutter"))

    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.retrofit.client)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.compose.icons.extended)

    implementation(libs.coroutines.android)
    implementation(libs.maplibre)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)

    testImplementation(libs.junit)
    testImplementation(libs.mockito)
    testImplementation(libs.coroutines.test)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)

    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

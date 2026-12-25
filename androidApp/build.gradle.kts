import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// `.signing/` is git-ignored. LIFTLOG_SIGNING_DIR points a build on another host at a copy of it.
val signingDir = System.getenv("LIFTLOG_SIGNING_DIR")?.let(::File) ?: rootProject.file(".signing")
val signing = signingDir.resolve("signing.properties")
    .takeIf { it.isFile }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

android {
    namespace = "com.brainage04.liftlog"
    compileSdk {
        val api = providers.gradleProperty("liftlog.compileSdk").map(String::toInt).getOrElse(37)
        version = release(api) { if (api == 37) minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.brainage04.liftlog"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
    }

    signingConfigs {
        if (signing != null) {
            create("release") {
                storeFile = signingDir.resolve(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            if (signing != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

val checkTypedText by tasks.registering(Exec::class) {
    description = "Fails when a text field would lose what was typed."
    commandLine("python3", rootProject.file("check-typed-text.py"))
}
tasks.named("preBuild") { dependsOn(checkTypedText) }

dependencies {
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)

    testImplementation(libs.compose.material3)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}

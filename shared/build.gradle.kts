plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    androidLibrary {
        namespace = "com.brainage04.liftlog.shared"
        compileSdk {
            val api = providers.gradleProperty("liftlog.compileSdk").map(String::toInt).getOrElse(37)
            version = release(api) { if (api == 37) minorApiLevel = 1 }
        }
        minSdk = 26
        androidResources { enable = true }
    }
    jvm("desktop") {
        testRuns["test"].executionTask.configure { useJUnitPlatform() }
        val main = compilations.getByName("main")
        val demo = compilations.create("demo") { associateWith(main) }
        compilations.getByName("test").associateWith(demo)
        tasks.register<JavaExec>("writeDemoData") {
            description = "Writes liftlog.json with demo history into -Pliftlog.demoOut=DIR, for scripts/capture-apksim.sh."
            classpath(demo.output.allOutputs, demo.runtimeDependencyFiles)
            mainClass = "com.brainage04.liftlog.DemoDataKt"
            providers.gradleProperty("liftlog.demoOut").orNull?.let { args(it) }
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.animation.core)
            implementation(libs.coroutines.core)
            implementation(libs.serialization.json)
            implementation(libs.compose.icons.core)
        }
        // One JVM implementation of the platform actuals, compiled into both targets.
        getByName("androidMain").kotlin.srcDir("src/jvmShared/kotlin")
        getByName("desktopMain").kotlin.srcDir("src/jvmShared/kotlin")
        getByName("desktopTest").dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.coroutines.test)
        }
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("liftlog.repoRoot", rootProject.projectDir.absolutePath)
}

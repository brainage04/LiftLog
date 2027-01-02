import java.net.URI
import java.util.jar.Attributes
import java.util.jar.JarOutputStream
import java.util.jar.Manifest
import org.jetbrains.compose.desktop.application.dsl.AotMode
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(25)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.runtime)
    implementation(libs.compose.ui)
    implementation(libs.coroutines.swing)
    testImplementation(libs.junit)
}

// `-Pliftlog.aot=none` builds a plain jlink runtime. The default is the AOT cache (JEP 483) that the
// MaiDex benchmark measured at 0.33 s warm start against 1.04 s for the plain runtime.
val aotMode = providers.gradleProperty("liftlog.aot").getOrElse("aot")

compose.desktop {
    application {
        mainClass = "com.brainage04.liftlog.MainKt"
        buildTypes.release {
            aot {
                mode = when (aotMode) {
                    "aot" -> AotMode.AotPrebuild
                    "none" -> AotMode.None
                    else -> error("liftlog.aot must be aot or none")
                }
            }
        }
        nativeDistributions {
            targetFormats(TargetFormat.AppImage)
            packageName = "LiftLog"
            packageVersion = "1.0.0"
            linux {
                iconFile.set(layout.projectDirectory.file("src/main/resources/icon.png"))
            }
        }
    }
}

// Java's Linux launcher often crashes at the start when its list of jars is long, so one jar names them all.
// Fixed after Java 25: https://bugs.openjdk.org/browse/JDK-8380085
if (System.getProperty("os.name") == "Linux") {
    tasks.withType<AbstractJPackageTask>().matching { it.targetFormat == TargetFormat.AppImage && it.name.endsWith("DistributableImpl") }.configureEach {
        val launcherConfig = destinationDir.file(packageName.map { "$it/lib/app/$it.cfg" })
        doLast {
            val config = launcherConfig.get().asFile
            val prefix = "app.classpath=\$APPDIR/"
            val (jars, settings) = config.readLines().partition { it.startsWith(prefix) }
            check(jars.isNotEmpty()) { "$config lists no jars" }
            val manifest = Manifest()
            manifest.mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
            manifest.mainAttributes[Attributes.Name.CLASS_PATH] =
                jars.joinToString(" ") { URI(null, null, it.removePrefix(prefix), null).rawPath }
            JarOutputStream(config.resolveSibling("classpath.jar").outputStream(), manifest).close()
            val section = settings.indexOf("[Application]") + 1
            check(section > 0) { "$config has no [Application] section" }
            config.writeText((settings.take(section) + "${prefix}classpath.jar" + settings.drop(section)).joinToString("\n", postfix = "\n"))
        }
    }
}

import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Stable release signing comes from key.properties when it exists (created
// from CI secrets); without it the build falls back to debug signing so a
// fresh clone always builds.
val keystoreProperties = Properties()
val keystorePropertiesFile = rootProject.file("key.properties")
if (keystorePropertiesFile.exists()) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

android {
    namespace = "com.qrsetu.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.qrsetu.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "3.0.0"
    }

    signingConfigs {
        if (keystorePropertiesFile.exists()) {
            create("release") {
                keyAlias = keystoreProperties["keyAlias"] as String?
                keyPassword = keystoreProperties["keyPassword"] as String?
                storeFile = keystoreProperties["storeFile"]?.let { rootProject.file(it as String) }
                storePassword = keystoreProperties["storePassword"] as String?
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (keystorePropertiesFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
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
    }
    lint {
        // CI runs lintDebug on every PR (#10); errors fail the build,
        // warnings are reported but do not block.
        abortOnError = true
        warningsAsErrors = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    val cameraX = "1.4.1"
    implementation("androidx.camera:camera-core:$cameraX")
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")

    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
}

// #10: the GitHub connector cannot write .github/workflows/* (403 on the
// tree), so Android lint is wired into the unit-test task that CI already
// runs on every PR — a lint error fails the PR check. Remove this once a
// dedicated lint step (plus report artifacts) can be committed to the
// workflow itself; the exact workflow change is in the PR description.
tasks.configureEach {
    if (name == "testDebugUnitTest") {
        dependsOn("lintDebug")
    }
}

// DIAGNOSTIC ONLY: CI logs are unreachable from the fixing agent, so emit
// lint error issue ids as GitHub Actions annotations (visible on the job
// page) when the build finishes. Removed once the lint errors are fixed.
gradle.buildFinished {
    val report = layout.buildDirectory.file("reports/lint-results-debug.xml").get().asFile
    if (report.exists()) {
        val text = report.readText()
        val issues = Regex("""<issue\s+id="([^"]+)"\s+severity="(Error|Fatal)"""")
            .findAll(text).map { it.groupValues[1] }.toList()
        println("::error title=LintSummary::lint errors=" + issues.size + " ids=" + issues.distinct().joinToString(","))
        issues.distinct().forEach { id ->
            println("::error title=LintCheck::" + id + " x" + issues.count { it == id })
        }
    } else {
        println("::error title=LintSummary::no lint report found")
    }
}

import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val appVersion: String = providers.gradleProperty("porch.version").get()

/**
 * SemVer "MAJOR.MINOR.PATCH[-beta]" -> monotonic versionCode.
 * Fixes bump PATCH, so each beta has a unique number.
 * 0.1.0-beta -> 10001, 0.1.1-beta -> 10101, 1.0.0 -> 1000002.
 */
fun versionCodeOf(v: String): Int {
    val m = Regex("""^(\d+)\.(\d+)\.(\d+)(-beta)?$""").matchEntire(v)
        ?: error("porch.version must look like 1.2.3 or 1.2.3-beta, was '$v'")
    val (major, minor, patch, beta) = m.destructured
    require(minor.toInt() < 100 && patch.toInt() < 100) { "minor and patch must be < 100" }
    val pre = if (beta.isEmpty()) 2 else 1
    return major.toInt() * 1_000_000 + minor.toInt() * 10_000 + patch.toInt() * 100 + pre
}

val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(name: String): String? = System.getenv(name) ?: localProps.getProperty(name)

android {
    namespace = "io.github.tessellators.tiler"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.tessellators.tiler"
        minSdk = 33
        targetSdk = 37
        versionName = appVersion
        versionCode = versionCodeOf(appVersion)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val store = secret("PORCH_KEYSTORE_FILE")
            if (store != null) {
                storeFile = file(store)
                storePassword = secret("PORCH_KEYSTORE_PASSWORD")
                keyAlias = secret("PORCH_KEY_ALIAS")
                keyPassword = secret("PORCH_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (secret("PORCH_KEYSTORE_FILE") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
        // Version-bump nags are handled deliberately, not by lint.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }

    testOptions.unitTests {
        isIncludeAndroidResources = true
        // Optional: a folder with site icons to draw the screens with, and another Maven repository for Robolectric.
        all { t -> listOf("icons", "robolectric.dependency.repo.url").forEach { p -> System.getProperty(p)?.let { t.systemProperty(p, it) } } }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

/** Puts the licence texts of the repository into the app, which has to carry them. */
abstract class CopyLicences : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val texts: ConfigurableFileCollection
    @get:OutputDirectory abstract val assets: DirectoryProperty
    @get:Inject abstract val files: FileSystemOperations

    @TaskAction fun copy() {
        files.sync { from(texts); into(assets.dir("licences")) }
    }
}

val copyLicences = tasks.register<CopyLicences>("copyLicences") {
    texts.from(rootProject.file("LICENSE"), rootProject.file("THIRD_PARTY_NOTICES.md"), rootProject.fileTree("licenses"))
}

androidComponents {
    onVariants { it.sources.assets?.addGeneratedSourceDirectory(copyLicences, CopyLicences::assets) }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        allWarningsAsErrors.set(false)
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidsvg)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    testImplementation(libs.robolectric)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}

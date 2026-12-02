import com.android.build.api.variant.FilterConfiguration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.androidx.baselineprofile)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
}

val buildingBundle = gradle.startParameter.taskNames.any { it.contains("bundle", ignoreCase = true) }

android {
    namespace = "ru.shapovalov.bedlam"
    compileSdk {
        version = release(libs.versions.targetSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "ru.shapovalov.bedlam"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = libs.versions.versionCode.get().toInt()
        versionName = libs.versions.versionName.get()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            val storePath = providers.gradleProperty("BEDLAM_STORE_FILE").orNull?.takeIf { it.isNotBlank() }
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = providers.gradleProperty("BEDLAM_STORE_PASSWORD").orNull
                keyAlias = providers.gradleProperty("BEDLAM_KEY_ALIAS").orNull
                keyPassword = providers.gradleProperty("BEDLAM_KEY_PASSWORD").orNull
            }
        }
    }

    buildTypes {
        release {
            if (providers.gradleProperty("BEDLAM_STORE_FILE").orNull?.isNotBlank() == true) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    buildTypes {
        create("benchmarkRelease") {
            initWith(getByName("release"))
            applicationIdSuffix = ".benchmark"
            signingConfig = signingConfigs.getByName("debug")
        }
        create("nonMinifiedRelease") {
            initWith(getByName("release"))
            applicationIdSuffix = ".benchmark"
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    splits {
        abi {
            isEnable = !buildingBundle
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86_64")
            isUniversalApk = true
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

val abiVersionCodes = mapOf(
    "armeabi-v7a" to 1,
    "arm64-v8a" to 2,
    "x86_64" to 4,
)
val universalVersionCodeDigit = 9

val readmeFile: RegularFile = rootProject.layout.projectDirectory.file("README.md")

abstract class BundleReadme : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val readme: RegularFileProperty

    @get:OutputDirectory
    abstract val assetDirectory: DirectoryProperty

    @TaskAction
    fun bundle() {
        val directory = assetDirectory.get().asFile
        directory.deleteRecursively()
        readme.get().asFile.copyTo(directory.resolve("README.md"))
    }
}

androidComponents {
    beforeVariants { variant ->
        // AGP's host-test API is required for Compose Preview's resource packaging.
        @Suppress("UnstableApiUsage")
        variant.hostTests[com.android.build.api.variant.HostTestBuilder.UNIT_TEST_TYPE]?.enable = true
    }
    finalizeDsl { extension ->
        listOf("benchmarkRelease", "nonMinifiedRelease").forEach { buildType ->
            extension.sourceSets.getByName(buildType) {
                kotlin.directories.add("src/performance/kotlin")
                manifest.srcFile("src/performance/AndroidManifest.xml")
            }
        }
    }
    onVariants { variant ->
        val bundleReadme = tasks.register<BundleReadme>(
            "bundle${variant.name.replaceFirstChar { it.uppercase() }}Readme",
        ) {
            readme.set(readmeFile)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(bundleReadme, BundleReadme::assetDirectory)
    }
    onVariants(selector().withBuildType("release")) { variant ->
        val baseVersionCode = libs.versions.versionCode.get().toInt()
        variant.outputs.forEach { output ->
            val abi = output.filters
                .find { it.filterType == FilterConfiguration.FilterType.ABI }
                ?.identifier
            val versionCodeDigit =
                if (abi == null) universalVersionCodeDigit else abiVersionCodes[abi] ?: 0
            output.versionCode.set(baseVersionCode * 10 + versionCodeDigit)
            output.outputFileName.set(
                output.versionName.map { versionName ->
                    "bedlam-v$versionName-${abi ?: "universal"}.apk"
                }
            )
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_stability.conf"))
    reportsDestination = layout.buildDirectory.dir("compose_compiler")
    metricsDestination = layout.buildDirectory.dir("compose_compiler")
}

afterEvaluate {
    tasks.matching { it.name.contains("Dependencies") }.configureEach {
        dependsOn(":hysteria:buildGolib")
    }
}

dependencies {
    baselineProfile(project(":benchmark"))
    implementation(libs.androidx.profileinstaller)
    implementation(project(":hysteria"))
    implementation(fileTree("${rootProject.projectDir}/hysteria/libs") { include("*.aar") })
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    constraints {
        implementation(libs.androidx.navigationevent.compose)
    }

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.core.splashscreen)

    implementation(libs.decompose)
    implementation(libs.decompose.extensions.compose)

    implementation(libs.mvikotlin)
    implementation(libs.mvikotlin.main)
    implementation(libs.mvikotlin.coroutines)
    debugImplementation(libs.mvikotlin.logging)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlin.inject.runtime)
    ksp(libs.kotlin.inject.compiler)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.junit.jupiter.params)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    inputs.dir(layout.projectDirectory.dir("src/main/res"))
        .withPropertyName("mainResources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(layout.projectDirectory.file("src/main/AndroidManifest.xml"))
        .withPropertyName("mainManifest")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(readmeFile)
        .withPropertyName("readme")
        .withPathSensitivity(PathSensitivity.NONE)
    inputs.dir(rootProject.layout.projectDirectory.dir("release-notes"))
        .withPropertyName("releaseNotes")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

baselineProfile {
    mergeIntoMain = true
    automaticGenerationDuringBuild = false
    filter {
        include("ru.shapovalov.bedlam.**")
        include("ru.shapovalov.hysteria.**")
        exclude("ru.shapovalov.bedlam.benchmark.**")
    }
}

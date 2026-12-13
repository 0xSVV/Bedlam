import com.android.build.api.variant.BuildConfigField
import java.util.Properties

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "ru.shapovalov.hysteria"
    compileSdk = libs.versions.targetSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}


dependencies {
    implementation(libs.androidx.core.ktx)
    api(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    compileOnly(files("libs/golib.aar"))

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.junit.jupiter.params)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

val hysteriaCoreVersion = providers
    .fileContents(rootProject.layout.projectDirectory.file(".github/toolchain.env"))
    .asText
    .map { toolchain ->
        toolchain.lineSequence()
            .map(String::trim)
            .firstOrNull { it.startsWith("HYSTERIA_CORE_TAGS=") }
            ?.substringAfter('=')
            ?.split(Regex("\\s+"))
            ?.firstOrNull { it.startsWith("core/v") }
            ?.removePrefix("core/v")
            ?: error("HYSTERIA_CORE_TAGS in .github/toolchain.env has no core/v<version> tag")
    }

androidComponents {
    onVariants { variant ->
        variant.buildConfigFields?.put(
            "CORE_VERSION",
            hysteriaCoreVersion.map { BuildConfigField("String", "\"$it\"", null) },
        )
    }
}

val golibDir = layout.projectDirectory.dir("golib")
val golibAar = layout.projectDirectory.file("libs/golib.aar")
val toolchainFile = rootProject.layout.projectDirectory.file(".github/toolchain.env")
val toolchain = providers.fileContents(toolchainFile).asText.map { text ->
    text.lineSequence().filter { '=' in it }.associate {
        it.substringBefore('=') to it.substringAfter('=').trim()
    }
}

fun findExecutable(name: String, extraPaths: List<String> = emptyList()): String? {
    val isWindows = System.getProperty("os.name").lowercase().contains("win")
    val names = if (isWindows) listOf("$name.exe", "$name.bat", "$name.cmd", name) else listOf(name)
    val pathDirs = (extraPaths + (System.getenv("PATH")?.split(File.pathSeparator) ?: emptyList()))
    return pathDirs
        .flatMap { dir -> names.map { File(dir, it) } }
        .firstOrNull { it.exists() && it.canExecute() }
        ?.absolutePath
}

fun findNdk(sdkPath: String, version: String): File {
    val override = System.getenv("ANDROID_NDK_HOME")
    val ndkDir = if (override.isNullOrBlank()) File(sdkPath, "ndk/$version") else File(override)
    val sourceProperties = File(ndkDir, "source.properties")
    val revision = if (sourceProperties.isFile) {
        val properties = Properties()
        sourceProperties.reader().use(properties::load)
        properties.getProperty("Pkg.Revision")
    } else {
        null
    }
    check(revision == version) {
        "Expected Android NDK $version in $ndkDir. Install it with sdkmanager --install \"ndk;$version\" " +
            "and use that location for ANDROID_NDK_HOME."
    }
    return ndkDir
}

fun sdkDirFromLocalProperties(): String? {
    val file = rootProject.file("local.properties")
    if (!file.exists()) return null
    val props = Properties()
    file.reader().use { props.load(it) }
    return props.getProperty("sdk.dir")
}

fun findGoPath(): String {
    return System.getenv("GOPATH")
        ?: "${System.getProperty("user.home")}/go"
}

val syncHysteriaSubmodule = tasks.register<Exec>("syncHysteriaSubmodule") {
    description = "Initialize the hysteria upstream submodule at its pinned commit"
    group = "build"

    workingDir = rootProject.projectDir
    commandLine("git", "submodule", "update", "--init", "--recursive", "hysteria/upstream")
    isIgnoreExitValue = false
}

val updateHysteriaCore = tasks.register<Exec>("updateHysteriaCore") {
    description = "Fetch the latest commit from hysteria upstream and update the working tree"
    group = "build"

    workingDir = rootProject.projectDir
    commandLine(
        "git", "submodule", "update",
        "--init", "--remote", "--recursive",
        "hysteria/upstream"
    )
    isIgnoreExitValue = false
}

val buildGolib = tasks.register<Exec>("buildGolib") {
    description = "Build Go mobile bindings (.aar) via gomobile bind"
    group = "build"

    dependsOn(syncHysteriaSubmodule)

    val goPath = findGoPath()
    val goExe = findExecutable("go", listOf("$goPath/bin", "/usr/local/go/bin", "/opt/homebrew/bin"))
        ?: error(
            "Go is not installed or not in PATH.\n" +
            "Install it from: https://go.dev/dl/"
        )
    val goVersion = toolchain.get().getValue("GO_VERSION")
    val goRoot = providers.exec {
        workingDir(golibDir)
        environment("GOTOOLCHAIN", "go$goVersion")
        commandLine(goExe, "env", "GOROOT")
    }.standardOutput.asText.get().trim()
    val goBin = File(goRoot, "bin")
    val pinnedGoExe = File(goBin, if (System.getProperty("os.name").startsWith("Windows")) "go.exe" else "go")
    val mobileVersion = providers.exec {
        workingDir(golibDir)
        environment("GOTOOLCHAIN", "local")
        commandLine(pinnedGoExe, "list", "-m", "-f", "{{.Version}}", "golang.org/x/mobile")
    }.standardOutput.asText.get().trim()
    fun requireMobileTool(name: String): String {
        val install = "go install golang.org/x/mobile/cmd/$name@$mobileVersion"
        val executable = findExecutable(name, listOf("$goPath/bin"))
            ?: error("Install $name with Go $goVersion using $install")
        val buildInfo = providers.exec {
            environment("GOTOOLCHAIN", "local")
            commandLine(pinnedGoExe, "version", "-m", executable)
        }.standardOutput.asText.get()
        check(buildInfo.lineSequence().any {
            it.trim().split(Regex("\\s+")).take(3) == listOf("mod", "golang.org/x/mobile", mobileVersion)
        }) { "Expected $name at $mobileVersion. Reinstall it using $install" }
        return executable
    }
    val gomobileExe = requireMobileTool("gomobile")
    val gobindExe = requireMobileTool("gobind")
    val sdkPath = System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
        ?: sdkDirFromLocalProperties()
        ?: error("Set ANDROID_HOME or sdk.dir in local.properties to locate the Android SDK")
    val ndkDir = findNdk(sdkPath, toolchain.get().getValue("NDK_VERSION"))
    val aarPath = golibAar.asFile.absolutePath
    val androidApi = libs.versions.minSdk.get()
    val pathEnv = listOf(
        goBin.absolutePath,
        File(gomobileExe).parent,
        File(gobindExe).parent,
        System.getenv("PATH")
    ).joinToString(File.pathSeparator)

    val bindArgs = listOf(
        "-target=android/arm64,android/arm,android/amd64",
        "-androidapi", androidApi,
        "-tags", "with_gvisor",
        "-ldflags=-s -w -checklinkname=0",
    )
    workingDir = golibDir.asFile
    inputs.dir(golibDir)
    inputs.dir(golibDir.asFile.resolve("../upstream"))
    inputs.file(toolchainFile)
    inputs.files(pinnedGoExe, gomobileExe, gobindExe, File(ndkDir, "source.properties"))
    inputs.property("bindArgs", bindArgs)
    outputs.file(golibAar)

    environment("ANDROID_HOME", sdkPath)
    environment("ANDROID_NDK_HOME", ndkDir.absolutePath)
    environment("GOTOOLCHAIN", "local")
    environment("GOROOT", goRoot)
    // Windows commonly exposes the inherited variable as "Path". Keep a
    // single key so Java and the native children's Go lookup agree.
    setEnvironment(environment.filterKeys { !it.equals("PATH", ignoreCase = true) } + ("PATH" to pathEnv))

    commandLine(listOf(gomobileExe, "bind") + bindArgs + listOf("-o", aarPath, "."))
}

tasks.named("preBuild") {
    dependsOn(buildGolib)
}

tasks.named<Delete>("clean") {
    delete("libs/golib.aar", "libs/golib-sources.jar")
}

val goTest = tasks.register<Exec>("goTest") {
    description = "Run Go tests with gVisor (via WSL on Windows)"
    group = "verification"

    dependsOn(syncHysteriaSubmodule)

    workingDir = golibDir.asFile
    inputs.dir(golibDir)
    inputs.dir(golibDir.asFile.resolve("../upstream"))
    outputs.upToDateWhen { false }

    val goPin = "go${toolchain.get().getValue("GO_VERSION")}"
    if (System.getProperty("os.name").startsWith("Windows")) {
        val wsl = findExecutable("wsl") ?: error("Install WSL and Go in the default Linux distribution to run goTest")
        commandLine(wsl, "--exec", "env", "GOTOOLCHAIN=$goPin", "go", "test", "-tags=with_gvisor", "./...")
    } else {
        val goExe = findExecutable("go") ?: error("Go is not installed or not in PATH")
        environment("GOTOOLCHAIN", goPin)
        commandLine(goExe, "test", "-tags=with_gvisor", "./...")
    }
}

tasks.named("check") {
    dependsOn(goTest)
}

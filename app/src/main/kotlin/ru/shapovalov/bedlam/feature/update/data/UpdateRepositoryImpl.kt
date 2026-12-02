package ru.shapovalov.bedlam.feature.update.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.datastore.PreferencesCorruption
import ru.shapovalov.bedlam.core.network.AppHttpClient
import ru.shapovalov.bedlam.feature.update.domain.model.AppUpdate
import ru.shapovalov.bedlam.feature.update.domain.model.DownloadEvent
import ru.shapovalov.bedlam.feature.update.domain.repository.UpdateRepository
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

private val Context.updateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "update",
    corruptionHandler = PreferencesCorruption.handler("update"),
)

@Inject
class UpdateRepositoryImpl(
    private val context: Context,
    private val httpClient: AppHttpClient,
    private val json: Json,
) : UpdateRepository {

    private val dataStore = context.applicationContext.updateDataStore

    override val availableVersion: Flow<String?> = dataStore.data
        .map { prefs ->
            prefs[KEY_LATEST_VERSION]
                ?.takeIf { isNewer(candidate = it, installed = installedVersion()) }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)

    override fun installedVersion(): String {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, 0)
        }
        return info.versionName.orEmpty()
    }

    override suspend fun checkForUpdate(): AppUpdate? = withContext(Dispatchers.IO) {
        val prefs = dataStore.data.first()
        val now = System.currentTimeMillis()
        if (isCheckThrottled(prefs[KEY_LAST_CHECK_AT], now, CHECK_INTERVAL_MS)) {
            return@withContext null
        }
        val update = fetchUpdate()
        dataStore.edit { it[KEY_LAST_CHECK_AT] = now }
        if (update == null) return@withContext null
        if (
            isUpdateSuppressed(
                skippedVersion = prefs[KEY_SKIPPED_VERSION],
                skippedAtMillis = prefs[KEY_SKIPPED_AT],
                skipCount = prefs[KEY_SKIP_COUNT] ?: 0,
                candidate = update.versionName,
                nowMillis = now,
                ttlMillis = SKIP_TTL_MS,
                skipLimit = SKIP_LIMIT,
            )
        ) {
            return@withContext null
        }
        update
    }

    override suspend fun fetchUpdate(): AppUpdate? = withContext(Dispatchers.IO) {
        val release = json.decodeFromString(
            GitHubReleaseDto.serializer(),
            httpClient.get(LATEST_RELEASE_URL),
        )
        val latestVersion = release.tagName.removePrefix("v")
        dataStore.edit { it[KEY_LATEST_VERSION] = latestVersion }
        if (!isNewer(candidate = latestVersion, installed = installedVersion())) {
            return@withContext null
        }
        val asset = pickAsset(release.assets, latestVersion, Build.SUPPORTED_ABIS.toList())
            ?: return@withContext null
        AppUpdate(
            versionName = latestVersion,
            releaseNotes = release.body.orEmpty().trim().take(MAX_NOTES_CHARS),
            assetName = asset.name,
            downloadUrl = asset.downloadUrl,
            sizeBytes = asset.size,
        )
    }

    override fun downloadApk(update: AppUpdate): Flow<DownloadEvent> = flow {
        if (!isTrustedDownloadUrl(update.downloadUrl)) {
            throw IOException("Refusing an update download from an untrusted address")
        }
        val safeName = sanitizeAssetName(update.assetName)
            ?: throw IOException("Refusing an update with an unsafe asset filename")
        val dir = File(context.cacheDir, DOWNLOAD_DIR)
        val target = File(dir, safeName)
        if (update.sizeBytes > 0 && target.isFile && target.length() == update.sizeBytes) {
            emit(DownloadEvent.Progress(update.sizeBytes, update.sizeBytes))
            emit(DownloadEvent.Completed(target))
            return@flow
        }
        dir.deleteRecursively()
        dir.mkdirs()
        if (!dir.isDirectory) throw IOException("Cannot create $dir")

        val partFile = File(dir, "$safeName.part")
        val conn = openTrustedConnection(update.downloadUrl)
        try {
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: update.sizeBytes
            val limit = update.sizeBytes.takeIf { it > 0 } ?: MAX_APK_BYTES
            var downloaded = 0L
            var lastProgressEmitNanos = 0L
            conn.inputStream.use { input ->
                partFile.outputStream().use { output ->
                    val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        downloaded += n
                        if (downloaded > limit) {
                            throw IOException("Update download is larger than the release says")
                        }
                        output.write(buffer, 0, n)
                        val nowNanos = System.nanoTime()
                        if (nowNanos - lastProgressEmitNanos >= PROGRESS_EMIT_INTERVAL_NANOS || downloaded == total) {
                            lastProgressEmitNanos = nowNanos
                            emit(DownloadEvent.Progress(downloaded, total))
                        }
                    }
                    output.fd.sync()
                }
            }
            if (update.sizeBytes > 0 && downloaded != update.sizeBytes) {
                throw IOException("Incomplete update download ($downloaded of ${update.sizeBytes} bytes)")
            }
            if (total > 0 && downloaded == total) {
                emit(DownloadEvent.Progress(downloaded, total))
            }
            if (!partFile.renameTo(target)) {
                throw IOException("Failed to finalize update file")
            }
            emit(DownloadEvent.Completed(target))
        } catch (t: Throwable) {
            partFile.delete()
            throw t
        } finally {
            conn.disconnect()
        }
    }.flowOn(Dispatchers.IO)

    private fun openTrustedConnection(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(MAX_REDIRECTS + 1) { hop ->
            if (!isTrustedDownloadUrl(currentUrl)) {
                throw IOException("Refusing an update download from an untrusted address")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = DOWNLOAD_TIMEOUT_MS
                readTimeout = DOWNLOAD_TIMEOUT_MS
                requestMethod = "GET"
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/octet-stream")
            }
            val code = conn.responseCode
            if (code in REDIRECT_CODES) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank() || hop == MAX_REDIRECTS) {
                    throw IOException("Too many redirects while downloading update")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                return@repeat
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IOException("HTTP $code from $currentUrl")
            }
            if (!isTrustedDownloadUrl(conn.url.toString())) {
                conn.disconnect()
                throw IOException("Refusing an update download from an untrusted address")
            }
            return conn
        }
        throw IOException("Too many redirects while downloading update")
    }

    override suspend fun skipVersion(versionName: String) {
        dataStore.edit { prefs ->
            prefs[KEY_SKIP_COUNT] = nextSkipCount(
                skippedVersion = prefs[KEY_SKIPPED_VERSION],
                skipCount = prefs[KEY_SKIP_COUNT] ?: 0,
                version = versionName,
            )
            prefs[KEY_SKIPPED_VERSION] = versionName
            prefs[KEY_SKIPPED_AT] = System.currentTimeMillis()
        }
    }

    override suspend fun skipsLeft(versionName: String): Int {
        val prefs = dataStore.data.first()
        return skipsLeft(
            skippedVersion = prefs[KEY_SKIPPED_VERSION],
            skipCount = prefs[KEY_SKIP_COUNT] ?: 0,
            version = versionName,
            skipLimit = SKIP_LIMIT,
        )
    }

    companion object {
        private const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/0xSVV/Bedlam/releases/latest"
        private const val DOWNLOAD_DIR = "updates"
        private const val DOWNLOAD_TIMEOUT_MS = 30_000
        private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024
        private const val MAX_REDIRECTS = 5
        private const val PROGRESS_EMIT_INTERVAL_NANOS = 100_000_000L
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val KEY_SKIPPED_VERSION = stringPreferencesKey("skipped_version")
        private val KEY_SKIPPED_AT = longPreferencesKey("skipped_at")
        private val KEY_SKIP_COUNT = intPreferencesKey("skip_count")
        private val KEY_LAST_CHECK_AT = longPreferencesKey("last_check_at")
        private val KEY_LATEST_VERSION = stringPreferencesKey("latest_version")
        private const val SKIP_TTL_MS = 6 * 60 * 60 * 1000L
        private const val SKIP_LIMIT = 3
        private const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        private const val MAX_APK_BYTES = 200L * 1024 * 1024
        private const val MAX_NOTES_CHARS = 4000

        /** Removes leftover `.part` files and APKs for the installed or older versions. */
        fun cleanupStaleApks(cacheDir: File, installedVersion: String) {
            val dir = File(cacheDir, DOWNLOAD_DIR)
            if (!dir.isDirectory) return
            dir.listFiles()?.forEach { file ->
                val name = file.name
                val stale = name.endsWith(".part") ||
                    (name.endsWith(".apk") && !isApkNewerThanInstalled(name, installedVersion))
                if (stale) {
                    file.delete()
                }
            }
        }

        private fun isApkNewerThanInstalled(fileName: String, installedVersion: String): Boolean {
            val candidate = fileName
                .removePrefix("bedlam-v")
                .substringBeforeLast('-')
            return isNewer(candidate = candidate, installed = installedVersion)
        }
    }
}

internal fun pickAsset(
    assets: List<GitHubReleaseDto.AssetDto>,
    version: String,
    abis: List<String>,
): GitHubReleaseDto.AssetDto? {
    abis.forEach { abi ->
        assets.find { it.name == "bedlam-v$version-$abi.apk" }?.let { return it }
    }
    return assets.find { it.name == "bedlam-v$version-universal.apk" }
}

internal fun isNewer(candidate: String, installed: String): Boolean {
    val a = parseVersion(candidate) ?: return false
    val b = parseVersion(installed) ?: return false
    val size = maxOf(a.size, b.size)
    for (i in 0 until size) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

private fun parseVersion(version: String): List<Int>? =
    NUMERIC_VERSION.find(version)?.value?.split('.')?.map { it.toInt() }

private val NUMERIC_VERSION = Regex("""\d+(?:\.\d+)*""")

internal fun isCheckThrottled(
    lastCheckAtMillis: Long?,
    nowMillis: Long,
    intervalMillis: Long,
): Boolean {
    if (lastCheckAtMillis == null) return false
    return nowMillis - lastCheckAtMillis in 0 until intervalMillis
}

internal fun sanitizeAssetName(assetName: String): String? {
    if (assetName.isEmpty() || ".." in assetName || '/' in assetName || '\\' in assetName) return null
    return assetName.takeIf { SAFE_ASSET_NAME.matches(it) }
}

private val SAFE_ASSET_NAME = Regex("""[A-Za-z0-9._-]+""")

internal fun isTrustedDownloadUrl(url: String): Boolean {
    val parsed = runCatching { URL(url) }.getOrNull() ?: return false
    if (!parsed.protocol.equals("https", ignoreCase = true)) return false
    return parsed.host.lowercase() in TRUSTED_DOWNLOAD_HOSTS
}

private val TRUSTED_DOWNLOAD_HOSTS = setOf(
    "github.com",
    "objects.githubusercontent.com",
    "release-assets.githubusercontent.com",
)

internal fun isUpdateSuppressed(
    skippedVersion: String?,
    skippedAtMillis: Long?,
    skipCount: Int,
    candidate: String,
    nowMillis: Long,
    ttlMillis: Long,
    skipLimit: Int,
): Boolean {
    if (skippedVersion != candidate) return false
    if (skipCount >= skipLimit) return true
    if (skippedAtMillis == null) return false
    return nowMillis - skippedAtMillis in 0 until ttlMillis
}

internal fun nextSkipCount(skippedVersion: String?, skipCount: Int, version: String): Int =
    if (skippedVersion == version) skipCount + 1 else 1

internal fun skipsLeft(skippedVersion: String?, skipCount: Int, version: String, skipLimit: Int): Int =
    if (skippedVersion == version) (skipLimit - skipCount).coerceAtLeast(0) else skipLimit

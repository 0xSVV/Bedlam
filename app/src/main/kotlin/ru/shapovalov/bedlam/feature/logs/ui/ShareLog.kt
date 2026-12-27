package ru.shapovalov.bedlam.feature.logs.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.feature.logs.data.LogExportDevice
import ru.shapovalov.hysteria.api.HysteriaCore
import java.io.File
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

private val exportLock = Mutex()
private const val TAG = "ShareLog"

internal suspend fun Context.shareLog(
    export: suspend (LogExportDevice, ZonedDateTime) -> String,
): Boolean = shareLogText { export(exportDevice(), ZonedDateTime.now()) }

internal suspend fun Context.shareLogText(
    textProvider: suspend () -> String,
): Boolean {
    if (!exportLock.tryLock()) return false
    val uri = try {
        withContext(Dispatchers.IO) {
            createLogShareUri(textProvider())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Failed to export diagnostic log", e)
        return false
    } finally {
        exportLock.unlock()
    }

    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        startActivity(
            Intent.createChooser(send, getString(R.string.logs_action_share_cd))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    } catch (e: Exception) {
        Log.w(TAG, "Unable to launch log share chooser", e)
        false
    }
}

// Recipients can open a URI long after the chooser returns. Never reuse an earlier grant.
internal fun Context.createLogShareUri(text: String): Uri {
    val directory = File(cacheDir, "logs").apply { mkdirs() }
    val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
    directory.listFiles()?.forEach { old ->
        if (old.isFile && old.name.startsWith("bedlam-log") && old.lastModified() < cutoff) {
            old.delete()
        }
    }
    val file = File.createTempFile("bedlam-log-", ".txt", directory)
    try {
        file.writeText(text)
        return FileProvider.getUriForFile(this, "$packageName.fileprovider", file, "bedlam-log.txt")
    } catch (e: Exception) {
        file.delete()
        throw e
    }
}

internal fun Context.exportDevice(): LogExportDevice {
    val packageInfo = runCatching { packageManager.getPackageInfo(packageName, 0) }.getOrNull()
    return LogExportDevice(
        appVersionName = packageInfo?.versionName.orEmpty(),
        appVersionCode = packageInfo?.longVersionCode ?: 0L,
        coreVersion = HysteriaCore.VERSION,
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        androidRelease = Build.VERSION.RELEASE,
        sdkInt = Build.VERSION.SDK_INT,
        abis = Build.SUPPORTED_ABIS.toList(),
    )
}

package ru.shapovalov.bedlam.feature.update.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.di.AppScope
import ru.shapovalov.bedlam.feature.update.domain.model.InstallStatus
import ru.shapovalov.bedlam.feature.update.domain.repository.UpdateInstaller
import java.io.File

@AppScope
@Inject
class ApkInstallerImpl(
    private val context: Context,
) : UpdateInstaller {

    private val _status = MutableStateFlow<InstallStatus>(InstallStatus.Idle)
    override val status: StateFlow<InstallStatus> = _status.asStateFlow()

    @Volatile
    private var committedApk: File? = null

    override suspend fun install(apk: File) = withContext(Dispatchers.IO) {
        _status.value = InstallStatus.InProgress
        var openSessionId: Int? = null
        try {
            val pm = context.packageManager
            if (!pm.canRequestPackageInstalls()) {
                _status.value = InstallStatus.NeedsInstallPermission
                return@withContext
            }
            if (!signersMatch(
                    installed = pm.installedSigners(context.packageName),
                    candidate = pm.archiveSigners(apk.absolutePath),
                )
            ) {
                _status.value = InstallStatus.SignatureMismatch
                return@withContext
            }
            val installer = pm.packageInstaller
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL,
            ).apply {
                setAppPackageName(context.packageName)
                setSize(apk.length())
            }
            val sessionId = installer.createSession(params)
            openSessionId = sessionId
            installer.openSession(sessionId).use { session ->
                session.openWrite(apk.name, 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                val statusIntent = Intent(context, UpdateInstallReceiver::class.java)
                val pendingIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    statusIntent,
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                session.commit(pendingIntent.intentSender)
                openSessionId = null
                committedApk = apk
            }
        } catch (e: CancellationException) {
            abandon(openSessionId)
            throw e
        } catch (e: Exception) {
            abandon(openSessionId)
            _status.value = InstallStatus.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    override fun reset() {
        _status.value = InstallStatus.Idle
    }

    private fun abandon(sessionId: Int?) {
        if (sessionId == null) return
        try {
            context.packageManager.packageInstaller.abandonSession(sessionId)
        } catch (_: Exception) {
            // Session already abandoned or finalized.
        }
    }

    fun onInstallStatus(intent: Intent) {
        val statusCode = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE,
        )
        when (statusCode) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm =
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(confirm)
                    } catch (e: Exception) {
                        _status.value = InstallStatus.Failed(e.message ?: "Unable to open installer prompt")
                    }
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                committedApk?.let { apk ->
                    try {
                        apk.delete()
                    } catch (_: Exception) {
                        // Best-effort cleanup; stale APKs are also pruned on next launch.
                    }
                }
                committedApk = null
                _status.value = InstallStatus.Idle
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                committedApk = null
                _status.value = InstallStatus.Idle
            }

            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                _status.value = InstallStatus.Failed(message ?: "Install failed (code $statusCode)")
            }
        }
    }
}

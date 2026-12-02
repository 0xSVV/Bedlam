package ru.shapovalov.bedlam.core.vpn

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.serialization.json.Json
import me.tatarka.inject.annotations.Inject
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.repository.ProfileRepository

@Inject
class VpnServiceLauncher(
    context: Context,
    private val profileRepository: ProfileRepository,
    private val json: Json,
) {
    private val appContext = context.applicationContext

    fun prepareIntent(): Intent? = VpnService.prepare(appContext)

    fun needsLocalNetworkPermission(): Boolean =
        Build.VERSION.SDK_INT >= ANDROID_17_API &&
            appContext.checkSelfPermission(LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    fun isServiceRunning(): Boolean {
        val am = appContext.getSystemService(ActivityManager::class.java) ?: return false
        val name = BedlamVpnService::class.java.name
        return am.getRunningServices(Int.MAX_VALUE).any { it.service.className == name }
    }

    fun start(profile: Profile, userInitiated: Boolean) {
        start(
            configJson = json.encodeToString(profile.config),
            profileName = profile.name,
            profileId = profile.id,
            userInitiated = userInitiated,
        )
    }

    suspend fun startActiveProfile(userInitiated: Boolean): StartActiveProfileResult {
        val profile = activeProfile() ?: return StartActiveProfileResult.NoActiveProfile
        start(profile, userInitiated)
        return StartActiveProfileResult.Started
    }

    suspend fun activeProfile(): Profile? {
        val activeId = profileRepository.getActiveId() ?: return null
        return profileRepository.get(activeId)
    }

    fun stop(requestId: String? = null) {
        val intent = Intent(appContext, BedlamVpnService::class.java).apply {
            action = BedlamVpnService.ACTION_STOP
            putExtra(BedlamVpnService.EXTRA_STOP_REQUEST_ID, requestId)
        }
        // Use startService (never startForegroundService) so stopping cannot trigger
        // ForegroundServiceStartNotAllowedException or flash a spurious Connecting notification.
        // Android allows startService whenever the service is already running in foreground
        // or the app is in foreground; IllegalStateException only fires if neither is true.
        try {
            appContext.startService(intent)
        } catch (_: IllegalStateException) {
            // Service is not running and app is backgrounded — nothing to stop.
        }
    }

    private fun start(
        configJson: String,
        profileName: String,
        profileId: String?,
        userInitiated: Boolean,
    ) {
        val intent = Intent(appContext, BedlamVpnService::class.java).apply {
            putExtra(BedlamVpnService.EXTRA_CONFIG_JSON, configJson)
            putExtra(BedlamVpnService.EXTRA_PROFILE_NAME, profileName)
            putExtra(BedlamVpnService.EXTRA_PROFILE_ID, profileId)
            putExtra(BedlamVpnService.EXTRA_USER_INITIATED, userInitiated)
        }
        ContextCompat.startForegroundService(appContext, intent)
    }

    companion object {
        const val ANDROID_17_API = 37
        const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    }
}

sealed interface StartActiveProfileResult {
    data object Started : StartActiveProfileResult
    data object NoActiveProfile : StartActiveProfileResult
}

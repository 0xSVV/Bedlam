package ru.shapovalov.bedlam

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.arkivanov.decompose.defaultComponentContext
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.core.power.domain.repository.PowerReliabilityRepository
import ru.shapovalov.bedlam.core.profile.domain.model.Profile
import ru.shapovalov.bedlam.core.profile.domain.repository.ProfileRepository
import ru.shapovalov.bedlam.core.theme.ThemeMode
import ru.shapovalov.bedlam.core.util.openUrl
import ru.shapovalov.bedlam.core.vpn.VpnServiceLauncher
import ru.shapovalov.bedlam.di.appComponent
import ru.shapovalov.bedlam.di.injected
import ru.shapovalov.bedlam.navigation.RootComponent
import ru.shapovalov.bedlam.ui.NativeLoadErrorContent
import ru.shapovalov.bedlam.ui.theme.BedlamTheme
import ru.shapovalov.bedlam.ui.theme.LocalAppearance
import ru.shapovalov.bedlam.ui.theme.ProvideSystemBarIcons

class MainActivity : ComponentActivity() {

    private val vpnServiceLauncher: VpnServiceLauncher by injected { vpnServiceLauncher }
    private val profileRepository: ProfileRepository by injected { profileRepository }
    private val powerReliabilityRepository: PowerReliabilityRepository by injected { powerReliabilityRepository }
    private var pendingStartProfileId: String? = null
    private var notificationPermissionRequested = false
    private lateinit var root: RootComponent

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val profileId = pendingStartProfileId
        pendingStartProfileId = null
        if (result.resultCode != RESULT_OK) {
            Log.w(TAG, "VPN permission denied")
            Toast.makeText(this, R.string.vpn_permission_denied, Toast.LENGTH_LONG).show()
        } else if (profileId != null) {
            lifecycleScope.launch {
                profileRepository.get(profileId)?.let { startVpnService(it) }
            }
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) Log.w(TAG, "Notification permission denied")
    }

    private val localNetworkPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val profileId = pendingStartProfileId
        pendingStartProfileId = null
        if (!granted) {
            Log.w(TAG, "Local network permission denied")
            Toast.makeText(this, R.string.local_network_permission_denied, Toast.LENGTH_LONG).show()
        } else if (profileId != null) {
            lifecycleScope.launch {
                profileRepository.get(profileId)?.let(::requestVpnPermission)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        WindowCompat.enableEdgeToEdge(window)
        val nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val darkIcons = nightMode != Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = darkIcons
            isAppearanceLightNavigationBars = darkIcons
        }
        val nativeLoadError = (application as BedlamApplication).nativeLoadError
        if (nativeLoadError != null) {
            setContent {
                BedlamTheme {
                    NativeLoadErrorContent(
                        error = nativeLoadError,
                        supportedAbis = Build.SUPPORTED_ABIS.toList(),
                    ) { openUrl(RELEASES_URL) }
                }
            }
            return
        }
        pendingStartProfileId = savedInstanceState?.getString(KEY_PENDING_PROFILE_ID)
        notificationPermissionRequested =
            savedInstanceState?.getBoolean(KEY_NOTIFICATION_PERMISSION_REQUESTED) == true

        val rootContext = defaultComponentContext()
        root = appComponent.rootComponentFactory.create(
            rootContext,
            { profile -> requestVpnPermissionThen(profile) },
        ) { stopVpnService() }
        if (savedInstanceState == null) handleImportIntent(intent)

        val appearancePreferences = appComponent.appearancePreferences
        // The preferences can arrive between composition and pre-draw. Wait for the themed UI itself.
        var themeReady = false
        splash.setKeepOnScreenCondition { !themeReady }
        setContent {
            val appearance = appearancePreferences.settings.collectAsStateWithLifecycle(
                initialValue = appearancePreferences.current,
            ).value ?: return@setContent
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (appearance.themeMode) {
                ThemeMode.System -> systemDark
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            CompositionLocalProvider(LocalAppearance provides appearance) {
                ProvideSystemBarIcons(window, darkIcons = !darkTheme) {
                    BedlamTheme(darkTheme = darkTheme) {
                        RootContent(root)
                    }
                }
            }
            SideEffect(Unit) { themeReady = true }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleImportIntent(intent)
    }

    private fun handleImportIntent(intent: Intent?) {
        if (!::root.isInitialized) return
        if (intent?.action != Intent.ACTION_VIEW) return
        val link = intent.dataString ?: return
        root.onImportLink(link)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingStartProfileId?.let { outState.putString(KEY_PENDING_PROFILE_ID, it) }
        outState.putBoolean(KEY_NOTIFICATION_PERMISSION_REQUESTED, notificationPermissionRequested)
    }

    private fun startVpnService(profile: Profile) {
        vpnServiceLauncher.start(profile, userInitiated = true)
        ensureNotificationPermission()
    }

    private fun stopVpnService() {
        vpnServiceLauncher.stop()
    }

    private fun requestVpnPermissionThen(profile: Profile) {
        if (vpnServiceLauncher.needsLocalNetworkPermission()) {
            pendingStartProfileId = profile.id
            localNetworkPermissionLauncher.launch(VpnServiceLauncher.LOCAL_NETWORK_PERMISSION)
            return
        }
        requestVpnPermission(profile)
    }

    private fun requestVpnPermission(profile: Profile) {
        val intent = vpnServiceLauncher.prepareIntent()
        if (intent != null) {
            pendingStartProfileId = profile.id
            vpnPermissionLauncher.launch(intent)
        } else {
            startVpnService(profile)
        }
    }

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (notificationPermissionRequested) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return
        notificationPermissionRequested = true
        lifecycleScope.launch {
            powerReliabilityRepository.markNotificationPermissionRequested()
        }
        notificationPermissionLauncher.launch(permission)
    }

    private companion object {
        const val TAG = "Bedlam"
        const val RELEASES_URL = "https://github.com/0xSVV/Bedlam/releases"
        const val KEY_PENDING_PROFILE_ID = "pending_start_profile_id"
        const val KEY_NOTIFICATION_PERMISSION_REQUESTED = "notification_permission_requested"
    }
}

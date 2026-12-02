package ru.shapovalov.bedlam.core.vpn.tile

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import ru.shapovalov.bedlam.BedlamApplication
import ru.shapovalov.bedlam.MainActivity
import ru.shapovalov.bedlam.R
import ru.shapovalov.bedlam.core.vpn.StartActiveProfileResult
import ru.shapovalov.bedlam.core.vpn.VpnServiceLauncher
import ru.shapovalov.bedlam.di.injected

class VpnPermissionActivity : ComponentActivity() {

    private val vpnServiceLauncher: VpnServiceLauncher by injected { vpnServiceLauncher }
    private var requested = false

    private val localNetworkPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            requestVpnPermission()
        } else {
            Toast.makeText(this, R.string.local_network_permission_denied, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            startActiveProfileAndFinish()
        } else {
            Toast.makeText(this, R.string.vpn_permission_denied, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if ((application as BedlamApplication).nativeLoadError != null) {
            openMainActivity()
            finish()
            return
        }
        requested = savedInstanceState?.getBoolean(KEY_REQUESTED) ?: false
        if (!requested) {
            requested = true
            requestPermissionsAndStart()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(KEY_REQUESTED, requested)
        super.onSaveInstanceState(outState)
    }

    private fun requestPermissionsAndStart() {
        if (vpnServiceLauncher.needsLocalNetworkPermission()) {
            localNetworkPermissionLauncher.launch(VpnServiceLauncher.LOCAL_NETWORK_PERMISSION)
            return
        }
        requestVpnPermission()
    }

    private fun requestVpnPermission() {
        val intent = vpnServiceLauncher.prepareIntent()
        if (intent != null) {
            vpnPermissionLauncher.launch(intent)
        } else {
            startActiveProfileAndFinish()
        }
    }

    private fun startActiveProfileAndFinish() {
        lifecycleScope.launch {
            when (vpnServiceLauncher.startActiveProfile(userInitiated = true)) {
                StartActiveProfileResult.NoActiveProfile -> openMainActivity()
                StartActiveProfileResult.Started -> Unit
            }
            finish()
        }
    }

    private fun openMainActivity() {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
        )
    }

    private companion object {
        const val KEY_REQUESTED = "requested"
    }
}

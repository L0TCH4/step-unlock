package app.stepunlock

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var resumeTick by mutableIntStateOf(0)

    private val permLauncher = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { resumeTick++ }

    private val vpnLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) startVpn()
        resumeTick++
    }

    private val notifLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val pkgUri = Uri.parse("package:$packageName")
        val actions = Actions(
            health = { permLauncher.launch(StepRepository.PERMISSIONS) },
            usage = { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, pkgUri)) },
            overlay = { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri)) },
            vpn = {
                val i = VpnService.prepare(this)
                if (i != null) vpnLauncher.launch(i) else { startVpn(); resumeTick++ }
            },
            notif = {
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            vpnSettings = { startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) },
            appSettings = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri)) },
        )
        setContent { StepUnlockTheme { StepUnlockApp(resumeTick, actions) } }
    }

    private fun startVpn() { startService(Intent(this, DnsVpnService::class.java)) }

    override fun onResume() {
        super.onResume()
        resumeTick++
        if (!GuardService.running) {
            startForegroundService(Intent(this, GuardService::class.java))
        }
        lifecycleScope.launch {
            try { StepRepository.sync(this@MainActivity) } catch (_: Exception) { }
            resumeTick++
        }
    }
}

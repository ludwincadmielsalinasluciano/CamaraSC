package com.camarasc.phone.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.camarasc.contracts.PairingUri
import com.camarasc.phone.ui.PermissionScreen
import com.camarasc.phone.ui.PhoneScreen
import com.camarasc.ui.CamaraTheme

class MainActivity : ComponentActivity() {
    private val controller get() = (application as CamaraApplication).controller
    private var allowed by mutableStateOf(false)
    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { checkPermissions() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (savedInstanceState == null) acceptInvitation(intent)
        if (!hasPermissions()) askPermissions.launch(wantedPermissions())
        setContent {
            CamaraTheme {
                if (allowed) {
                    val state by controller.state.collectAsStateWithLifecycle()
                    LaunchedEffect(state.stopped) { if (state.stopped) finishAndRemoveTask() }
                    PhoneScreen(state, controller::showOn, controller::forgetComputer, controller::answerOffer, controller::askCable)
                } else {
                    PermissionScreen(onAsk = { askPermissions.launch(wantedPermissions()) }, onOpenSettings = ::openSettings)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        acceptInvitation(intent)
    }

    /** Al volver de los ajustes del teléfono el permiso pudo cambiar. */
    override fun onResume() {
        super.onResume()
        checkPermissions()
    }

    private fun checkPermissions() {
        allowed = hasPermissions()
        if (!allowed) return
        controller.start()
        CameraService.start(this)
    }

    private fun acceptInvitation(intent: Intent) {
        intent.dataString?.let(PairingUri::parse)?.let(controller::offer)
    }

    private fun hasPermissions() = required.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    private fun wantedPermissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            required + Manifest.permission.POST_NOTIFICATIONS
        } else {
            required
        }

    private fun openSettings() =
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    private companion object {
        val required = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
    }
}

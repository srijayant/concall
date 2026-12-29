package com.aiconference.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.app.AlertDialog
import android.webkit.CookieManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.aiconference.app.ConferenceApp
import com.aiconference.app.audio.AudioController
import com.aiconference.app.popout.FreeformLauncher
import com.aiconference.app.popout.PopOutActivity
import com.aiconference.app.service.CallGridService
import com.aiconference.app.tiles.AiService
import com.aiconference.app.web.ChromeSignIn

class MainActivity : ComponentActivity() {

    private lateinit var audio: AudioController

    private var hasCameraPermission by mutableStateOf(false)
    private var hasMicPermission by mutableStateOf(false)

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            refreshPermissionState()
            CallGridService.start(this)
        }

    /** Pages waiting for Android's answer about the microphone. */
    private val micWaiters = mutableListOf<() -> Unit>()

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            refreshPermissionState()
            if (granted) {
                CallGridService.start(this)
            } else {
                Toast.makeText(
                    this,
                    "Allow the microphone for AI Con Call in Android Settings",
                    Toast.LENGTH_LONG,
                ).show()
            }
            answerMicWaiters()
        }

    private val askForMic: (() -> Unit) -> Unit = { done ->
        micWaiters += done
        if (micWaiters.size == 1) micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun answerMicWaiters() {
        val waiting = micWaiters.toList()
        micWaiters.clear()
        waiting.forEach { it() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val manager = ConferenceApp.tileManager(this)
        manager.micPermissionRequester = askForMic
        audio = AudioController(this)
        audio.applyDefaultRouting()
        refreshPermissionState()
        requestPermissions()

        val actions = ConferenceActions(
            popOutTile = { tile -> FreeformLauncher.popOutTile(this, tile) },
            bringBackTile = { tile -> PopOutActivity.closeFor(tile.id) },
            launchNativeApp = { service -> promptAndLaunchNative(service) },
            launchNativeNow = { service -> launchNativeNow(service) },
            openInChrome = { url -> ChromeSignIn.open(this, url) },
            isNativeAppInstalled = { service -> FreeformLauncher.isNativeAppInstalled(this, service) },
            toggleSpeaker = { audio.toggleSpeaker() },
            requestPermissions = { requestPermissions() },
        )

        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Look.Ink, surface = Look.Paper)) {
                ConferenceScreen(
                    manager = manager,
                    actions = actions,
                    hasCameraPermission = hasCameraPermission,
                    speakerOn = audio.speakerOn,
                )
            }
        }
    }

    override fun onPause() {
        runCatching { CookieManager.getInstance().flush() }
        super.onPause()
    }

    override fun onDestroy() {
        val manager = ConferenceApp.tileManager(this)
        if (manager.micPermissionRequester === askForMic) manager.micPermissionRequester = null
        answerMicWaiters()
        if (isFinishing) {
            audio.release()
            CallGridService.stop(this)
        }
        super.onDestroy()
    }

    private fun requestPermissions() {
        val wanted = buildList {
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (wanted.isEmpty()) {
            CallGridService.start(this)
        } else {
            permissionLauncher.launch(wanted.toTypedArray())
        }
    }

    private fun promptAndLaunchNative(service: AiService): Boolean {
        if (!FreeformLauncher.isNativeAppInstalled(this, service)) return false
        AlertDialog.Builder(this)
            .setTitle("Opens ${service.label} as a separate app")
            .setMessage(
                "Android cannot put another app inside this one, so ${service.label} " +
                    "will open on its own. This phone usually opens it full screen.\n\n" +
                    "To make it a small floating window:\n" +
                    "1. Open Recents (the square / swipe-up-and-hold)\n" +
                    "2. Long-press ${service.label}\n" +
                    "3. Tap Floating window\n\n" +
                    "Then switch back here — the call keeps running.",
            )
            .setPositiveButton("Open ${service.label}") { _, _ ->
                FreeformLauncher.launchNativeApp(this, service)
                Toast.makeText(
                    this,
                    "If it’s full screen: Recents → long-press → Floating window",
                    Toast.LENGTH_LONG,
                ).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
        return true
    }

    private fun launchNativeNow(service: AiService): Boolean {
        if (!FreeformLauncher.launchNativeApp(this, service)) return false
        Toast.makeText(
            this,
            "If it’s full screen: Recents → long-press → Floating window",
            Toast.LENGTH_LONG,
        ).show()
        return true
    }

    private fun refreshPermissionState() {
        hasCameraPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        hasMicPermission = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }
}

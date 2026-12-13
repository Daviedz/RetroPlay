package com.retroplay.player

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.retroplay.player.player.LibTab
import com.retroplay.player.player.PlayerController
import com.retroplay.player.ui.PlayerScreen
import com.retroplay.player.ui.UiActions

class MainActivity : ComponentActivity() {

    companion object {
        /** Set by the home-screen widget: "files", "library" or "playlist". */
        const val EXTRA_OPEN = "com.retroplay.player.OPEN"
    }

    private val controller: PlayerController get() = (application as RetroPlayApp).controller

    /** What to do once the music-library permission is granted. */
    private var afterReadPermission: (() -> Unit)? = null

    private val openDocs = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) controller.addDocuments(uris)
    }

    private val openFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) controller.playFolderTree(uri)
    }

    private val readPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val next = afterReadPermission
        afterReadPermission = null
        if (ok) next?.invoke()
        else Toast.makeText(this, "Permission is needed to read your music library", Toast.LENGTH_SHORT).show()
    }

    private val visPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        controller.onVisPermission(ok)
    }

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        // Hardware volume keys always control music volume while the app is open
        volumeControlStream = AudioManager.STREAM_MUSIC
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val actions = UiActions(
            openFiles = { openDocs.launch(arrayOf("audio/*")) },
            scanLibrary = { withReadPermission { controller.scanLibrary() } },
            requestVis = { visPermission.launch(Manifest.permission.RECORD_AUDIO) },
            showHelp = {},
            requestLibrary = { withReadPermission { controller.loadLibrary() } },
            pickFolder = { openFolder.launch(null) },
        )
        setContent {
            LaunchedEffect(controller.showOnLock) { showOverLockScreen(controller.showOnLock) }
            val conf = LocalConfiguration.current
            val landscape = conf.screenWidthDp > conf.screenHeightDp
            // Full screen On hides the bars in both orientations, for every skin
            val hideBars = controller.fullScreen >= 1
            LaunchedEffect(hideBars) { setFullScreen(hideBars) }
            PlayerScreen(controller, actions)
        }
        // A restore after the system closed the app re-delivers the same intent: don't play the file again
        if (savedInstanceState == null) handleOpen(intent)
        com.retroplay.player.player.Updater.autoCheck(application) // at most once a day, silent
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOpen(intent)
    }

    private fun handleOpen(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { controller.openExternal(it) }
            intent.data = null
            return
        }
        when (intent?.getStringExtra(EXTRA_OPEN)) {
            "files" -> openDocs.launch(arrayOf("audio/*"))
            "library" -> controller.libraryTab = LibTab.ALBUMS
            "playlist" -> controller.showPl = true
        }
        intent?.removeExtra(EXTRA_OPEN)
    }

    /** Lets the player appear on the lock screen (and open from the lock-screen notification). */
    private fun showOverLockScreen(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(on)
        } else {
            @Suppress("DEPRECATION")
            if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
    }

    /** Full screen: hides the status and navigation bars; a swipe from the edge shows them for a moment. */
    private fun setFullScreen(on: Boolean) {
        val ctl = WindowCompat.getInsetsController(window, window.decorView)
        if (Build.VERSION.SDK_INT >= 28) {
            // Allow drawing beside the camera hole (the app decides where to keep clear of it)
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        if (on) {
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            ctl.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun withReadPermission(action: () -> Unit) {
        val p = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE
        if (granted(p)) action() else {
            afterReadPermission = action
            readPermission.launch(p)
        }
    }

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    override fun onStart() {
        super.onStart()
        com.retroplay.player.widget.WidgetUpdater.appVisible = true
    }

    override fun onStop() {
        super.onStop()
        com.retroplay.player.widget.WidgetUpdater.appVisible = false
        controller.save()
        // Back on the home screen: make sure the widget shows the latest state right away
        try { com.retroplay.player.widget.WidgetUpdater.pushAll(this, controller) } catch (_: Exception) {}
    }
}

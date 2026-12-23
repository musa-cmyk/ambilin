package com.musacmyk.ambilin

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import com.musacmyk.ambilin.ui.AmbilinApp
import com.musacmyk.ambilin.ui.AmbilinTheme
import com.musacmyk.ambilin.ui.Tema

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val pickCookies = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importCookies(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.start(this)
        DownloadService.ensureChannels(this)
        if (savedInstanceState == null) handleIntent(intent)

        // Android 8–9 need storage permission to save into Download/Ambilin;
        // Android 13+ asks before an app may show the download notification.
        val needed = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> Manifest.permission.WRITE_EXTERNAL_STORAGE
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> Manifest.permission.POST_NOTIFICATIONS
            else -> null
        }
        if (needed != null && ContextCompat.checkSelfPermission(this, needed) != PackageManager.PERMISSION_GRANTED) {
            askPermission.launch(needed)
        }

        setContent {
            AmbilinTheme {
                AmbilinApp(vm = vm, fromShare = intent?.action == Intent.ACTION_SEND, onImportCookies = { pickCookies.launch(arrayOf("text/*", "application/octet-stream")) })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    // Android only lets the app read the clipboard while its window has focus.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        val text = runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() }.getOrNull()
        vm.onClipboard(text)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            vm.receiveShared(text)
        }
    }
}

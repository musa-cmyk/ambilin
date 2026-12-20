package com.musacmyk.ambilin

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.musacmyk.ambilin.ui.AmbilinTheme

/** Shows the platform's own login page; "Selesai" stores the session for Ambilin's downloads. */
class LoginActivity : ComponentActivity() {
    private var web: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val site = runCatching { Logins.Site.valueOf(intent.getStringExtra(EXTRA_SITE)!!) }.getOrNull()
        if (site == null) { finish(); return }

        val view = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // Some sites refuse logins from an app's WebView; present it as the phone's normal browser.
            settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("Version/\\S+ "), "")
            webViewClient = WebViewClient()
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            loadUrl(site.loginUrl)
        }
        web = view

        setContent {
            AmbilinTheme {
                BackHandler { if (view.canGoBack()) view.goBack() else finish() }
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Login ${site.label}", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                Text("Masuk seperti biasa, lalu tekan Selesai. Kata sandi tidak disimpan Ambilin.",
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { finish() }) { Text("Batal") }
                            Button(onClick = { done(site) }, shape = RoundedCornerShape(10.dp)) { Text("Selesai") }
                        }
                    }
                    AndroidView(factory = { view }, modifier = Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }

    private fun done(site: Logins.Site) {
        val ok = Logins.save(this, site)
        Toast.makeText(
            this,
            if (ok) "Login ${site.label} tersimpan" else "Belum terdeteksi login ${site.label}. Selesaikan login dulu.",
            Toast.LENGTH_LONG,
        ).show()
        if (ok) {
            setResult(RESULT_OK)
            finish()
        }
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SITE = "site"
    }
}

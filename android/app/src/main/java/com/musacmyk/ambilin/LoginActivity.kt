package com.musacmyk.ambilin

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import com.musacmyk.ambilin.ui.AmbilinTheme
import com.musacmyk.ambilin.ui.Tema
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shows the platform's own login page; "Selesai" stores the session for Ambilin's downloads. */
class LoginActivity : ComponentActivity() {
    private var web: WebView? = null
    private var loaded by mutableIntStateOf(0)
    private var problem by mutableStateOf<String?>(null)
    private var detected by mutableStateOf(false)
    private var failedUrl: String? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Tema.start(this)
        val site = runCatching { Logins.Site.valueOf(intent.getStringExtra(EXTRA_SITE)!!) }.getOrNull()
        if (site == null) { finish(); return }

        // Start signed out unless a working login is already stored; otherwise an old session would look like a new one.
        if (savedInstanceState == null) Logins.clearWeb(site)

        val view = WebView(this).apply {
            // Without MATCH_PARENT, WebView tells pages the screen is 0 px high (treated as wrap_content),
            // and login pages sized to the screen height come out blank.
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            // Some sites refuse logins from an app's WebView; present it as the phone's normal browser.
            settings.userAgentString = settings.userAgentString.replace("; wv", "").replace(Regex("Version/\\S+ "), "")
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            webViewClient = object : WebViewClient() {
                // Pages try to open their own app (intent://, fb://, …); stay on the web page instead.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    request.url.scheme != "https" && request.url.scheme != "http"

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    if (url != failedUrl) problem = null
                }

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (!request.isForMainFrame || problem != null) return
                    failedUrl = request.url.toString()
                    problem = "Halaman gagal dimuat (${error.description}). Periksa internet, lalu tekan Muat ulang."
                }

                override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                    if (!request.isForMainFrame) return
                    failedUrl = request.url.toString()
                    problem = "${site.label} sedang menolak permintaan (kode ${response.statusCode}). " +
                        "Tunggu beberapa menit atau ganti jaringan (Wi-Fi/data seluler), lalu tekan Muat ulang."
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) { loaded = newProgress }
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            loadUrl(site.loginUrl)
        }
        web = view

        // The page closes by itself as soon as the platform has accepted the login.
        lifecycleScope.launch {
            while (!Logins.webHasSession(site)) delay(1000)
            detected = true
            delay(2500) // let the platform finish setting its other cookies
            done(site)
        }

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
                                Text(
                                    if (detected) "Login berhasil, menyimpan…"
                                    else "Setelah masuk, layar ini menutup sendiri. Kata sandi tidak disimpan.",
                                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { failedUrl = null; problem = null; view.loadUrl(site.loginUrl) }) { Text("Muat ulang") }
                            Button(onClick = { done(site) }, shape = RoundedCornerShape(10.dp)) { Text("Selesai") }
                        }
                    }
                    if (loaded < 100) LinearProgressIndicator({ loaded / 100f }, Modifier.fillMaxWidth())
                    problem?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                    }
                    AndroidView(factory = { view }, modifier = Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }

    private fun done(site: Logins.Site) {
        if (isFinishing) return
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

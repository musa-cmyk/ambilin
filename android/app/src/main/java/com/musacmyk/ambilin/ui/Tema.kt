package com.musacmyk.ambilin.ui

import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.musacmyk.ambilin.Prefs
import com.musacmyk.ambilin.R

/** Light/dark choice for the whole app: follow the phone, always light, or always dark. */
object Tema {
    const val IKUT = "ikut"
    const val TERANG = "terang"
    const val GELAP = "gelap"

    var mode by mutableStateOf(IKUT)
        private set

    fun set(activity: ComponentActivity?, prefs: Prefs, value: String) {
        prefs.theme = value
        mode = value
        activity?.let { applyBars(it) }
    }

    /** Call in onCreate, before setContent. */
    fun start(activity: ComponentActivity) {
        mode = Prefs(activity).theme
        applyBars(activity)
    }

    /** Light status-bar icons while the green opening screen is up. */
    fun openingBars(activity: ComponentActivity) {
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        activity.enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
    }

    fun normalBars(activity: ComponentActivity) = applyBars(activity)

    private fun isDark(activity: ComponentActivity) = when (mode) {
        TERANG -> false
        GELAP -> true
        else -> activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }

    /** Status/navigation bar icons and the window behind the screen follow the chosen theme too. */
    private fun applyBars(activity: ComponentActivity) {
        val dark = isDark(activity)
        val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
        activity.enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        activity.window.setBackgroundDrawable(
            ColorDrawable(activity.getColor(if (dark) R.color.bg_dark else R.color.bg_light)),
        )
    }
}

@Composable
fun isAmbilinDark(): Boolean = when (Tema.mode) {
    Tema.TERANG -> false
    Tema.GELAP -> true
    else -> isSystemInDarkTheme()
}

/** One tap switches light ↔ dark. Shows the moon while light, the sun while dark. */
@Composable
fun TemaButton() {
    val context = LocalContext.current
    val dark = isAmbilinDark()
    IconButton(onClick = {
        Tema.set(context as? ComponentActivity, Prefs(context), if (dark) Tema.TERANG else Tema.GELAP)
    }) {
        Icon(
            painterResource(if (dark) R.drawable.ic_tema_terang else R.drawable.ic_tema_gelap),
            contentDescription = if (dark) "Ganti ke tema terang" else "Ganti ke tema gelap",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

package com.musacmyk.ambilin

import android.content.Context
import android.webkit.CookieManager
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/**
 * In-app login: the user signs in on the platform's own page inside a WebView; afterwards the
 * session cookies are written to cookies.txt, which yt-dlp and the photo readers then use.
 * Ambilin never sees the password.
 */
object Logins {
    enum class Site(val label: String, val loginUrl: String, val domains: List<String>, val sessionCookie: String) {
        INSTAGRAM("Instagram", "https://www.instagram.com/accounts/login/", listOf("instagram.com"), "sessionid"),
        FACEBOOK("Facebook", "https://m.facebook.com/login/", listOf("facebook.com"), "c_user"),
        X("X", "https://x.com/i/flow/login", listOf("x.com", "twitter.com"), "auth_token"),
    }

    /** ENDED: was signed in, but the session is gone or the platform started asking for a login again. */
    enum class Status { OUT, IN, ENDED }

    private val _changes = MutableStateFlow(0)
    /** Ticks whenever a login is added, removed or found to have ended. */
    val changes: StateFlow<Int> = _changes

    private fun prefs(context: Context) = context.getSharedPreferences("login", Context.MODE_PRIVATE)

    fun siteOf(url: String): Site? = when (Platform.of(url)) {
        Platform.INSTAGRAM -> Site.INSTAGRAM
        Platform.FACEBOOK -> Site.FACEBOOK
        Platform.X -> Site.X
        else -> null
    }

    fun status(context: Context, site: Site): Status {
        val p = prefs(context)
        if (isLoggedIn(context, site)) {
            if (!p.getBoolean("pernah_${site.name}", false)) p.edit().putBoolean("pernah_${site.name}", true).apply()
            return if (p.getBoolean("berakhir_${site.name}", false)) Status.ENDED else Status.IN
        }
        return if (p.getBoolean("pernah_${site.name}", false)) Status.ENDED else Status.OUT
    }

    /** The platform asked for a login although we sent one: the session has most likely ended. */
    fun noteLoginError(context: Context, url: String, raw: String?): Site? {
        val site = siteOf(url)?.takeIf { status(context, it) != Status.OUT } ?: return null
        val low = raw.orEmpty().lowercase()
        if (LOGIN_ERRORS.none { it in low }) return null
        prefs(context).edit().putBoolean("berakhir_${site.name}", true).apply()
        _changes.update { it + 1 }
        return site
    }

    private val LOGIN_ERRORS = listOf(
        "login required", "log in", "logged in", "logged-in", "cookies are no longer valid", "authenticat", "empty media response", "http error 401",
    )

    private fun forget(context: Context, site: Site) =
        prefs(context).edit().remove("pernah_${site.name}").remove("berakhir_${site.name}").apply()

    /** "Abaikan" on the reminder: keep whatever is stored, stop reminding. */
    fun dismissEnded(context: Context, site: Site) {
        forget(context, site)
        _changes.update { it + 1 }
    }

    private fun file(context: Context) = File(context.filesDir, "cookies.txt")

    private fun lines(context: Context): List<String> = file(context).takeIf { it.exists() }?.readLines().orEmpty()

    private fun domainOf(line: String) = line.removePrefix("#HttpOnly_").substringBefore('\t').trimStart('.')

    private fun belongs(line: String, site: Site) =
        line.isNotBlank() && (!line.startsWith("#") || line.startsWith("#HttpOnly_")) &&
            site.domains.any { d -> domainOf(line).let { it == d || it.endsWith(".$d") } }

    fun isLoggedIn(context: Context, site: Site): Boolean =
        lines(context).any { line ->
            val c = line.split('\t')
            val until = c.getOrNull(4)?.toLongOrNull() ?: 0L // 0 = no end date
            belongs(line, site) && c.getOrNull(5) == site.sessionCookie && (until == 0L || until > System.currentTimeMillis() / 1000)
        }

    /** True once the login page has produced a session (used to close the page by itself). */
    fun webHasSession(site: Site): Boolean {
        val cm = CookieManager.getInstance()
        return site.domains.any { d ->
            cm.getCookie("https://www.$d").orEmpty().split(';').any { c ->
                c.substringBefore('=').trim() == site.sessionCookie && c.substringAfter('=', "").trim().length > 3
            }
        }
    }

    /** Copies the WebView's cookies for [site] into cookies.txt. Returns true when a session was found. */
    fun save(context: Context, site: Site): Boolean {
        val cm = CookieManager.getInstance()
        cm.flush()
        val expiry = System.currentTimeMillis() / 1000 + 365L * 24 * 3600
        val fresh = mutableListOf<String>()
        var session = false
        for (d in site.domains) {
            val raw = cm.getCookie("https://www.$d") ?: cm.getCookie("https://$d") ?: continue
            raw.split(';').map { it.trim() }.filter { it.contains('=') }.forEach { pair ->
                val name = pair.substringBefore('=').trim()
                val value = pair.substringAfter('=').trim()
                if (name.isEmpty() || value.isEmpty()) return@forEach
                if (name == site.sessionCookie) session = true
                fresh += listOf(".$d", "TRUE", "/", "TRUE", expiry.toString(), name, value).joinToString("\t")
            }
        }
        if (!session) return false
        write(context, lines(context).filterNot { belongs(it, site) } + fresh)
        prefs(context).edit().putBoolean("pernah_${site.name}", true).remove("berakhir_${site.name}").apply()
        _changes.update { it + 1 }
        return true
    }

    fun logout(context: Context, site: Site) {
        clearWeb(site)
        write(context, lines(context).filterNot { belongs(it, site) })
        forget(context, site)
    }

    /** Signs the login browser out, so an old session isn't mistaken for a new login. */
    fun clearWeb(site: Site) {
        val cm = CookieManager.getInstance()
        for (d in site.domains) {
            val raw = cm.getCookie("https://www.$d").orEmpty()
            raw.split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.forEach { name ->
                cm.setCookie("https://www.$d", "$name=; Max-Age=0; Domain=.$d; Path=/; Secure")
                cm.setCookie("https://www.$d", "$name=; Max-Age=0; Path=/; Secure")
            }
        }
        cm.flush()
    }

    private fun write(context: Context, all: List<String>) {
        val body = all.filterNot { it.startsWith("# Netscape") }
        val f = file(context)
        if (body.none { it.isNotBlank() && (!it.startsWith("#") || it.startsWith("#HttpOnly_")) }) {
            f.delete()
        } else {
            f.writeText((listOf("# Netscape HTTP Cookie File") + body).joinToString("\n") + "\n")
        }
        Web.loadCookies(context)
    }
}

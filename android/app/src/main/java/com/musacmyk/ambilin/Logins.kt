package com.musacmyk.ambilin

import android.content.Context
import android.webkit.CookieManager
import java.io.File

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

    private fun file(context: Context) = File(context.filesDir, "cookies.txt")

    private fun lines(context: Context): List<String> = file(context).takeIf { it.exists() }?.readLines().orEmpty()

    private fun domainOf(line: String) = line.removePrefix("#HttpOnly_").substringBefore('\t').trimStart('.')

    private fun belongs(line: String, site: Site) =
        line.isNotBlank() && (!line.startsWith("#") || line.startsWith("#HttpOnly_")) &&
            site.domains.any { d -> domainOf(line).let { it == d || it.endsWith(".$d") } }

    fun isLoggedIn(context: Context, site: Site): Boolean =
        lines(context).any { belongs(it, site) && it.split('\t').getOrNull(5) == site.sessionCookie }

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
        if (fresh.isEmpty()) return false
        write(context, lines(context).filterNot { belongs(it, site) } + fresh)
        return session
    }

    fun logout(context: Context, site: Site) {
        val cm = CookieManager.getInstance()
        for (d in site.domains) {
            val raw = cm.getCookie("https://www.$d").orEmpty()
            raw.split(';').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.forEach { name ->
                cm.setCookie("https://www.$d", "$name=; Max-Age=0; Domain=.$d; Path=/")
            }
        }
        cm.flush()
        write(context, lines(context).filterNot { belongs(it, site) })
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

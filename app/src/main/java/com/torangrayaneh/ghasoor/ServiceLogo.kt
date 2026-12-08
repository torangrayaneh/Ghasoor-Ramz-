package com.torangrayaneh.ghasoor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

private object ServiceFaviconCache {
    val images = ConcurrentHashMap<String, Bitmap>()
}

internal fun serviceWebsiteFor(name: String): String {
    val domain = when (name) {
        "Instagram" -> "www.instagram.com"
        "Gmail" -> "mail.google.com"
        "Yahoo" -> "mail.yahoo.com"
        "Outlook / Hotmail", "Outlook" -> "outlook.live.com"
        "Telegram" -> "web.telegram.org"
        "WhatsApp" -> "web.whatsapp.com"
        "YouTube" -> "www.youtube.com"
        "Facebook" -> "www.facebook.com"
        "X (Twitter)", "X" -> "x.com"
        "Netflix" -> "www.netflix.com"
        "Microsoft" -> "account.microsoft.com"
        "Apple iCloud", "iCloud" -> "www.icloud.com"
        "GitHub" -> "github.com"
        "LinkedIn" -> "www.linkedin.com"
        "TikTok" -> "www.tiktok.com"
        "Discord" -> "discord.com"
        else -> name
    }
    return if (domain.startsWith("http")) domain else "https://$domain"
}

/**
 * Loads the service's own website favicon once and caches it locally.
 * No account names, passwords or vault records are sent; only the public site
 * domain is requested from Google's public favicon endpoint.
 */
@Composable
internal fun ServiceLogo(
    serviceName: String,
    website: String,
    size: Dp,
    fallbackText: String,
    fallbackColor: Color
) {
    var logo by remember(serviceName, website) { mutableStateOf<Bitmap?>(null) }
    val domain = remember(serviceName, website) {
        val candidate = website.ifBlank { serviceWebsiteFor(serviceName) }
        runCatching {
            val host = java.net.URI(if (candidate.startsWith("http")) candidate else "https://$candidate").host
            host?.removePrefix("www.") ?: serviceName
        }.getOrDefault(serviceName)
    }
    LaunchedEffect(domain) {
        logo = ServiceFaviconCache.images[domain]
        if (logo == null) {
            logo = withContext(Dispatchers.IO) {
                runCatching {
                    val encoded = URLEncoder.encode("https://$domain", "UTF-8")
                    val connection = URL("https://www.google.com/s2/favicons?domain_url=$encoded&sz=128")
                        .openConnection()
                    connection.connectTimeout = 5000
                    connection.readTimeout = 5000
                    connection.getInputStream().use { BitmapFactory.decodeStream(it) }
                }.getOrNull()?.also { ServiceFaviconCache.images[domain] = it }
            }
        }
    }
    Surface(
        modifier = Modifier.padding(0.dp),
        shape = RoundedCornerShape(10.dp),
        color = if (logo == null) fallbackColor.copy(alpha = 0.16f) else Color.White
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val image = logo
            if (image != null) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "لوگوی رسمی $serviceName",
                    modifier = Modifier.fillMaxSize().padding(4.dp),
                    contentScale = ContentScale.Fit
                )
            } else {
                Text(fallbackText, color = fallbackColor, fontWeight = FontWeight.ExtraBold)
            }
        }
    }
}


internal data class DiscoveredService(val name: String, val website: String)

internal fun loadDiscoveredServices(context: android.content.Context): List<DiscoveredService> =
    context.getSharedPreferences("service_catalog", android.content.Context.MODE_PRIVATE)
        .getStringSet("custom_services", emptySet()).orEmpty().mapNotNull { item ->
            val parts = item.split("|||", limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].startsWith("https://"))
                DiscoveredService(parts[0], parts[1]) else null
        }.sortedBy { it.name.lowercase() }

internal fun saveDiscoveredService(context: android.content.Context, service: DiscoveredService) {
    val prefs = context.getSharedPreferences("service_catalog", android.content.Context.MODE_PRIVATE)
    val all = prefs.getStringSet("custom_services", emptySet()).orEmpty().toMutableSet()
    all.removeAll { it.substringBefore("|||").equals(service.name, ignoreCase = true) }
    all.add(service.name + "|||" + service.website)
    prefs.edit().putStringSet("custom_services", all).apply()
}

/** Finds a likely official homepage. The user confirms the result before saving it. */
internal suspend fun discoverServiceWebsite(serviceName: String): String? = withContext(Dispatchers.IO) {
    val known = mapOf(
        "trust wallet" to "https://trustwallet.com", "trustwallet" to "https://trustwallet.com",
        "metamask" to "https://metamask.io", "binance" to "https://www.binance.com",
        "coinbase" to "https://www.coinbase.com", "signal" to "https://signal.org",
        "spotify" to "https://www.spotify.com", "zoom" to "https://zoom.us",
        "dropbox" to "https://www.dropbox.com", "notion" to "https://www.notion.so",
        "canva" to "https://www.canva.com", "steam" to "https://store.steampowered.com"
    )
    known[serviceName.trim().lowercase()]?.let { return@withContext it }
    runCatching {
        val query = URLEncoder.encode("$serviceName official website", "UTF-8")
        val connection = URL("https://html.duckduckgo.com/html/?q=$query").openConnection()
            as java.net.HttpURLConnection
        connection.connectTimeout = 7000
        connection.readTimeout = 7000
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/120 Safari/537.36")
        val html = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        val href = Regex("""class=["'][^"']*result__a[^"']*["'][^>]*href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1) ?: return@runCatching null
        val decodedHref = href.replace("&amp;", "&")
        val target = runCatching {
            val uri = java.net.URI(decodedHref)
            val uddg = uri.rawQuery?.split("&")?.firstOrNull { it.startsWith("uddg=") }?.substringAfter("uddg=")
            if (uddg != null) java.net.URLDecoder.decode(uddg, "UTF-8") else decodedHref
        }.getOrDefault(decodedHref)
        val host = java.net.URI(target).host?.lowercase()?.removePrefix("www.") ?: return@runCatching null
        if (!host.contains(".") || host.endsWith(".duckduckgo.com")) return@runCatching null
        "https://$host"
    }.getOrNull()
}

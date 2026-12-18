package com.torangrayaneh.ghasoor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale

/**
 * Fully offline service marks. No favicon, DNS, HTTP or other network requests.
 * The mark is bundled/rendered locally and never transmits the selected domain.
 */
private data class LocalBrand(val mark: String, val color: Color)

private fun localBrand(name: String): LocalBrand {
    val n = name.lowercase(Locale.ROOT)
    return when {
        "instagram" in n -> LocalBrand("◎", Color(0xFFE1306C))
        "gmail" in n -> LocalBrand("M", Color(0xFFEA4335))
        "google" in n -> LocalBrand("G", Color(0xFF4285F4))
        "yahoo" in n -> LocalBrand("Y!", Color(0xFF6001D2))
        "outlook" in n || "hotmail" in n || "microsoft" in n -> LocalBrand("O", Color(0xFF1686D9))
        "telegram" in n -> LocalBrand("➤", Color(0xFF229ED9))
        "whatsapp" in n -> LocalBrand("◉", Color(0xFF25D366))
        "youtube" in n -> LocalBrand("▶", Color(0xFFFF0033))
        "facebook" in n -> LocalBrand("f", Color(0xFF1877F2))
        "netflix" in n -> LocalBrand("N", Color(0xFFE50914))
        "apple" in n || "icloud" in n -> LocalBrand("●", Color(0xFF8E8E93))
        "github" in n -> LocalBrand("GH", Color(0xFF6E5494))
        "linkedin" in n -> LocalBrand("in", Color(0xFF0A66C2))
        "tiktok" in n -> LocalBrand("♪", Color(0xFF25F4EE))
        "discord" in n -> LocalBrand("◈", Color(0xFF5865F2))
        "trust wallet" in n || "trustwallet" in n -> LocalBrand("T", Color(0xFF3375BB))
        "metamask" in n -> LocalBrand("M", Color(0xFFE2761B))
        "binance" in n -> LocalBrand("B", Color(0xFFF3BA2F))
        "coinbase" in n -> LocalBrand("C", Color(0xFF1652F0))
        "spotify" in n -> LocalBrand("≋", Color(0xFF1DB954))
        "signal" in n -> LocalBrand("S", Color(0xFF3A76F0))
        "zoom" in n -> LocalBrand("Z", Color(0xFF2D8CFF))
        "dropbox" in n -> LocalBrand("D", Color(0xFF0061FF))
        "notion" in n -> LocalBrand("N", Color(0xFF222222))
        "canva" in n -> LocalBrand("C", Color(0xFF00C4CC))
        "steam" in n -> LocalBrand("S", Color(0xFF1B2838))
        else -> LocalBrand(n.trim().take(2).uppercase(Locale.ROOT).ifBlank { "•" }, Color(0xFFB89B58))
    }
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

@Composable
internal fun ServiceLogo(
    serviceName: String,
    website: String,
    size: Dp,
    fallbackText: String,
    fallbackColor: Color
) {
    val brand = localBrand(serviceName)
    Surface(shape = RoundedCornerShape(10.dp), color = Color.White) {
        Box(Modifier.fillMaxSize().padding(3.dp), contentAlignment = Alignment.Center) {
            Text(brand.mark.ifBlank { fallbackText }, color = brand.color.takeIf { brand.mark.isNotBlank() } ?: fallbackColor,
                fontWeight = FontWeight.Black, maxLines = 1)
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

/** Offline catalog only. Unknown services must have their URL entered manually. */
internal suspend fun discoverServiceWebsite(serviceName: String): String? {
    val known = mapOf(
        "trust wallet" to "https://trustwallet.com", "trustwallet" to "https://trustwallet.com",
        "metamask" to "https://metamask.io", "binance" to "https://www.binance.com",
        "coinbase" to "https://www.coinbase.com", "signal" to "https://signal.org",
        "spotify" to "https://www.spotify.com", "zoom" to "https://zoom.us",
        "dropbox" to "https://www.dropbox.com", "notion" to "https://www.notion.so",
        "canva" to "https://www.canva.com", "steam" to "https://store.steampowered.com"
    )
    return known[serviceName.trim().lowercase(Locale.ROOT)]
}

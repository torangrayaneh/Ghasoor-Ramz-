package com.torangrayaneh.ghasoor

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Loads only drawable assets packaged inside the APK. No runtime network calls. */
@Composable
internal fun ServiceLogo(
    serviceName: String,
    website: String,
    size: Dp,
    fallbackText: String,
    fallbackColor: Color
) {
    val context = LocalContext.current
    val resourceName = remember(serviceName) {
        when (serviceName.trim().lowercase()) {
            "instagram" -> "service_instagram"
            "gmail" -> "service_gmail"
            "yahoo" -> "service_yahoo"
            "outlook", "outlook / hotmail" -> "service_outlook"
            "telegram" -> "service_telegram"
            "whatsapp" -> "service_whatsapp"
            "youtube" -> "service_youtube"
            "facebook" -> "service_facebook"
            "x", "x (twitter)" -> "service_x"
            "netflix" -> "service_netflix"
            "microsoft" -> "service_microsoft"
            "apple icloud", "icloud" -> "service_icloud"
            "github" -> "service_github"
            "linkedin" -> "service_linkedin"
            "tiktok" -> "service_tiktok"
            "discord" -> "service_discord"
            "trust wallet", "trustwallet" -> "service_trustwallet"
            "metamask" -> "service_metamask"
            "binance" -> "service_binance"
            "coinbase" -> "service_coinbase"
            "signal" -> "service_signal"
            "spotify" -> "service_spotify"
            "zoom" -> "service_zoom"
            "dropbox" -> "service_dropbox"
            "notion" -> "service_notion"
            "canva" -> "service_canva"
            "steam" -> "service_steam"
            else -> ""
        }
    }
    val logoId = remember(resourceName) {
        if (resourceName.isBlank()) 0
        else context.resources.getIdentifier(resourceName, "drawable", context.packageName)
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(10.dp),
        color = if (logoId == 0) fallbackColor.copy(alpha = 0.16f) else Color.White
    ) {
        Box(Modifier.fillMaxSize().padding(3.dp), contentAlignment = Alignment.Center) {
            if (logoId != 0) {
                Image(
                    painter = painterResource(logoId),
                    contentDescription = "لوگوی $serviceName",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                Text(
                    text = fallbackText.ifBlank { serviceName.trim().take(1).uppercase() },
                    color = fallbackColor,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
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

/** Suggests known domains from a local map; never performs a web search. */
internal suspend fun discoverServiceWebsite(serviceName: String): String? {
    val known = mapOf(
        "instagram" to "https://www.instagram.com", "gmail" to "https://mail.google.com",
        "yahoo" to "https://mail.yahoo.com", "outlook" to "https://outlook.live.com",
        "outlook / hotmail" to "https://outlook.live.com", "telegram" to "https://web.telegram.org",
        "whatsapp" to "https://web.whatsapp.com", "youtube" to "https://www.youtube.com",
        "facebook" to "https://www.facebook.com", "x" to "https://x.com",
        "x (twitter)" to "https://x.com", "netflix" to "https://www.netflix.com",
        "microsoft" to "https://account.microsoft.com", "apple icloud" to "https://www.icloud.com",
        "icloud" to "https://www.icloud.com", "github" to "https://github.com",
        "linkedin" to "https://www.linkedin.com", "tiktok" to "https://www.tiktok.com",
        "discord" to "https://discord.com", "trust wallet" to "https://trustwallet.com",
        "trustwallet" to "https://trustwallet.com", "metamask" to "https://metamask.io",
        "binance" to "https://www.binance.com", "coinbase" to "https://www.coinbase.com",
        "signal" to "https://signal.org", "spotify" to "https://www.spotify.com",
        "zoom" to "https://zoom.us", "dropbox" to "https://www.dropbox.com",
        "notion" to "https://www.notion.so", "canva" to "https://www.canva.com",
        "steam" to "https://store.steampowered.com"
    )
    return known[serviceName.trim().lowercase()]
}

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

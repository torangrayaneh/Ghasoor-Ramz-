package com.torangrayaneh.ghasoor

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyStore
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyGenerator
import javax.crypto.Mac

class LicenseManager(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("ghasoor_license", Context.MODE_PRIVATE)
    private val keyAlias = "ghasoor_license_device_binding"
    private val productId = "ghasoor-ramz"

    fun isLicensed(): Boolean {
        return try {
            val payload = prefs.getString("license_payload", null) ?: return false
            val signature = prefs.getString("license_signature", null) ?: return false
            verifyAndRead(payload, signature) != null
        } catch (_: Exception) { false }
    }

    fun createDeviceRequest(): String = JSONObject()
        .put("productId", productId)
        .put("deviceId", deviceId())
        .put("appVersion", BuildConfig.VERSION_NAME)
        .put("requestCreatedAt", System.currentTimeMillis())
        .toString(2)

    fun importLicense(fileBytes: ByteArray): String {
        require(fileBytes.size in 2..16_384) { "فایل مجوز خالی یا بیش از حد بزرگ است." }
        val certificate = JSONObject(String(fileBytes, Charsets.UTF_8))
        val payload = certificate.getString("payload")
        val signature = certificate.getString("signature")
        val license = verifyAndRead(payload, signature)
            ?: throw SecurityException("امضای مجوز معتبر نیست یا این مجوز برای دستگاه دیگری صادر شده است.")
        prefs.edit().putString("license_payload", payload)
            .putString("license_signature", signature).commit()
        val licenseId = license.optString("licenseId")
        "مجوز مادام‌العمر با موفقیت فعال شد. کد مجوز: \${licenseId.take(8)}"
    }

    private fun verifyAndRead(payloadEncoded: String, signatureEncoded: String): JSONObject? {
        val payloadBytes = Base64.decode(payloadEncoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val signatureBytes = Base64.decode(signatureEncoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val publicKeyBytes = Base64.decode(PUBLIC_KEY_B64, Base64.DEFAULT)
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(publicKeyBytes))
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(publicKey)
        verifier.update(payloadBytes)
        if (!verifier.verify(signatureBytes)) return null

        val data = JSONObject(String(payloadBytes, Charsets.UTF_8))
        if (data.optString("productId") != productId) return null
        if (data.optString("licenseType") != "lifetime") return null
        if (data.optInt("maxDevices", 0) != 1) return null
        if (data.optString("deviceId") != deviceId()) return null
        if (data.optString("licenseId").isBlank()) return null
        val issuedAt = data.optLong("issuedAt", 0L)
        if (issuedAt <= 0L || issuedAt > System.currentTimeMillis() + 86_400_000L) return null
        return data
    }

    private fun deviceId(): String {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!keyStore.containsAlias(keyAlias)) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(
                keyAlias, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            ).setDigests(KeyProperties.DIGEST_SHA256).build())
            generator.generateKey()
        }
        val secretKey = keyStore.getKey(keyAlias, null)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(secretKey)
        val digest = mac.doFinal("com.torangrayaneh.ghasoor|license-device-v1".toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    companion object {
        private const val PUBLIC_KEY_B64 = "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAz4YaSa93x8BxRYjy1Oy1WM0x3uS1El0u+6QIafagW7szmXg3gLzRZnFlUksoJzdDixX+dPGqQGMdNsNMEa8iUGn8qHMvkJT/jytDH4ko+LhK1/EjnAsK/lVu2vdc94+/8twDjyB936Ib4o/zCH8umvMnqQKa73rILDwMwg5PgunLpVnbXTf24aeyCwYCMifY5DT3URhObIoVRtaJmWAZqS753qH9mqD8+m4DLddF4yhflERMkxaON5FaF2Phrz/uuryVlsPGMfwBHlrPe2+Ra2yrGpO4of3IwRjj8ggonH+yHM505J18F3Zlwf+dPfFlrQpYyYciJcJOFGJ0lzisWKqc5yit7UxPzIoRxWcZRLx4C4/4bqHkr0RfGh+mUpGonuFx5GZJz4mqp58ZYh+e6us5ViqZnJdppiPt7E5cVHyqg8Yp31q2r3cDdPviMHFbzkXbd3a3PJQbhxili8N84scZ7cApJxm0htihFn/KOwBkmCcKkN8yUIYAzjco1LgpAgMBAAE="
    }
}

@Composable
fun LicenseActivationScreen(licenseManager: LicenseManager, onActivated: () -> Unit) {
    val context = LocalContext.current
    var message by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }

    val createRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(licenseManager.createDeviceRequest().toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException("ذخیره فایل درخواست انجام نشد.")
                message = "فایل درخواست ساخته شد؛ آن را برای فروشنده ارسال کنید."
            } catch (e: Exception) { message = e.localizedMessage ?: "ساخت فایل درخواست ناموفق بود." }
        }
    }
    val openLicense = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            working = true
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("خواندن فایل مجوز ممکن نشد.")
                message = licenseManager.importLicense(bytes)
                onActivated()
            } catch (e: Exception) {
                message = e.localizedMessage ?: "فایل مجوز معتبر نیست."
            } finally { working = false }
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0B1220)).padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.fillMaxWidth().background(Color(0xFF151F30), RoundedCornerShape(24.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(Icons.Filled.Shield, null, tint = Color(0xFFD6B36A), modifier = Modifier.size(58.dp))
            Text("مجوز استفاده از گاوصندوق", color = Color(0xFFF4F0E6), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "خرید مادام‌العمر برای یک دستگاه. برای فعال‌سازی اینترنت لازم نیست؛ ابتدا فایل درخواست دستگاه را بسازید و برای فروشنده بفرستید.",
                color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodyMedium
            )
            Button(
                onClick = { createRequest.launch("GhasoorRamz-device-request.json") },
                enabled = !working, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD6B36A), contentColor = Color(0xFF0B1220))
            ) {
                Icon(Icons.Filled.FileDownload, null)
                Spacer(Modifier.width(8.dp))
                Text("۱. ساخت فایل درخواست دستگاه", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { openLicense.launch(arrayOf("*/*")) },
                enabled = !working, modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.FileOpen, null)
                Spacer(Modifier.width(8.dp))
                Text("۲. انتخاب و وارد کردن فایل مجوز")
            }
            if (working) CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            if (message.isNotBlank()) Text(message, color = if (message.contains("موفق") || message.contains("ساخته شد")) Color(0xFFD6B36A) else MaterialTheme.colorScheme.error)
            Text(
                "پس از تأیید فایل امضاشده، برنامه برای همیشه روی همین گوشی و بدون اینترنت فعال می‌ماند. تعویض گوشی نیازمند صدور مجوز جدید است.",
                color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
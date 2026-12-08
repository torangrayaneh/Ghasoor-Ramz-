package com.torangrayaneh.ghasoor

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.security.KeyFactory
import javax.crypto.KeyGenerator
import javax.crypto.Mac

/**
 * Lifetime, single-device license verifier.
 * The app contains only the public key. The RSA private key must remain on the licensing server.
 * A hardware-backed Android Keystore HMAC key creates a non-exportable device binding.
 */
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

    suspend fun activate(activationCode: String): String = withContext(Dispatchers.IO) {
        val baseUrl = BuildConfig.LICENSE_API_URL.trim().trimEnd('/')
        require(baseUrl.startsWith("https://")) {
            "سرویس فعال‌سازی هنوز پیکربندی نشده است؛ نشانی امن سرور باید در نسخه انتشار تنظیم شود."
        }
        val cleanCode = activationCode.trim().uppercase()
        require(cleanCode.matches(Regex("GR-[A-F0-9-]{16,40}"))) { "کد خرید معتبر نیست." }

        val connection = (URL("$baseUrl/v1/activate").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 20000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val request = JSONObject()
                .put("productId", productId)
                .put("activationCode", cleanCode)
                .put("deviceId", deviceId())
                .put("appVersion", BuildConfig.VERSION_NAME)
            connection.outputStream.use { it.write(request.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = try { JSONObject(body) } catch (_: Exception) {
                throw IllegalStateException("پاسخ سرور فعال‌سازی قابل خواندن نیست.")
            }
            if (status !in 200..299) {
                throw IllegalStateException(response.optString("error", "فعال‌سازی انجام نشد."))
            }
            val payload = response.getString("payload")
            val signature = response.getString("signature")
            if (verifyAndRead(payload, signature) == null) {
                throw SecurityException("گواهی مجوز معتبر نیست یا برای این دستگاه صادر نشده است.")
            }
            prefs.edit().putString("license_payload", payload)
                .putString("license_signature", signature).commit()
            "مجوز دائمی با موفقیت فعال شد."
        } finally {
            connection.disconnect()
        }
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
        if (data.optLong("issuedAt", 0L) <= 0L) return null
        return data
    }

    private fun deviceId(): String {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!keyStore.containsAlias(keyAlias)) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
                ).setDigests(KeyProperties.DIGEST_SHA256).build()
            )
            generator.generateKey()
        }
        val secretKey = keyStore.getKey(keyAlias, null)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(secretKey)
        val digest = mac.doFinal("com.torangrayaneh.ghasoor|license-device-v1".toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    companion object {
        // RSA public key only. Never place LICENSE_PRIVATE_KEY on Android or in Git.
        private const val PUBLIC_KEY_B64 = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAtH1af2yCs9czVThbJZEP0Wl7KYB5htfQx0N2QHZaObnRk7jBd7/MHGM4dAqO6+gtgm7v5Mu2AwPZuKjvwDIBCgzoTbrg5XbKyBIj/a50l8w4xNjmWY3UQ6Fp3a4zs0X+Eg+uhjQE5LJAl1ZKA6Q7U7i/WoNZlOux7WZpSoCr1Rnfv9QBa8Bt2gBpEx02RS9Ki8ppsG5ezyhpPEKYHRP5XpzUIfFpBqW//sHtWa40EH+N10yuLq5R4DtVHIZ+k7w1FiZa7Bx0VTq9eR0k/xa0BcrJY7NrRPN3VllN2DjNkAv8gTnehoPk6foAvvKPLbdqHbld+FwncXlsjhstp0u5rQIDAQAB"
    }
}

@Composable
fun LicenseActivationScreen(licenseManager: LicenseManager, onActivated: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Box(
        Modifier.fillMaxSize().background(Color(0xFF0B1220)).padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().background(Color(0xFF151F30), RoundedCornerShape(24.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(Icons.Filled.Shield, null, tint = Color(0xFFD6B36A), modifier = Modifier.size(58.dp))
            Text("مجوز استفاده از گاوصندوق", color = Color(0xFFF4F0E6), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "این نسخه با خرید دائمی و فقط برای یک دستگاه فعال می‌شود. پس از فعال‌سازی، برای استفاده روزمره به اینترنت نیاز ندارید.",
                color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodyMedium
            )
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.uppercase(); message = "" },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("کد فعال‌سازی خرید") },
                placeholder = { Text("GR-XXXX-XXXX-XXXX-XXXX-XXXX") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                enabled = !working
            )
            if (message.isNotBlank()) {
                Text(message, color = if (message.contains("موفق")) Color(0xFFD6B36A) else MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = {
                    working = true
                    message = ""
                    scope.launch {
                        try {
                            message = licenseManager.activate(code)
                            onActivated()
                        } catch (e: Exception) {
                            message = e.message ?: "فعال‌سازی انجام نشد؛ اتصال اینترنت را بررسی کنید."
                        } finally { working = false }
                    }
                },
                enabled = !working && code.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD6B36A), contentColor = Color(0xFF0B1220))
            ) {
                if (working) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                else {
                    Icon(Icons.Filled.VerifiedUser, null)
                    Spacer(Modifier.width(8.dp))
                    Text("فعال‌سازی مجوز دائمی", fontWeight = FontWeight.Bold)
                }
            }
            Text("هر کد فقط یک‌بار و برای یک دستگاه صادر می‌شود. برای تعویض گوشی با پشتیبانی تماس بگیرید.", color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodySmall)
        }
    }
}

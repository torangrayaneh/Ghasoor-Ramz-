package com.torangrayaneh.ghasoor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.security.MessageDigest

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

    fun createDeviceRequest(fullName: String, mobileNumber: String): String {
        val name = fullName.trim().replace(Regex("\\s+"), " ")
        val phone = mobileNumber.trim().map { ch -> when (ch) {
            '۰' -> '0'; '۱' -> '1'; '۲' -> '2'; '۳' -> '3'; '۴' -> '4'
            '۵' -> '5'; '۶' -> '6'; '۷' -> '7'; '۸' -> '8'; '۹' -> '9'; else -> ch
        } }.joinToString("")
        require(name.length >= 3) { "نام و نام خانوادگی را کامل وارد کنید." }
        require(Regex("^09[0-9]{9}$").matches(phone)) { "شماره موبایل باید با 09 شروع شود و ۱۱ رقم باشد." }
        val id = deviceId().trim()
        require(id.length >= 20) { "شناسه دستگاه معتبر نیست؛ امکان ساخت درخواست وجود ندارد." }
        return JSONObject().put("schemaVersion", 1)
            .put("requestId", java.util.UUID.randomUUID().toString())
            .put("productId", productId).put("applicationId", app.packageName)
            .put("deviceId", id).put("customerName", name).put("mobileNumber", phone)
            .put("appVersion", BuildConfig.VERSION_NAME)
            .put("requestCreatedAt", System.currentTimeMillis()).toString(2)
    }

    fun importLicenseCode(code: String): String {
        val normalized = code.trim().replace("\\s".toRegex(), "")
        if (normalized.startsWith("GR2:")) {
            val parts = normalized.removePrefix("GR2:").split('.')
            require(parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                "ساختار کد کوتاه فعال‌سازی معتبر نیست؛ کد کامل GR2 را وارد کنید."
            }
            require(parts[0].length <= 4000 && parts[1].length in 300..700) {
                "طول کد فعال‌سازی معتبر نیست؛ احتمالاً کد ناقص کپی شده است."
            }
            val compressed = try {
                Base64.decode(parts[0], Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            } catch (_: Exception) {
                throw IllegalArgumentException("بخش اطلاعات کد فعال‌سازی قابل خواندن نیست.")
            }
            val payloadBytes = try {
                java.util.zip.InflaterInputStream(compressed.inputStream()).use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(1024)
                    var total = 0
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        require(total <= 16_384) { "اطلاعات کد بیش از حد بزرگ است." }
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                }
            } catch (e: Exception) {
                throw IllegalArgumentException("کد کوتاه ناقص یا خراب است؛ آن را دوباره کپی کنید.")
            }
            val payload = Base64.encodeToString(payloadBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            return importLicenseParts(payload, parts[1])
        }

        require(normalized.startsWith("GR1:")) { "کد فعال‌سازی باید با GR2: یا GR1: شروع شود." }
        val encoded = normalized.removePrefix("GR1:")
        require(encoded.length in 20..12_000) { "طول کد فعال‌سازی معتبر نیست." }
        val bytes = try {
            Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        } catch (_: Exception) {
            throw IllegalArgumentException("کد فعال‌سازی قابل خواندن نیست؛ متن کامل کد را وارد کنید.")
        }
        return importLicense(bytes)
    }

    fun importLicense(fileBytes: ByteArray): String {
        require(fileBytes.size in 2..16_384) { "فایل مجوز خالی یا بیش از حد بزرگ است." }
        val raw = String(fileBytes, Charsets.UTF_8).removePrefix("\uFEFF").trim()
        val certificate = try {
            JSONObject(raw)
        } catch (_: Exception) {
            throw IllegalArgumentException("محتوای فایل JSON معتبر نیست. فایل مجوز صادرشده با پسوند grlicense را انتخاب کنید.")
        }

        // A customer request is not a license certificate. Explain this explicitly
        // instead of leaking JSONObject's English "No value for payload" error.
        if (certificate.has("deviceId") && certificate.has("requestId") &&
            !certificate.has("payload") && !certificate.has("signature")) {
            throw IllegalArgumentException("این فایل «درخواست دستگاه» است، نه مجوز. فایل درخواست را برای فروشنده بفرستید و سپس فایل مجوز دریافتی را در این قسمت وارد کنید.")
        }
        val payload = certificate.optString("payload", "").trim()
        val signature = certificate.optString("signature", "").trim()
        if (payload.isBlank() || signature.isBlank()) {
            throw IllegalArgumentException("ساختار فایل مجوز ناقص است؛ فیلدهای payload و signature پیدا نشدند. فایل خروجی لایسنس‌ساز را انتخاب کنید.")
        }

        return importLicenseParts(payload, signature)
    }

    private fun importLicenseParts(payload: String, signature: String): String {
        val license = verifyAndRead(payload, signature)
            ?: throw SecurityException("اعتبارسنجی مجوز ناموفق بود؛ اطلاعات مجوز قابل خواندن نیست.")
        val saved = prefs.edit().putString("license_payload", payload)
            .putString("license_signature", signature).commit()
        if (!saved) throw IllegalStateException("ذخیره مجوز در حافظه برنامه ناموفق بود؛ فضای خالی گوشی را بررسی کنید.")
        val licenseId = license.optString("licenseId")
        return "مجوز مادام‌العمر با موفقیت فعال شد. کد مجوز: ${licenseId.take(8)}"
    }

    private fun verifyAndRead(payloadEncoded: String, signatureEncoded: String): JSONObject? {
        val payloadBytes = Base64.decode(payloadEncoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val signatureBytes = Base64.decode(signatureEncoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val publicKeyBytes = Base64.decode(PUBLIC_KEY_B64, Base64.DEFAULT)
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(publicKeyBytes))
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(publicKey)
        verifier.update(payloadBytes)
        if (!verifier.verify(signatureBytes)) {
            throw SecurityException("امضای دیجیتال معتبر نیست؛ کد ناقص است یا با کلید خصوصی متناظر با کلید عمومی داخل این نسخه صادر نشده است.")
        }

        val data = JSONObject(String(payloadBytes, Charsets.UTF_8))
        if (data.optString("productId") != productId) {
            throw SecurityException("این مجوز برای محصول دیگری صادر شده است.")
        }
        if (data.optString("licenseType") != "lifetime") {
            throw SecurityException("نوع مجوز پشتیبانی نمی‌شود.")
        }
        if (data.optInt("maxDevices", 0) != 1) {
            throw SecurityException("تعداد دستگاه مجاز در مجوز معتبر نیست.")
        }
        if (data.optString("deviceId") != deviceId()) {
            throw SecurityException("این مجوز برای شناسه دستگاه دیگری صادر شده است. پس از نصب نسخه نهایی ثابت، درخواست فعال‌سازی جدید بسازید و کد تازه دریافت کنید.")
        }
        if (data.optString("licenseId").isBlank()) {
            throw SecurityException("شناسه مجوز در اطلاعات امضاشده وجود ندارد.")
        }
        val issuedAt = data.optLong("issuedAt", 0L)
        if (issuedAt <= 0L || issuedAt > System.currentTimeMillis() + 86_400_000L) {
            throw SecurityException("زمان صدور مجوز معتبر نیست.")
        }
        return data
    }

    // ANDROID_ID is stable across reinstall for the same app signing key/user/device (Android 8+).
    // It avoids invalidating a lifetime license merely because the app was reinstalled.
    private fun deviceId(): String {
        val androidId = Settings.Secure.getString(app.contentResolver, Settings.Secure.ANDROID_ID)
            ?: throw IllegalStateException("شناسه امن دستگاه در دسترس نیست.")
        val input = "$productId|com.torangrayaneh.ghasoor|$androidId"
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    companion object {
        private const val PUBLIC_KEY_B64 = "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAzJa2T1Zb6IC8G1fJCgsBhy9FjvlSFVTZIkNr5ulzIlWKk+MnK25u4UnY/D740TYBwSIN9hmDj5bRMQMEqeXA35JGPUv2Rk2OgY81453gH4fSYGJIWeQBkjflq1FSd3ys8zoouTvs2XtczhHwqw+X2tkjOUJGhrc1TftK/V13svLeoEduFdjpn+jfhKTdOWz/+/jd6F8KmB025Xkm7H7mx22kuUSUGQi4B4EW1XgkSGm+47QBf/yx22DEOLLKDM3P3aABDmNZhwtqxZoPi3NWnV2Sckiy4oUzyGn76GbFdedKX2SZmJwhuJmxI9umrpuKC71RvaD3szWSRWoj9LJ1C0YXNUSr+JxyyAT5KDnhcWOXF2Ecuw6aYm+MajP5tPImr1HXiW3eNsMSAxz+Whxl4HrR2jQUXMKGa6Xj0Oaf+STO/MnFjNr7x3EW5aMnIhZ67AUX0zD+AQYsbkNLMYzyXSuysVI6IWqTeQNEfuze9gleLawGiwtzPQNeORoKeE1vAgMBAAE="
    }
}

@Composable
fun LicenseActivationScreen(licenseManager: LicenseManager, onActivated: () -> Unit) {
    val context = LocalContext.current
    var message by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var activationCode by remember { mutableStateOf("") }
    var customerName by remember { mutableStateOf("") }
    var mobileNumber by remember { mutableStateOf("") }

    val createRequest = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val requestText = licenseManager.createDeviceRequest(customerName, mobileNumber)
                // The issuer parses the request with JSON.parse; the file must
                // contain the JSON object only, without headers or extra text.
                val requestBytes = requestText.toByteArray(Charsets.UTF_8)
                // Prefer the standard SAF output stream. Several Android document
                // providers return a zero-byte placeholder for file-descriptor writes.
                // "wt" explicitly truncates an existing document before writing.
                var writeError: Exception? = null
                try {
                    val output = context.contentResolver.openOutputStream(uri, "wt")
                        ?: throw IllegalStateException("امکان بازکردن فایل برای نوشتن وجود ندارد.")
                    output.use { stream ->
                        stream.write(requestBytes)
                        stream.flush()
                    }
                } catch (e: Exception) {
                    writeError = e
                    // Provider fallback: use a truncating read/write descriptor.
                    try {
                        val descriptor = context.contentResolver.openFileDescriptor(uri, "rwt")
                            ?: throw IllegalStateException("امکان بازکردن فایل برای نوشتن وجود ندارد.")
                        descriptor.use { pfd ->
                            java.io.FileOutputStream(pfd.fileDescriptor).use { stream ->
                                stream.write(requestBytes)
                                stream.flush()
                                stream.fd.sync()
                            }
                        }
                    } catch (fallback: Exception) {
                        throw IllegalStateException(
                            "نوشتن فایل درخواست ناموفق بود: ${fallback.localizedMessage ?: writeError?.localizedMessage ?: "خطای ذخیره‌سازی"}",
                            fallback
                        )
                    }
                }

                // Reopen and validate the actual saved document. Never show success
                // unless every required field is present and the complete JSON parses.
                val savedBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("فایل ذخیره شد اما امکان بررسی دوباره آن وجود ندارد.")
                if (savedBytes.size != requestBytes.size || !savedBytes.contentEquals(requestBytes)) {
                    throw IllegalStateException("حجم فایل ذخیره‌شده با اطلاعات درخواست برابر نیست؛ فایل صفر یا ناقص است. محل ذخیره را روی حافظه داخلی گوشی انتخاب کنید.")
                }
                val savedJson = try {
                    JSONObject(String(savedBytes, Charsets.UTF_8))
                } catch (_: Exception) {
                    throw IllegalStateException("محتوای فایل درخواست JSON معتبر نیست؛ فایل ارسال نشود.")
                }
                val savedDeviceId = savedJson.optString("deviceId")
                if (savedDeviceId.length < 20 ||
                    savedJson.optString("requestId").isBlank() ||
                    savedJson.optInt("schemaVersion") != 1 ||
                    savedJson.optString("productId") != "ghasoor-ramz" ||
                    savedJson.optString("applicationId") != context.packageName
                ) {
                    throw IllegalStateException("محتوای فایل ذخیره‌شده ناقص یا نامعتبر است؛ فایل ارسال نشود.")
                }
                message = "درخواست دستگاه با موفقیت ذخیره و بررسی شد (" + savedBytes.size + " بایت). فایل را برای فروشنده ارسال کنید."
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

    Box(Modifier.fillMaxSize().background(Color(0xFF0B1220)).padding(16.dp), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).background(Color(0xFF151F30), RoundedCornerShape(24.dp)).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(Icons.Filled.Shield, null, tint = Color(0xFFD6B36A), modifier = Modifier.size(58.dp))
            Text("مجوز استفاده از گاوصندوق", color = Color(0xFFF4F0E6), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "نام و نام خانوادگی و شماره موبایل را وارد کنید؛ درخواست را پیامک کنید و کد کوتاه اختصاصی همین گوشی را دریافت و در کادر پایین وارد کنید.",
                color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodyMedium
            )
            OutlinedTextField(value = customerName, onValueChange = { customerName = it },
                label = { Text("نام و نام خانوادگی") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), enabled = !working)
            OutlinedTextField(value = mobileNumber, onValueChange = { mobileNumber = it },
                label = { Text("شماره موبایل مالک") }, placeholder = { Text("09xxxxxxxxx") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !working)
            Button(
                onClick = {
                    try {
                        val request = licenseManager.createDeviceRequest(customerName, mobileNumber)
                        val encoded = Base64.encodeToString(request.toByteArray(Charsets.UTF_8), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
                        val body = "GR-REQ:" + encoded
                        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:09202209190")).putExtra("sms_body", body)
                        context.startActivity(intent)
                        message = "پیامک درخواست آماده شد؛ ارسال آن را در برنامه پیامک تأیید کن."
                    } catch (e: Exception) {
                        message = e.localizedMessage ?: "ساخت پیامک درخواست ناموفق بود."
                    }
                },
                enabled = !working && customerName.trim().length >= 3 && mobileNumber.filter { it.isDigit() }.length >= 11,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD6B36A), contentColor = Color(0xFF0B1220))
            ) {
                Text("۱. ثبت مشخصات و ارسال درخواست پیامکی", fontWeight = FontWeight.Bold)
            }
            OutlinedTextField(
                value = activationCode,
                onValueChange = { activationCode = it },
                label = { Text("کد فعال‌سازی دریافتی") },
                placeholder = { Text("GR2:...") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4,
                enabled = !working
            )
            Text(
                "کد دریافتی باید با GR2: شروع شود. کلید عمومی فروشنده را در این قسمت وارد نکنید.",
                color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    working = true
                    try {
                        message = licenseManager.importLicenseCode(activationCode)
                        activationCode = ""
                        onActivated()
                    } catch (e: Exception) {
                        message = e.localizedMessage ?: "کد فعال‌سازی معتبر نیست."
                    } finally { working = false }
                },
                enabled = !working && activationCode.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text("۲. ثبت کد کوتاه و فعال‌سازی آفلاین") }
            Button(
                onClick = { createRequest.launch("GhasoorRamz-Activation-Request.json") },
                enabled = !working, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD6B36A), contentColor = Color(0xFF0B1220))
            ) {
                Icon(Icons.Filled.FileDownload, null)
                Spacer(Modifier.width(8.dp))
                Text("روش جایگزین: ساخت فایل درخواست دستگاه", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { openLicense.launch(arrayOf("*/*")) },
                enabled = !working, modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.FileOpen, null)
                Spacer(Modifier.width(8.dp))
                Text("روش جایگزین: انتخاب فایل مجوز")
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
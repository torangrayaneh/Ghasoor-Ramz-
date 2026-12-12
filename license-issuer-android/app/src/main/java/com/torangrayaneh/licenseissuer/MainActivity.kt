package com.torangrayaneh.licenseissuer

import android.content.Context
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyStore
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

private const val PRODUCT_ID = "ghasoor-ramz"
private const val EXPECTED_APP_ID = "com.torangrayaneh.ghasoor"
private const val SALON_PRODUCT_ID = "salon-beauty-manager"
private const val SALON_APP_ID = "com.torangrayaneh.salonmanager"
private const val EXPECTED_PUBLIC_KEY_B64 = "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAv6aFuZXVqr/pNEzU8iBms0e3DomGjE3HR/S1vRZoHmmmdANqbwi4AzmQ2JNtpSj/3XKimxFTIeMMBcj+5tfP51pWqdseStfjyhz55QKtnvcGSKtLHKmgswLQV8DwOtL5xEDF1/3y9a3fS6iEnbosK8GZMryyhyAx4asyq5Gn5xRIf5ovekl0U8lAkbSwpra8AELmyv6QGBNa1TDEtBSNoq4CVPTqdE2dqe6BCPjhmQvtwdrL/l7xuZdOgWquNTs390irPfnSQOgDGKaD2EeMrAlChB2d5/HoBHNmXN+gAXBg9+b+qJG2z+pVXRA0KrbiehK7IAEKIMu9Bb625WIdcMOcH8VQJrNTZMVFPB84YGj/YEOpQLUrTTJkbSkZJTg0E/ZWs7mWlAf4nn48p9YoPxj6MZu/HOUbSoT11ZRsDMnWw2mu5CjleyJJt2PXksJuwbR/7y0cqyDav5/ag2QJLpMyHi8SspXGJMU/RbxiW1IdATRaLxHjevgung1hk8mbAgMBAAE="
private const val PREFS = "ghasoor_issuer"
private const val AES_ALIAS = "ghasoor_issuer_backup_encryption_v1"
private val Ink = Color(0xFF0B1220)
private val Panel = Color(0xFF172235)
private val Gold = Color(0xFFD6B36A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { IssuerScreen(applicationContext) }
    }
}

private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

private fun getStorageKey(): SecretKey {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val existing = ks.getKey(AES_ALIAS, null) as? SecretKey
    if (existing != null) return existing
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    generator.init(
        KeyGenParameterSpec.Builder(AES_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
    )
    return generator.generateKey()
}

private fun storePrivateKey(context: Context, pkcs8: ByteArray) {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, getStorageKey())
    val encrypted = cipher.doFinal(pkcs8)
    val ok = prefs(context).edit()
        .putString("private_key_iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
        .putString("private_key_ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
        .commit()
    check(ok) { "ذخیره امن کلید خصوصی ناموفق بود." }
}

private fun loadPrivateKey(context: Context): java.security.PrivateKey {
    val p = prefs(context)
    val ivText = p.getString("private_key_iv", null) ?: error("ابتدا فایل پشتیبان کلید را وارد کنید.")
    val encryptedText = p.getString("private_key_ciphertext", null) ?: error("کلید خصوصی ذخیره‌شده پیدا نشد.")
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, getStorageKey(), GCMParameterSpec(128, Base64.decode(ivText, Base64.DEFAULT)))
    val pkcs8 = cipher.doFinal(Base64.decode(encryptedText, Base64.DEFAULT))
    return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
}

private fun importBackup(context: Context, fileBytes: ByteArray, password: String) {
    require(fileBytes.size in 100..100_000) { "فایل پشتیبان معتبر نیست." }
    val backup = JSONObject(String(fileBytes, Charsets.UTF_8))
    require(backup.optString("format") == "GhasoorLicensePrivateKeyBackupV1") { "قالب فایل پشتیبان شناخته نشد." }
    require(backup.optString("kdf") == "PBKDF2-HMAC-SHA256" && backup.optString("cipher") == "AES-256-GCM") {
        "روش رمزگذاری فایل پشتیبان پشتیبانی نمی‌شود."
    }
    val iterations = backup.optInt("iterations", 0)
    require(iterations in 100_000..2_000_000) { "پارامترهای رمزگذاری فایل معتبر نیست." }
    val salt = Base64.decode(backup.getString("salt"), Base64.DEFAULT)
    val nonce = Base64.decode(backup.getString("nonce"), Base64.DEFAULT)
    val aad = backup.optString("aad", "Ghasoor-License-Key-v1").toByteArray(Charsets.UTF_8)
    val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
    val derived = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    spec.clearPassword()
    val pkcs8 = try {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(derived, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad)
        cipher.doFinal(Base64.decode(backup.getString("ciphertext"), Base64.DEFAULT))
    } catch (_: Exception) {
        throw IllegalArgumentException("رمز فایل پشتیبان نادرست است یا فایل آسیب دیده است.")
    } finally {
        derived.fill(0)
    }
    val privateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
    val signer = Signature.getInstance("SHA256withRSA")
    signer.initSign(privateKey)
    signer.update("GHASOOR-KEY-CHECK".toByteArray(Charsets.UTF_8))
    val testSignature = signer.sign()
    val publicBytes = Base64.decode(backup.getString("publicKey"), Base64.DEFAULT)
    val publicKey = KeyFactory.getInstance("RSA").generatePublic(java.security.spec.X509EncodedKeySpec(publicBytes))
    require(Base64.encodeToString(publicBytes, Base64.NO_WRAP) == EXPECTED_PUBLIC_KEY_B64) {
        "کلید عمومی فایل پشتیبان با نسخه گاوصندوق هماهنگ نیست؛ صدور متوقف شد."
    }
    val verifier = Signature.getInstance("SHA256withRSA")
    verifier.initVerify(publicKey)
    verifier.update("GHASOOR-KEY-CHECK".toByteArray(Charsets.UTF_8))
    require(verifier.verify(testSignature)) { "جفت کلید خصوصی و عمومی فایل پشتیبان با هم مطابقت ندارند." }
    storePrivateKey(context, pkcs8)
    pkcs8.fill(0)
}

private fun decodeSmsRequest(message: String): ByteArray {
    val normalized = message.trim().replace("\\s".toRegex(), "")
    require(normalized.startsWith("GR-REQ:")) { "کد درخواست باید با GR-REQ: شروع شود." }
    val encoded = normalized.removePrefix("GR-REQ:")
    require(encoded.length in 20..4000) { "طول کد درخواست معتبر نیست." }
    return try { Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING) }
    catch (_: Exception) { throw IllegalArgumentException("کد درخواست قابل خواندن نیست؛ متن کامل را کپی کنید.") }
}

private fun parseRequest(bytes: ByteArray): JSONObject {
    require(bytes.isNotEmpty() && bytes.size <= 64 * 1024) { "درخواست خالی یا بیش از حد بزرگ است." }
    val raw = String(bytes, Charsets.UTF_8)
    val start = raw.indexOf('{')
    val end = raw.lastIndexOf('}')
    require(start >= 0 && end > start) { "قالب درخواست قابل شناسایی نیست." }
    return JSONObject(raw.substring(start, end + 1))
}

private fun compactCode(payload: ByteArray, signature: ByteArray): String {
    val compressed = java.io.ByteArrayOutputStream().use { out ->
        java.util.zip.DeflaterOutputStream(out).use { it.write(payload) }
        out.toByteArray()
    }
    val p = Base64.encodeToString(compressed, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    val s = Base64.encodeToString(signature, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    return "GR2:$p.$s"
}

private fun issueLicense(context: Context, requestBytes: ByteArray): String {
    val request = parseRequest(requestBytes)
    require(request.optInt("schemaVersion") == 1) { "نسخه درخواست پشتیبانی نمی‌شود." }
    require(request.optString("productId") == PRODUCT_ID) { "این درخواست مربوط به گاوصندوق رمز من نیست." }
    require(request.optString("applicationId") == EXPECTED_APP_ID) { "شناسه برنامه درخواست معتبر نیست." }
    val deviceId = request.optString("deviceId")
    require(deviceId.length >= 20 && request.optString("requestId").isNotBlank()) { "شناسه دستگاه یا درخواست ناقص است." }
    val name = request.optString("customerName").trim()
    val phone = request.optString("mobileNumber").trim()
    require(name.length >= 3 && Regex("^09[0-9]{9}$").matches(phone)) { "اطلاعات مشتری در درخواست معتبر نیست." }

    val payload = JSONObject()
        .put("productId", PRODUCT_ID)
        .put("licenseType", "lifetime")
        .put("maxDevices", 1)
        .put("deviceId", deviceId)
        .put("licenseId", UUID.randomUUID().toString())
        .put("issuedAt", System.currentTimeMillis())
        .put("customer", name)
        .put("customerPhone", phone)
        .toString().toByteArray(Charsets.UTF_8)

    val signer = Signature.getInstance("SHA256withRSA")
    signer.initSign(loadPrivateKey(context))
    signer.update(payload)
    val signature = signer.sign()
    val publicKey = KeyFactory.getInstance("RSA").generatePublic(
        java.security.spec.X509EncodedKeySpec(Base64.decode(EXPECTED_PUBLIC_KEY_B64, Base64.DEFAULT))
    )
    val verifier = Signature.getInstance("SHA256withRSA")
    verifier.initVerify(publicKey)
    verifier.update(payload)
    check(verifier.verify(signature)) { "آزمایش داخلی امضای کلید ناموفق بود؛ کد صادر نشد." }
    return compactCode(payload, signature)
}

private fun issueSalonLicense(context: Context, deviceIdRaw: String, phoneRaw: String, ownerRaw: String): String {
    val deviceId = deviceIdRaw.trim()
    val phone = phoneRaw.trim().map { ch -> when (ch) {
        '۰' -> '0'; '۱' -> '1'; '۲' -> '2'; '۳' -> '3'; '۴' -> '4'
        '۵' -> '5'; '۶' -> '6'; '۷' -> '7'; '۸' -> '8'; '۹' -> '9'; else -> ch
    } }.joinToString("")
    val owner = ownerRaw.trim()
    require(deviceId.length in 8..128) { "شناسه دستگاه سالن معتبر نیست." }
    require(Regex("^09[0-9]{9}$").matches(phone)) { "شماره موبایل مدیر باید ۱۱ رقم و با 09 شروع شود." }
    require(owner.length >= 3) { "نام مالک یا مدیر سالن را وارد کنید." }
    val payload = JSONObject()
        .put("productId", SALON_PRODUCT_ID)
        .put("applicationId", SALON_APP_ID)
        .put("licenseType", "lifetime")
        .put("maxDevices", 1)
        .put("deviceId", deviceId)
        .put("licenseId", UUID.randomUUID().toString())
        .put("issuedAt", System.currentTimeMillis())
        .put("owner", owner)
        .put("phone", phone)
        .toString().toByteArray(Charsets.UTF_8)
    val signer = Signature.getInstance("SHA256withRSA")
    signer.initSign(loadPrivateKey(context))
    signer.update(payload)
    val signature = signer.sign()
    val publicKey = KeyFactory.getInstance("RSA").generatePublic(
        java.security.spec.X509EncodedKeySpec(Base64.decode(EXPECTED_PUBLIC_KEY_B64, Base64.DEFAULT))
    )
    val verifier = Signature.getInstance("SHA256withRSA")
    verifier.initVerify(publicKey)
    verifier.update(payload)
    check(verifier.verify(signature)) { "آزمایش داخلی امضای کلید ناموفق بود؛ کد سالن صادر نشد." }
    val payloadB64 = Base64.encodeToString(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    val signatureB64 = Base64.encodeToString(signature, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    return "SALON2:$payloadB64.$signatureB64"
}

@Composable
private fun IssuerScreen(context: Context) {
    val clipboard = LocalClipboardManager.current
    var requestCode by remember { mutableStateOf("") }
    var selectedProduct by remember { mutableStateOf("ghasoor") }
    var salonDeviceId by remember { mutableStateOf("") }
    var salonPhone by remember { mutableStateOf("") }
    var salonOwner by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var activationCode by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("ابتدا فایل پشتیبان کلید را یک‌بار وارد کنید.") }
    var hasKey by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("خواندن فایل انتخاب‌شده ناموفق بود.")
                importBackup(context, bytes, password)
                hasKey = true
                password = ""
                status = "کلید با موفقیت وارد و به‌صورت امن روی این گوشی ذخیره شد."
            } catch (e: Exception) {
                status = e.localizedMessage ?: "ورود کلید ناموفق بود."
            }
        }
    }
    LaunchedEffect(Unit) {
        hasKey = try { loadPrivateKey(context); true } catch (_: Exception) { false }
        if (hasKey) status = "کلید امن فروشنده آماده است؛ کد درخواست مشتری را وارد کنید."
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Gold, background = Ink, surface = Panel)) {
        Column(
            Modifier.fillMaxSize().background(Ink).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(Icons.Filled.Security, null, tint = Gold, modifier = Modifier.size(50.dp))
            Text("لایسنس‌ساز محصولات ترنج", color = Gold, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { selectedProduct = "ghasoor"; activationCode = "" }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (selectedProduct == "ghasoor") Gold else Panel, contentColor = if (selectedProduct == "ghasoor") Ink else Gold)) { Text("گاوصندوق رمز من") }
                Button(onClick = { selectedProduct = "salon"; activationCode = "" }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (selectedProduct == "salon") Gold else Panel, contentColor = if (selectedProduct == "salon") Ink else Gold)) { Text("مدیریت سالن") }
            }
            Text("۱. آماده‌سازی کلید فروشنده", color = Gold, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
            if (!hasKey) {
                OutlinedTextField(
                    value = password, onValueChange = { password = it },
                    label = { Text("رمز فایل پشتیبان") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = { picker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    enabled = password.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Key, null); Spacer(Modifier.width(8.dp)); Text("انتخاب فایل پشتیبان کلید")
                }
            } else {
                Text("کلید خصوصی رمزگذاری‌شده و آماده صدور است.", color = Gold, modifier = Modifier.fillMaxWidth())
            }
            HorizontalDivider(color = Color(0xFF344158))
            Text("۲. صدور کد فعال‌سازی", color = Gold, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth())
            if (selectedProduct == "ghasoor") {
                OutlinedTextField(
                    value = requestCode, onValueChange = { requestCode = it; activationCode = "" },
                    label = { Text("کد درخواست مشتری (GR-REQ)") },
                    modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 7
                )
                Button(
                    onClick = {
                        try {
                            activationCode = issueLicense(context, decodeSmsRequest(requestCode))
                            status = "کد گاوصندوق تولید شد؛ آن را برای مشتری ارسال کنید."
                        } catch (e: Exception) {
                            activationCode = ""
                            status = e.localizedMessage ?: "صدور کد ناموفق بود."
                        }
                    },
                    enabled = hasKey && requestCode.isNotBlank(), modifier = Modifier.fillMaxWidth()
                ) { Text("تولید کد گاوصندوق") }
            } else {
                OutlinedTextField(value = salonDeviceId, onValueChange = { salonDeviceId = it.trim(); activationCode = "" },
                    label = { Text("شناسه دستگاه سالن") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = salonPhone, onValueChange = { salonPhone = it; activationCode = "" },
                    label = { Text("شماره موبایل مدیر") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(value = salonOwner, onValueChange = { salonOwner = it; activationCode = "" },
                    label = { Text("نام مالک یا مدیر سالن") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(onClick = {
                    try {
                        activationCode = issueSalonLicense(context, salonDeviceId, salonPhone, salonOwner)
                        status = "کد فعال‌سازی سالن تولید و امضای آن با کلید گاوصندوق بررسی شد."
                    } catch (e: Exception) {
                        activationCode = ""
                        status = e.localizedMessage ?: "صدور کد سالن ناموفق بود."
                    }
                }, enabled = hasKey && salonDeviceId.isNotBlank() && salonPhone.isNotBlank() && salonOwner.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()) { Text("تولید کد مدیریت سالن") }
                Text("شناسه دستگاه را از صفحه فعال‌سازی برنامه سالن کپی کنید. این بخش مستقل از صدور گاوصندوق است.",
                    color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodySmall)
            }
            if (activationCode.isNotBlank()) {
                OutlinedTextField(value = activationCode, onValueChange = {}, readOnly = true,
                    modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 8,
                    label = { Text("کد آماده ارسال") })
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(activationCode))
                    status = "کد فعال‌سازی کپی شد."
                }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Save, null); Spacer(Modifier.width(8.dp)); Text("کپی کد فعال‌سازی")
                }
            }
            Text(status, color = if (hasKey) Gold else Color(0xFFFFCC80), modifier = Modifier.fillMaxWidth())
            Text("کلید خصوصی در مخزن GitHub قرار نمی‌گیرد و داخل حافظه خصوصی گوشی با کلید Android Keystore رمزگذاری می‌شود. پس از نصب مجدد لایسنس‌ساز، فایل پشتیبان را دوباره وارد کنید.",
                color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodySmall)
        }
    }
}

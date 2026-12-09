package com.torangrayaneh.licenseissuer

import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.RSAKeyGenParameterSpec
import java.security.interfaces.RSAPublicKey
import java.security.SecureRandom
import java.util.UUID
import javax.security.auth.x500.X500Principal

private const val KEY_ALIAS = "ghasoor_license_issuer_rsa_v1"
private const val PRODUCT_ID = "ghasoor-ramz"
private const val EXPECTED_APP_ID = "com.torangrayaneh.ghasoor"
private const val EXPECTED_PUBLIC_KEY_B64 = "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAuSABtqVHsHewwpy4h2x8O7a12O55Ag41y7afC9BMaJEP+L37QdsUsOliKuFvGLN+VuwStDUjixHmLf6YVNj8/Xl7GC2NhmzzEbYFxdqaeg12RKBkIYabrzldCN9553EAy+nFrnKx2TBVTAItnxsurlCDdWIIvpi9b8GF6qaZMQR0fyGSDw7W1h28R0tuwWd7++DsAkjW0MztcXSMVV5LlaxfVm1g75pAodx5Sf7Ic9B1+4yRtF0O9RXN3uAoWmzoLdaBq7Y5GybcXCzE3ssIUy7cM/yI+zd6CakNxMKv5y5AElH50clmwIV1ugrWPIsql60PedRt4xtwtqZXOd1JnjRVw2bMhW/tiaYH2L87QyaMoKtXNRP5tWRg0etL1M6sk+82NqlBkvuT4ZCmrOdDZURh441E/Lmhs0gj6DxuOutZ4xCWLrdqXsWAzj3UadVserrRHZE6dUBYu41saKwYoftM1o/fQ+DlmQui4V+rXxvDTPd6nUqTEg0SEW6rXmqfAgMBAAE="
private val Ink = Color(0xFF0B1220)
private val Panel = Color(0xFF172235)
private val Gold = Color(0xFFD6B36A)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { IssuerScreen() }
    }
}

private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

private fun ensureSigningKey(): String {
    val ks = keyStore()
    if (!ks.containsAlias(KEY_ALIAS)) {
        val generator = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore")
        val spec = android.security.keystore.KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            android.security.keystore.KeyProperties.PURPOSE_SIGN
        ).setDigests(android.security.keystore.KeyProperties.DIGEST_SHA256)
            .setAlgorithmParameterSpec(RSAKeyGenParameterSpec(3072, RSAKeyGenParameterSpec.F4))
            .setCertificateSubject(X500Principal("CN=GhasoorRamz License Issuer"))
            .setCertificateSerialNumber(java.math.BigInteger.valueOf(System.currentTimeMillis()))
            .setCertificateNotBefore(java.util.Date())
            .setCertificateNotAfter(java.util.Date(System.currentTimeMillis() + 20L * 365 * 24 * 60 * 60 * 1000))
            .setRandomizedEncryptionRequired(false)
            .build()
        generator.initialize(spec)
        generator.generateKeyPair()
    }
    val cert = ks.getCertificate(KEY_ALIAS) ?: error("کلید امضا در گوشی ساخته نشد.")
    val actualPublicKey = Base64.encodeToString(cert.publicKey.encoded, Base64.NO_WRAP)
    return actualPublicKey
}

private fun decodeSmsRequest(message: String): ByteArray {
    val normalized = message.trim().replace("\\s".toRegex(), "")
    require(normalized.startsWith("GR-REQ:")) { "متن پیامک باید با GR-REQ: شروع شود." }
    val encoded = normalized.removePrefix("GR-REQ:")
    require(encoded.length in 20..4000) { "طول درخواست پیامکی معتبر نیست." }
    return try {
        Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    } catch (_: Exception) {
        throw IllegalArgumentException("متن درخواست پیامکی قابل رمزگشایی نیست؛ متن کامل پیامک را کپی کنید.")
    }
}

private fun parseRequestDocument(requestBytes: ByteArray): JSONObject {
    require(requestBytes.isNotEmpty() && requestBytes.size <= 64 * 1024) { "فایل درخواست خالی یا بیش از حد بزرگ است." }
    val raw = String(requestBytes, Charsets.UTF_8)
    val start = raw.indexOf('{')
    val end = raw.lastIndexOf('}')
    require(start >= 0 && end > start) { "قالب فایل درخواست قابل شناسایی نیست." }
    return JSONObject(raw.substring(start, end + 1))
}


/** Compact SMS token: GR2:<deflated-payload-base64url>.<signature-base64url>.
 * RSA/SHA-256 signature remains unchanged; only the transport envelope is compressed.
 */
private fun compactActivationCode(certificateBytes: ByteArray): String {
    val certificate = JSONObject(String(certificateBytes, Charsets.UTF_8))
    val payload = Base64.decode(certificate.getString("payload"), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    val signature = certificate.getString("signature")
    val compressed = java.io.ByteArrayOutputStream().use { buffer ->
        java.util.zip.DeflaterOutputStream(buffer).use { it.write(payload) }
        buffer.toByteArray()
    }
    val payloadPart = Base64.encodeToString(compressed, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    return "GR2:$payloadPart.$signature"
}

private fun issueLicense(requestBytes: ByteArray, customerName: String): ByteArray {
    val activePublicKey = Base64.encodeToString(
        keyStore().getCertificate(KEY_ALIAS)?.publicKey?.encoded
            ?: error("کلید عمومی فروشنده پیدا نشد؛ ابتدا کلید را بسازید."),
        Base64.NO_WRAP
    )
    require(activePublicKey == EXPECTED_PUBLIC_KEY_B64) {
        "کلید فروشنده ساخته شد، اما هنوز کلید عمومی آن در نسخه فعلی گاوصندوق ثبت نشده است. ابتدا کلید عمومی را ذخیره و برای به‌روزرسانی برنامه اصلی ارسال کنید؛ سپس مجوز صادر کنید."
    }
    val request = parseRequestDocument(requestBytes)
    require(request.optInt("schemaVersion") == 1) { "نسخه قالب درخواست پشتیبانی نمی‌شود." }
    require(request.optString("productId") == PRODUCT_ID) { "این درخواست مربوط به گاوصندوق رمز من نیست." }
    require(request.optString("applicationId") == EXPECTED_APP_ID) { "شناسه برنامه درخواست معتبر نیست." }
    val deviceId = request.optString("deviceId")
    require(deviceId.length >= 20) { "شناسه دستگاه ناقص است؛ فایل درخواست را دوباره از برنامه بسازید." }
    require(request.optString("requestId").isNotBlank()) { "شناسه درخواست وجود ندارد." }
    val registeredName = request.optString("customerName").trim()
    val registeredPhone = request.optString("mobileNumber").trim()
    require(registeredName.length >= 3) { "نام و نام خانوادگی در درخواست ثبت نشده است." }
    require(Regex("^09[0-9]{9}$").matches(registeredPhone)) { "شماره موبایل درخواست معتبر نیست." }

    val payload = JSONObject()
        .put("productId", PRODUCT_ID)
        .put("licenseType", "lifetime")
        .put("maxDevices", 1)
        .put("deviceId", deviceId)
        .put("licenseId", UUID.randomUUID().toString())
        .put("issuedAt", System.currentTimeMillis())
        .put("customer", registeredName)
        .put("customerPhone", registeredPhone)
        .toString()
        .toByteArray(Charsets.UTF_8)

    val signer = Signature.getInstance("SHA256withRSA")
    signer.initSign(keyStore().getKey(KEY_ALIAS, null) as java.security.PrivateKey)
    signer.update(payload)
    val signatureBytes = signer.sign()
    // Verify immediately with the exact public key embedded in the vault app.
    val verifier = Signature.getInstance("SHA256withRSA")
    verifier.initVerify(keyStore().getCertificate(KEY_ALIAS).publicKey)
    verifier.update(payload)
    require(verifier.verify(signatureBytes)) { "بررسی داخلی امضای RSA ناموفق بود؛ فایل مجوز صادر نشد." }
    val certificate = JSONObject()
        .put("payload", Base64.encodeToString(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
        .put("signature", Base64.encodeToString(signatureBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
    return certificate.toString(2).toByteArray(Charsets.UTF_8)
}

@Composable
private fun IssuerScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var customer by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("برای شروع، کلید اختصاصی صدور مجوز را روی همین گوشی ایجاد کنید.") }
    var publicKey by remember { mutableStateOf("") }
    var keyMatchesVault by remember { mutableStateOf(false) }
    var pendingLicense by remember { mutableStateOf<ByteArray?>(null) }
    var smsRequest by remember { mutableStateOf("") }
    var activationCode by remember { mutableStateOf("") }
    var outputName by remember { mutableStateOf("GhasoorRamz-license.grlicense") }
    val requestPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("خواندن فایل درخواست ممکن نشد.")
                pendingLicense = issueLicense(bytes, customer)
                activationCode = compactActivationCode(pendingLicense!!)
                val req = parseRequestDocument(bytes)
                outputName = "GhasoorRamz-${req.optString("requestId").take(8)}.grlicense"
                message = "درخواست معتبر است؛ مجوز آماده ذخیره‌سازی است."
            } catch (e: Exception) {
                pendingLicense = null
                message = e.localizedMessage ?: "صدور مجوز ناموفق بود."
            }
        }
    }
    val saveLicense = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val bytes = pendingLicense
        if (uri != null && bytes != null) {
            try {
                require(bytes.isNotEmpty()) { "داده مجوز قبل از ذخیره خالی است؛ درخواست مشتری را دوباره انتخاب کنید." }
                val parsed = JSONObject(String(bytes, Charsets.UTF_8))
                require(parsed.optString("payload").isNotBlank() && parsed.optString("signature").isNotBlank()) {
                    "ساختار مجوز ناقص است؛ payload یا امضای دیجیتال وجود ندارد."
                }
                // Use a truncating descriptor and sync it before closing.
                val descriptor = context.contentResolver.openFileDescriptor(uri, "rwt")
                    ?: error("فایل برای نوشتن باز نشد؛ حافظه یا پوشه دیگری را انتخاب کنید.")
                java.io.FileOutputStream(descriptor.fileDescriptor).use { output ->
                    output.write(bytes)
                    output.flush()
                    output.fd.sync()
                }
                descriptor.close()
                val check = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("فایل نوشته شد اما امکان بازخوانی آن وجود ندارد.")
                require(check.isNotEmpty()) { "بررسی پس از ذخیره نشان داد فایل صفر بایت است؛ پوشه دیگری را انتخاب کنید." }
                require(check.contentEquals(bytes)) { "محتوای فایل پس از ذخیره با مجوز اصلی برابر نیست؛ فایل ارسال نشود." }
                val verified = JSONObject(String(check, Charsets.UTF_8))
                require(verified.optString("payload").isNotBlank() && verified.optString("signature").isNotBlank()) {
                    "فایل ذخیره‌شده فاقد اطلاعات امضا است؛ فایل ارسال نشود."
                }
                message = "فایل مجوز سالم ذخیره و دوباره‌خوانی شد (" + check.size + " بایت). فایل را برای مشتری ارسال کنید."
                pendingLicense = null
            } catch (e: Exception) {
                message = "ذخیره مجوز تأیید نشد: " + (e.localizedMessage ?: e.javaClass.simpleName)
            }
        } else if (uri == null) {
            message = "ذخیره‌سازی لغو شد؛ محل ذخیره فایل را انتخاب کنید."
        } else {
            message = "فایل مجوز آماده نیست؛ ابتدا کلید فروشنده و فایل درخواست مشتری را تأیید کنید."
        }
    }
    val savePublicKey = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null && publicKey.isNotBlank()) {
            try {
                val keyBytes = publicKey.trim().toByteArray(Charsets.UTF_8)
                require(keyBytes.isNotEmpty()) { "کلید عمومی خالی است؛ ابتدا کلید فروشنده را بسازید." }
                val output = context.contentResolver.openOutputStream(uri, "wt")
                    ?: error("امکان بازکردن فایل برای نوشتن وجود ندارد؛ پوشه دیگری را انتخاب کنید.")
                output.use {
                    it.write(keyBytes)
                    it.flush()
                }
                val check = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: error("فایل ذخیره شد اما امکان بررسی دوباره آن وجود ندارد.")
                require(check.contentEquals(keyBytes) && check.isNotEmpty()) {
                    "فایل کلید عمومی خالی یا ناقص ذخیره شده است؛ محل دیگری را انتخاب کنید."
                }
                message = "کلید عمومی با موفقیت ذخیره و بررسی شد (" + check.size + " بایت). این فایل را برای سازنده نسخه گاوصندوق بفرستید."
            } catch (e: Exception) { message = e.localizedMessage ?: "ذخیره کلید عمومی ناموفق بود." }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Gold, background = Ink, surface = Panel)) {
        Column(
            Modifier.fillMaxSize().background(Ink).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(Icons.Filled.Security, null, tint = Gold, modifier = Modifier.size(58.dp))
            Text("لایسنس‌ساز گاوصندوق", color = Gold, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("صدور مجوز مادام‌العمر و تک‌دستگاهی؛ کاملاً آفلاین", color = Color(0xFFD7DFEA))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("۱. کلید امن فروشنده", color = Gold, fontWeight = FontWeight.Bold)
                    Text("کلید خصوصی داخل Android Keystore همین گوشی می‌ماند و قابل خروجی‌گرفتن نیست.", color = Color.LightGray)
                    Button(onClick = {
                        try {
                            publicKey = ensureSigningKey()
                            keyMatchesVault = publicKey == EXPECTED_PUBLIC_KEY_B64
                            message = if (keyMatchesVault) {
                                "کلید فروشنده بازیابی شد و با نسخه فعلی گاوصندوق سازگار است."
                            } else {
                                "کلید فروشنده روی این گوشی آماده شد. برای سازگاری، کلید عمومی را ذخیره و برای به‌روزرسانی نسخه اصلی گاوصندوق ارسال کنید. تا آن زمان مجوز نهایی صادر نمی‌شود."
                            }
                        } catch (e: Exception) {
                            message = e.localizedMessage ?: "ساخت کلید ناموفق بود."
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Key, null); Spacer(Modifier.width(8.dp)); Text("ساخت / بازیابی کلید فروشنده")
                    }
                    if (publicKey.isNotBlank()) {
                        Text(
                            if (keyMatchesVault) "کلید عمومی آماده و با گاوصندوق سازگار است."
                            else "کلید عمومی آماده است؛ هنوز در APK گاوصندوق ثبت نشده است.",
                            color = if (keyMatchesVault) Gold else Color(0xFFFFCC80)
                        )
                        OutlinedButton(onClick = { savePublicKey.launch("GhasoorRamz-public-key.txt") }, modifier = Modifier.fillMaxWidth()) {
                            Text("ذخیره کلید عمومی برای اتصال به گاوصندوق")
                        }
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("۲. صدور کد اختصاصی مشتری", color = Gold, fontWeight = FontWeight.Bold)
                    Text("نام، شماره موبایل و شناسه گوشی از متن پیامک درخواست خوانده و در مجوز امضاشده ثبت می‌شود.", color = Color.LightGray)
                    OutlinedTextField(
                        value = smsRequest,
                        onValueChange = { smsRequest = it },
                        label = { Text("متن پیامک درخواست مشتری (GR-REQ)") },
                        modifier = Modifier.fillMaxWidth(), minLines = 3
                    )
                    Button(
                        onClick = {
                            try {
                                require(publicKey.isNotBlank() && keyMatchesVault) { "کلید فروشنده با نسخه اصلی گاوصندوق تطبیق ندارد." }
                                val requestBytes = decodeSmsRequest(smsRequest)
                                pendingLicense = issueLicense(requestBytes, customer)
                                activationCode = compactActivationCode(pendingLicense!!)
                                val req = parseRequestDocument(requestBytes)
                                outputName = "GhasoorRamz-${req.optString("requestId").take(8)}.grlicense"
                                message = "درخواست پیامکی تأیید شد؛ کد فعال‌سازی ساخته شد. کد را کامل برای مشتری بفرستید."
                            } catch (e: Exception) {
                                pendingLicense = null
                                activationCode = ""
                                message = e.localizedMessage ?: "صدور کد از پیامک ناموفق بود."
                            }
                        },
                        enabled = publicKey.isNotBlank() && keyMatchesVault,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("صدور کد فعال‌سازی از پیامک") }
                    if (activationCode.isNotBlank()) {
                        OutlinedTextField(
                            value = activationCode,
                            onValueChange = { activationCode = it },
                            label = { Text("کد کوتاه فعال‌سازی برای ارسال به مشتری") },
                            modifier = Modifier.fillMaxWidth(), minLines = 4, readOnly = true
                        )
                        Text("کد کوتاه GR2 را کپی و مستقیم برای مشتری پیامک یا در واتساپ ارسال کنید؛ نیازی به فایل مجوز نیست.", color = Color(0xFFFFCC80))
                    }
                    Button(
                        onClick = {
                            if (publicKey.isBlank()) message = "ابتدا کلید فروشنده را بسازید."
                            else requestPicker.launch(arrayOf("*/*"))
                        },
                        enabled = publicKey.isNotBlank(), modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.FolderOpen, null); Spacer(Modifier.width(8.dp)); Text("انتخاب فایل درخواست مشتری")
                    }
                    Text(
                        when {
                            publicKey.isBlank() -> "وضعیت: ابتدا کلید فروشنده را بسازید یا بازیابی کنید."
                            !keyMatchesVault -> "وضعیت: فایل درخواست قابل انتخاب است؛ برای صدور مجوز باید کلید عمومی در APK گاوصندوق به‌روزرسانی شود."
                            pendingLicense == null -> "وضعیت: کلید آماده است؛ فایل درخواست مشتری را انتخاب کنید."
                            else -> "وضعیت: مجوز آماده ذخیره‌سازی است."
                        },
                        color = if (pendingLicense != null) Gold else Color(0xFFB8C7D9)
                    )
                    Button(
                        onClick = {
                            if (pendingLicense == null) {
                                message = "هنوز مجوزی صادر نشده است؛ ابتدا فایل درخواست معتبر مشتری را انتخاب کنید."
                            } else {
                                saveLicense.launch(outputName)
                            }
                        },
                        enabled = pendingLicense != null && keyMatchesVault, modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Save, null); Spacer(Modifier.width(8.dp)); Text("ذخیره نسخه فایل (روش جایگزین)")
                    }
                }
            }
            Text(message, color = Gold, modifier = Modifier.fillMaxWidth())
            Text("هشدار: حذف برنامه یا پاک‌شدن داده‌های امن گوشی ممکن است کلید خصوصی را از بین ببرد. پیش از صدور انبوه، کلید عمومی را در APK گاوصندوق قرار دهید و با یک درخواست آزمایشی تست کنید.", color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodySmall)
        }
    }
}

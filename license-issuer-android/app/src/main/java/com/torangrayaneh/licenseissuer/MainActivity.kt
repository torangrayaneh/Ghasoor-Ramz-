package com.torangrayaneh.licenseissuer

import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import org.json.JSONObject
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.RSAKeyGenParameterSpec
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
    val clipboard = LocalClipboardManager.current
    var message by remember { mutableStateOf("ابتدا کلید فروشنده را آماده کنید؛ سپس کد درخواست مشتری را وارد کنید.") }
    var publicKey by remember { mutableStateOf("") }
    var keyMatchesVault by remember { mutableStateOf(false) }
    var activationCode by remember { mutableStateOf("") }
    var customerName by remember { mutableStateOf("") }
    var customerRequestCode by remember { mutableStateOf("") }

    fun generateActivationCode() {
        try {
            val requestBytes = decodeSmsRequest(customerRequestCode)
            val request = parseRequestDocument(requestBytes)
            customerName = request.optString("customerName").trim()
            val license = issueLicense(requestBytes, customerName)
            activationCode = compactActivationCode(license)
            require(activationCode.startsWith("GR2:")) { "ساخت کد کوتاه فعال‌سازی ناموفق بود." }
            message = "کد فعال‌سازی آماده است؛ آن را کپی و برای مشتری ارسال کنید."
        } catch (e: Exception) {
            activationCode = ""
            message = e.localizedMessage ?: "صدور کد فعال‌سازی ناموفق بود."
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
            Text("صدور کد فعال‌سازی کوتاه؛ بدون ساخت فایل خروجی", color = Color(0xFFD7DFEA))

            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("۱. آماده‌سازی کلید فروشنده", color = Gold, fontWeight = FontWeight.Bold)
                    Text("این مرحله فقط یک‌بار روی همین گوشی انجام می‌شود.", color = Color.LightGray)
                    Button(onClick = {
                        try {
                            publicKey = ensureSigningKey()
                            keyMatchesVault = publicKey == EXPECTED_PUBLIC_KEY_B64
                            message = if (keyMatchesVault) {
                                "کلید فروشنده آماده و با گاوصندوق سازگار است."
                            } else {
                                "کلید فروشنده با کلید ثبت‌شده در APK گاوصندوق یکسان نیست؛ ابتدا باید کلید عمومی همین گوشی در نسخه جدید گاوصندوق ثبت شود."
                            }
                        } catch (e: Exception) {
                            message = e.localizedMessage ?: "آماده‌سازی کلید ناموفق بود."
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Key, null); Spacer(Modifier.width(8.dp)); Text("آماده‌سازی / بازیابی کلید")
                    }
                    if (publicKey.isNotBlank()) {
                        Text(
                            if (keyMatchesVault) "آماده صدور کد مشتری"
                            else "کلید این گوشی هنوز در APK گاوصندوق ثبت نشده است.",
                            color = if (keyMatchesVault) Gold else Color(0xFFFFCC80)
                        )
                        OutlinedTextField(
                            value = publicKey,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("کلید عمومی همین گوشی") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3
                        )
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(publicKey))
                                message = "کلید عمومی کپی شد؛ آن را برای هماهنگ‌سازی نسخه گاوصندوق ارسال کنید."
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Save, null)
                            Spacer(Modifier.width(8.dp))
                            Text("کپی کلید عمومی برای هماهنگ‌سازی")
                        }
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("۲. صدور کد مشتری", color = Gold, fontWeight = FontWeight.Bold)
                    Text("کد درخواست GR-REQ که مشتری برای شما فرستاده است را در این کادر وارد یا جای‌گذاری کنید.", color = Color.LightGray)
                    OutlinedTextField(
                        value = customerRequestCode,
                        onValueChange = { customerRequestCode = it; activationCode = "" },
                        enabled = keyMatchesVault,
                        label = { Text("کد درخواست مشتری") },
                        placeholder = { Text("GR-REQ:...") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4,
                        maxLines = 7
                    )
                    Button(
                        onClick = { generateActivationCode() },
                        enabled = keyMatchesVault && customerRequestCode.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Key, null); Spacer(Modifier.width(8.dp)); Text("تولید کد فعال‌سازی")
                    }
                    if (activationCode.isNotBlank()) {
                        OutlinedTextField(
                            value = activationCode,
                            onValueChange = {},
                            label = { Text("کد فعال‌سازی مشتری") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 4,
                            readOnly = true
                        )
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(activationCode))
                                message = "کد کامل کپی شد؛ آن را برای مشتری پیامک یا در واتساپ ارسال کنید."
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Save, null); Spacer(Modifier.width(8.dp)); Text("کپی کد برای ارسال به مشتری")
                        }
                        Text("نام مشتری: $customerName", color = Color(0xFFD7DFEA))
                    }
                    Text(
                        if (keyMatchesVault) "وضعیت: آماده دریافت کد درخواست مشتری"
                        else "وضعیت: ابتدا کلید فروشنده را آماده و با APK گاوصندوق هماهنگ کنید.",
                        color = if (keyMatchesVault) Gold else Color(0xFFFFCC80)
                    )
                }
            }
            Text(message, color = Gold, modifier = Modifier.fillMaxWidth())
            Text(
                "مشتری کد GR-REQ را برای شما می‌فرستد؛ شما کد GR2 را کپی و برای همان مشتری ارسال می‌کنید. مشتری کد GR2 را در گاوصندوق وارد می‌کند. نیازی به فایل TXT یا JSON نیست.",
                color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

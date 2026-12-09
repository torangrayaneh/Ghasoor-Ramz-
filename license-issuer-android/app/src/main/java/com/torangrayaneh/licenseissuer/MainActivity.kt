package com.torangrayaneh.licenseissuer

import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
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
import java.security.KeyStore
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.UUID

private const val KEY_ALIAS = "ghasoor_license_issuer_rsa_v1"
private const val PRODUCT_ID = "ghasoor-ramz"
private const val EXPECTED_APP_ID = "com.torangrayaneh.ghasoor"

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

/** Create the seller RSA key exactly once on this phone. The private key never leaves Android Keystore. */
private fun ensureSellerKey(): java.security.PrivateKey {
    val ks = keyStore()
    if (!ks.containsAlias(KEY_ALIAS)) {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
        generator.initialize(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setKeySize(3072)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setUserAuthenticationRequired(false)
                .build()
        )
        generator.generateKeyPair()
    }
    return ks.getKey(KEY_ALIAS, null) as? java.security.PrivateKey
        ?: error("کلید خصوصی فروشنده در Android Keystore در دسترس نیست.")
}

private fun sellerPublicKeyBase64(): String {
    val certificate = keyStore().getCertificate(KEY_ALIAS)
        ?: error("گواهی کلید فروشنده پیدا نشد.")
    return Base64.encodeToString(certificate.publicKey.encoded, Base64.NO_WRAP)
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

private fun issueLicense(requestBytes: ByteArray): ByteArray {
    val signingKey = ensureSellerKey()
    val request = parseRequestDocument(requestBytes)
    require(request.optInt("schemaVersion") == 1) { "نسخه قالب درخواست پشتیبانی نمی‌شود." }
    require(request.optString("productId") == PRODUCT_ID) { "این درخواست مربوط به گاوصندوق رمز من نیست." }
    require(request.optString("applicationId") == EXPECTED_APP_ID) { "شناسه برنامه درخواست معتبر نیست." }
    val deviceId = request.optString("deviceId")
    require(deviceId.length >= 20) { "شناسه دستگاه ناقص است؛ درخواست را دوباره از برنامه بسازید." }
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
    signer.initSign(signingKey)
    signer.update(payload)
    val signatureBytes = signer.sign()
    val verifier = Signature.getInstance("SHA256withRSA")
    verifier.initVerify(keyStore().getCertificate(KEY_ALIAS).publicKey)
    verifier.update(payload)
    require(verifier.verify(signatureBytes)) { "بررسی داخلی امضای RSA ناموفق بود؛ کد صادر نشد." }
    val certificate = JSONObject()
        .put("payload", Base64.encodeToString(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
        .put("signature", Base64.encodeToString(signatureBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
    return certificate.toString().toByteArray(Charsets.UTF_8)
}
@Composable
private fun IssuerScreen() {
    val clipboard = LocalClipboardManager.current
    var customerRequestCode by remember { mutableStateOf("") }
    var activationCode by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("کد درخواست مشتری را وارد کنید.") }
    var ready by remember { mutableStateOf(false) }
    var publicKeyText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        ready = try {
            ensureSellerKey()
            publicKeyText = sellerPublicKeyBase64()
            status = "کلید فروشنده روی این گوشی ایجاد و ذخیره شد. کلید عمومی را برای ساخت نسخه هماهنگ گاوصندوق کپی کنید."
            true
        } catch (e: Exception) {
            status = e.localizedMessage ?: "کلید فروشنده آماده نیست."
            false
        }
    }

    fun generateActivationCode() {
        try {
            val requestBytes = decodeSmsRequest(customerRequestCode)
            val license = issueLicense(requestBytes)
            val generated = compactActivationCode(license)
            require(generated.startsWith("GR2:")) { "ساخت کد کوتاه فعال‌سازی ناموفق بود." }
            activationCode = generated
            status = "کد فعال‌سازی اختصاصی مشتری آماده شد."
        } catch (e: Exception) {
            activationCode = ""
            status = e.localizedMessage ?: "صدور کد فعال‌سازی ناموفق بود."
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Gold, background = Ink, surface = Panel)) {
        Column(
            Modifier.fillMaxSize().background(Ink).verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(Icons.Filled.Security, null, tint = Gold, modifier = Modifier.size(52.dp))
            Text("لایسنس‌ساز گاوصندوق", color = Gold,
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("صدور کد فعال‌سازی اختصاصی؛ ساده و مستقیم", color = Color(0xFFD7DFEA))

            // Keep the public-key action immediately visible; it is required only
            // when synchronizing the issuer with a newly built vault app.
            if (publicKeyText.isNotBlank()) {
                Card(colors = CardDefaults.cardColors(containerColor = Panel),
                    shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("کلید عمومی فروشنده", color = Gold, fontWeight = FontWeight.Bold)
                        Text("برای هماهنگ‌سازی نسخه اصلی گاوصندوق؛ این کلید را در کادر فعال‌سازی برنامه اصلی وارد نکنید.",
                            color = Color(0xFFD7DFEA), style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            value = publicKeyText,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            maxLines = 3
                        )
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(publicKeyText))
                                status = "کلید عمومی کپی شد."
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Save, null)
                            Spacer(Modifier.width(8.dp))
                            Text("کپی کلید عمومی")
                        }
                    }
                }
            }

            Card(colors = CardDefaults.cardColors(containerColor = Panel),
                shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("۱. ورود کد مشتری", color = Gold, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = customerRequestCode,
                        onValueChange = { customerRequestCode = it; activationCode = "" },
                        label = { Text("کد درخواست مشتری (GR-REQ)") },
                        placeholder = { Text("کد ارسالی مشتری را اینجا جای‌گذاری کنید") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4,
                        maxLines = 7
                    )
                    Button(
                        onClick = { generateActivationCode() },
                        enabled = ready && customerRequestCode.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Key, null)
                        Spacer(Modifier.width(8.dp))
                        Text("۲. تولید کلید فعال‌سازی")
                    }
                    if (activationCode.isNotBlank()) {
                        HorizontalDivider(color = Color(0xFF344158))
                        Text("کد آماده ارسال به همین مشتری", color = Gold, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = activationCode,
                            onValueChange = {},
                            readOnly = true,
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 4,
                            maxLines = 8
                        )
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(activationCode))
                                status = "کد فعال‌سازی کپی شد؛ برای مشتری ارسال کنید."
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Save, null)
                            Spacer(Modifier.width(8.dp))
                            Text("کپی کد فعال‌سازی")
                        }
                    }
                }
            }
            Text(status, color = if (ready) Gold else Color(0xFFFFCC80),
                modifier = Modifier.fillMaxWidth())
            Text("این کلید فقط یک‌بار روی همین گوشی ساخته می‌شود. برنامه را حذف نکنید و داده‌های آن را پاک نکنید؛ در غیر این صورت کلید خصوصی از دست می‌رود.",
                color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodySmall)
        }
    }
}

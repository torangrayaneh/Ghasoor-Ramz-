package com.torangrayaneh.licenseissuer

import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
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
private const val EXPECTED_PUBLIC_KEY_B64 = "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEA8Xa6HaVuLvIdaXbRotWx1EhiyaT2bDSkfYDcdJ5sdihYlfoxaOc6yqvaBwRH7mUUARugBdnwr6Gv2cf0Q8NNid/uxRZdkx9sHrm7gXgCb9Il0KLT4XjEc12Y0DdvC99DuxpA8iqqM/cvgRdGp0k0/ldnWoTxhkAFWDgHwgjgG8FKmoKR9K8PjW5LtqRo+ww3YMfR5/6HNjnmprGutBH6yxJ6p3FfRfJVVIekEy2DU31BmuiGTXMKj8kFLNys6jzULwIOjRvrAF7TNCMJUEsxDLr0/1NTsHlSfG28NJ4Fub5ohGxCfDIG12s9ul4Mp/TeolhFoayS1JHuy0OMTCcs6wJeZKUtrLvaKvcyBZb8RLdAJ77Pa6rslqCZmBmtVgxr3JGCgzm0uN9KsqpeVniLD83fCeHwuED5wW3DU3vu7NdVhA8wDJOz7FrD58rHxUhKVzOIMF6xqOlm7ONyxYhgbuvDkG8ataS4Rpt0PDPSthUn7VMzwrvbO2X5pyEmjuyZAgMBAAE="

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

/** Create the seller key only when missing; preserve the Android Keystore key across app updates. */
private fun ensureSellerKey(): java.security.PrivateKey {
    val ks = keyStore()
    if (!ks.containsAlias(KEY_ALIAS)) {
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, "AndroidKeyStore")
        generator.initialize(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setKeySize(3072)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setUserAuthenticationRequired(false)
                .build()
        )
        generator.generateKeyPair()
    }
    ks.getCertificate(KEY_ALIAS) ?: error("گواهی کلید فروشنده پیدا نشد.")
    return ks.getKey(KEY_ALIAS, null) as? java.security.PrivateKey
        ?: error("کلید خصوصی فروشنده در Android Keystore در دسترس نیست.")
}

private fun sellerPublicKeyBase64(): String {
    val certificate = keyStore().getCertificate(KEY_ALIAS) ?: error("گواهی کلید فروشنده پیدا نشد.")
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

    LaunchedEffect(Unit) {
        ready = try {
            ensureSellerKey()
            val actual = sellerPublicKeyBase64()
            if (actual == EXPECTED_PUBLIC_KEY_B64) {
                status = "کلید فروشنده با نسخه اصلی هماهنگ است؛ صدور فعال‌سازی مجاز است."
                true
            } else {
                status = "کلید این گوشی با نسخه اصلی هماهنگ نیست. فعلاً کد صادر نکنید؛ کلید عمومی را با دکمه زیر کپی و برای پشتیبانی ارسال کنید."
                false
            }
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
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                )
            Text("صدور کد فعال‌سازی اختصاصی؛ ساده و مستقیم", color = Color(0xFFD7DFEA))
            OutlinedButton(
                onClick = {
                    try {
                        clipboard.setText(AnnotatedString(sellerPublicKeyBase64()))
                        status = "کلید عمومی کپی شد؛ آن را برای پشتیبانی ارسال کنید."
                    } catch (e: Exception) {
                        status = e.localizedMessage ?: "کپی کلید عمومی ناموفق بود."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Key, null)
                Spacer(Modifier.width(8.dp))
                Text("کپی کلید عمومی برای هماهنگ‌سازی")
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
            Text("کلید خصوصی فقط روی گوشی فروشنده و در Android Keystore نگهداری می‌شود. برنامه را حذف نکنید و داده‌های آن را پاک نکنید؛ در غیر این صورت کلید خصوصی ممکن است از دست برود.",
                color = Color(0xFF9AA8BC), style = MaterialTheme.typography.bodySmall)
        }
    }
}

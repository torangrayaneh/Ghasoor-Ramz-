@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.torangrayaneh.ghasoor

import android.content.Context
import android.content.Intent
import android.content.ContentValues
import android.os.Bundle
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import android.util.Base64
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import android.net.Uri
import android.widget.Toast
import android.content.ClipData
import android.content.ClipboardManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.exifinterface.media.ExifInterface
import java.security.Security
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.apache.poi.poifs.crypt.EncryptionInfo
import org.apache.poi.poifs.crypt.EncryptionMode
import org.apache.poi.poifs.filesystem.POIFSFileSystem
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import org.apache.poi.ss.usermodel.*
import org.apache.poi.ss.util.CellRangeAddress
import org.opencv.android.OpenCVLoader
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import org.opencv.android.Utils
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import androidx.compose.ui.res.painterResource

private val Navy = Color(0xFF090B10)
private val Panel = Color(0xFF15171D)
private val Gold = Color(0xFFD8B56D)
private val Muted = Color(0xFFA4A6AE)
private val Cream = Color(0xFFF5F1E8)

data class VaultAttachment(val name: String, val mimeType: String, val dataBase64: String)

private fun isVaultAudio(attachment: VaultAttachment): Boolean =
    attachment.mimeType.startsWith("audio/") ||
        attachment.name.substringAfterLast('.', "").lowercase() in
        setOf("mp3", "m4a", "aac", "wav", "ogg", "3gp", "flac")

private fun playVaultAudio(context: Context, attachment: VaultAttachment) {
    var audioFile: File? = null
    var player: MediaPlayer? = null
    try {
        val bytes = Base64.decode(attachment.dataBase64, Base64.NO_WRAP)
        val extension = attachment.name.substringAfterLast('.', "tmp")
            .lowercase().filter { it.isLetterOrDigit() }.take(8).ifBlank { "tmp" }
        val file = File.createTempFile("vault-audio-", ".$extension", context.cacheDir)
        audioFile = file
        file.writeBytes(bytes)
        val activePlayer = MediaPlayer()
        player = activePlayer
        activePlayer.setDataSource(file.absolutePath)
        activePlayer.setOnCompletionListener { finished -> finished.release(); file.delete() }
        activePlayer.setOnErrorListener { failed, _, _ ->
            failed.release()
            file.delete()
            Toast.makeText(context, "پخش فایل صوتی ناموفق بود.", Toast.LENGTH_LONG).show()
            true
        }
        activePlayer.setOnPreparedListener { prepared -> prepared.start() }
        activePlayer.prepareAsync()
    } catch (e: Exception) {
        player?.release()
        audioFile?.delete()
        Toast.makeText(context, "پخش فایل صوتی ناموفق بود: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
    }
}

private fun vaultAttachmentsJson(items: List<VaultAttachment>): JSONArray = JSONArray().apply {
    items.forEach { item -> put(JSONObject().put("name", item.name).put("mimeType", item.mimeType).put("dataBase64", item.dataBase64)) }
}

private fun parseVaultAttachments(owner: JSONObject): List<VaultAttachment> {
    val array = owner.optJSONArray("attachments") ?: return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val data = item.optString("dataBase64")
        if (data.isBlank()) null else VaultAttachment(item.optString("name", "پیوست"), item.optString("mimeType", "application/octet-stream"), data)
    }
}

data class VaultEntry(
    val title: String,
    val category: String,
    val username: String,
    val secret: String,
    val note: String,
    val updatedAt: Long = System.currentTimeMillis(),
    val history: List<String> = emptyList(),
    val cardPhoto: String = "",
    val cardNumber: String = "",
    val cardHolder: String = "",
    val cvv2: String = "",
    val expiry: String = "",
    val iban: String = "",
    val bankName: String = "",
    val cardBackPhoto: String = "",
    val cardPin1: String = "",
    val cardPin2: String = "",
    val mobileBankPassword: String = "",
    val internetBankPassword: String = "",
    val website: String = "",
    val attachments: List<VaultAttachment> = emptyList()
)

class MainActivity : FragmentActivity() {
    var documentResultCallback: ((Int, Uri?) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(9, 11, 16)
        window.navigationBarColor = android.graphics.Color.rgb(9, 11, 16)
        // Prevent screenshots, screen recording and sensitive previews in Recents.
        window.setFlags(
            android.view.WindowManager.LayoutParams.FLAG_SECURE,
            android.view.WindowManager.LayoutParams.FLAG_SECURE
        )
        setContent { VaultTheme { VaultApp(this) } }
    }

    @Deprecated("Legacy camera activity result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1301 || requestCode == 1302 || requestCode == 1303 || requestCode == 1304) {
            documentResultCallback?.invoke(requestCode, if (resultCode == RESULT_OK) data?.data else null)
        }
    }
}

@Composable
private fun VaultTheme(content: @Composable () -> Unit) {
    val colors = darkColorScheme(
        primary = Gold, onPrimary = Navy, secondary = Gold, background = Navy,
        surface = Panel, onSurface = Cream, onBackground = Cream,
        surfaceVariant = Color(0xFF202D40), onSurfaceVariant = Muted,
        outline = Color(0xFF39332A), error = Color(0xFFFF7777)
    )
    val shapes = Shapes(
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(26.dp)
    )
    MaterialTheme(colorScheme = colors, shapes = shapes, content = content)
}

private class VaultStore(private val activity: FragmentActivity) {
    private val prefs = activity.getSharedPreferences("vault_settings", Context.MODE_PRIVATE)
    private val alias = "ghasoor_vault_key"
    fun hasMaster() = prefs.contains("master_hash")

    fun setMaster(password: String): Boolean = try {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(password, salt)
        prefs.edit().putString("master_salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("master_hash", Base64.encodeToString(hash, Base64.NO_WRAP)).apply()
        if (!hasKey()) createKey()
        if (!prefs.contains("vault_blob")) save(emptyList())
        true
    } catch (_: Exception) { false }

    fun changeMaster(password: String): Boolean = setMaster(password)

    fun saveAutoBackupPassword(password: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(password.toByteArray(Charsets.UTF_8))
        prefs.edit().putString("auto_backup_password",
            Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)).apply()
    }

    fun getAutoBackupPassword(): String? {
        return try {
            val encoded = prefs.getString("auto_backup_password", null) ?: return null
            val packed = Base64.decode(encoded, Base64.NO_WRAP)
            if (packed.size <= 12) return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, packed.copyOfRange(0, 12)))
            String(cipher.doFinal(packed.copyOfRange(12, packed.size)), Charsets.UTF_8)
        } catch (_: Exception) { null }
    }

    fun verify(password: String): Boolean = try {
        val salt = Base64.decode(prefs.getString("master_salt", "") ?: "", Base64.NO_WRAP)
        val expected = Base64.decode(prefs.getString("master_hash", "") ?: "", Base64.NO_WRAP)
        java.security.MessageDigest.isEqual(expected, derive(password, salt))
    } catch (_: Exception) { false }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, 180_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }
    private fun hasKey(): Boolean {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return ks.containsAlias(alias)
    }
    private fun createKey() {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        generator.generateKey()
    }
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return ks.getKey(alias, null) as SecretKey
    }
    fun load(): List<VaultEntry> {
        val blob = prefs.getString("vault_blob", null) ?: return emptyList()
        val packed = Base64.decode(blob, Base64.NO_WRAP)
        val iv = packed.copyOfRange(0, 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val array = JSONArray(String(cipher.doFinal(packed.copyOfRange(12, packed.size)), Charsets.UTF_8))
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val oldHistory = o.optJSONArray("history") ?: JSONArray()
            VaultEntry(o.optString("title"), o.optString("category"), o.optString("username"),
                o.optString("secret"), o.optString("note"), o.optLong("updatedAt", System.currentTimeMillis()),
                (0 until oldHistory.length()).map { oldHistory.getString(it) }, o.optString("cardPhoto", ""),
                o.optString("cardNumber", o.optString("username", "")), o.optString("cardHolder", ""),
                o.optString("cvv2", ""), o.optString("expiry", ""), o.optString("iban", ""), o.optString("bankName", ""), o.optString("cardBackPhoto", ""),
                o.optString("cardPin1", ""), o.optString("cardPin2", ""), o.optString("mobileBankPassword", ""), o.optString("internetBankPassword", ""), o.optString("website", ""), attachments = parseVaultAttachments(o))
        }
    }
    fun save(entries: List<VaultEntry>) {
        if (!hasKey()) createKey()
        val array = JSONArray()
        entries.forEach { e ->
            val h = JSONArray()
            e.history.forEach { h.put(it) }
            array.put(JSONObject().put("title", e.title).put("category", e.category)
                .put("username", e.username).put("secret", e.secret).put("note", e.note)
                .put("updatedAt", e.updatedAt).put("history", h).put("cardPhoto", e.cardPhoto)
                .put("cardNumber", e.cardNumber).put("cardHolder", e.cardHolder).put("cvv2", e.cvv2)
                .put("expiry", e.expiry).put("iban", e.iban).put("bankName", e.bankName).put("cardBackPhoto", e.cardBackPhoto)
                .put("cardPin1", e.cardPin1).put("cardPin2", e.cardPin2)
                .put("mobileBankPassword", e.mobileBankPassword).put("internetBankPassword", e.internetBankPassword).put("website", e.website)
                .put("attachments", vaultAttachmentsJson(e.attachments)))
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(array.toString().toByteArray(Charsets.UTF_8))
        prefs.edit().putString("vault_blob", Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)).apply()
    }

    fun createPortableBackup(entries: List<VaultEntry>, backupPassword: String): ByteArray {
        val array = JSONArray()
        entries.forEach { e ->
            val h = JSONArray()
            e.history.forEach { h.put(it) }
            array.put(JSONObject().put("title", e.title).put("category", e.category)
                .put("username", e.username).put("secret", e.secret).put("note", e.note)
                .put("updatedAt", e.updatedAt).put("history", h).put("cardPhoto", e.cardPhoto)
                .put("cardNumber", e.cardNumber).put("cardHolder", e.cardHolder).put("cvv2", e.cvv2)
                .put("expiry", e.expiry).put("iban", e.iban).put("bankName", e.bankName).put("cardBackPhoto", e.cardBackPhoto)
                .put("cardPin1", e.cardPin1).put("cardPin2", e.cardPin2)
                .put("mobileBankPassword", e.mobileBankPassword).put("internetBankPassword", e.internetBankPassword).put("website", e.website)
                .put("attachments", vaultAttachmentsJson(e.attachments)))
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val portableKey = SecretKeySpec(derive(backupPassword, salt), "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, portableKey)
        val encrypted = cipher.doFinal(array.toString().toByteArray(Charsets.UTF_8))
        return byteArrayOf(71, 86, 66, 49) + salt + cipher.iv + encrypted
    }

    fun restorePortableBackup(data: ByteArray, backupPassword: String): List<VaultEntry> {
        require(data.size > 32 && data[0] == 71.toByte() && data[1] == 86.toByte() &&
            data[2] == 66.toByte() && data[3] == 49.toByte()) { "فایل پشتیبان معتبر نیست." }
        val salt = data.copyOfRange(4, 20)
        val iv = data.copyOfRange(20, 32)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(derive(backupPassword, salt), "AES"), GCMParameterSpec(128, iv))
        val array = JSONArray(String(cipher.doFinal(data.copyOfRange(32, data.size)), Charsets.UTF_8))
        return (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val oldHistory = o.optJSONArray("history") ?: JSONArray()
            VaultEntry(o.optString("title"), o.optString("category"), o.optString("username"),
                o.optString("secret"), o.optString("note"), o.optLong("updatedAt", System.currentTimeMillis()),
                (0 until oldHistory.length()).map { oldHistory.getString(it) }, o.optString("cardPhoto", ""),
                o.optString("cardNumber", o.optString("username", "")), o.optString("cardHolder", ""),
                o.optString("cvv2", ""), o.optString("expiry", ""), o.optString("iban", ""), o.optString("bankName", ""), o.optString("cardBackPhoto", ""),
                o.optString("cardPin1", ""), o.optString("cardPin2", ""), o.optString("mobileBankPassword", ""), o.optString("internetBankPassword", ""), o.optString("website", ""), attachments = parseVaultAttachments(o))
        }    }

    /**
     * Writes a portable, password-encrypted backup to Downloads/GhasoorRamz.
     * A stable filename is updated in place so repeated saves do not fill storage.
     * On Android 10+ the Downloads entry survives uninstalling this app.
     */
    fun writeAutomaticBackup(entries: List<VaultEntry>, backupPassword: String) {
        require(backupPassword.length >= 6) { "رمز اصلی برای پشتیبان‌گیری کافی نیست." }

        // Build and decrypt-check the complete archive before touching the previous backup.
        val bytes = createPortableBackup(entries, backupPassword)
        require(bytes.size > 48 &&
            bytes.copyOfRange(0, 4).contentEquals(byteArrayOf(71, 86, 66, 49))) {
            "ساخت محتوای پشتیبان ناموفق بود؛ فایل خالی ذخیره نشد."
        }
        val checkedEntries = restorePortableBackup(bytes, backupPassword)
        require(checkedEntries.size == entries.size) { "بررسی محتوای پشتیبان ناموفق بود." }

        val fileName = "GhasoorRamz-AutoBackup.gvb"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = activity.contentResolver
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val relativePath = Environment.DIRECTORY_DOWNLOADS + "/GhasoorRamz/"

            // Use one fixed backup name. A pending temporary row is invisible to file
            // browsers and is renamed only after the new backup has passed verification.
            // Remove abandoned pending temp rows from interrupted earlier attempts.
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.IS_PENDING}=1",
                arrayOf("GhasoorRamz-AutoBackup-%", relativePath),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    resolver.delete(android.content.ContentUris.withAppendedId(collection, cursor.getLong(0)), null, null)
                }
            }

            val tempName = "GhasoorRamz-AutoBackup.tmp"
            val tempUri = resolver.insert(collection, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, tempName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }) ?: throw IllegalStateException("ساخت فایل موقت پشتیبان در Downloads ممکن نشد.")

            try {
                val descriptor = resolver.openFileDescriptor(tempUri, "w")
                    ?: throw IllegalStateException("بازکردن فایل پشتیبان برای نوشتن ممکن نشد.")
                java.io.FileOutputStream(descriptor.fileDescriptor).use { stream ->
                    stream.write(bytes)
                    stream.flush()
                    stream.fd.sync()
                }
                val saved = resolver.openInputStream(tempUri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("خواندن فایل ذخیره‌شده برای بررسی ممکن نشد.")
                require(saved.isNotEmpty() && saved.size == bytes.size && saved.contentEquals(bytes)) {
                    "فایل پشتیبان ناقص یا خالی ذخیره شد؛ فضای خالی گوشی را بررسی کنید."
                }
                val verified = restorePortableBackup(saved, backupPassword)
                require(verified.size == entries.size) { "اعتبارسنجی فایل پشتیبان ذخیره‌شده ناموفق بود." }

                val renamed = resolver.update(tempUri, ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }, null, null)
                require(renamed > 0) { "ثبت نهایی فایل پشتیبان در Downloads ناموفق بود." }

                // Keep exactly one visible backup. This also removes legacy duplicate names
                // such as "(1)", "copy 1", or timestamped backups from earlier app versions.
                resolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.IS_PENDING),
                    "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                    arrayOf("GhasoorRamz-AutoBackup%", relativePath),
                    null
                )?.use { cursor ->
                    val idColumn = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    while (cursor.moveToNext()) {
                        val candidate = android.content.ContentUris.withAppendedId(collection, cursor.getLong(idColumn))
                        if (candidate != tempUri) resolver.delete(candidate, null, null)
                    }
                }
            } catch (e: Exception) {
                resolver.delete(tempUri, null, null)
                throw e
            }
        } else {
            val folder = File(
                activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: activity.filesDir,
                "GhasoorRamz"
            )
            if (!folder.exists() && !folder.mkdirs()) {
                throw IllegalStateException("ساخت پوشه پشتیبان ممکن نشد.")
            }
            val file = File(folder, fileName)
            val tempFile = File(folder, "$fileName.tmp")
            try {
                java.io.FileOutputStream(tempFile).use { stream ->
                    stream.write(bytes)
                    stream.flush()
                    stream.fd.sync()
                }
                val saved = tempFile.readBytes()
                require(saved.isNotEmpty() && saved.size == bytes.size && saved.contentEquals(bytes)) {
                    "فایل پشتیبان ناقص یا خالی ذخیره شد؛ فضای خالی گوشی را بررسی کنید."
                }
                val verified = restorePortableBackup(saved, backupPassword)
                require(verified.size == entries.size) { "اعتبارسنجی فایل پشتیبان ذخیره‌شده ناموفق بود." }
                if (file.exists() && !file.delete()) {
                    throw IllegalStateException("جایگزینی نسخه پشتیبان قبلی ممکن نشد.")
                }
                if (!tempFile.renameTo(file)) {
                    throw IllegalStateException("ثبت نهایی فایل پشتیبان ناموفق بود.")
                }
            } catch (e: Exception) {
                if (tempFile.exists()) tempFile.delete()
                throw e
            }
        }
    }}

private data class ServiceBrand(val displayName: String, val monogram: String, val color: Color)

private fun detectServiceBrand(username: String, website: String = ""): ServiceBrand? {
    val source = (username + " " + website).lowercase(Locale.ROOT)
    return when {
        "gmail.com" in source || "googlemail.com" in source || "gmail" in source || "google" in source ->
            ServiceBrand("Gmail", "M", Color(0xFFEA4335))
        "hotmail." in source || "hotmail" in source || "outlook." in source || "outlook" in source || "live.com" in source || "microsoft" in source ->
            ServiceBrand("Outlook", "O", Color(0xFF1686D9))
        "yahoo." in source || "yahoo" in source -> ServiceBrand("Yahoo", "Y!", Color(0xFF6001D2))
        "icloud." in source || "apple.com" in source -> ServiceBrand("iCloud", "i", Color(0xFF9CA3AF))
        "instagram.com" in source || "instagram" in source -> ServiceBrand("Instagram", "◎", Color(0xFFE1306C))
        "facebook.com" in source || "facebook" in source -> ServiceBrand("Facebook", "f", Color(0xFF1877F2))
        "telegram.org" in source || "t.me" in source || "telegram" in source -> ServiceBrand("Telegram", "➤", Color(0xFF229ED9))
        "whatsapp.com" in source || "whatsapp" in source -> ServiceBrand("WhatsApp", "◉", Color(0xFF25D366))
        "github.com" in source || "github" in source -> ServiceBrand("GitHub", "GH", Color(0xFF6E5494))
        "linkedin.com" in source || "linkedin" in source -> ServiceBrand("LinkedIn", "in", Color(0xFF0A66C2))
        "netflix.com" in source || "netflix" in source -> ServiceBrand("Netflix", "N", Color(0xFFE50914))
        "youtube.com" in source || "youtube" in source -> ServiceBrand("YouTube", "▶", Color(0xFFFF0033))
        "x.com" in source || "twitter.com" in source || "twitter" in source -> ServiceBrand("X", "𝕏", Color(0xFFB8B8B8))
        "tiktok.com" in source || "tiktok" in source -> ServiceBrand("TikTok", "♪", Color(0xFF25F4EE))
        "discord.com" in source || "discord" in source -> ServiceBrand("Discord", "D", Color(0xFF5865F2))
        "microsoft.com" in source || "microsoft" in source -> ServiceBrand("Microsoft", "⊞", Color(0xFF00A4EF))
        else -> null
    }
}

@Composable
private fun ServiceBrandMark(entry: VaultEntry, size: androidx.compose.ui.unit.Dp) {
    val brand = remember(entry.title, entry.username, entry.website) {
        detectServiceBrand(entry.title + " " + entry.username, entry.website)
    }
    val tint = brand?.color ?: Gold
    ServiceLogo(
        serviceName = entry.title,
        website = entry.website,
        size = size,
        fallbackText = brand?.monogram ?: entry.title.trim().take(1).uppercase(Locale.ROOT).ifBlank { "•" },
        fallbackColor = tint
    )
}

private fun xmlEscape(value: String): String = value
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    .replace("\"", "&quot;").replace("'", "&apos;")

private fun safeSpreadsheetText(value: String): String =
    if (value.startsWith("=") || value.startsWith("+") || value.startsWith("-") || value.startsWith("@")) "'$value" else value

private fun buildHtmlReport(entries: List<VaultEntry>): ByteArray {
    fun field(label: String, value: String, secret: Boolean = false): String {
        if (value.isBlank()) return ""
        val cls = if (secret) "value secret" else "value"
        return """<div class="field"><span class="label">${xmlEscape(label)}</span><span class="$cls" dir="auto">${xmlEscape(value)}</span></div>"""
    }
    val cards = entries.joinToString("") { e ->
        val bank = e.category == "بانک و کارت بانکی"
        val values = if (bank) listOf(
            field("شماره کارت", e.cardNumber.ifBlank { e.username }), field("نام بانک", e.bankName),
            field("نام صاحب کارت", e.cardHolder), field("رمز اول کارت", e.cardPin1, true),
            field("رمز دوم کارت", e.cardPin2, true), field("رمز همراه‌بانک", e.mobileBankPassword, true),
            field("رمز اینترنت‌بانک", e.internetBankPassword, true), field("CVV2", e.cvv2, true),
            field("تاریخ انقضا", e.expiry), field("شماره شبا", e.iban),
            field("رمز / اطلاعات تکمیلی", e.secret, true)
        ).joinToString("") else listOf(
            field("نام کاربری / شناسه", e.username), field("رمز عبور", e.secret, true), field("وب‌سایت", e.website)
        ).joinToString("")
        val extra = listOf(field("یادداشت", e.note), field("سوابق رمز", e.history.joinToString("، "))).joinToString("")
        """<article class="entry"><header><div><small>${xmlEscape(e.category)}</small><h2>${xmlEscape(e.title)}</h2></div><small>${xmlEscape(date(e.updatedAt))}</small></header><section>$values</section>${if (extra.isNotBlank()) "<details><summary>یادداشت و سوابق</summary><section>$extra</section></details>" else ""}</article>"""
    }
    val html = """<!doctype html><html lang="fa" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>گزارش گاوصندوق رمز من</title>
<style>
:root{color-scheme:dark;--bg:#0b1220;--panel:#131e30;--line:#34445b;--gold:#d8b15d;--cream:#f4efdf;--muted:#aab5c5}
*{box-sizing:border-box}body{margin:0;padding:24px;background:var(--bg);color:var(--cream);font:15px/1.8 Tahoma,Arial,sans-serif}main{max-width:1100px;margin:auto}
.hero{padding:24px;border:1px solid #6d572b;border-radius:20px;background:linear-gradient(135deg,#18263b,#101827)}h1{margin:0;color:var(--gold);font-size:26px}.meta{color:var(--muted)}
.warning{margin:16px 0;padding:13px 16px;border:1px solid #98783b;background:#342b19;border-radius:12px;color:#ffe4a3}
.entry{margin:16px 0;padding:18px;border:1px solid var(--line);border-radius:18px;background:var(--panel);break-inside:avoid}
header{display:flex;justify-content:space-between;gap:12px;border-bottom:1px solid var(--line);padding-bottom:12px;margin-bottom:14px}h2{font-size:19px;margin:2px 0}small,summary{color:var(--gold)}section{display:grid;grid-template-columns:repeat(auto-fit,minmax(230px,1fr));gap:10px}
.field{min-width:0;padding:10px 12px;border-radius:11px;background:#0d1727;border:1px solid #29384d}.label{display:block;color:var(--muted);font-size:12px}.value{display:block;overflow-wrap:anywhere;font-weight:600}.secret{color:#f3cf78}
details{margin-top:12px;border-top:1px solid var(--line);padding-top:10px}summary{cursor:pointer;font-weight:bold}footer{text-align:center;color:var(--muted);padding:18px}
@media(max-width:600px){body{padding:12px}.hero{padding:18px}.entry{padding:13px}header{display:block}section{grid-template-columns:1fr}}
@media print{body{background:#fff;color:#111;padding:0}.hero,.entry{background:#fff;color:#111;border-color:#aaa}.field{background:#f7f7f7;border-color:#ddd}.value,.secret,h2{color:#111}.label{color:#555}}
</style></head><body><main><div class="hero"><h1>گزارش گاوصندوق رمز من</h1><p class="meta">تاریخ تهیه: ${xmlEscape(date(System.currentTimeMillis()))} | تعداد موارد: ${entries.size}</p></div>
<div class="warning">این فایل با رمز اصلی برنامه رمزگذاری شده است؛ فقط در محل امن نگهداری کنید.</div>
${cards.ifBlank { "<article class=\"entry\">موردی برای نمایش ثبت نشده است.</article>" }}<footer>گزارش تولیدشده توسط گاوصندوق رمز من</footer></main></body></html>"""
    return ("\uFEFF$html").toByteArray(Charsets.UTF_8)
}

private fun buildProtectedHtmlReport(entries: List<VaultEntry>, password: String): ByteArray {
    require(password.length >= 6) { "رمز اصلی معتبر نیست." }
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
    val spec = PBEKeySpec(password.toCharArray(), salt, 210_000, 256)
    val keyBytes = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
    val encrypted = cipher.doFinal(String(buildHtmlReport(entries), Charsets.UTF_8).toByteArray(Charsets.UTF_8))
    val shell = """<!doctype html><html lang="fa" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>گزارش قفل‌شده گاوصندوق رمز من</title>
<style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#0b1220;color:#f4f0e6;font:16px Tahoma,Arial,sans-serif;padding:20px;box-sizing:border-box}.gate{width:min(440px,100%);box-sizing:border-box;background:#151f30;border:1px solid #6d572b;border-radius:20px;padding:24px;text-align:center}h1{color:#d6b36a;font-size:22px}p{color:#aab5c5;line-height:1.8}input{width:100%;box-sizing:border-box;padding:14px;border:1px solid #52627a;border-radius:10px;background:#0b1220;color:#fff;font-size:16px;margin:12px 0}button{width:100%;padding:14px;border:0;border-radius:10px;background:#d6b36a;color:#0b1220;font-weight:bold;font-size:16px}#error{color:#ff8585;min-height:24px}</style></head><body><main class="gate"><h1>گاوصندوق رمز من</h1><p>این گزارش با رمز اصلی برنامه رمزگذاری شده است. برای مشاهده، رمز اصلی را وارد کنید.</p><input id="pw" type="password" autocomplete="current-password" placeholder="رمز اصلی برنامه"><button id="open">باز کردن گزارش</button><p id="error" role="alert"></p><noscript>برای باز کردن این گزارش، JavaScript باید فعال باشد.</noscript></main>
<script>
const salt=Uint8Array.from(atob("${Base64.encodeToString(salt, Base64.NO_WRAP)}"),c=>c.charCodeAt(0));
const iv=Uint8Array.from(atob("${Base64.encodeToString(iv, Base64.NO_WRAP)}"),c=>c.charCodeAt(0));
const payload=Uint8Array.from(atob("${Base64.encodeToString(encrypted, Base64.NO_WRAP)}"),c=>c.charCodeAt(0));
async function unlock(){const button=document.getElementById("open"),error=document.getElementById("error"),password=document.getElementById("pw").value;if(!password){error.textContent="رمز اصلی را وارد کنید.";return;}button.disabled=true;error.textContent="در حال بررسی رمز...";try{if(!window.crypto||!crypto.subtle)throw new Error("مرورگر از رمزگشایی امن پشتیبانی نمی‌کند؛ فایل را با Chrome یا Edge باز کنید.");const material=await crypto.subtle.importKey("raw",new TextEncoder().encode(password),"PBKDF2",false,["deriveKey"]);const key=await crypto.subtle.deriveKey({name:"PBKDF2",salt:salt,iterations:210000,hash:"SHA-256"},material,{name:"AES-GCM",length:256},false,["decrypt"]);const plain=await crypto.subtle.decrypt({name:"AES-GCM",iv:iv},key,payload);const html=new TextDecoder().decode(plain);document.open();document.write(html);document.close();}catch(e){error.textContent=e&&e.name==="OperationError"?"رمز واردشده صحیح نیست.":(e.message||"بازکردن گزارش ناموفق بود.");button.disabled=false;}}
document.getElementById("open").addEventListener("click",unlock);document.getElementById("pw").addEventListener("keydown",e=>{if(e.key==="Enter")unlock();});
</script></body></html>"""
    return shell.toByteArray(Charsets.UTF_8)
}

private fun buildExcelReport(entries: List<VaultEntry>, password: String): ByteArray {
    require(password.length >= 6) { "رمز اصلی معتبر نیست." }
    val headers = listOf("عنوان", "دسته‌بندی", "نام بانک", "شماره کارت", "نام صاحب کارت",
        "رمز اول کارت", "رمز دوم کارت", "رمز همراه‌بانک", "رمز اینترنت‌بانک", "CVV2",
        "تاریخ انقضا", "شماره شبا", "نام کاربری / شناسه", "رمز عبور / اطلاعات محرمانه",
        "وب‌سایت", "یادداشت", "سوابق رمز", "آخرین بروزرسانی")
    val workbook = XSSFWorkbook()
    try {
        val sheet = workbook.createSheet("گزارش گاوصندوق")
        sheet.isRightToLeft = true
        sheet.createFreezePane(0, 1)
        sheet.setAutoFilter(CellRangeAddress(0, entries.size, 0, headers.lastIndex))
        sheet.printSetup.landscape = true
        sheet.printSetup.fitWidth = 1
        sheet.printSetup.fitHeight = 0
        sheet.fitToPage = true
        sheet.setRepeatingRows(CellRangeAddress.valueOf("1:1"))
        val headerFont = workbook.createFont().apply { bold = true; color = IndexedColors.WHITE.index; fontHeightInPoints = 11 }
        val headerStyle = workbook.createCellStyle().apply {
            setFont(headerFont); fillForegroundColor = IndexedColors.DARK_BLUE.index
            fillPattern = FillPatternType.SOLID_FOREGROUND; alignment = HorizontalAlignment.CENTER
            verticalAlignment = VerticalAlignment.CENTER; wrapText = true
            borderBottom = BorderStyle.MEDIUM; bottomBorderColor = IndexedColors.GOLD.index
            borderTop = BorderStyle.THIN; borderLeft = BorderStyle.THIN; borderRight = BorderStyle.THIN
        }
        val bodyFont = workbook.createFont().apply { color = IndexedColors.DARK_BLUE.index; fontHeightInPoints = 10 }
        val bodyStyle = workbook.createCellStyle().apply {
            setFont(bodyFont); alignment = HorizontalAlignment.RIGHT; verticalAlignment = VerticalAlignment.CENTER
            wrapText = true; borderBottom = BorderStyle.THIN
            bottomBorderColor = IndexedColors.GREY_25_PERCENT.index
            borderLeft = BorderStyle.THIN; borderRight = BorderStyle.THIN
        }
        val alternateStyle = workbook.createCellStyle().apply {
            cloneStyleFrom(bodyStyle); fillForegroundColor = IndexedColors.LIGHT_YELLOW.index
            fillPattern = FillPatternType.SOLID_FOREGROUND
        }
        val header = sheet.createRow(0); header.heightInPoints = 34f
        headers.forEachIndexed { index, value -> header.createCell(index, CellType.STRING).apply { setCellValue(value); cellStyle = headerStyle } }
        entries.forEachIndexed { rowIndex, e ->
            val isBank = e.category == "بانک و کارت بانکی"
            val values = listOf(e.title, e.category, e.bankName,
                if (isBank) e.cardNumber.ifBlank { e.username } else "", e.cardHolder,
                e.cardPin1, e.cardPin2, e.mobileBankPassword, e.internetBankPassword,
                e.cvv2, e.expiry, e.iban, if (isBank) "" else e.username,
                e.secret, e.website, e.note, e.history.joinToString("، "), date(e.updatedAt))
            val row = sheet.createRow(rowIndex + 1); row.heightInPoints = 32f
            values.forEachIndexed { columnIndex, value ->
                row.createCell(columnIndex, CellType.STRING).apply {
                    setCellValue(value); cellStyle = if (rowIndex % 2 == 0) bodyStyle else alternateStyle
                }
            }
        }
        intArrayOf(24,22,22,24,24,18,18,20,20,12,16,28,24,30,28,36,36,22)
            .forEachIndexed { index, width -> sheet.setColumnWidth(index, width * 256) }
        sheet.setZoom(80)
        val plainOutput = ByteArrayOutputStream()
        workbook.write(plainOutput)
        val plainXlsx = plainOutput.toByteArray()
        Security.addProvider(BouncyCastleProvider())
        val encryptedOutput = ByteArrayOutputStream()
        POIFSFileSystem().use { fs ->
            val encryptionInfo = EncryptionInfo(EncryptionMode.agile)
            val encryptor = encryptionInfo.encryptor
            encryptor.confirmPassword(password)
            encryptor.getDataStream(fs).use { encryptedStream -> encryptedStream.write(plainXlsx); encryptedStream.flush() }
            fs.writeFilesystem(encryptedOutput)
        }
        return encryptedOutput.toByteArray()
    } finally { workbook.close() }
}/**
 * Detects the largest plausible four-corner document contour and rectifies it
 * locally. Returns null when a reliable quadrilateral cannot be found.
 * No Google Play Services or network access is used.
 */
private fun cropBankCardDocument(source: Bitmap): Bitmap? {
    if (!OpenCVLoader.initLocal()) return null
    val input = Mat(); val gray = Mat(); val blurred = Mat(); val edges = Mat()
    val masks = ArrayList<Mat>()
    var perspective: Mat? = null
    var bestCorners: Array<Point>? = null
    var bestScore = 0.0

    fun edgeSupport(points: Array<Point>): Double {
        var supported = 0; var samples = 0
        for (i in 0..3) {
            val a = points[i]; val b = points[(i + 1) % 4]
            for (step in 1..64) {
                val t = step / 49.0
                val x = (a.x + (b.x - a.x) * t).toInt()
                val y = (a.y + (b.y - a.y) * t).toInt()
                var found = false
                for (dy in -2..2) for (dx in -2..2) {
                    val px = x + dx; val py = y + dy
                    if (px in 0 until edges.cols() && py in 0 until edges.rows()) {
                        val v = edges.get(py, px)?.firstOrNull()?.toInt()?.and(0xff) ?: 0
                        if (v > 0) found = true
                    }
                }
                if (found) supported++
                samples++
            }
        }
        return if (samples == 0) 0.0 else supported.toDouble() / samples
    }

    try {
        Utils.bitmapToMat(source, input)
        if (input.empty() || input.cols() < 320 || input.rows() < 240) return null
        Imgproc.cvtColor(input, gray, Imgproc.COLOR_RGBA2GRAY)

        // CLAHE improves local contrast on dark/glare-heavy card photos before edges.
        val clahe = Imgproc.createCLAHE(2.8, Size(8.0, 8.0))
        val enhanced = Mat()
        clahe.apply(gray, enhanced)
        clahe.collectGarbage()

        // Bilateral keeps sharp card borders while reducing print/texture noise that confuses Canny.
        Imgproc.bilateralFilter(enhanced, blurred, 7, 55.0, 55.0)
        enhanced.release()

        // Primary edge map + a second softer pair for low-contrast plastic cards.
        val edgesSoft = Mat()
        Imgproc.Canny(blurred, edges, 22.0, 80.0)
        Imgproc.Canny(blurred, edgesSoft, 14.0, 56.0)
        Core.bitwise_or(edges, edgesSoft, edges)
        edgesSoft.release()

        // Join interrupted borders caused by glare, reflections and printed patterns.
        val closeKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        val closed = edges.clone()
        Imgproc.morphologyEx(closed, closed, Imgproc.MORPH_CLOSE, closeKernel)
        val dilateKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        Imgproc.dilate(closed, closed, dilateKernel)
        masks.add(closed); closeKernel.release(); dilateKernel.release()

        // Multiple adaptive thresholds make the detector less dependent on card/background colors.
        for (block in intArrayOf(15, 21, 31, 45, 61, 81)) {
            val adaptive = Mat()
            Imgproc.adaptiveThreshold(blurred, adaptive, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY, block, 4.0)
            val k = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
            Imgproc.morphologyEx(adaptive, adaptive, Imgproc.MORPH_CLOSE, k); k.release()
            masks.add(adaptive)
            val inverse = Mat(); Core.bitwise_not(adaptive, inverse); masks.add(inverse)
        }
        val otsu = Mat()
        Imgproc.threshold(blurred, otsu, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
        masks.add(otsu)
        val otsuInverse = Mat(); Core.bitwise_not(otsu, otsuInverse); masks.add(otsuInverse)

        val imageArea = input.cols().toDouble() * input.rows().toDouble()
        val minArea = imageArea * 0.0020
        val maxArea = imageArea * 0.90

        fun consider(points: Array<Point>, contourArea: Double, rectArea: Double) {
            if (points.size != 4 || rectArea <= 0.0 || contourArea <= 0.0) return
            val polygon = MatOfPoint(*points)
            val convex = Imgproc.isContourConvex(polygon); polygon.release()
            if (!convex) return
            val q = orderDocumentCorners(points)
            val w1 = distance(q[0], q[1]); val w2 = distance(q[3], q[2])
            val h1 = distance(q[0], q[3]); val h2 = distance(q[1], q[2])
            val width = (w1 + w2) / 2.0; val height = (h1 + h2) / 2.0
            val shortSide = minOf(width, height); val longSide = maxOf(width, height)
            if (shortSide < 48.0) return
            val ratio = longSide / shortSide
            if (ratio !in 1.30..1.92) return
            val areaFraction = contourArea / imageArea
            if (areaFraction !in 0.0025..0.90) return
            val rectangularity = (contourArea / rectArea).coerceIn(0.0, 1.0)
            if (rectangularity < 0.38) return
            val widthBalance = minOf(w1, w2) / maxOf(w1, w2).coerceAtLeast(1.0)
            val heightBalance = minOf(h1, h2) / maxOf(h1, h2).coerceAtLeast(1.0)
            if (widthBalance < 0.28 || heightBalance < 0.28) return
            if (q.minOf { it.x } <= 1.0 || q.minOf { it.y } <= 1.0 ||
                q.maxOf { it.x } >= input.cols() - 1.0 || q.maxOf { it.y } >= input.rows() - 1.0) return

            var angleError = 0.0
            for (i in 0..3) {
                val p = q[i]; val prev = q[(i + 3) % 4]; val next = q[(i + 1) % 4]
                val ax = prev.x - p.x; val ay = prev.y - p.y
                val bx = next.x - p.x; val by = next.y - p.y
                val denom = kotlin.math.hypot(ax, ay) * kotlin.math.hypot(bx, by)
                if (denom <= 0.0) return
                val angle = Math.toDegrees(kotlin.math.acos(((ax * bx + ay * by) / denom).coerceIn(-1.0, 1.0)))
                if (angle !in 32.0..148.0) return
                angleError += kotlin.math.abs(90.0 - angle) / 90.0
            }
            val angleQuality = (1.0 - angleError / 4.0).coerceIn(0.0, 1.0)
            val edgeQuality = edgeSupport(q)
            // Real photos with soft plastic edges or mild motion often score 0.015–0.03.
            if (edgeQuality < 0.012) return
            val ratioQuality = kotlin.math.exp(-6.2 * kotlin.math.abs(kotlin.math.ln(ratio / 1.586)))
            val balanceQuality = kotlin.math.sqrt(widthBalance * heightBalance)
            val areaQuality = when {
                areaFraction < 0.006 -> 0.40 + areaFraction * 22.0
                areaFraction <= 0.65 -> 0.70 + 0.30 * kotlin.math.sqrt(areaFraction)
                else -> (1.0 - (areaFraction - 0.65) * 1.15).coerceIn(0.18, 0.72)
            }
            val score = ratioQuality * kotlin.math.sqrt(rectangularity) * balanceQuality *
                angleQuality * (0.10 + 0.90 * edgeQuality.coerceIn(0.0, 1.0)) * areaQuality
            if (score > bestScore) { bestScore = score; bestCorners = q }
        }

        for (mask in masks) {
            val working = mask.clone(); val hierarchy = Mat()
            val contours = ArrayList<MatOfPoint>()
            Imgproc.findContours(working, contours, hierarchy, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
            working.release(); hierarchy.release()
            for (contour in contours) {
                val area = Imgproc.contourArea(contour)
                if (area in minArea..maxArea) {
                    val curve = MatOfPoint2f(*contour.toArray())
                    val hullIndices = MatOfInt()
                    Imgproc.convexHull(contour, hullIndices)
                    val contourPoints = contour.toArray()
                    val hullPoints = hullIndices.toArray().map { contourPoints[it] }.toTypedArray()
                    hullIndices.release()
                    val candidates = ArrayList<MatOfPoint2f>()
                    candidates.add(curve)
                    if (hullPoints.size >= 4) candidates.add(MatOfPoint2f(*hullPoints))
                    for (candidate in candidates) {
                        val perimeter = Imgproc.arcLength(candidate, true)
                        for (epsilon in doubleArrayOf(0.008, 0.012, 0.018, 0.026, 0.038, 0.052)) {
                            val approx = MatOfPoint2f()
                            Imgproc.approxPolyDP(candidate, approx, epsilon * perimeter, true)
                            if (approx.total() == 4L) {
                                val pts = approx.toArray()
                                val rect = Imgproc.minAreaRect(MatOfPoint2f(*pts))
                                consider(pts, area, rect.size.width * rect.size.height)
                            }
                            approx.release()
                        }
                        val rotated = Imgproc.minAreaRect(candidate)
                        val box = Array(4) { Point() }; rotated.points(box)
                        consider(box, area, rotated.size.width * rotated.size.height)
                    }
                    if (candidates.size > 1) candidates[1].release()
                    curve.release()
                }
                contour.release()
            }
        }

        val corners = bestCorners ?: return null
        // OCR/card-number verification remains a second gate before saving.
        if (bestScore < 0.028) return null
        var ordered = corners
        val top = (distance(ordered[0], ordered[1]) + distance(ordered[3], ordered[2])) / 2.0
        val side = (distance(ordered[0], ordered[3]) + distance(ordered[1], ordered[2])) / 2.0
        if (top < side) ordered = arrayOf(ordered[3], ordered[0], ordered[1], ordered[2])
        val outputWidth = 1800
        val outputHeight = (outputWidth / 1.586).toInt()
        val src = MatOfPoint2f(*ordered)
        val dst = MatOfPoint2f(Point(0.0, 0.0), Point((outputWidth - 1).toDouble(), 0.0),
            Point((outputWidth - 1).toDouble(), (outputHeight - 1).toDouble()),
            Point(0.0, (outputHeight - 1).toDouble()))
        perspective = Imgproc.getPerspectiveTransform(src, dst)
        val warped = Mat()
        Imgproc.warpPerspective(input, warped, perspective, Size(outputWidth.toDouble(), outputHeight.toDouble()),
            Imgproc.INTER_CUBIC, Core.BORDER_REPLICATE)
        val result = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(warped, result)
        src.release(); dst.release(); warped.release()
        return result
    } catch (_: Exception) {
        return null
    } finally {
        perspective?.release(); input.release(); gray.release(); blurred.release(); edges.release()
        masks.forEach { it.release() }
    }
}

/**
 * Orders a detected card quadrilateral in a stable landscape orientation.
 * Do not use x+y to pick the first corner: with a small camera roll that
 * heuristic can jump to a different corner and rotate the saved card.
 */
private fun orderDocumentCorners(points: Array<Point>): Array<Point> {
    require(points.size == 4)
    val centerX = points.map { it.x }.average()
    val centerY = points.map { it.y }.average()
    val cyclic = points.sortedBy { kotlin.math.atan2(it.y - centerY, it.x - centerX) }

    // The two opposite long edges are the card's width. Select the pair by
    // summed length so perspective distortion does not swap width and height.
    val lengths = DoubleArray(4) { i -> distance(cyclic[i], cyclic[(i + 1) % 4]) }
    val longPairStart = if (lengths[0] + lengths[2] >= lengths[1] + lengths[3]) 0 else 1
    val a = cyclic[longPairStart]
    val b = cyclic[(longPairStart + 1) % 4]
    val c = cyclic[(longPairStart + 2) % 4]
    val d = cyclic[(longPairStart + 3) % 4]

    // Choose the upper of the two long edges in the captured frame. This is
    // stable for the small left/right camera movements seen during card capture.
    val firstIsTop = (a.y + b.y) <= (c.y + d.y)
    val edgeTopA = if (firstIsTop) a else c
    val edgeTopB = if (firstIsTop) b else d
    val lowerA = if (firstIsTop) c else a
    val lowerB = if (firstIsTop) d else b

    val topLeft: Point
    val topRight: Point
    if (edgeTopA.x <= edgeTopB.x) {
        topLeft = edgeTopA
        topRight = edgeTopB
    } else {
        topLeft = edgeTopB
        topRight = edgeTopA
    }

    // Match the lower corners to the nearest upper corners, avoiding a
    // diagonal correspondence when the phone is slightly tilted.
    val bottomRight: Point
    val bottomLeft: Point
    if (distance(topRight, lowerA) <= distance(topRight, lowerB)) {
        bottomRight = lowerA
        bottomLeft = lowerB
    } else {
        bottomRight = lowerB
        bottomLeft = lowerA
    }
    return arrayOf(topLeft, topRight, bottomRight, bottomLeft)
}

private fun distance(a: Point, b: Point): Double =
    kotlin.math.hypot(a.x - b.x, a.y - b.y)

private fun decodeUprightBitmap(file: File): Bitmap? {
    val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return null
    return try {
        val orientation = ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
        )
        val matrix = android.graphics.Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        }
        if (matrix.isIdentity) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
            if (it !== bitmap) bitmap.recycle()
        }
    } catch (_: Exception) {
        bitmap
    }
}

private fun normalizeDigits(value: String): String = value.map { ch ->
    when (ch) {
        in '۰'..'۹' -> ('0'.code + (ch.code - '۰'.code)).toChar()
        in '٠'..'٩' -> ('0'.code + (ch.code - '٠'.code)).toChar()
        else -> ch
    }
}.joinToString("")

private data class BankMatch(val name: String, val logo: String, val confirmed: Boolean)

private fun detectIranBank(rawNumber: String): BankMatch? {
    val number = normalizeDigits(rawNumber).filter { it.isDigit() }
    val banks = listOf(
        Triple("627412", "بانک اقتصاد نوین", "bank_eghtesad_novin"),
        Triple("603799", "بانک ملی ایران", "bank_melli"),
        Triple("589210", "بانک سپه", "bank_sepah"),
        Triple("610433", "بانک ملت", "bank_mellat"),
        Triple("603770", "بانک کشاورزی", "bank_keshavarzi"),
        Triple("628023", "بانک مسکن", "bank_maskan"),
        Triple("627760", "پست بانک ایران", "bank_post"),
        Triple("639347", "بانک پاسارگاد", "bank_pasargad"),
        Triple("502229", "بانک پاسارگاد", "bank_pasargad"),
        Triple("622106", "بانک پارسیان", "bank_parsian"),
        Triple("627884", "بانک پارسیان", "bank_parsian"),
        Triple("589463", "بانک رفاه کارگران", "bank_refah"),
        Triple("603769", "بانک صادرات ایران", "bank_saderat"),
        Triple("502806", "بانک شهر", "bank_shahr"),
        Triple("505416", "بانک گردشگری", "bank_gardeshgari"),
        Triple("636214", "بانک آینده", "bank_ayandeh"),
        Triple("505785", "بانک ایران‌زمین", "bank_iran_zamin"),
        Triple("606373", "بانک قرض‌الحسنه مهر ایران", "bank_mehr_iran"),
        Triple("639607", "بانک سرمایه", "bank_sarmayeh"),
        Triple("585983", "بانک تجارت", "bank_tejarat"),
        Triple("627353", "بانک تجارت", "bank_tejarat"),
        Triple("627488", "بانک کارآفرین", "bank_karafarin"),
        Triple("639346", "بانک سینا", "bank_sina"),
        Triple("621986", "بانک سامان", "bank_saman"),
        Triple("502938", "بانک دی", "bank_dey"),
        Triple("585947", "بانک خاورمیانه", "bank_khavarmianeh"),
        Triple("627648", "بانک توسعه صادرات", "bank_tosee_saderat"),
        Triple("502908", "بانک توسعه تعاون", "bank_tosee_taavon"),
        Triple("627961", "بانک صنعت و معدن", "bank_sanat_madan")
    )
    val exact = banks.firstOrNull { number.startsWith(it.first) }
    if (exact != null) return BankMatch(exact.second, exact.third, number.length >= 6)
    if (number.startsWith("6274") && number.length < 6)
        return BankMatch("بانک اقتصاد نوین", "EN", false)
    return null
}

private data class CardOcrFields(
    val cardNumber: String = "",
    val expiry: String = "",
    val cvv2: String = "",
    val iban: String = "",
    val cardHolder: String = ""
)

private fun normalizeOcrDigits(raw: String): String {
    val base = normalizeDigits(raw).replace('ـ', ' ')
    // OCR often confuses visually similar glyphs on embossed/low-contrast card digits.
    return base.split(Regex("\\s+")).joinToString(" ") { token ->
        val digitCount = token.count { it.isDigit() }
        if (digitCount >= 8) token.map { ch ->
            when (ch) {
                'O', 'o', 'Q' -> '0'
                'I', 'l', '|' -> '1'
                'S' -> '5'
                'B' -> '8'
                else -> ch
            }
        }.joinToString("") else token
    }
}

/** Produces independent local OCR views; all processing stays on-device. */
private fun createCardOcrVariants(source: Bitmap): List<Bitmap> {
    // Keep a useful color original, then build independent contrast-enhanced and
    // locally-thresholded views. A single global threshold destroys embossed digits
    // on many glossy cards, so it is deliberately not used as the primary OCR image.
    val variants = ArrayList<Bitmap>()
    val scale = minOf(1.6f, 2000f / maxOf(source.width, source.height))
    val width = (source.width * scale).toInt().coerceAtLeast(1)
    val height = (source.height * scale).toInt().coerceAtLeast(1)
    val enlarged = if (width != source.width || height != source.height)
        Bitmap.createScaledBitmap(source, width, height, true) else source
    variants.add(source)
    if (enlarged !== source) variants.add(enlarged)

    var contrastBitmap: Bitmap? = null
    var adaptiveBitmap: Bitmap? = null
    if (OpenCVLoader.initLocal()) {
        val rgba = Mat()
        val gray = Mat()
        val claheMat = Mat()
        val adaptiveMat = Mat()
        val blurred = Mat()
        val sharpened = Mat()
        try {
            Utils.bitmapToMat(enlarged, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            val clahe = Imgproc.createCLAHE(2.4, Size(8.0, 8.0))
            clahe.apply(gray, claheMat)
            Imgproc.adaptiveThreshold(
                claheMat, adaptiveMat, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY, 31, 8.0
            )
            // Mild unsharp mask restores edges softened by camera compression.
            Imgproc.GaussianBlur(claheMat, blurred, Size(0.0, 0.0), 1.2)
            Core.addWeighted(claheMat, 1.35, blurred, -0.35, 0.0, sharpened)
            contrastBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                Utils.matToBitmap(sharpened, it)
            }
            adaptiveBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                Utils.matToBitmap(adaptiveMat, it)
            }
            clahe.collectGarbage()
        } catch (_: Exception) {
            // The color original remains available if a device's OpenCV build
            // cannot create an enhancement variant.
        } finally {
            rgba.release()
            gray.release()
            claheMat.release()
            adaptiveMat.release()
            blurred.release()
            sharpened.release()
        }
    }

    contrastBitmap?.let(variants::add)
    adaptiveBitmap?.let(variants::add)

    // OCR independently in all four orientations. The recognizer result is scored
    // per image later; text from different rotations is never concatenated.
    val rotationBases = listOfNotNull(enlarged, contrastBitmap, adaptiveBitmap).distinct()
    for (base in rotationBases) {
        for (degrees in listOf(90f, 180f, 270f)) {
            val matrix = android.graphics.Matrix().apply { postRotate(degrees) }
            variants.add(Bitmap.createBitmap(base, 0, 0, base.width, base.height, matrix, true))
        }
    }
    return variants
}

private fun normalizeIranianIban(raw: String): String {
    val compact = raw.uppercase(Locale.ROOT).filter { it.isLetterOrDigit() }
    if (compact.length < 2) return ""
    val prefix = when {
        compact.startsWith("IR") -> "IR"
        compact.startsWith("1R") || compact.startsWith("LR") -> "IR"
        else -> return ""
    }
    val digits = compact.drop(2).map { ch ->
        when (ch) {
            'O', 'Q' -> '0'
            'I', 'L' -> '1'
            'S' -> '5'
            'B' -> '8'
            else -> ch
        }
    }.joinToString("")
    return prefix + digits
}

private fun isValidIranianIban(raw: String): Boolean {
    val iban = normalizeIranianIban(raw)
    if (iban.length != 26 || !iban.startsWith("IR") || !iban.substring(2).all(Char::isDigit)) return false
    // ISO 13616 checksum: move the first four characters to the end and calculate mod 97.
    val rearranged = iban.drop(4) + iban.take(4)
    var remainder = 0
    for (ch in rearranged) {
        val expanded = if (ch.isLetter()) (ch.code - 'A'.code + 10).toString() else ch.toString()
        for (digit in expanded) remainder = (remainder * 10 + digit.digitToInt()) % 97
    }
    return remainder == 1
}

private fun parseCardOcrText(rawText: String): CardOcrFields {
    val text = normalizeOcrDigits(rawText)
    val panPattern = Regex("(?<!\\d)(?:\\d[\\s-]*){15}\\d(?!\\d)")
    val panCandidates = LinkedHashSet<String>()
    panPattern.findAll(text).forEach { match ->
        match.value.filter(Char::isDigit).takeIf { it.length == 16 }?.let(panCandidates::add)
    }
    // OCR frequently splits a printed PAN into four separate 4-digit rows/blocks.
    // Join up to four neighbouring numeric lines before validating candidates.
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    for (line in lines) {
        val digits = line.filter(Char::isDigit)
        if (digits.length in 16..20) {
            for (start in 0..(digits.length - 16)) panCandidates.add(digits.substring(start, start + 16))
        }
    }
    for (windowSize in 2..4) {
        if (lines.size >= windowSize) {
            for (start in 0..(lines.size - windowSize)) {
                val joined = lines.subList(start, start + windowSize).joinToString("") { line ->
                    line.filter(Char::isDigit)
                }
                if (joined.length in 16..20) {
                    for (offset in 0..(joined.length - 16)) {
                        panCandidates.add(joined.substring(offset, offset + 16))
                    }
                }
            }
        }
    }
    // Prefer a checksum-valid PAN. If OCR misreads one embossed digit, allow a
    // 16-digit candidate only when its BIN matches a known Iranian bank prefix;
    // this keeps the form useful without accepting arbitrary document numbers.
    val pan = panCandidates.firstOrNull(::isValidCardNumber)
        ?: panCandidates.firstOrNull { it.length == 16 && detectIranBank(it) != null }
        ?: ""

    // Iranian cards commonly print the Solar Hijri expiry as YYYY/MM (for example 1406/03),
    // while some cards use MM/YY. Accept both layouts without swapping their digits.
    val expiry = Regex("(?<!\\d)(?:(?:13|14)\\d{2}\\s*[/.-]\\s*(?:0?[1-9]|1[0-2])|(?:0[1-9]|1[0-2])\\s*[/.-]\\s*\\d{2,4})(?!\\d)")
        .find(text)?.value?.replace(Regex("\\s+"), "").orEmpty()

    // OCR may insert spaces between IBAN digits or confuse a few similar glyphs.
    // Only accept a full 26-character Iranian IBAN after its ISO checksum passes.
    val ibanPattern = Regex("(?i)(?:IR|1R|LR)[\\s-]*(?:[0-9OQILSB|][\\s-]*){24}")
    val iban = ibanPattern.findAll(text)
        .map { normalizeIranianIban(it.value) }
        .firstOrNull { isValidIranianIban(it) }
        .orEmpty()

    val cvvPatterns = listOf(
        Regex("(?i)C\\s*V\\s*V\\s*2?\\s*[:：#-]?\\s*([0-9](?:\\s*[0-9]){2,3})"),
        Regex("(?i)C\\s*V\\s*C\\s*[:：#-]?\\s*([0-9](?:\\s*[0-9]){2,3})"),
        Regex("(?i)(?:کد\\s*امنیتی|رمز\\s*کارت)\\s*[:：#-]?\\s*([0-9](?:\\s*[0-9]){2,3})")
    )
    val cvv = cvvPatterns.firstNotNullOfOrNull { it.find(text)?.groupValues?.getOrNull(1)?.filter(Char::isDigit) }.orEmpty()

    // Holder names are normally printed as a separate uppercase Latin line on cards.
    // Support both an inline label and a name immediately following a holder/name label.
    val holderLabel = Regex("(?i)(?:CARD\\s*HOLDER|CARDHOLDER|ACCOUNT\\s*HOLDER|CARD\\s*OWNER|HOLDER|NAME|صاحب\\s*حساب|نام\\s*(?:صاحب|دارنده)(?:\\s*(?:حساب|کارت))?)")
    val inlineHolder = Regex("(?im)(?:CARD\\s*HOLDER|CARDHOLDER|ACCOUNT\\s*HOLDER|CARD\\s*OWNER|HOLDER|NAME|نام\\s*(?:صاحب|دارنده)(?:\\s*(?:حساب|کارت))?|صاحب\\s*حساب)\\s*[:：#-]\\s*([\\p{L} .'-]{4,48})")
        .find(text)?.groupValues?.getOrNull(1)?.trim().orEmpty()
    val labelLineIndex = lines.indexOfFirst { holderLabel.containsMatchIn(it) }
    val nextLineHolder = if (labelLineIndex >= 0) lines.getOrNull(labelLineIndex + 1).orEmpty() else ""
    val rejectedHolderWords = setOf(
        "CARD", "HOLDER", "NAME", "DEBIT", "CREDIT", "BANK", "VALID", "THRU",
        "VISA", "MASTER", "ACCOUNT", "PAYMENT", "SERVICE", "INTERNATIONAL",
        "بانک", "کارت", "حساب", "اعتباری", "صادرات", "سرمایه", "ملی", "ملت"
    )
    // Persian and Latin multi-word holder names are accepted; bank labels and
    // isolated OCR fragments are rejected to avoid storing a bank name as a person.
    val holderCandidates = listOf(inlineHolder, nextLineHolder) + lines
    val holder = holderCandidates.firstOrNull { candidate ->
        val cleaned = candidate.replace(Regex("[^\\p{L} .'-]"), " ").trim()
        val words = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        words.size in 2..4 &&
            words.none { it.uppercase(Locale.ROOT) in rejectedHolderWords } &&
            words.all { word -> word.length >= 2 && word.any(Char::isLetter) } &&
            cleaned.length in 4..48
    }?.trim().orEmpty()
    return CardOcrFields(pan, expiry, cvv, iban, holder)
}

private val tesseractLock = Any()

/** Offline Persian OCR with multi-pass image enhancement for handwritten notes. */
private fun recognizePersianText(context: Context, bitmap: Bitmap): String = synchronized(tesseractLock) {
    val root = File(context.filesDir, "persian_ocr")
    val tessdata = File(root, "tessdata")
    val model = File(tessdata, "fas.traineddata")
    if (!model.exists()) {
        if (!tessdata.exists() && !tessdata.mkdirs()) return@synchronized ""
        try {
            context.assets.open("tessdata/fas.traineddata").use { input ->
                model.outputStream().use { output -> input.copyTo(output) }
            }
        } catch (_: Exception) { return@synchronized "" }
    }
    val api = TessBaseAPI()
    val variants = ArrayList<Bitmap>()
    try {
        // Keep the original as a fallback, then create enlarged grayscale and
        // locally-contrasted variants. Handwritten ink often disappears with
        // a single global threshold, so use adaptive threshold as a separate pass.
        variants.add(bitmap)
        val src = Mat()
        val gray = Mat()
        val enlarged = Mat()
        val contrasted = Mat()
        val adaptive = Mat()
        try {
            Utils.bitmapToMat(bitmap, src)
            Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGBA2GRAY)
            val scale = if (gray.cols() < 1800) 1.7 else 1.25
            Imgproc.resize(gray, enlarged, Size(gray.cols() * scale, gray.rows() * scale), 0.0, 0.0, Imgproc.INTER_CUBIC)
            val clahe = org.opencv.imgproc.CLAHE(2.2, Size(8.0, 8.0))
            clahe.apply(enlarged, contrasted)
            val contrastBitmap = Bitmap.createBitmap(contrasted.cols(), contrasted.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(contrasted, contrastBitmap)
            variants.add(contrastBitmap)
            Imgproc.adaptiveThreshold(contrasted, adaptive, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY, 31, 11.0)
            val adaptiveBitmap = Bitmap.createBitmap(adaptive.cols(), adaptive.rows(), Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(adaptive, adaptiveBitmap)
            variants.add(adaptiveBitmap)
        } catch (_: Exception) {
            // OpenCV is an enhancement only; OCR must still run on the original.
        } finally {
            src.release(); gray.release(); enlarged.release(); contrasted.release(); adaptive.release()
        }
        if (!api.init(root.absolutePath, "fas")) return@synchronized ""
        api.setVariable("preserve_interword_spaces", "1")
        api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
        var best = ""
        var bestScore = -1
        for (candidate in variants) {
            try {
                api.setImage(candidate)
                val text = api.getUTF8Text().orEmpty().trim()
                val persianCount = text.count { it in '\u0600'..'\u06FF' }
                val score = persianCount * 4 + text.count { it.isLetterOrDigit() } + text.length / 20
                if (score > bestScore) { bestScore = score; best = text }
            } catch (_: Exception) { }
        }
        best
    } catch (_: Exception) {
        ""
    } finally {
        variants.drop(1).forEach { try { it.recycle() } catch (_: Exception) { } }
        try { api.end() } catch (_: Exception) { }
    }
}


/** Run the bundled Latin ML Kit recognizer as a cancellable coroutine. */
private suspend fun recognizeLatinText(recognizer: TextRecognizer, bitmap: Bitmap): String =
    suspendCancellableCoroutine { continuation ->
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result ->
                if (continuation.isActive) continuation.resume(result.text)
            }
            .addOnFailureListener {
                if (continuation.isActive) continuation.resume("")
            }
    }

private fun extractBackCvvCandidate(raw: String): String {
    val normalized = normalizeOcrDigits(raw)
    // Prefer a labelled value (CVV2/CVC) even when OCR leaves it on the same line
    // as the signature label or inserts spaces between the Latin characters.
    val labelled = Regex("(?i)C\\s*V\\s*V\\s*2?[^0-9]{0,12}([0-9](?:\\s*[0-9]){2,3})|C\\s*V\\s*C[^0-9]{0,12}([0-9](?:\\s*[0-9]){2,3})|(?:کد\\s*امنیتی|رمز\\s*کارت)[^0-9]{0,12}([0-9](?:\\s*[0-9]){2,3})")
        .find(normalized)
    if (labelled != null) return labelled.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.filter(Char::isDigit).orEmpty()
    val candidates = normalized.lines().map { it.trim() }
        .filter { it.matches(Regex("[0-9]{3,4}")) }.distinct()
    return candidates.singleOrNull().orEmpty()
}

private fun isValidCardNumber(number: String): Boolean {
    if (number.length != 16 || !number.all(Char::isDigit)) return false
    val sum = number.reversed().mapIndexed { index, ch ->
        var n = ch.digitToInt()
        if (index % 2 == 1) { n *= 2; if (n > 9) n -= 9 }
        n
    }.sum()
    return sum % 10 == 0
}

private enum class VaultTab(val title: String) {
    HOME("خانه"), BANKS("بانک‌ها"), APPS("برنامه‌ها"), NOTES("یادداشت امن"), HISTORY("سوابق رمزها"), REPORTS("گزارش‌ها")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultApp(activity: MainActivity) {
    val licenseManager = remember { LicenseManager(activity) }
    var licensed by remember { mutableStateOf(licenseManager.isLicensed()) }
    if (!licensed) {
        LicenseActivationScreen(licenseManager) { licensed = licenseManager.isLicensed() }
        return
    }
    VaultMainApp(activity)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultMainApp(activity: MainActivity) {
    val licenseOwner = remember { LicenseManager(activity).customerInfo() }
    val store = remember { VaultStore(activity) }
    var hasMaster by remember { mutableStateOf(store.hasMaster()) }
    var unlocked by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf(emptyList<VaultEntry>()) }
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<VaultEntry?>(null) }
    var tab by remember { mutableStateOf(VaultTab.HOME) }
    var revealed by remember { mutableStateOf(setOf<String>()) }
    var showAbout by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var currentMasterInput by remember { mutableStateOf("") }
    var newMasterInput by remember { mutableStateOf("") }
    var confirmMasterInput by remember { mutableStateOf("") }
    var changePasswordMessage by remember { mutableStateOf("") }
    val context = LocalContext.current
    var latestCardPhoto by remember { mutableStateOf<String?>(null) }
    var cameraErrorMessage by remember { mutableStateOf("") }
    var showBackupDialog by remember { mutableStateOf(false) }
    var sessionBackupPassword by remember { mutableStateOf("") }
    var backupMessage by remember { mutableStateOf("") }
    var pendingBackup by remember { mutableStateOf<ByteArray?>(null) }
    var pendingReport by remember { mutableStateOf<ByteArray?>(null) }
    DisposableEffect(activity) {
        activity.documentResultCallback = { requestCode: Int, uri: Uri? ->
            try {
                if (uri != null && requestCode == 1301) {
                    val bytes = pendingBackup ?: throw IllegalStateException("نسخه پشتیبان آماده نیست.")
                    val output = activity.contentResolver.openOutputStream(uri)
                        ?: throw IllegalStateException("ذخیره فایل انجام نشد.")
                    output.use { stream ->
                        stream.write(bytes)
                        stream.flush()
                    }
                    backupMessage = "انجام شد؛ فایل پشتیبان رمزگذاری‌شده با موفقیت ذخیره شد."
                    Toast.makeText(activity, backupMessage, Toast.LENGTH_LONG).show()
                } else if (uri != null && (requestCode == 1303 || requestCode == 1304)) {
                    val bytes = pendingReport ?: throw IllegalStateException("گزارش آماده نیست.")
                    activity.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(bytes)
                        stream.flush()
                    } ?: throw IllegalStateException("ذخیره گزارش انجام نشد.")
                    val format = if (requestCode == 1303) "HTML" else "Excel"
                    Toast.makeText(activity, "گزارش $format با موفقیت ذخیره شد.", Toast.LENGTH_LONG).show()
                } else if ((requestCode == 1303 || requestCode == 1304) && uri == null) {
                    Toast.makeText(activity, "ذخیره گزارش لغو شد.", Toast.LENGTH_SHORT).show()
                } else if (requestCode == 1301 && uri == null) {
                    backupMessage = "ذخیره فایل لغو شد؛ فایل پشتیبان در گوشی ذخیره نشد."
                    Toast.makeText(activity, backupMessage, Toast.LENGTH_LONG).show()
                } else if (uri != null && requestCode == 1302) {
                    val bytes = activity.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("خواندن فایل ممکن نشد.")
                    if (sessionBackupPassword.isBlank()) {
                        throw IllegalStateException("ابتدا یک‌بار با رمز اصلی برنامه وارد شوید.")
                    }
                    val restored = store.restorePortableBackup(bytes, sessionBackupPassword)
                    store.save(restored)
                    entries = restored
                    try { store.writeAutomaticBackup(restored, sessionBackupPassword) } catch (_: Exception) { }
                    backupMessage = "انجام شد؛ بازیابی ${restored.size} مورد با موفقیت انجام شد."
                    Toast.makeText(activity, backupMessage, Toast.LENGTH_LONG).show()
                    showBackupDialog = false
                } else if (requestCode == 1302 && uri == null) {
                    backupMessage = "بازیابی لغو شد."
                    Toast.makeText(activity, backupMessage, Toast.LENGTH_SHORT).show()
                    showBackupDialog = false
                }
            } catch (e: Exception) {
                backupMessage = "عملیات ناموفق بود: ${e.localizedMessage ?: "رمز اصلی نادرست یا فایل نامعتبر"}"
                Toast.makeText(activity, backupMessage, Toast.LENGTH_LONG).show()
            } finally {
                pendingBackup = null
                pendingReport = null
            }
        }
        onDispose {
            activity.documentResultCallback = null
        }
    }
    val authenticateBackup: (String, () -> Unit) -> Unit = { promptTitle, onAuthenticated ->
        val biometricManager = BiometricManager.from(activity)
        if (biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) {
            backupMessage = "برای این عملیات ابتدا اثر انگشت را در تنظیمات گوشی فعال کنید."
        } else {
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        super.onAuthenticationSucceeded(result)
                        onAuthenticated()
                    }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        super.onAuthenticationError(errorCode, errString)
                        backupMessage = "تأیید اثر انگشت لغو شد: $errString"
                    }
                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        backupMessage = "اثر انگشت شناسایی نشد؛ دوباره تلاش کنید."
                    }
                })
            prompt.authenticate(BiometricPrompt.PromptInfo.Builder()
                .setTitle(promptTitle)
                .setSubtitle("برای ادامه، هویت خود را با اثر انگشت تأیید کنید")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText("انصراف")
                .build())
        }
    }
    if (!unlocked) {
        Box(Modifier.fillMaxSize().background(Navy).padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Surface(shape = RoundedCornerShape(28.dp), color = Panel, modifier = Modifier.size(104.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Shield, null, tint = Gold, modifier = Modifier.size(66.dp))
                    }
                }
                Text("گاوصندوق رمز من", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Cream)
                Text("امنیت اطلاعات محرمانه شما", color = Muted)
                Spacer(Modifier.height(8.dp))
                Text(if (hasMaster) "برای ورود، رمز اصلی را وارد کنید" else "برای شروع، رمز اصلی خود را بسازید", color = Cream)
                OutlinedTextField(password, { password = it }, label = { Text("رمز اصلی") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    if (password.length < 6) message = "رمز اصلی باید حداقل ۶ کاراکتر باشد."
                    else if (!hasMaster) {
                        if (store.setMaster(password)) {
                            hasMaster = true; unlocked = true; entries = store.load()
                            sessionBackupPassword = password
                            store.saveAutoBackupPassword(password)
                            try { store.writeAutomaticBackup(entries, sessionBackupPassword) } catch (_: Exception) { }
                            password = ""
                        }
                        else message = "ساخت گاوصندوق ناموفق بود."
                    } else if (store.verify(password)) {
                        try {
                            entries = store.load(); unlocked = true
                            sessionBackupPassword = password
                            store.saveAutoBackupPassword(password)
                            try { store.writeAutomaticBackup(entries, sessionBackupPassword) } catch (_: Exception) { }
                            password = ""; message = ""
                        }
                        catch (_: Exception) { message = "خواندن اطلاعات ممکن نشد." }
                    } else message = "رمز اصلی نادرست است."
                }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Navy)) {
                    Text(if (hasMaster) "ورود امن" else "ساخت گاوصندوق", fontWeight = FontWeight.Bold)
                }
                if (hasMaster && BiometricManager.from(activity).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS) {
                    OutlinedButton(onClick = {
                        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
                            object : BiometricPrompt.AuthenticationCallback() {
                                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                    super.onAuthenticationSucceeded(result)
                                    try {
                                        entries = store.load()
                                        sessionBackupPassword = store.getAutoBackupPassword().orEmpty()
                                        if (sessionBackupPassword.isNotBlank()) {
                                            try { store.writeAutomaticBackup(entries, sessionBackupPassword) } catch (_: Exception) { }
                                        }
                                        unlocked = true; message = ""
                                    } catch (_: Exception) { message = "بازکردن گاوصندوق ناموفق بود." }
                                }
                            })
                        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("ورود به گاوصندوق")
                            .setSubtitle("با اثر انگشت هویت خود را تأیید کنید")
                            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK)
                            .setNegativeButtonText("انصراف").build())
                    }, modifier = Modifier.fillMaxWidth()) { Text("ورود با اثر انگشت") }
                }
                if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
                Text("اطلاعات به‌صورت رمزگذاری‌شده روی همین دستگاه نگهداری می‌شود.", color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
    } else {
        Scaffold(containerColor = Navy, topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(shape = RoundedCornerShape(12.dp), color = Gold.copy(alpha = 0.13f)) {
                            Icon(Icons.Filled.Shield, null, tint = Gold, modifier = Modifier.padding(8.dp).size(25.dp))
                        }
                        Column {
                            Text("گاوصندوق رمز من", fontWeight = FontWeight.Bold, color = Cream)
                            Text("مرکز مدیریت اطلاعات محرمانه", style = MaterialTheme.typography.labelSmall, color = Muted)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showChangePasswordDialog = true; currentMasterInput = ""; newMasterInput = ""; confirmMasterInput = ""; changePasswordMessage = "" }) {
                        Icon(Icons.Filled.Key, "تغییر رمز ورود", tint = Gold)
                    }
                    IconButton(onClick = { showAbout = true }) { Icon(Icons.Filled.Info, "درباره ما", tint = Gold) }
                    IconButton(onClick = { unlocked = false; entries = emptyList(); revealed = emptySet(); sessionBackupPassword = "" }) { Icon(Icons.Filled.Lock, "قفل برنامه", tint = Gold) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Navy)
            )
        }, bottomBar = {
            NavigationBar(containerColor = Color(0xFF111318), contentColor = Gold, tonalElevation = 8.dp) {
                val tabs = listOf(VaultTab.HOME, VaultTab.BANKS, VaultTab.APPS, VaultTab.NOTES, VaultTab.HISTORY, VaultTab.REPORTS)
                val icons = listOf(Icons.Filled.Dashboard, Icons.Filled.AccountBalance, Icons.Filled.Apps, Icons.Filled.Notes, Icons.Filled.History, Icons.Filled.Assessment)
                tabs.forEachIndexed { index, item ->
                    NavigationBarItem(selected = tab == item, onClick = { tab = item },
                        icon = { Icon(icons[index], contentDescription = item.title) },
                        label = { Text(item.title, style = MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Gold, selectedTextColor = Gold,
                            indicatorColor = Color(0xFF3A3020), unselectedIconColor = Muted, unselectedTextColor = Muted))
                }
            }
        }, floatingActionButton = {
            if (tab == VaultTab.HOME || tab == VaultTab.BANKS || tab == VaultTab.APPS || tab == VaultTab.NOTES) {
                FloatingActionButton(onClick = { editing = null; showAdd = true }, containerColor = Gold, contentColor = Navy) {
                    Icon(Icons.Filled.Add, "افزودن رمز")
                }
            }
        }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).imePadding()
                    .then(if (tab == VaultTab.HOME || tab == VaultTab.REPORTS) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            ) {
                when (tab) {
                    VaultTab.HOME -> {
                        Spacer(Modifier.height(10.dp))
                        if (licenseOwner.first.isNotBlank() || licenseOwner.second.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Panel,
                                border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Badge, contentDescription = null, tint = Gold)
                                        Spacer(Modifier.width(8.dp))
                                        Text("اطلاعات مالک مجوز", color = Gold, fontWeight = FontWeight.Bold)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Person, contentDescription = null, tint = Muted)
                                        Spacer(Modifier.width(8.dp))
                                        Text("نام: ${licenseOwner.first.ifBlank { "ثبت نشده" }}", color = Cream)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.Phone, contentDescription = null, tint = Muted)
                                        Spacer(Modifier.width(8.dp))
                                        Text("تلفن: ${licenseOwner.second.ifBlank { "در فعال‌سازی قبلی ثبت نشده" }}", color = Cream)
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        Surface(shape = RoundedCornerShape(24.dp), color = Panel, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(20.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.VerifiedUser, null, tint = Gold, modifier = Modifier.size(32.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column { Text("خوش آمدید", color = Muted); Text("امنیت در یک نگاه", color = Cream, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
                                }
                                Spacer(Modifier.height(18.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Metric("کل موارد", entries.size.toString())
                                    Metric("بانک‌ها", entries.count { it.category == "بانک و کارت بانکی" }.toString())
                                    Metric("برنامه‌ها", entries.count { it.category != "بانک و کارت بانکی" }.toString())
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("دسترسی سریع", color = Cream, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            QuickTile("بانک‌ها", Icons.Filled.AccountBalance, Modifier.weight(1f)) { tab = VaultTab.BANKS }
                            QuickTile("برنامه‌ها", Icons.Filled.Apps, Modifier.weight(1f)) { tab = VaultTab.APPS }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            QuickTile("یادداشت امن", Icons.Filled.Notes, Modifier.weight(1f)) { tab = VaultTab.NOTES }
                            QuickTile("سوابق رمز", Icons.Filled.History, Modifier.weight(1f)) { tab = VaultTab.HISTORY }
                        }
                        Spacer(Modifier.height(18.dp))
                        SectionTitle("آخرین اطلاعات")
                        val recent = entries.sortedByDescending { it.updatedAt }.take(3)
                        if (recent.isEmpty()) EmptyState("هنوز اطلاعاتی ثبت نشده است.")
                        else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            recent.forEach { entry ->
                                EntryCard(entry, revealed.contains(entry.title), { revealed = if (revealed.contains(entry.title)) revealed - entry.title else revealed + entry.title }, { editing = entry; showAdd = true }, { entries = entries - entry; store.save(entries); if (sessionBackupPassword.isNotBlank()) { try { store.writeAutomaticBackup(entries, sessionBackupPassword) } catch (_: Exception) { backupMessage = "ذخیره اطلاعات انجام شد، اما تهیه پشتیبان خودکار ناموفق بود." } } })
                            }
                        }
                        Spacer(Modifier.height(88.dp))
                    }
                    VaultTab.BANKS -> EntryList("حساب‌ها و کارت‌های بانکی", entries.filter { it.category == "بانک و کارت بانکی" }, revealed, { key -> revealed = if (key in revealed) revealed - key else revealed + key }, { editing = it; showAdd = true }, { entry -> entries = entries - entry; store.save(entries); if (sessionBackupPassword.isNotBlank()) { try { store.writeAutomaticBackup(entries, sessionBackupPassword) } catch (_: Exception) { backupMessage = "ذخیره اطلاعات انجام شد، اما تهیه پشتیبان خودکار ناموفق بود." } } })
                    VaultTab.APPS -> EntryList("برنامه‌ها، ایمیل و سایر", entries.filter { it.category != "بانک و کارت بانکی" && it.category != "یادداشت امن" }, revealed, { key -> revealed = if (key in revealed) revealed - key else revealed + key }, { editing = it; showAdd = true }, { entry -> entries = entries - entry; store.save(entries); if (sessionBackupPassword.isNotBlank()) { try { store.writeAutomaticBackup(entries, sessionBackupPassword) } catch (_: Exception) { backupMessage = "ذخیره اطلاعات انجام شد، اما تهیه پشتیبان خودکار ناموفق بود." } } })
                    VaultTab.NOTES -> EntryList("یادداشت‌های امن", entries.filter { it.category == "یادداشت امن" }, revealed, { key -> revealed = if (key in revealed) revealed - key else revealed + key }, { editing = it; showAdd = true }, { entry -> entries = entries - entry; store.save(entries); if (sessionBackupPassword.isNotBlank()) { try { store.writeAutomaticBackup(entries, sessionBackupPassword) } catch (_: Exception) { backupMessage = "ذخیره اطلاعات انجام شد، اما تهیه پشتیبان خودکار ناموفق بود." } } })
                     VaultTab.HISTORY -> {
                        Spacer(Modifier.height(16.dp)); SectionTitle("سوابق تغییر رمزها")
                        val historyItems = entries.filter { it.history.isNotEmpty() }.sortedByDescending { it.updatedAt }
                        if (historyItems.isEmpty()) EmptyState("هنوز سابقه تغییر رمزی ثبت نشده است. با ویرایش رمزها، نسخه قبلی در این بخش نگهداری می‌شود.")
                        else LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(historyItems) { e ->
                                VaultCard {
                                    Text(e.title, color = Cream, fontWeight = FontWeight.Bold)
                                    Text(e.category, color = Gold, style = MaterialTheme.typography.labelMedium)
                                    Text("تعداد نسخه‌های قبلی: ${e.history.size}", color = Muted)
                                    e.history.forEachIndexed { i, old -> Text("نسخه ${i + 1}: ••••••••", color = Muted, style = MaterialTheme.typography.bodySmall) }
                                }
                            }
                        }
                    }
                    VaultTab.REPORTS -> {
                        Spacer(Modifier.height(16.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            VaultCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFF26354B), modifier = Modifier.size(48.dp)) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(Icons.Filled.Assessment, null, tint = Gold, modifier = Modifier.size(27.dp))
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("مرکز گزارش‌های گاوصندوق", color = Cream, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        Text("نمای کلی اطلاعات و خروجی امن", color = Muted, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                    Metric("کل موارد", entries.size.toString())
                                    Metric("بانکی", entries.count { it.category == "بانک و کارت بانکی" }.toString())
                                    Metric("دیجیتال", entries.count { it.category != "بانک و کارت بانکی" }.toString())
                                }
                                Divider(color = Color(0xFF34445B))
                                ReportRow("ایمیل‌ها", entries.count { it.category == "ایمیل" }.toString())
                                ReportRow("دارای سابقه رمز", entries.count { it.history.isNotEmpty() }.toString())
                                ReportRow("آخرین بروزرسانی", if (entries.isEmpty()) "—" else date(entries.maxOf { it.updatedAt }))
                            }

                            VaultCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.FileDownload, null, tint = Gold, modifier = Modifier.size(26.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text("خروجی گرفتن از اطلاعات", color = Cream, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                        Text("فرمت دلخواه را انتخاب کنید", color = Muted, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Surface(color = Color(0xFF302A1D), shape = RoundedCornerShape(12.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Top) {
                                        Icon(Icons.Filled.WarningAmber, null, tint = Gold)
                                        Spacer(Modifier.width(8.dp))
                                        Text("گزارش شامل رمزها و اطلاعات محرمانه است و بدون رمزگذاری ذخیره می‌شود. فقط در محل امن نگهداری کنید.", color = Cream, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Button(onClick = {
                                    authenticateBackup("تأیید اثر انگشت برای خروجی HTML") {
                                        try {
                                            pendingReport = buildProtectedHtmlReport(entries, sessionBackupPassword)
                                            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                                addCategory(Intent.CATEGORY_OPENABLE)
                                                type = "text/html"
                                                putExtra(Intent.EXTRA_TITLE, "GhasoorRamz-Report.html")
                                            }
                                            activity.startActivityForResult(intent, 1303)
                                        } catch (e: Exception) {
                                            pendingReport = null
                                            Toast.makeText(activity, "ساخت گزارش ناموفق بود: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Navy)) {
                                    Icon(Icons.Filled.Language, null); Spacer(Modifier.width(8.dp)); Text("دریافت گزارش حرفه‌ای HTML")
                                }
                                OutlinedButton(onClick = {
                                    authenticateBackup("تأیید اثر انگشت برای خروجی Excel") {
                                        try {
                                            pendingReport = buildExcelReport(entries, sessionBackupPassword)
                                            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                                addCategory(Intent.CATEGORY_OPENABLE)
                                                type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                                                putExtra(Intent.EXTRA_TITLE, "GhasoorRamz-Report.xlsx")
                                            }
                                            activity.startActivityForResult(intent, 1304)
                                        } catch (e: Exception) {
                                            pendingReport = null
                                            Toast.makeText(activity, "ساخت گزارش ناموفق بود: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Filled.TableChart, null); Spacer(Modifier.width(8.dp)); Text("دریافت فایل Excel")
                                }
                            }

                            VaultCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Security, null, tint = Gold)
                                    Spacer(Modifier.width(10.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("پشتیبان‌گیری و بازیابی", color = Cream, fontWeight = FontWeight.Bold)
                                        Text("نسخه رمزگذاری‌شده اطلاعات خود را مدیریت کنید", color = Muted, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                OutlinedButton(onClick = { showBackupDialog = true }, modifier = Modifier.fillMaxWidth()) {
                                    Icon(Icons.Filled.Backup, null); Spacer(Modifier.width(8.dp)); Text("باز کردن بخش پشتیبان‌گیری")
                                }
                            }
                            Text("گزارش شامل عنوان، دسته‌بندی، شناسه، رمز، یادداشت و سوابق رمز است. عکس کارت‌ها در فایل گزارش قرار نمی‌گیرد.", color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    if (showChangePasswordDialog) {
        AlertDialog(
            onDismissRequest = {
                showChangePasswordDialog = false
                currentMasterInput = ""; newMasterInput = ""; confirmMasterInput = ""; changePasswordMessage = ""
            },
            title = { Text("تغییر رمز ورود") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("برای تغییر رمز، ابتدا رمز فعلی را تأیید کنید. اطلاعات ذخیره‌شده و اثر انگشت شما حفظ می‌شوند.", color = Muted)
                    OutlinedTextField(currentMasterInput, { currentMasterInput = it }, label = { Text("رمز فعلی") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(newMasterInput, { newMasterInput = it }, label = { Text("رمز جدید (حداقل ۶ کاراکتر)") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(confirmMasterInput, { confirmMasterInput = it }, label = { Text("تکرار رمز جدید") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (changePasswordMessage.isNotBlank()) {
                        Text(changePasswordMessage, color = if (changePasswordMessage.contains("موفق")) Gold else MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    changePasswordMessage = when {
                        !store.verify(currentMasterInput) -> "رمز فعلی صحیح نیست."
                        newMasterInput.length < 6 -> "رمز جدید باید حداقل ۶ کاراکتر باشد."
                        newMasterInput != confirmMasterInput -> "تکرار رمز جدید مطابقت ندارد."
                        newMasterInput == currentMasterInput -> "رمز جدید باید با رمز فعلی متفاوت باشد."
                        else -> {
                            if (store.changeMaster(newMasterInput)) {
                                sessionBackupPassword = newMasterInput
                                store.saveAutoBackupPassword(newMasterInput)
                                val backupSaved = try {
                                    store.writeAutomaticBackup(entries, newMasterInput)
                                    true
                                } catch (_: Exception) { false }
                                showChangePasswordDialog = false
                                Toast.makeText(activity,
                                    if (backupSaved) "رمز ورود با موفقیت تغییر کرد." else "رمز تغییر کرد؛ تهیه پشتیبان خودکار ناموفق بود.",
                                    Toast.LENGTH_LONG).show()
                                "تغییر رمز با موفقیت انجام شد."
                            } else "تغییر رمز انجام نشد؛ دوباره تلاش کنید."
                        }
                    }
                }) { Text("ثبت رمز جدید") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showChangePasswordDialog = false
                    currentMasterInput = ""; newMasterInput = ""; confirmMasterInput = ""; changePasswordMessage = ""
                }) { Text("انصراف") }
            }
        )
    }

    if (showBackupDialog) {
        AlertDialog(
            onDismissRequest = { showBackupDialog = false; backupMessage = "" },
            title = { Text("پشتیبان‌گیری و بازیابی امن") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "برای هر عملیات فقط اثر انگشت تأیید می‌شود. فایل پشتیبان با رمز اصلی برنامه رمزگذاری می‌شود و نیازی به رمز جداگانه ندارد.",
                        color = Muted
                    )
                    if (backupMessage.isNotBlank()) {
                        Text(
                            backupMessage,
                            color = if (backupMessage.contains("موفق") || backupMessage.contains("انجام شد")) Gold else MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Column {
                    TextButton(onClick = {
                        if (sessionBackupPassword.isBlank()) {
                            backupMessage = "برای استفاده از بکاپ، ابتدا با رمز اصلی برنامه وارد شوید."
                        } else {
                            authenticateBackup("تأیید اثر انگشت برای پشتیبان‌گیری") {
                                try {
                                    store.writeAutomaticBackup(entries, sessionBackupPassword)
                                    backupMessage = "پشتیبان‌گیری با موفقیت انجام شد."
                                    Toast.makeText(activity, backupMessage, Toast.LENGTH_LONG).show()
                                    showBackupDialog = false
                                } catch (e: Exception) {
                                    backupMessage = "پشتیبان‌گیری ناموفق بود: ${e.localizedMessage ?: "خطای نامشخص"}"
                                }
                            }
                        }
                    }) { Text("تهیه پشتیبان با اثر انگشت") }
                    TextButton(onClick = {
                        if (sessionBackupPassword.isBlank()) {
                            backupMessage = "برای بازیابی، ابتدا با رمز اصلی برنامه وارد شوید."
                        } else {
                            authenticateBackup("تأیید اثر انگشت برای بازیابی") {
                                try {
                                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                        addCategory(Intent.CATEGORY_OPENABLE)
                                        type = "application/octet-stream"
                                    }
                                    activity.startActivityForResult(intent, 1302)
                                } catch (e: Exception) {
                                    backupMessage = "بازکردن فایل پشتیبان ناموفق بود: ${e.localizedMessage}"
                                }
                            }
                        }
                    }) { Text("بازیابی با اثر انگشت") }
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false; backupMessage = "" }) { Text("بستن") }
            }
        )
    }

    if (showAbout) {
        AlertDialog(onDismissRequest = { showAbout = false },
            title = { Text("درباره ما") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("گاوصندوق رمز من", color = Gold, fontWeight = FontWeight.Bold)
                Text("برنامه‌نویس: kasra yarahmadi")
                Text("ایمیل: torangrayaneh@gmail.com", color = Cream)
                Text("نسخه ۲.۱ — اسکن دقیق‌تر کارت، جستجو و کپی سریع", color = Muted)
                Text("اطلاعات گاوصندوق روی دستگاه و به‌صورت رمزگذاری‌شده نگهداری می‌شود. برای یافتن سایت و لوگوی سرویس‌ها، فقط نام سرویس یا دامنه عمومی درخواست می‌شود؛ رمزها و اطلاعات حساب ارسال نمی‌شوند.", color = Muted, style = MaterialTheme.typography.bodySmall)
            } },
            confirmButton = { TextButton(onClick = { showAbout = false }) { Text("بستن") } })
    }

    if (showAdd) {
        var title by remember { mutableStateOf(editing?.title ?: "") }
        val serviceContext = LocalContext.current
        var discoveredServices by remember { mutableStateOf(loadDiscoveredServices(serviceContext)) }
        val serviceScope = rememberCoroutineScope()
        var isDiscoveringService by remember { mutableStateOf(false) }
        val commonServices = listOf("Instagram", "Gmail", "Yahoo", "Outlook / Hotmail", "Telegram", "WhatsApp", "YouTube", "Facebook", "X (Twitter)", "Netflix", "Microsoft", "Apple iCloud", "GitHub", "LinkedIn", "TikTok", "Discord", "سایر موارد")
        var selectedService by remember {
            mutableStateOf(
                editing?.title?.takeIf { it in commonServices } ?: if (editing == null) "انتخاب سرویس" else "سایر موارد"
            )
        }
        var serviceExpanded by remember { mutableStateOf(false) }
        var passwordVisible by remember { mutableStateOf(false) }
        var category by remember { mutableStateOf(editing?.category ?: when (tab) { VaultTab.BANKS -> "بانک و کارت بانکی"; VaultTab.NOTES -> "یادداشت امن"; else -> "اپلیکیشن و شبکه اجتماعی" }) }
        var username by remember { mutableStateOf(editing?.username ?: "") }
        var secret by remember { mutableStateOf(editing?.secret ?: "") }
        var note by remember { mutableStateOf(editing?.note ?: "") }
        var noteAttachments by remember { mutableStateOf(editing?.attachments ?: emptyList()) }
        var isHandwritingOcrRunning by remember { mutableStateOf(false) }
        val noteOcrScope = rememberCoroutineScope()
        var website by remember { mutableStateOf(editing?.website ?: "") }
        var cardPhoto by remember { mutableStateOf(editing?.cardPhoto ?: "") }
        var cardBackPhoto by remember { mutableStateOf(editing?.cardBackPhoto ?: "") }
        var scanningBackSide by remember { mutableStateOf(false) }
        fun addNoteAttachment(uri: Uri) {
            try {
                val name = activity.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null } ?: "پیوست"
                val mime = activity.contentResolver.getType(uri) ?: "application/octet-stream"
                val bytes = activity.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("خواندن فایل ممکن نشد.")
                require(bytes.isNotEmpty()) { "فایل خالی است." }
                require(bytes.size <= 16 * 1024 * 1024) { "حجم هر پیوست در این نسخه حداکثر ۱۶ مگابایت است." }
                noteAttachments = noteAttachments + VaultAttachment(name, mime, Base64.encodeToString(bytes, Base64.NO_WRAP))
                Toast.makeText(activity, "پیوست به یادداشت امن اضافه شد.", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) { Toast.makeText(activity, "افزودن پیوست ناموفق بود: ${e.localizedMessage}", Toast.LENGTH_LONG).show() }
        }
        val noteImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::addNoteAttachment) }
        val noteFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::addNoteAttachment) }
        val noteAudioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::addNoteAttachment) }
        // Launch the device camera directly; image processing and OCR remain fully on-device.
        val handwritingCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { captured ->
            if (captured != null && !isHandwritingOcrRunning) {
                isHandwritingOcrRunning = true
                noteOcrScope.launch {
                    try {
                        val recognized = withContext(Dispatchers.IO) {
                            val ratio = minOf(1f, 2600f / maxOf(captured.width, captured.height))
                            val prepared = if (ratio < 1f) Bitmap.createScaledBitmap(
                                captured, (captured.width * ratio).toInt().coerceAtLeast(1),
                                (captured.height * ratio).toInt().coerceAtLeast(1), true
                            ) else captured
                            try { recognizePersianText(activity, prepared).trim() }
                            finally { if (prepared !== captured) prepared.recycle() }
                        }
                        val output = ByteArrayOutputStream()
                        captured.compress(Bitmap.CompressFormat.JPEG, 92, output)
                        val bytes = output.toByteArray()
                        require(bytes.isNotEmpty() && bytes.size <= 16 * 1024 * 1024) { "ذخیره تصویر دوربین ناموفق بود." }
                        noteAttachments = noteAttachments + VaultAttachment(
                            "دست‌نویس-".plus(System.currentTimeMillis()).plus(".jpg"), "image/jpeg",
                            Base64.encodeToString(bytes, Base64.NO_WRAP)
                        )
                        if (recognized.isBlank()) {
                            Toast.makeText(activity, "تصویری ذخیره شد اما متنی خوانده نشد؛ تصویر واضح‌تر و مستقیم‌تر بگیرید.", Toast.LENGTH_LONG).show()
                        } else {
                            note = if (note.isBlank()) recognized else note.trimEnd() + "\\n\\n" + recognized
                            Toast.makeText(activity, "متن استخراج شد؛ لطفاً آن را بازبینی و اصلاح کنید.", Toast.LENGTH_LONG).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(activity, "پردازش تصویر دوربین ناموفق بود: " + (e.localizedMessage ?: "خطای OCR"), Toast.LENGTH_LONG).show()
                    } finally {
                        captured.recycle()
                        isHandwritingOcrRunning = false
                    }
                }
            }
        }
        val handwritingScanPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null && !isHandwritingOcrRunning) {
                isHandwritingOcrRunning = true
                addNoteAttachment(uri)
                noteOcrScope.launch {
                    try {
                        val recognized = withContext(Dispatchers.IO) {
                            val bitmap = activity.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                                ?: throw IllegalStateException("خواندن تصویر اسکن‌شده ممکن نشد.")
                            try {
                                val ratio = minOf(1f, 2600f / maxOf(bitmap.width, bitmap.height))
                                val prepared = if (ratio < 1f) Bitmap.createScaledBitmap(
                                    bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(1),
                                    (bitmap.height * ratio).toInt().coerceAtLeast(1), true
                                ) else bitmap
                                try { recognizePersianText(activity, prepared).trim() }
                                finally { if (prepared !== bitmap) prepared.recycle() }
                            } finally { bitmap.recycle() }
                        }
                        if (recognized.isBlank()) {
                            Toast.makeText(activity, "متنی خوانده نشد؛ تصویر را واضح‌تر و مستقیم‌تر اسکن کنید.", Toast.LENGTH_LONG).show()
                        } else {
                            note = if (note.isBlank()) recognized else note.trimEnd() + "\n\n" + recognized
                            Toast.makeText(activity, "متن استخراج شد؛ لطفاً آن را بازبینی و اصلاح کنید.", Toast.LENGTH_LONG).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(activity, "تبدیل تصویر به متن ناموفق بود: " + (e.localizedMessage ?: "خطای OCR"), Toast.LENGTH_LONG).show()
                    } finally {
                        isHandwritingOcrRunning = false
                    }
                }
            }
        }
        fun playNoteAudio(attachment: VaultAttachment) = playVaultAudio(activity, attachment)
        val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                try {
                    val source = activity.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                        ?: throw IllegalStateException("خواندن تصویر انتخاب‌شده ممکن نشد.")
                    val ratio = minOf(1f, 2400f / maxOf(source.width, source.height))
                    val resized = if (ratio < 1f) Bitmap.createScaledBitmap(
                        source, (source.width * ratio).toInt(), (source.height * ratio).toInt(), true
                    ) else source
                    val output = ByteArrayOutputStream()
                    resized.compress(Bitmap.CompressFormat.JPEG, 94, output)
                    latestCardPhoto = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
                    if (resized !== source) resized.recycle()
                    source.recycle()
                    cameraErrorMessage = "تصویر از گالری دریافت شد؛ در حال استخراج اطلاعات کارت..."
                } catch (e: Exception) {
                    cameraErrorMessage = "بارگذاری تصویر ناموفق بود: ${e.localizedMessage ?: "فایل تصویر معتبر نیست"}"
                }
            } else {
                cameraErrorMessage = "انتخاب تصویر لغو شد."
            }
        }
        var cardNumber by remember { mutableStateOf(editing?.cardNumber?.takeIf { it.isNotBlank() } ?: editing?.username.orEmpty()) }
        var cardHolder by remember { mutableStateOf(editing?.cardHolder ?: "") }
        var cvv2 by remember { mutableStateOf(editing?.cvv2 ?: "") }
        var expiry by remember { mutableStateOf(editing?.expiry ?: "") }
        var iban by remember { mutableStateOf(editing?.iban ?: "") }
        var bankName by remember { mutableStateOf(editing?.bankName ?: "") }
        var cardPin1 by remember { mutableStateOf(editing?.cardPin1 ?: "") }
        var cardPin2 by remember { mutableStateOf(editing?.cardPin2 ?: "") }
        var mobileBankPassword by remember { mutableStateOf(editing?.mobileBankPassword ?: "") }
        var internetBankPassword by remember { mutableStateOf(editing?.internetBankPassword ?: "") }
        val ocrRecognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
        DisposableEffect(ocrRecognizer) { onDispose { ocrRecognizer.close() } }
        LaunchedEffect(cardPhoto) {
            if (cardPhoto.isNotBlank()) {
                try {
                    val raw = Base64.decode(cardPhoto, Base64.NO_WRAP)
                    val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size)
                    if (bitmap != null) {
                        val persianText = withContext(Dispatchers.IO) { recognizePersianText(activity, bitmap) }
                        val variants = createCardOcrVariants(bitmap)
                        val recognizedTexts = ArrayList<String>()
                        if (persianText.isNotBlank()) recognizedTexts.add(persianText)
                        lateinit var runOcrPass: (Int) -> Unit
                        runOcrPass = { index ->
                            if (index >= variants.size) {
                                // Evaluate each OCR view independently. Joining all rotated/processed
                                // views can concatenate unrelated digits into a false 16-digit PAN.
                                val parsed = recognizedTexts
                                    .map(::parseCardOcrText)
                                    .maxByOrNull { candidate ->
                                        (if (candidate.cardNumber.isNotBlank()) 100 else 0) +
                                            (if (candidate.iban.isNotBlank()) 30 else 0) +
                                            (if (candidate.expiry.isNotBlank()) 20 else 0) +
                                            (if (candidate.cvv2.isNotBlank()) 10 else 0) +
                                            (if (candidate.cardHolder.isNotBlank()) 5 else 0)
                                    } ?: CardOcrFields()
                                // A rectangle alone is not proof of a bank card. Require a
                                // checksum/BIN-validated 16-digit PAN or a checksum-valid Iranian
                                // IBAN before retaining the image. This rejects carpet/table crops
                                // even when OpenCV finds a convincing rectangular texture.
                                if (cardNumber.isBlank() && parsed.cardNumber.isNotBlank()) cardNumber = parsed.cardNumber
                                if (expiry.isBlank() && parsed.expiry.isNotBlank()) expiry = parsed.expiry
                                if (cvv2.isBlank() && parsed.cvv2.isNotBlank()) cvv2 = parsed.cvv2
                                if (iban.isBlank() && parsed.iban.isNotBlank()) iban = parsed.iban
                                if (cardHolder.isBlank() && parsed.cardHolder.isNotBlank()) cardHolder = parsed.cardHolder
                                val match = detectIranBank(parsed.cardNumber.ifBlank { cardNumber })
                                if (match != null) {
                                    bankName = match.name
                                    if (title.isBlank() || title == editing?.title) title = match.name
                                }
                                val found = listOf(parsed.cardNumber, parsed.expiry, parsed.cvv2, parsed.iban, parsed.cardHolder).count { it.isNotBlank() }
                                val verifiedCard = parsed.cardNumber.isNotBlank() || parsed.iban.isNotBlank()
                                cameraErrorMessage = when {
                                    found >= 3 && verifiedCard -> "کارت شناسایی شد؛ اطلاعات استخراج‌شده را پیش از ذخیره بررسی کنید."
                                    verifiedCard -> "شماره کارت یا شبا شناسایی شد؛ سایر موارد را بررسی یا دستی تکمیل کنید."
                                    found > 0 -> "چند مقدار از تصویر خوانده شد اما کارت تأیید نشد؛ همه موارد را بررسی و اصلاح کنید."
                                    else -> "تصویر بارگذاری شد اما اطلاعات خوانا نبود؛ عکس را بررسی و اطلاعات را دستی تکمیل کنید."
                                }
                                variants.forEach { if (it !== bitmap && !it.isRecycled) it.recycle() }
                                if (!bitmap.isRecycled) bitmap.recycle()
                            } else {
                                ocrRecognizer.process(InputImage.fromBitmap(variants[index], 0))
                                    .addOnSuccessListener { result ->
                                        if (result.text.isNotBlank()) recognizedTexts.add(result.text)
                                        runOcrPass(index + 1)
                                    }
                                    .addOnFailureListener { runOcrPass(index + 1) }
                            }
                        }
                        runOcrPass(0)
                    } else {
                        cameraErrorMessage = "تصویر انتخاب‌شده قابل بازخوانی نیست؛ عکس واضح‌تری از گالری انتخاب کنید."
                    }
                } catch (_: Exception) {
                    cameraErrorMessage = "تصویر ذخیره شد؛ استخراج خودکار انجام نشد. اطلاعات را بررسی و در صورت نیاز دستی وارد کنید."
                }
            }
        }
        LaunchedEffect(cardBackPhoto) {
            if (cardBackPhoto.isNotBlank()) {
                try {
                    val rawBack = Base64.decode(cardBackPhoto, Base64.NO_WRAP)
                    val backBitmap = BitmapFactory.decodeByteArray(rawBack, 0, rawBack.size)
                    if (backBitmap != null) {
                        // Reverse sides often print CVV2/CVC in Latin characters.
                        // Run Persian Tesseract plus ML Kit Latin OCR across independent
                        // rotations/contrast variants; never rely on Persian OCR alone.
                        val persianBackText = withContext(Dispatchers.IO) { recognizePersianText(activity, backBitmap) }
                        val backVariants = createCardOcrVariants(backBitmap)
                        val backTexts = ArrayList<String>()
                        if (persianBackText.isNotBlank()) backTexts.add(persianBackText)
                        try {
                            for (variant in backVariants) {
                                val recognized = recognizeLatinText(ocrRecognizer, variant)
                                if (recognized.isNotBlank()) backTexts.add(recognized)
                            }
                        } finally {
                            backVariants.forEach { if (it !== backBitmap && !it.isRecycled) it.recycle() }
                        }
                        val parsedBackCandidates = backTexts.map(::parseCardOcrText)
                        val parsedBack = parsedBackCandidates.firstOrNull { it.cvv2.isNotBlank() }
                            ?: parsedBackCandidates.firstOrNull() ?: CardOcrFields()
                        if (cvv2.isBlank()) {
                            cvv2 = parsedBackCandidates.firstOrNull { it.cvv2.isNotBlank() }?.cvv2
                                ?: backTexts.asSequence().map(::extractBackCvvCandidate).firstOrNull { it.isNotBlank() }.orEmpty()
                        }
                        if (iban.isBlank()) iban = parsedBackCandidates.firstOrNull { isValidIranianIban(it.iban) }?.iban.orEmpty()
                        if (cardHolder.isBlank()) cardHolder = parsedBackCandidates.firstOrNull { it.cardHolder.isNotBlank() }?.cardHolder.orEmpty()
                        cameraErrorMessage = if (cvv2.isNotBlank()) "پشت کارت اسکن شد؛ CVV2 استخراج شد، لطفاً بررسی کنید."
                            else "پشت کارت ذخیره شد؛ CVV2 خوانده نشد؛ آن را بررسی و در صورت نیاز دستی وارد کنید."
                        backBitmap.recycle()
                    }
                } catch (_: Exception) {
                    cameraErrorMessage = "پشت کارت ذخیره شد؛ استخراج خودکار انجام نشد."
                }
            }
        }
        LaunchedEffect(latestCardPhoto) {
            latestCardPhoto?.let {
                if (scanningBackSide) cardBackPhoto = it else cardPhoto = it
                scanningBackSide = false
                latestCardPhoto = null
                cameraErrorMessage = ""
            }
        }
        AlertDialog(
            onDismissRequest = { showAdd = false; editing = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(shape = RoundedCornerShape(14.dp), color = Gold.copy(alpha = 0.14f)) {
                        Icon(
                            if (category == "بانک و کارت بانکی") Icons.Filled.CreditCard else Icons.Filled.Apps,
                            contentDescription = null, tint = Gold, modifier = Modifier.padding(10.dp)
                        )
                    }
                    Column {
                        Text(
                            if (category == "بانک و کارت بانکی") {
                                if (editing == null) "افزودن کارت بانکی" else "ویرایش کارت بانکی"
                            } else {
                                if (editing == null) "افزودن حساب کاربری" else "ویرایش حساب کاربری"
                            },
                            color = Cream, fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (category == "بانک و کارت بانکی") "اطلاعات کارت را اسکن یا دستی وارد کنید" else "سرویس را انتخاب و اطلاعات ورود را ثبت کنید",
                            color = Muted, style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (category == "بانک و کارت بانکی") {
                        OutlinedTextField(title, { title = it }, label = { Text("عنوان؛ مثلاً بانک ملت") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    } else if (category == "یادداشت امن") {
                        OutlinedTextField(title, { title = it }, label = { Text("عنوان یادداشت") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(note, { note = it }, label = { Text("متن یادداشت خصوصی") }, minLines = 5, modifier = Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { handwritingScanPicker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f), enabled = !isHandwritingOcrRunning) { Icon(Icons.Filled.Image, null); Spacer(Modifier.width(6.dp)); Text("افزودن عکس و استخراج متن") }
                            OutlinedButton(onClick = { noteFilePicker.launch(arrayOf("*/*")) }, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.AttachFile, null); Spacer(Modifier.width(6.dp)); Text("افزودن فایل") }
                        }
                        OutlinedButton(onClick = { noteAudioPicker.launch(arrayOf("audio/*")) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.MusicNote, null); Spacer(Modifier.width(6.dp)); Text("افزودن فایل صوتی")
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { handwritingCamera.launch(null) },
                                modifier = Modifier.weight(1f),
                                enabled = !isHandwritingOcrRunning
                            ) {
                                Icon(Icons.Filled.PhotoCamera, null)
                                Spacer(Modifier.width(6.dp))
                                Text("اسکن با دوربین")
                            }
                            OutlinedButton(
                                onClick = { handwritingScanPicker.launch(arrayOf("image/*")) },
                                modifier = Modifier.weight(1f),
                                enabled = !isHandwritingOcrRunning
                            ) {
                                if (isHandwritingOcrRunning) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Gold, strokeWidth = 2.dp)
                                else Icon(Icons.Filled.Image, null)
                                Spacer(Modifier.width(6.dp))
                                Text("انتخاب از گالری")
                            }
                        }
                        if (isHandwritingOcrRunning) Text("در حال تبدیل دست‌نویس به متن...", color = Gold, style = MaterialTheme.typography.labelSmall)
                        Text("تصویر را از دوربین یا گالری انتخاب کنید. تشخیص متن با موتور فارسیِ داخل برنامه و بدون اینترنت انجام می‌شود؛ متن استخراج‌شده قابل ویرایش است و تصویر اصلی نیز به پیوست یادداشت اضافه می‌شود. دقت تشخیص به خوانایی دست‌خط بستگی دارد.", color = Muted, style = MaterialTheme.typography.labelSmall)
                        Text("برای جلوگیری از فشار بیش از حد به حافظه، حجم هر پیوست حداکثر ۱۶ مگابایت است. پیوست‌ها همراه اطلاعات گاوصندوق رمزگذاری و در نسخه پشتیبان نگهداری می‌شوند.", color = Muted, style = MaterialTheme.typography.labelSmall)
                        noteAttachments.forEachIndexed { index, attachment ->
                            val isAudio = attachment.mimeType.startsWith("audio/") ||
                                attachment.name.substringAfterLast('.', "").lowercase() in setOf("mp3", "m4a", "aac", "wav", "ogg", "3gp", "flac")
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    when {
                                        attachment.mimeType.startsWith("image/") -> Icons.Filled.Image
                                        isAudio -> Icons.Filled.MusicNote
                                        else -> Icons.Filled.InsertDriveFile
                                    }, null, tint = Gold
                                )
                                Text(attachment.name, color = Cream, modifier = Modifier.weight(1f), maxLines = 1)
                                if (isAudio) IconButton(onClick = { playNoteAudio(attachment) }) {
                                    Icon(Icons.Filled.PlayArrow, "پخش فایل صوتی", tint = Gold)
                                }
                                IconButton(onClick = { noteAttachments = noteAttachments.filterIndexed { i, _ -> i != index } }) { Icon(Icons.Filled.DeleteOutline, "حذف پیوست", tint = Muted) }
                            }
                        }
                    } else {
                        val selectedBrand = detectServiceBrand(selectedService)
                        Box(Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { serviceExpanded = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Cream)
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(Modifier.size(38.dp)) {
                                        ServiceLogo(
                                            selectedService,
                                            website.ifBlank { serviceWebsiteFor(selectedService) },
                                            38.dp,
                                            selectedBrand?.monogram ?: "⋯",
                                            selectedBrand?.color ?: Gold
                                        )
                                    }
                                    Text(
                                        selectedService,
                                        modifier = Modifier.weight(1f),
                                        color = if (selectedService == "انتخاب سرویس") Muted else Cream
                                    )
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = "انتخاب سرویس", tint = Gold)
                                }
                            }
                            DropdownMenu(
                                expanded = serviceExpanded,
                                onDismissRequest = { serviceExpanded = false },
                                modifier = Modifier.fillMaxWidth(0.82f).heightIn(max = 360.dp)
                            ) {
                                (commonServices.filterNot { it == "سایر موارد" } + discoveredServices.map { it.name } + "سایر موارد").forEach { service ->
                                    val brand = detectServiceBrand(service)
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Box(Modifier.size(32.dp)) {
                                                    ServiceLogo(
                                                        service,
                                                        (discoveredServices.firstOrNull { it.name.equals(service, true) }?.website ?: serviceWebsiteFor(service)),
                                                        32.dp,
                                                        brand?.monogram ?: "⋯",
                                                        brand?.color ?: Gold
                                                    )
                                                }
                                                Text(service, color = Cream)
                                            }
                                        },
                                        onClick = {
                                            selectedService = service
                                            serviceExpanded = false
                                            if (service != "سایر موارد") {
                                                title = service
                                                val catalogSite = discoveredServices.firstOrNull { it.name.equals(service, true) }?.website
                                                val suggestedSite = catalogSite ?: when (service) {
                                                    "Instagram" -> "https://www.instagram.com"
                                                    "Gmail" -> "https://mail.google.com"
                                                    "Yahoo" -> "https://mail.yahoo.com"
                                                    "Outlook / Hotmail" -> "https://outlook.live.com"
                                                    "Telegram" -> "https://web.telegram.org"
                                                    "WhatsApp" -> "https://web.whatsapp.com"
                                                    "YouTube" -> "https://www.youtube.com"
                                                    "Facebook" -> "https://www.facebook.com"
                                                    "X (Twitter)" -> "https://x.com"
                                                    "Netflix" -> "https://www.netflix.com"
                                                    "Microsoft" -> "https://account.microsoft.com"
                                                    "Apple iCloud" -> "https://www.icloud.com"
                                                    "GitHub" -> "https://github.com"
                                                    "LinkedIn" -> "https://www.linkedin.com"
                                                    "TikTok" -> "https://www.tiktok.com"
                                                    "Discord" -> "https://discord.com"
                                                    else -> ""
                                                }
                                                // هر سرویس آدرس اختصاصی خودش را دارد؛ با تغییر انتخاب، آدرس قبلی جایگزین می‌شود.
                                                website = suggestedSite
                                            } else {
                                                title = if (editing != null && editing?.title !in commonServices) editing?.title.orEmpty() else ""
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        if (selectedService == "سایر موارد") {
                            OutlinedTextField(
                                title, { title = it },
                                label = { Text("نام اپلیکیشن یا وب‌سایت دلخواه") },
                                placeholder = { Text("مثلاً Trust Wallet") },
                                singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedButton(
                                onClick = {
                                    if (title.isBlank()) {
                                        Toast.makeText(activity, "ابتدا نام اپلیکیشن را وارد کنید.", Toast.LENGTH_SHORT).show()
                                    } else if (!isDiscoveringService) {
                                        isDiscoveringService = true
                                        serviceScope.launch {
                                            val found = discoverServiceWebsite(title.trim())
                                            isDiscoveringService = false
                                            if (found != null) {
                                                val item = DiscoveredService(title.trim(), found)
                                                saveDiscoveredService(serviceContext, item)
                                                discoveredServices = loadDiscoveredServices(serviceContext)
                                                website = found
                                                selectedService = item.name
                                                Toast.makeText(activity, "سایت پیشنهادی پیدا شد: $found\nآدرس را بررسی کنید.", Toast.LENGTH_LONG).show()
                                            } else {
                                                Toast.makeText(activity, "سایت معتبری پیدا نشد. آدرس را دستی وارد کنید.", Toast.LENGTH_LONG).show()
                                            }
                                        }
                                    }
                                },
                                enabled = !isDiscoveringService,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (isDiscoveringService) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("در حال بررسی فهرست آفلاین...")
                                } else {
                                    Icon(Icons.Filled.Search, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text("پیشنهاد آدرس از فهرست آفلاین")
                                }
                            }
                            Text(
                                "پس از پیدا شدن سایت، لوگوی همان دامنه نمایش داده می‌شود و سرویس به فهرست انتخاب‌ها اضافه خواهد شد. قبل از ذخیره رمز، آدرس پیشنهادی را بررسی کنید.",
                                color = Muted, style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    var expanded by remember { mutableStateOf(false) }
                    if (tab == VaultTab.HOME || editing != null) {
                        Box {
                            OutlinedButton(onClick = { expanded = true }) { Text(category) }
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                val options = if (tab == VaultTab.BANKS) listOf("بانک و کارت بانکی")
                                    else if (tab == VaultTab.APPS) listOf("اپلیکیشن و شبکه اجتماعی", "ایمیل", "وب‌سایت و سرویس آنلاین", "سایر")
                                    else if (tab == VaultTab.NOTES) listOf("یادداشت امن")
                                    else listOf("بانک و کارت بانکی", "اپلیکیشن و شبکه اجتماعی", "ایمیل", "وب‌سایت و سرویس آنلاین", "یادداشت امن", "سایر")
                                options.forEach { option ->
                                    DropdownMenuItem(text = { Text(option) }, onClick = { category = option; expanded = false })
                                }
                            }
                        }
                    }
                    if (category == "بانک و کارت بانکی") {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = Panel,
                            border = androidx.compose.foundation.BorderStroke(1.dp, Gold.copy(alpha = 0.35f))
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = Gold)
                                    Spacer(Modifier.width(8.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("خواندن هوشمند کارت از گالری", color = Cream, fontWeight = FontWeight.SemiBold)
                                        Text("انتخاب عکس کارت و استخراج خودکار اطلاعات", color = Muted, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Button(
                                    onClick = {
                                        scanningBackSide = false
                                        galleryPicker.launch("image/*")
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Navy),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (cardPhoto.isBlank()) "بارگذاری عکس کارت از گالری" else "انتخاب عکس دیگر از گالری", fontWeight = FontWeight.Bold)
                                }
                                if (cameraErrorMessage.isNotBlank()) Text(cameraErrorMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                if (cardPhoto.isNotBlank()) {
                                    Text("عکس کارت ثبت شده است؛ می‌توانید دوباره اسکن یا حذف کنید.", color = Gold, style = MaterialTheme.typography.bodySmall)
                                    val previewBytes = remember(cardPhoto) { Base64.decode(cardPhoto, Base64.NO_WRAP) }
                                    val previewBitmap = remember(cardPhoto) {
                                        BitmapFactory.decodeByteArray(previewBytes, 0, previewBytes.size)?.asImageBitmap()
                                    }
                                    if (previewBitmap != null) {
                                        Image(bitmap = previewBitmap, contentDescription = "پیش‌نمایش کارت بانکی",
                                            modifier = Modifier.fillMaxWidth().height(76.dp), contentScale = ContentScale.Fit)
                                    }
                                    TextButton(onClick = { cardPhoto = "" }) { Text("حذف عکس روی کارت") }
                                }
                                Button(
                                    onClick = {
                                        scanningBackSide = true
                                        galleryPicker.launch("image/*")
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Gold),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (cardBackPhoto.isBlank()) "بارگذاری عکس پشت کارت از گالری" else "انتخاب عکس دیگر برای پشت کارت")
                                }
                                if (cardBackPhoto.isNotBlank()) {
                                    val backBytes = remember(cardBackPhoto) { Base64.decode(cardBackPhoto, Base64.NO_WRAP) }
                                    val backPreview = remember(cardBackPhoto) { BitmapFactory.decodeByteArray(backBytes, 0, backBytes.size)?.asImageBitmap() }
                                    if (backPreview != null) Image(backPreview, contentDescription = "پیش‌نمایش پشت کارت",
                                        modifier = Modifier.fillMaxWidth().height(64.dp), contentScale = ContentScale.Fit)
                                    TextButton(onClick = { cardBackPhoto = "" }) { Text("حذف عکس پشت کارت") }
                                }
                            }
                        }
                        Text("اطلاعات کارت", color = Gold, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(cardNumber, { value ->
                            cardNumber = normalizeDigits(value).filter { it.isDigit() }.take(16)
                            val match = detectIranBank(cardNumber)
                            if (match != null) {
                                bankName = match.name
                                if (title.isBlank() || title == editing?.title) title = match.name
                            }
                        }, label = { Text("شماره کارت ۱۶ رقمی") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        val bankMatch = detectIranBank(cardNumber)
                        if (bankMatch != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                val logoResId = remember(bankMatch.logo) {
                                    context.resources.getIdentifier(bankMatch.logo, "drawable", context.packageName)
                                }
                                Surface(shape = RoundedCornerShape(12.dp), color = Color.White, modifier = Modifier.size(48.dp)) {
                                    if (logoResId != 0) {
                                        Image(painter = painterResource(logoResId), contentDescription = bankMatch.name,
                                            modifier = Modifier.fillMaxSize().padding(5.dp), contentScale = ContentScale.Fit)
                                    } else {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(bankMatch.name.take(1), color = Navy, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Column {
                                    Text(bankName.ifBlank { bankMatch.name }, color = Cream, fontWeight = FontWeight.Bold)
                                    Text(if (bankMatch.confirmed) "بانک شناسایی شد" else "تشخیص اولیه؛ با تکمیل ۶ رقم تأیید می‌شود", color = Muted, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        OutlinedTextField(bankName, { bankName = it }, label = { Text("نام بانک (قابل ویرایش)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(cardHolder, { cardHolder = it }, label = { Text("نام صاحب کارت") }, placeholder = { Text("نام و نام خانوادگی درج‌شده روی کارت") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("به‌دلیل تنوع فونت و کیفیت چاپ کارت‌ها، نام صاحب کارت را پس از اسکن بررسی و در صورت نیاز اصلاح کنید.", color = Muted, style = MaterialTheme.typography.labelSmall)
                        OutlinedTextField(expiry, { expiry = normalizeDigits(it).take(7) }, label = { Text("تاریخ انقضا (ماه/سال)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(cvv2, { cvv2 = normalizeDigits(it).filter { c -> c.isDigit() }.take(4) }, label = { Text("CVV2") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(iban, { iban = normalizeIranianIban(it).take(26) }, label = { Text("شماره شبا (IR...)") }, singleLine = true, isError = iban.isNotBlank() && !isValidIranianIban(iban), modifier = Modifier.fillMaxWidth())
                        Text("رمزهای کارت و خدمات بانکی (اختیاری)", color = Gold, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(cardPin1, { cardPin1 = normalizeDigits(it).filter(Char::isDigit).take(8) }, label = { Text("رمز اول کارت") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(cardPin2, { cardPin2 = normalizeDigits(it).filter(Char::isDigit).take(8) }, label = { Text("رمز دوم کارت") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(mobileBankPassword, { mobileBankPassword = it }, label = { Text("رمز همراه‌بانک") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(internetBankPassword, { internetBankPassword = it }, label = { Text("رمز اینترنت‌بانک") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (iban.isNotBlank()) {
                            Text(
                                if (isValidIranianIban(iban)) "شماره شبا معتبر است" else "شماره شبا ناقص یا دارای رقم کنترلی نامعتبر است",
                                color = if (isValidIranianIban(iban)) Gold else MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    } else {
                        OutlinedTextField(username, { username = it },
                            label = { Text("نام کاربری / شناسه") },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            secret, { secret = it },
                            label = { Text("رمز عبور") },
                            visualTransformation = if (passwordVisible) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (passwordVisible) "مخفی کردن رمز" else "نمایش رمز",
                                        tint = Gold
                                    )
                                }
                            },
                            singleLine = true, modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(website, { website = it }, label = { Text("آدرس وب‌سایت (اختیاری)") },
                            placeholder = { Text("مثلاً https://mail.google.com") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                    if (category != "یادداشت امن") OutlinedTextField(note, { note = it }, label = { Text("توضیحات (اختیاری)") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val isBankCard = category == "بانک و کارت بانکی"
                    val isSecureNote = category == "یادداشت امن"
                    val hasBankData = cardNumber.isNotBlank() || cardPhoto.isNotBlank() || cardBackPhoto.isNotBlank() || cvv2.isNotBlank() || iban.isNotBlank() || expiry.isNotBlank() || cardPin1.isNotBlank() || cardPin2.isNotBlank() || mobileBankPassword.isNotBlank() || internetBankPassword.isNotBlank()
                    val resolvedBankName = bankName.ifBlank { detectIranBank(cardNumber)?.name.orEmpty() }
                    val resolvedTitle = title.ifBlank {
                        resolvedBankName.ifBlank { "کارت بانکی ${cardNumber.takeLast(4).ifBlank { "جدید" }}" }
                    }
                    if ((if (isBankCard) hasBankData &&
                        (cardNumber.isBlank() || isValidCardNumber(cardNumber)) &&
                        (iban.isBlank() || isValidIranianIban(iban)) &&
                        (cvv2.isBlank() || cvv2.length in 3..4)
                    else if (isSecureNote) title.isNotBlank() && (note.isNotBlank() || noteAttachments.isNotEmpty())
                    else title.isNotBlank() && secret.isNotBlank())) {
                        val old = editing
                        val savedUsername = if (isBankCard) cardNumber else username
                        val savedTitle = if (isBankCard) resolvedTitle else title
                        val updated = if (old == null) VaultEntry(
                            savedTitle, category, savedUsername, secret, note, cardPhoto = cardPhoto,
                            cardNumber = cardNumber, cardHolder = cardHolder, cvv2 = cvv2,
                            expiry = expiry, iban = iban, bankName = resolvedBankName, cardBackPhoto = cardBackPhoto,
                            cardPin1 = cardPin1, cardPin2 = cardPin2,
                            mobileBankPassword = mobileBankPassword, internetBankPassword = internetBankPassword,
                            website = if (isBankCard || isSecureNote) "" else website,
                            attachments = if (isSecureNote) noteAttachments else emptyList()
                        ) else old.copy(
                            title = savedTitle, category = category, username = savedUsername,
                            secret = secret, note = note, updatedAt = System.currentTimeMillis(), cardPhoto = cardPhoto,
                            cardNumber = cardNumber, cardHolder = cardHolder, cvv2 = cvv2,
                            expiry = expiry, iban = iban, bankName = resolvedBankName, cardBackPhoto = cardBackPhoto,
                            cardPin1 = cardPin1, cardPin2 = cardPin2,
                            mobileBankPassword = mobileBankPassword, internetBankPassword = internetBankPassword,
                            website = if (isBankCard || isSecureNote) "" else website,
                            attachments = if (isSecureNote) noteAttachments else old.attachments,
                            history = if (secret != old.secret && secret.isNotBlank()) old.history + old.secret else old.history
                        )
                        try {
                            val newEntries = if (old == null) entries + updated else entries.map { if (it == old) updated else it }
                            store.save(newEntries)
                            entries = newEntries
                            if (sessionBackupPassword.isNotBlank()) {
                                try { store.writeAutomaticBackup(entries, sessionBackupPassword) }
                                catch (_: Exception) { backupMessage = "اطلاعات ذخیره شد؛ تهیه پشتیبان خودکار ناموفق بود." }
                            }
                            showAdd = false
                            editing = null
                            Toast.makeText(activity, when { isBankCard -> "اطلاعات کارت با موفقیت ذخیره شد."; isSecureNote -> "یادداشت امن با پیوست‌ها ذخیره شد."; else -> "حساب کاربری با موفقیت ذخیره شد." }, Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            Toast.makeText(activity, "ذخیره ناموفق بود: ${e.localizedMessage ?: "خطای حافظه"}", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        Toast.makeText(activity, when {
                            cardNumber.isNotBlank() && !isValidCardNumber(cardNumber) -> "شماره کارت معتبر نیست؛ رقم‌ها را بررسی کنید."
                            iban.isNotBlank() && !isValidIranianIban(iban) -> "شماره شبا معتبر نیست؛ اصلاح کنید."
                            cvv2.isNotBlank() && cvv2.length !in 3..4 -> "CVV2 باید ۳ یا ۴ رقم باشد."
                            title.isBlank() -> "عنوان را وارد کنید."
                            else -> "حداقل شماره کارت یا عکس کارت را وارد کنید."
                        }, Toast.LENGTH_SHORT).show()
                    }
                }) { Text("ذخیره امن") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false; editing = null }) { Text("انصراف") } }
        )
    }
}

/**
 * Manual four-corner crop. Coordinates are normalized to the displayed image
 * and rectified locally; this path has no Google Play Services dependency.
 */
private fun manualPerspectiveCrop(source: Bitmap, normalized: List<Offset>): Bitmap? {
    if (normalized.size != 4 || !OpenCVLoader.initLocal()) return null
    val src = Mat()
    val dst = Mat()
    val transform = Mat()
    return try {
        Utils.bitmapToMat(source, src)
        val pts = normalized.map { Point((it.x * source.width).toDouble(), (it.y * source.height).toDouble()) }
        // A bank card is physically landscape (ID-1). Manual corner selection can
        // follow a portrait camera frame, so rotate the corner order before warping.
        var ordered = arrayOf(pts[0], pts[1], pts[2], pts[3])
        val initialWidth = maxOf(distance(ordered[0], ordered[1]), distance(ordered[3], ordered[2]))
        val initialHeight = maxOf(distance(ordered[0], ordered[3]), distance(ordered[1], ordered[2]))
        if (initialHeight > initialWidth) {
            ordered = arrayOf(ordered[3], ordered[0], ordered[1], ordered[2])
        }
        val w = maxOf(distance(ordered[0], ordered[1]), distance(ordered[3], ordered[2])).toInt().coerceAtLeast(100)
        val h = maxOf(distance(ordered[0], ordered[3]), distance(ordered[1], ordered[2])).toInt().coerceAtLeast(60)
        val from = MatOfPoint2f(*ordered)
        val to = MatOfPoint2f(Point(0.0, 0.0), Point(w.toDouble(), 0.0), Point(w.toDouble(), h.toDouble()), Point(0.0, h.toDouble()))
        val matrix = Imgproc.getPerspectiveTransform(from, to)
        Imgproc.warpPerspective(src, dst, matrix, Size(w.toDouble(), h.toDouble()), Imgproc.INTER_CUBIC, Core.BORDER_REPLICATE)
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Utils.matToBitmap(dst, it) }
    } catch (_: Exception) { null }
    finally { src.release(); dst.release(); transform.release() }
}

@Composable
private fun ManualCardCropDialog(source: Bitmap, onCancel: () -> Unit, onConfirm: (List<Offset>) -> Unit) {
    val points = remember(source) {
        mutableStateListOf(Offset(0.10f, 0.24f), Offset(0.90f, 0.24f), Offset(0.90f, 0.76f), Offset(0.10f, 0.76f))
    }
    var active by remember { mutableIntStateOf(-1) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("برش دستی کارت بانکی") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("چهار دایره طلایی را دقیقاً روی چهار گوشه کارت بکشید. فقط محدوده داخل خطوط ذخیره می‌شود.", color = Muted)
                BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(source.width.toFloat() / source.height.toFloat())) {
                    val w = constraints.maxWidth.toFloat()
                    val h = constraints.maxHeight.toFloat()
                    Image(bitmap = source.asImageBitmap(), contentDescription = "تصویر برای برش دستی", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    Canvas(Modifier.fillMaxSize().pointerInput(w, h) {
                        detectDragGestures(
                            onDragStart = { pos ->
                                active = points.indices.minByOrNull { i ->
                                    val dx = points[i].x * w - pos.x
                                    val dy = points[i].y * h - pos.y
                                    dx * dx + dy * dy
                                } ?: -1
                            },
                            onDrag = { change, drag ->
                                change.consume()
                                if (active >= 0) {
                                    val p = points[active]
                                    points[active] = Offset((p.x + drag.x / w).coerceIn(0f, 1f), (p.y + drag.y / h).coerceIn(0f, 1f))
                                }
                            },
                            onDragEnd = { active = -1 }
                        )
                    }) {
                        val p = points.map { Offset(it.x * size.width, it.y * size.height) }
                        val path = Path().apply { moveTo(p[0].x, p[0].y); for (i in 1..3) lineTo(p[i].x, p[i].y); close() }
                        drawPath(path, Gold, style = Stroke(width = 4.dp.toPx()))
                        p.forEach { drawCircle(Gold, radius = 13.dp.toPx(), center = it); drawCircle(Navy, radius = 5.dp.toPx(), center = it) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(points.toList()) }) { Text("برش و ذخیره") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("لغو") } }
    )
}

@Composable
private fun Metric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = Gold, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(label, color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}
@Composable
private fun VaultCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = Panel,
        shape = RoundedCornerShape(22.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF34302A)),
        shadowElevation = 5.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp), content = content)
    }
}
@Composable
private fun QuickTile(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier.height(112.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF181A20)),
        shape = RoundedCornerShape(22.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF49402F)),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = RoundedCornerShape(14.dp), color = Gold.copy(alpha = 0.12f)) {
                Icon(icon, null, tint = Gold, modifier = Modifier.padding(9.dp).size(27.dp))
            }
            Spacer(Modifier.height(9.dp))
            Text(label, color = Cream, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        }
    }
}
@Composable
private fun SectionTitle(title: String) {
    Text(title, color = Cream, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp))
}
@Composable
private fun EmptyState(text: String) {
    VaultCard { Icon(Icons.Filled.Inbox, null, tint = Gold, modifier = Modifier.size(30.dp)); Text(text, color = Muted) }
}
@Composable
private fun ColumnScope.EntryList(title: String, list: List<VaultEntry>, revealed: Set<String>, toggle: (String) -> Unit, edit: (VaultEntry) -> Unit, delete: (VaultEntry) -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(list, query) {
        val q = query.trim()
        if (q.isEmpty()) list
        else list.filter { e ->
            listOf(e.title, e.category, e.username, e.cardNumber, e.bankName, e.cardHolder, e.iban, e.note)
                .any { it.contains(q, ignoreCase = true) }
        }
    }
    Spacer(Modifier.height(12.dp)); SectionTitle(title)
    OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        singleLine = true,
        label = { Text("جستجو در عنوان، بانک، شماره کارت، شبا…") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Gold) },
        trailingIcon = {
            if (query.isNotBlank()) IconButton(onClick = { query = "" }) {
                Icon(Icons.Filled.Clear, contentDescription = "پاک کردن جستجو", tint = Muted)
            }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Gold, unfocusedBorderColor = Color(0xFF34445B),
            focusedLabelColor = Gold, cursorColor = Gold
        )
    )
    if (list.isEmpty()) EmptyState("هنوز موردی در این بخش ثبت نشده است.")
    else if (filtered.isEmpty()) EmptyState("نتیجه‌ای برای «$query» پیدا نشد.")
    else LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(filtered, key = { it.title + it.updatedAt }) { e ->
            EntryCard(e, e.title in revealed, { toggle(e.title) }, { edit(e) }, { delete(e) })
        }
    }
}
@Composable
private fun EntryCard(entry: VaultEntry, reveal: Boolean, toggle: () -> Unit, edit: () -> Unit, delete: () -> Unit) {
    val context = LocalContext.current
    fun copyText(label: String, value: String) {
        if (value.isBlank()) return
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        // Clear copied secrets after 60 seconds, but never erase a newer clipboard item.
        Handler(Looper.getMainLooper()).postDelayed({
            val current = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            if (current == value) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) cm.clearPrimaryClip()
                else cm.setPrimaryClip(ClipData.newPlainText("", ""))
            }
        }, 60_000L)
        Toast.makeText(context, "$label کپی شد؛ کلیپ‌بورد پس از ۶۰ ثانیه پاک می‌شود.", Toast.LENGTH_SHORT).show()
    }
    var bankExpanded by remember(entry.title, entry.updatedAt) { mutableStateOf(false) }
    val isBankCard = entry.category == "بانک و کارت بانکی"
    val pan = entry.cardNumber.ifBlank { entry.username }
    val detectedBank = remember(pan) { detectIranBank(pan) }
    val displayBankName = entry.bankName.ifBlank { detectedBank?.name ?: entry.title }
    val bankLogoResId = remember(detectedBank?.logo) {
        detectedBank?.logo?.let { context.resources.getIdentifier(it, "drawable", context.packageName) } ?: 0
    }

    VaultCard {
        if (isBankCard) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { bankExpanded = !bankExpanded }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White,
                    modifier = Modifier.size(52.dp)
                ) {
                    if (bankLogoResId != 0) {
                        Image(
                            painter = painterResource(bankLogoResId),
                            contentDescription = "آرم $displayBankName",
                            modifier = Modifier.fillMaxSize().padding(5.dp),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.AccountBalance, "آرم بانک", tint = Gold, modifier = Modifier.size(30.dp))
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(displayBankName, color = Cream, fontWeight = FontWeight.Bold)
                    Text(
                        if (pan.isNotBlank()) "•••• •••• •••• ${pan.takeLast(4)}" else "شماره کارت ثبت نشده",
                        color = Muted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(if (bankExpanded) "برای بستن، لمس کنید" else "برای مشاهده اطلاعات کارت لمس کنید",
                        color = Gold, style = MaterialTheme.typography.labelSmall)
                }
                Icon(
                    if (bankExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (bankExpanded) "بستن جزئیات کارت" else "نمایش جزئیات کارت",
                    tint = Gold
                )
            }

            if (bankExpanded) {
                HorizontalDivider(color = Color(0xFF34302A))
                if (pan.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("شماره کارت: ${if (reveal) pan else "•••• •••• •••• " + pan.takeLast(4)}",
                            color = Muted, modifier = Modifier.weight(1f))
                        if (reveal) IconButton(onClick = { copyText("شماره کارت", pan) }) {
                            Icon(Icons.Filled.ContentCopy, "کپی شماره کارت", tint = Gold)
                        }
                    }
                }
                if (entry.cardHolder.isNotBlank()) Text("صاحب کارت: ${if (reveal) entry.cardHolder else "••••••••"}", color = Muted)
                if (entry.expiry.isNotBlank()) Text("انقضا: ${if (reveal) entry.expiry else "••/••••"}", color = Muted)
                if (entry.cvv2.isNotBlank()) Text("CVV2: ${if (reveal) entry.cvv2 else "••••"}", color = Muted)
                if (entry.iban.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("شبا: ${if (reveal) entry.iban else entry.iban.take(6) + "••••••••••••••••••"}",
                            color = Muted, modifier = Modifier.weight(1f))
                        if (reveal) IconButton(onClick = { copyText("شبا", entry.iban) }) {
                            Icon(Icons.Filled.ContentCopy, "کپی شبا", tint = Gold)
                        }
                    }
                }
                listOf(
                    "رمز اول کارت" to entry.cardPin1,
                    "رمز دوم کارت" to entry.cardPin2,
                    "رمز همراه‌بانک" to entry.mobileBankPassword,
                    "رمز اینترنت‌بانک" to entry.internetBankPassword
                ).filter { it.second.isNotBlank() }.forEach { (label, value) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = Gold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("$label: ${if (reveal) value else "••••••••"}", color = Muted, modifier = Modifier.weight(1f))
                        if (reveal) IconButton(onClick = { copyText(label, value) }) {
                            Icon(Icons.Filled.ContentCopy, "کپی $label", tint = Gold)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("نمایش / مخفی‌سازی اطلاعات حساس", color = Muted,
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall)
                    IconButton(onClick = toggle) {
                        Icon(if (reveal) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            "نمایش یا پنهان کردن اطلاعات حساس کارت", tint = Gold)
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(12.dp), color = Gold.copy(alpha = 0.12f), modifier = Modifier.size(42.dp)) {
                    Icon(
                        when (entry.category) {
                            "ایمیل" -> Icons.Filled.Email
                            "وب‌سایت و سرویس آنلاین" -> Icons.Filled.Language
                            "یادداشت امن" -> Icons.Filled.Notes
                            else -> Icons.Filled.Apps
                        }, null, tint = Gold, modifier = Modifier.padding(9.dp).size(24.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.title, color = Cream, fontWeight = FontWeight.Bold)
                    Text(entry.category, color = Gold, style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = edit) { Icon(Icons.Filled.Edit, "ویرایش", tint = Muted) }
            }
            if (entry.category == "یادداشت امن") {
                Text(if (reveal) entry.note.ifBlank { "بدون متن" } else "محتوای یادداشت مخفی است؛ برای مشاهده لمس کنید.", color = Muted, style = MaterialTheme.typography.bodyMedium)
                if (entry.attachments.isNotEmpty()) {
                    Text("پیوست‌ها: ${entry.attachments.size}", color = Gold, style = MaterialTheme.typography.labelMedium)
                    if (reveal) entry.attachments.forEach { attachment ->
                        val audioAttachment = isVaultAudio(attachment)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                when {
                                    attachment.mimeType.startsWith("image/") -> Icons.Filled.Image
                                    audioAttachment -> Icons.Filled.MusicNote
                                    else -> Icons.Filled.InsertDriveFile
                                }, null, tint = Gold
                            )
                            Text(attachment.name, color = Cream, modifier = Modifier.weight(1f), maxLines = 1)
                            Text("${Base64.decode(attachment.dataBase64, Base64.NO_WRAP).size / 1024} KB", color = Muted, style = MaterialTheme.typography.labelSmall)
                            if (audioAttachment) IconButton(onClick = { playVaultAudio(context, attachment) }) {
                                Icon(Icons.Filled.PlayArrow, "پخش فایل صوتی", tint = Gold)
                            }
                        }
                        if (attachment.mimeType.startsWith("image/")) {
                            val imageBytes = remember(attachment.dataBase64) { Base64.decode(attachment.dataBase64, Base64.NO_WRAP) }
                            val imageBitmap = remember(attachment.dataBase64) { BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)?.asImageBitmap() }
                            if (imageBitmap != null) Image(bitmap = imageBitmap, contentDescription = attachment.name, modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp), contentScale = ContentScale.Fit)
                        }
                        if (attachment.mimeType == "text/plain") {
                            val textPreview = remember(attachment.dataBase64) { String(Base64.decode(attachment.dataBase64, Base64.NO_WRAP), Charsets.UTF_8) }
                            Text(textPreview.take(1200), color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                IconButton(onClick = toggle) { Icon(if (reveal) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "نمایش یا مخفی‌سازی یادداشت", tint = Gold) }
            } else if (entry.username.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("شناسه: ${entry.username}", color = Muted, modifier = Modifier.weight(1f))
                    IconButton(onClick = { copyText("شناسه", entry.username) }) {
                        Icon(Icons.Filled.ContentCopy, "کپی شناسه", tint = Gold)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (reveal) entry.secret else "••••••••", color = Cream, modifier = Modifier.weight(1f))
                if (reveal && entry.secret.isNotBlank()) IconButton(onClick = { copyText("رمز", entry.secret) }) {
                    Icon(Icons.Filled.ContentCopy, "کپی رمز", tint = Gold)
                }
                IconButton(onClick = toggle) {
                    Icon(if (reveal) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        "نمایش یا پنهان کردن رمز", tint = Gold)
                }
            }
        }
        if (entry.cardPhoto.isNotBlank() && (!isBankCard || bankExpanded)) {
            val photoBytes = remember(entry.cardPhoto) { Base64.decode(entry.cardPhoto, Base64.NO_WRAP) }
            val photoBitmap = remember(entry.cardPhoto) { BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.size)?.asImageBitmap() }
            if (photoBitmap != null) Image(bitmap = photoBitmap, contentDescription = "عکس کارت بانکی ${entry.title}",
                modifier = Modifier.fillMaxWidth().height(84.dp), contentScale = ContentScale.Fit)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.PhotoCamera, null, tint = Gold)
                Text("عکس کارت بانکی ذخیره شده", color = Gold, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (!isBankCard || bankExpanded) {
            if (entry.note.isNotBlank()) Text(entry.note, color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("بروزرسانی: ${date(entry.updatedAt)}", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                if (isBankCard) IconButton(onClick = edit) { Icon(Icons.Filled.Edit, "ویرایش کارت بانکی", tint = Muted) }
                TextButton(onClick = delete) { Icon(Icons.Filled.DeleteOutline, null); Text("حذف") }
            }
        }
    }
}
@Composable
private fun ReportRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Muted); Text(value, color = Cream, fontWeight = FontWeight.SemiBold)
    }
}
private fun date(time: Long): String = SimpleDateFormat("yyyy/MM/dd - HH:mm", Locale("fa", "IR")).format(Date(time))
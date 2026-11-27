package br.com.psdurco.onviflocalcam

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Persistência local com credenciais criptografadas (AES-GCM via Android Keystore),
 * importação/exportação de configurações e proteção opcional por PIN.
 *
 * - As credenciais nunca são gravadas em texto puro.
 * - A exportação, por padrão, não inclui credenciais.
 */
class Store(private val context: Context) {

    private val prefs = context.getSharedPreferences("onviflocalcam", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_ALIAS = "onviflocalcam_cameras"
        private const val KEY_DATA = "data"
        private const val KEY_LAST_LAYOUT = "last_layout"
        private const val KEY_LAST_CAMERAS = "last_cameras"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_AUTOSTART = "autostart"
    }

    // ---------------------------------------------------------------------
    // Criptografia
    // ---------------------------------------------------------------------

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
        }.generateKey()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return cipher.iv + cipher.doFinal(plain)
    }

    private fun decrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = data.copyOfRange(0, 12)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(data, 12, data.size - 12)
    }

    // ---------------------------------------------------------------------
    // Câmeras
    // ---------------------------------------------------------------------

    fun saveCameras(cameras: List<Camera>) {
        val arr = JSONArray()
        cameras.forEach { arr.put(cameraToJson(it)) }
        val enc = encrypt(arr.toString().toByteArray(Charsets.UTF_8))
        prefs.edit().putString(KEY_DATA, Base64.encodeToString(enc, Base64.NO_WRAP)).apply()
    }

    fun loadCameras(): List<Camera> {
        val raw = prefs.getString(KEY_DATA, null) ?: return emptyList()
        return runCatching {
            val bytes = Base64.decode(raw, Base64.NO_WRAP)
            val json = JSONArray(String(decrypt(bytes), Charsets.UTF_8))
            (0 until json.length()).map { cameraFromJson(json.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    private fun cameraToJson(c: Camera): JSONObject = JSONObject()
        .put("id", c.id)
        .put("name", c.name)
        .put("endpoint", c.endpoint)
        .put("rtspUrl", c.rtspUrl)
        .put("rtspUrlSecondary", c.rtspUrlSecondary)
        .put("user", c.user)
        .put("password", c.password)
        .put("favorite", c.favorite)

    private fun cameraFromJson(o: JSONObject): Camera = Camera(
        id = o.optString("id").ifEmpty { java.util.UUID.randomUUID().toString() },
        name = o.optString("name", "Câmera"),
        endpoint = o.optString("endpoint", ""),
        rtspUrl = o.optString("rtspUrl", ""),
        rtspUrlSecondary = o.optString("rtspUrlSecondary", ""),
        user = o.optString("user", ""),
        password = o.optString("password", ""),
        favorite = o.optBoolean("favorite", false)
    )

    // ---------------------------------------------------------------------
    // Último layout e favoritos (não sensíveis)
    // ---------------------------------------------------------------------

    fun saveLastLayout(cameraIds: List<String>) {
        prefs.edit().putString(KEY_LAST_CAMERAS, cameraIds.joinToString(",")).apply()
    }

    fun lastCameraIds(): List<String> =
        prefs.getString(KEY_LAST_CAMERAS, null)?.split(',')?.filter { it.isNotBlank() }.orEmpty()

    fun saveLayoutSize(size: Int) {
        prefs.edit().putInt(KEY_LAST_LAYOUT, size).apply()
    }

    fun lastLayoutSize(): Int = prefs.getInt(KEY_LAST_LAYOUT, 0)

    fun setAutostart(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTOSTART, enabled).apply()
    }

    fun isAutostart(): Boolean = prefs.getBoolean(KEY_AUTOSTART, false)

    // ---------------------------------------------------------------------
    // Importação / Exportação
    // ---------------------------------------------------------------------

    /** Exporta em JSON. Por padrão, omite credenciais (usuário/senha). */
    fun export(includeCredentials: Boolean): String {
        val arr = JSONArray()
        loadCameras().forEach { c ->
            val o = cameraToJson(c)
            if (!includeCredentials) {
                o.remove("user")
                o.remove("password")
            }
            arr.put(o)
        }
        return arr.toString(2)
    }

    /** Importa câmeras de um JSON exportado. Substitui a lista atual. */
    fun importCameras(jsonText: String, includeCredentials: Boolean): Int {
        val arr = JSONArray(jsonText)
        val parsed = (0 until arr.length()).map { cameraFromJson(arr.getJSONObject(it)) }
        val cleaned = parsed.filter { Validation.isValidRtsp(it.rtspUrl) }
        saveCameras(cleaned)
        return cleaned.size
    }

    // ---------------------------------------------------------------------
    // PIN
    // ---------------------------------------------------------------------

    fun hasPin(): Boolean = prefs.getString(KEY_PIN_HASH, null) != null

    fun setPin(pin: String) {
        if (pin.isEmpty()) {
            prefs.edit().remove(KEY_PIN_HASH).remove(KEY_PIN_SALT).apply()
            return
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_HASH, hashPin(pin, salt))
            .apply()
    }

    /** Indica se a câmera padrão já foi semeada na primeira execução. */
    fun isSeeded(): Boolean = prefs.getBoolean("seeded", false)

    fun setSeeded() {
        prefs.edit().putBoolean("seeded", true).apply()
    }

    fun checkPin(pin: String): Boolean {
        val hash = prefs.getString(KEY_PIN_HASH, null) ?: return true
        val salt = prefs.getString(KEY_PIN_SALT, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return false
        return MessageDigest.isEqual(hash.toByteArray(), hashPin(pin, salt).toByteArray())
    }

    private fun hashPin(pin: String, salt: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(salt + pin.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }
}

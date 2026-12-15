package dev.nkanf.picostore.spatial.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import dev.nkanf.picostore.spatial.sdk.PicoAuth
import dev.nkanf.picostore.spatial.sdk.StoreRegion
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class LoginMethod(val labelZh: String) {
    EMAIL_OTP("邮箱验证码"),
    EMAIL_PASSWORD("邮箱密码登录"),
    CF_MIRROR_OTP("CF 节点邮箱验证"),
    SMS_OTP("短信验证码"),
    OFFICIAL_WEB_SSO("官方网页登录");

    companion object {
        fun fromName(name: String?): LoginMethod =
            entries.firstOrNull { it.name == name } ?: EMAIL_OTP
    }
}

data class SignedInAccount(
    val region: StoreRegion,
    val auth: PicoAuth,
    val displayLabel: String,
    val loginMethod: LoginMethod,
    val savedAtEpochMs: Long = System.currentTimeMillis(),
)

/**
 * Persists CN and Global sessions independently using AndroidKeyStore AES-256-GCM.
 * Both regions can stay signed in simultaneously without overwriting each other.
 */
class DualAccountStore(context: Context) {
    private val appContext = context.applicationContext
    private val alias = "dev.nkanf.picostore.spatial.session.v1"

    private fun sessionFile(region: StoreRegion): AtomicFile =
        AtomicFile(File(appContext.noBackupFilesDir, "pico-session-${region.wireName}.bin"))

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun secretKey(): SecretKey {
        val existing = keyStore().getKey(alias, null)
        if (existing is SecretKey) return existing
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generateKey()
        }
    }

    private fun hasFile(file: AtomicFile): Boolean =
        file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()

    @Synchronized
    fun save(account: SignedInAccount) {
        val payload = encodeSession(account).toByteArray(Charsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val sealed = byteArrayOf(1) + cipher.iv + cipher.doFinal(payload)
        val file = sessionFile(account.region)
        val stream = file.startWrite()
        try {
            stream.write(sealed)
            file.finishWrite(stream)
        } catch (error: Exception) {
            file.failWrite(stream)
            throw error
        }
    }

    @Synchronized
    fun load(region: StoreRegion): SignedInAccount? {
        val file = sessionFile(region)
        if (!hasFile(file)) return null
        val sealed = file.readFully()
        if (sealed.size < 29 || sealed[0] != 1.toByte()) return null
        val key = keyStore().getKey(alias, null) as? SecretKey ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed.copyOfRange(1, 13)))
        val jsonText = cipher.doFinal(sealed.copyOfRange(13, sealed.size)).toString(Charsets.UTF_8)
        return decodeSession(jsonText, region)
    }

    @Synchronized
    fun clear(region: StoreRegion) {
        sessionFile(region).delete()
    }

    companion object {
        internal fun encodeSession(account: SignedInAccount): String {
            val cookiesObj = JSONObject()
            account.auth.cookies.forEach { (k, v) -> cookiesObj.put(k, v) }
            return JSONObject()
                .put("region", account.region.wireName)
                .put("uid", account.auth.uid)
                .put("token", account.auth.token)
                .put("cookies", cookiesObj)
                .put("cfSessionToken", account.auth.cfSessionToken)
                .put("displayLabel", account.displayLabel)
                .put("loginMethod", account.loginMethod.name)
                .put("savedAt", account.savedAtEpochMs)
                .toString()
        }

        internal fun decodeSession(jsonText: String, expectedRegion: StoreRegion): SignedInAccount? {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
            val cookiesObj = root.optJSONObject("cookies")
            val cookies = linkedMapOf<String, String>()
            if (cookiesObj != null) {
                cookiesObj.keys().forEach { key ->
                    val v = cookiesObj.optString(key)
                    if (v.isNotBlank()) cookies[key] = v
                }
            }
            val auth = PicoAuth(
                uid = root.optString("uid", "0"),
                token = root.optString("token", ""),
                cookies = cookies,
                region = expectedRegion,
                cfSessionToken = root.optString("cfSessionToken", ""),
            )
            if (!auth.isUsable) return null
            return SignedInAccount(
                region = expectedRegion,
                auth = auth,
                displayLabel = root.optString("displayLabel").ifBlank { "UID ${auth.uid}" },
                loginMethod = LoginMethod.fromName(root.optString("loginMethod")),
                savedAtEpochMs = root.optLong("savedAt", 0L),
            )
        }
    }
}

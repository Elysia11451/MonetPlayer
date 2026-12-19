package top.yg.monetplayer.netease

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 当前登录的网易云账号。 */
data class NeteaseProfile(
    val userId: Long,
    val nickname: String,
    val vipType: Int,
    val avatarUrl: String?,
)

/**
 * 网易云登录态的本地保存。
 *
 * Cookie 用 Android Keystore 里的 AES-GCM 密钥加密后再落 SharedPreferences，
 * 密钥本身不进应用内存、也不随备份导出（应用已关 allowBackup）。
 */
object NeteaseSession {

    private const val PREFS = "netease_session"
    private const val KEY_AUTH = "auth_blob"
    private const val ALIAS = "monet.netease.auth"

    private var prefs: SharedPreferences? = null

    @Volatile
    private var cookieValue: String? = null

    private val _profile = MutableStateFlow<NeteaseProfile?>(null)
    val profile: StateFlow<NeteaseProfile?> = _profile

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        restore()
    }

    fun cookie(): String? = cookieValue?.takeIf { it.isNotBlank() }

    fun isLoggedIn(): Boolean = cookie() != null && _profile.value != null

    fun save(cookie: String, profile: NeteaseProfile) {
        cookieValue = cookie
        _profile.value = profile
        val json = JSONObject()
            .put("cookie", cookie)
            .put("userId", profile.userId)
            .put("nickname", profile.nickname)
            .put("vipType", profile.vipType)
            .put("avatarUrl", profile.avatarUrl ?: JSONObject.NULL)
        runCatching {
            val sealed = encrypt(json.toString())
            prefs?.edit()?.putString(KEY_AUTH, sealed)?.apply()
        }
    }

    fun logout() {
        cookieValue = null
        _profile.value = null
        runCatching { prefs?.edit()?.remove(KEY_AUTH)?.apply() }
        // WebView 的 Cookie / WebStorage 是另一份独立登录态，只清加密存储并不能真正退出。
        runCatching {
            val cookies = CookieManager.getInstance()
            cookies.removeAllCookies { cookies.flush() }
        }
        runCatching { WebStorage.getInstance().deleteAllData() }
        // 账号相关的内存缓存（推荐、我的歌单、播放地址）不能跨账号复用。
        runCatching { NeteaseClient.clearHomeCache() }
        runCatching { NeteaseClient.clearUrlCache() }
    }

    private fun restore() {
        val sealed = prefs?.getString(KEY_AUTH, null) ?: return
        runCatching {
            val json = JSONObject(decrypt(sealed))
            val cookie = json.optString("cookie").takeIf { it.isNotBlank() } ?: return
            val profile = NeteaseProfile(
                userId = json.optLong("userId"),
                nickname = json.optString("nickname"),
                vipType = json.optInt("vipType"),
                avatarUrl = json.optString("avatarUrl").takeIf { it.isNotBlank() },
            )
            if (profile.userId <= 0L) return
            cookieValue = cookie
            _profile.value = profile
        }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val body = cipher.doFinal(text.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(body, Base64.NO_WRAP)
    }

    private fun decrypt(sealed: String): String {
        val parts = sealed.split(":")
        require(parts.size == 2)
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val body = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(body), Charsets.UTF_8)
    }
}

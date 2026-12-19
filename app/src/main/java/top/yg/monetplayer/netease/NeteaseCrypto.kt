package top.yg.monetplayer.netease

import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 网易云网页端 / 客户端接口的请求加密。
 *
 * 全部是公开算法里的固定参数，纯 JDK 实现，不引第三方库：
 * - weapi：AES-128-CBC 两层 + 无填充 RSA
 * - eapi：AES-128-ECB + md5 签名
 * - linuxapi：AES-128-ECB
 */
object NeteaseCrypto {

    private const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val IV = "0102030405060708"
    private const val LINUX_KEY = "rFgB&h#%2?^eDg:Q"
    private const val EAPI_KEY = "e82ckenh8dichen8"
    private const val PUBLIC_KEY_PEM =
        "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDgtQn2JZ34ZC28NWYpAUd98iZ37BUrX/aKzmFb" +
            "t7clFSs6sXqHauqKWqdtLkF2KexO40H1YTX8z2lSgBBOAxLsvaklV8k4cBFK9snQXE9/DDaFt6Rr7iVZ" +
            "MldczhC0JNgTz+SHXT6CBHuX3e9SdB1Ua44oncaTWz7OBGLbCiK45wIDAQAB"

    private val random = SecureRandom()

    fun weapi(json: String): Map<String, String> {
        val secret = (1..16).map { BASE62[random.nextInt(BASE62.length)] }.joinToString("")
        val first = aesCbcBase64(json, PRESET_KEY)
        val params = aesCbcBase64(first, secret)
        val encSecKey = rsaNoPadding(secret.reversed())
        return mapOf("params" to params, "encSecKey" to encSecKey)
    }

    fun eapi(path: String, json: String): Map<String, String> {
        val api = path.replace("/eapi", "/api")
        val md5 = md5Hex("nobody${api}use${json}md5forencrypt")
        val data = "$api-36cd479b6b5-$json-36cd479b6b5-$md5"
        return mapOf("params" to aesEcbHex(data, EAPI_KEY))
    }

    fun linuxApi(json: String): Map<String, String> =
        mapOf("eparams" to aesEcbHex(json, LINUX_KEY))

    private fun aesCbcBase64(text: String, key: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "AES"),
            IvParameterSpec(IV.toByteArray(StandardCharsets.UTF_8)),
        )
        return Base64.getEncoder().encodeToString(cipher.doFinal(text.toByteArray(StandardCharsets.UTF_8)))
    }

    private fun aesEcbHex(text: String, key: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "AES"),
        )
        return cipher.doFinal(text.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02X".format(it) }
    }

    /** 无填充 RSA：直接做 m^e mod n，然后把结果补成定长十六进制。 */
    private fun rsaNoPadding(text: String): String {
        val spec = X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY_PEM))
        val key = KeyFactory.getInstance("RSA").generatePublic(spec) as java.security.interfaces.RSAPublicKey
        val m = java.math.BigInteger(1, text.toByteArray(StandardCharsets.UTF_8))
        val r = m.modPow(key.publicExponent, key.modulus)
        val size = (key.modulus.bitLength() + 7) / 8
        var bytes = r.toByteArray()
        if (bytes.size > size) bytes = bytes.copyOfRange(bytes.size - size, bytes.size)
        if (bytes.size < size) bytes = ByteArray(size - bytes.size) + bytes
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun md5Hex(text: String): String =
        MessageDigest.getInstance("MD5")
            .digest(text.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

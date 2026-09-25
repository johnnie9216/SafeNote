package io.github.safenote.data

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** 由密碼推導出的金鑰；一個編輯階段只推導一次，之後每次存檔都很快。 */
class NoteKey internal constructor(val salt: ByteArray, internal val secret: SecretKeySpec)

class WrongPasswordException : Exception("密碼錯誤或檔案已損毀")

/**
 * 加密檔格式 (.hcke)：
 *   "HCKE1"(5 bytes) | salt(16) | iv(12) | AES-256-GCM 密文 + 128-bit 驗證標籤
 * 金鑰：PBKDF2-HMAC-SHA256，210,000 次迭代。
 * 檔案在硬碟上永遠是密文，用檔案總管或電腦打開也看不到內容。
 */
object NoteCrypto {
    private val MAGIC = "HCKE1".toByteArray(Charsets.US_ASCII)
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private val HEADER = MAGIC.size + SALT_LEN + IV_LEN
    private const val ITERATIONS = 210_000
    private val random = SecureRandom()

    fun isEncrypted(data: ByteArray): Boolean =
        data.size > HEADER && data.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    /** 設定新密碼時使用：產生新的隨機 salt */
    fun newKey(password: String): NoteKey {
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        return NoteKey(salt, derive(password, salt))
    }

    /** 開啟既有加密檔時使用：沿用檔案裡的 salt，並驗證密碼 */
    fun keyForFile(data: ByteArray, password: String): NoteKey {
        if (!isEncrypted(data)) throw WrongPasswordException()
        val salt = data.copyOfRange(MAGIC.size, MAGIC.size + SALT_LEN)
        val key = NoteKey(salt, derive(password, salt))
        decrypt(data, key)
        return key
    }

    fun encrypt(plain: String, key: NoteKey): ByteArray {
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key.secret, GCMParameterSpec(128, iv))
        c.updateAAD(MAGIC)
        c.updateAAD(key.salt)
        return MAGIC + key.salt + iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
    }

    fun decrypt(data: ByteArray, key: NoteKey): String {
        if (!isEncrypted(data)) throw WrongPasswordException()
        val salt = data.copyOfRange(MAGIC.size, MAGIC.size + SALT_LEN)
        if (!salt.contentEquals(key.salt)) throw WrongPasswordException()
        val iv = data.copyOfRange(MAGIC.size + SALT_LEN, HEADER)
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key.secret, GCMParameterSpec(128, iv))
            c.updateAAD(MAGIC)
            c.updateAAD(salt)
            String(c.doFinal(data, HEADER, data.size - HEADER), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            throw WrongPasswordException()
        }
    }

    private fun derive(password: String, salt: ByteArray): SecretKeySpec {
        val chars = password.toCharArray()
        val spec = PBEKeySpec(chars, salt, ITERATIONS, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }
}

package com.spectre.vpn

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chiffrement des données sensibles stockées sur l'appareil (token, configuration MTN).
 * La clé vit dans l'Android Keystore : elle ne peut pas être copiée hors de l'appareil.
 */
object SecureStore {

    private const val ALIAS = "spectre_store_key"
    private const val PROVIDER = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER)
        ks.load(null)
        val existing = ks.getKey(ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    /** Retourne "e:" + iv + ":" + données (base64). En cas d'échec du Keystore, renvoie null. */
    fun encrypt(plain: String): String? {
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val iv = cipher.iv
            val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            "e:" + Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(data, Base64.NO_WRAP)
        } catch (e: Exception) {
            null
        }
    }

    fun decrypt(stored: String): String? {
        return try {
            if (!stored.startsWith("e:")) return null
            val parts = stored.split(":")
            if (parts.size != 3) return null
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val data = Base64.decode(parts[2], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }
}

/**
 * Fichier de profil personnel (extension .spectre) : il n'est lisible que par cette application,
 * car il est chiffré avec un secret contenu dans l'application.
 */
object ProfileFile {

    private const val MAGIC = "SPECTRE1:"      // fichier sans mot de passe
    private const val MAGIC_PW = "SPECTRE2:"   // fichier protégé par mot de passe
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    private fun fileKey(password: String?, salt: ByteArray?): SecretKeySpec {
        if (password == null || salt == null) {
            val digest = MessageDigest.getInstance("SHA-256")
            return SecretKeySpec(digest.digest(Secrets.FILE_SECRET.toByteArray(Charsets.UTF_8)), "AES")
        }
        val spec = PBEKeySpec((password + "|" + Secrets.FILE_SECRET).toCharArray(), salt, 120000, 256)
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(key, "AES")
    }

    /** Vrai si le fichier demande un mot de passe pour être ouvert. */
    fun isProtected(sealed: String): Boolean = sealed.trim().startsWith(MAGIC_PW)

    fun seal(plain: String, password: String? = null): String {
        val iv = ByteArray(12)
        SecureRandom().nextBytes(iv)
        val salt = if (password != null) ByteArray(16).also { SecureRandom().nextBytes(it) } else null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, fileKey(password, salt), GCMParameterSpec(128, iv))
        val data = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return if (salt == null) {
            MAGIC + Base64.encodeToString(iv + data, Base64.NO_WRAP)
        } else {
            MAGIC_PW + Base64.encodeToString(salt + iv + data, Base64.NO_WRAP)
        }
    }

    /** Retourne le contenu en clair, ou null (fichier invalide ou mot de passe incorrect). */
    fun open(sealed: String, password: String? = null): String? {
        return try {
            val text = sealed.trim()
            val locked = text.startsWith(MAGIC_PW)
            if (!locked && !text.startsWith(MAGIC)) return null
            if (locked && password == null) return null
            val raw = Base64.decode(text.substring(MAGIC.length), Base64.NO_WRAP)
            val head = if (locked) 28 else 12
            if (raw.size < head + 1) return null
            val salt = if (locked) raw.copyOfRange(0, 16) else null
            val iv = raw.copyOfRange(head - 12, head)
            val data = raw.copyOfRange(head, raw.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, fileKey(password, salt), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }
}

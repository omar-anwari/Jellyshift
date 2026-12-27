package com.omaranwari.jellyshift.auth

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.omaranwari.jellyshift.core.ServerUrl
import kotlinx.coroutines.flow.first
import org.json.JSONException
import org.json.JSONObject
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface StringCipher {
    fun encrypt(plain: String): String

    /** Throws [GeneralSecurityException] if the value can't be decrypted with the current key */
    fun decrypt(encrypted: String): String
}

/** AES-GCM, the key is in Android Keystore and can't be exported */
class KeystoreCipher(private val alias: String = "jellyshift.session") : StringCipher {
    private val key: SecretKey
        get() {
            val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
            (store.getKey(alias, null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).run {
                init(
                    KeyGenParameterSpec.Builder(
                        alias,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build(),
                )
                generateKey()
            }
        }

    override fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
        val body = cipher.doFinal(plain.encodeToByteArray())
        val encoder = Base64.getEncoder()
        return encoder.encodeToString(cipher.iv) + ":" + encoder.encodeToString(body)
    }

    override fun decrypt(encrypted: String): String {
        val parts = encrypted.split(":")
        if (parts.size != 2) throw GeneralSecurityException("Malformed value")
        val decoder = Base64.getDecoder()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, decoder.decode(parts[0])))
        return cipher.doFinal(decoder.decode(parts[1])).decodeToString()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

class EncryptedSessionStore(
    private val dataStore: DataStore<Preferences>,
    private val cipher: StringCipher,
) : SessionStore {
    override suspend fun load(): Session? {
        val encrypted = dataStore.data.first()[KEY] ?: return null
        return try {
            decode(cipher.decrypt(encrypted))
        } catch (_: GeneralSecurityException) {
            null // The key got lost or replaced, so the user has to sign in again
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: JSONException) {
            null
        }
    }

    override suspend fun save(session: Session) {
        val encrypted = cipher.encrypt(encode(session))
        dataStore.edit { it[KEY] = encrypted }
    }

    override suspend fun clear() {
        dataStore.edit { it.remove(KEY) }
    }

    private fun encode(s: Session) = JSONObject()
        .put("url", s.serverUrl.toString())
        .put("serverId", s.serverId)
        .put("serverName", s.serverName)
        .put("userId", s.userId.toString())
        .put("userName", s.userName)
        .put("token", s.accessToken)
        .toString()

    private fun decode(json: String): Session? = JSONObject(json).run {
        Session(
            serverUrl = ServerUrl.parseOrNull(getString("url")) ?: return null,
            serverId = getString("serverId"),
            serverName = getString("serverName"),
            userId = UUID.fromString(getString("userId")),
            userName = getString("userName"),
            accessToken = getString("token"),
        )
    }

    private companion object {
        val KEY = stringPreferencesKey("session")
    }
}

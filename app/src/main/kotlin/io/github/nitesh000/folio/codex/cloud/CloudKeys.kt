package io.github.nitesh000.folio.codex.cloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * API keys, one per provider, encrypted with a key that lives in the phone's Android Keystore (hardware-backed
 * where the phone has it) and never leaves it. A backup restored on another phone can't decrypt them, so keys
 * simply need entering again there.
 */
class CloudKeys(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("cloud_keys", Context.MODE_PRIVATE)

    fun get(provider: String): String? =
        prefs.getString(provider, null)?.let { stored ->
            runCatching {
                val bytes = Base64.decode(stored, Base64.NO_WRAP)
                val cipher = Cipher.getInstance(AES)
                cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, 12))
                String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
            }.getOrNull()
        }

    fun set(
        provider: String,
        key: String?,
    ) {
        if (key.isNullOrBlank()) {
            prefs.edit().remove(provider).apply()
            return
        }
        val cipher = Cipher.getInstance(AES)
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        val out = cipher.iv + cipher.doFinal(key.trim().toByteArray(Charsets.UTF_8))
        prefs.edit().putString(provider, Base64.encodeToString(out, Base64.NO_WRAP)).apply()
    }

    fun has(provider: String): Boolean = prefs.contains(provider)

    private fun secret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec
                .Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    private companion object {
        const val ALIAS = "folio_api_keys"
        const val AES = "AES/GCM/NoPadding"
    }
}

/** Requests and tokens used today, and the optional daily limit. */
class CloudUsage(
    context: Context,
    private val dailyLimit: () -> Int,
) : CloudEngine.Usage {
    private val prefs = context.getSharedPreferences("cloud_usage", Context.MODE_PRIVATE)

    private fun today() = LocalDate.now().toString()

    @Synchronized
    private fun roll() {
        if (prefs.getString("day", null) != today()) {
            prefs
                .edit()
                .putString("day", today())
                .putInt("requests", 0)
                .putLong("tokens", 0)
                .apply()
        }
    }

    val requestsToday: Int get() = roll().let { prefs.getInt("requests", 0) }
    val tokensToday: Long get() = roll().let { prefs.getLong("tokens", 0) }

    @Synchronized
    override fun beforeRequest() {
        roll()
        val limit = dailyLimit()
        val used = prefs.getInt("requests", 0)
        if (limit in 1..used) {
            throw CloudUnavailable(
                "Today's limit of $limit requests is used up.",
                temporary = true,
                resumeAt = RetryHints.nextDay(System.currentTimeMillis(), java.time.ZoneId.systemDefault()),
                kind = CloudUnavailable.Kind.OWN_LIMIT,
            )
        }
        prefs.edit().putInt("requests", used + 1).apply()
    }

    @Synchronized
    override fun recorded(tokens: Int) {
        roll()
        prefs.edit().putLong("tokens", prefs.getLong("tokens", 0) + tokens).apply()
    }
}

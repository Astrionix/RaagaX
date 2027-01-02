package com.music.raaga.data.connect

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import android.util.Base64
import com.music.raaga.auth.EncryptedPrefs
import kotlinx.serialization.builtins.ListSerializer

/**
 * Identity and trusted-peer store for Raaga Connect on Android.
 *
 * Pairing keys live exclusively in Android Keystore-backed encrypted preferences
 * (`EncryptedPrefs.openSecure`). If Keystore storage cannot be opened, [open] returns
 * null and Connect stays disabled rather than storing keys in plaintext.
 */
internal class ConnectStore private constructor(
    private val plain: SharedPreferences,
    private val secure: SharedPreferences,
) {
    val deviceId: String = plain.getString(KEY_ID, null)
        ?: ConnectCrypto.randomId().also { plain.edit().putString(KEY_ID, it).apply() }

    /** High-entropy device registration secret stored only in Keystore-backed EncryptedPrefs. */
    val cloudSecret: String
        @Synchronized
        get() {
            val existing = secure.getString(KEY_CLOUD_SECRET, null)?.takeIf { it.length >= 16 }
            if (existing != null) return existing
            val generated = ConnectCrypto.randomId() + ConnectCrypto.randomId()
            secure.edit().putString(KEY_CLOUD_SECRET, generated).commit()
            return generated
        }

    var enabled: Boolean
        get() = plain.getBoolean(KEY_ENABLED, true)
        set(value) = plain.edit().putBoolean(KEY_ENABLED, value).apply()

    var cloudEnabled: Boolean
        get() = plain.getBoolean(KEY_CLOUD_ENABLED, true)
        set(value) = plain.edit().putBoolean(KEY_CLOUD_ENABLED, value).apply()

    var cloudServerUrl: String?
        get() = plain.getString(KEY_CLOUD_SERVER_URL, null)?.takeIf { it.isNotBlank() }
        set(value) = plain.edit().putString(
            KEY_CLOUD_SERVER_URL,
            value?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() },
        ).apply()

    var customName: String?
        get() = plain.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }
        set(value) = plain.edit().putString(KEY_NAME, value?.trim()?.take(60)?.takeIf { it.isNotEmpty() }).apply()

    fun paired(): List<PairedDevice> =
        secure.getString(KEY_PAIRED, null)
            ?.let { raw ->
                runCatching {
                    ConnectProtocol.json.decodeFromString(ListSerializer(PairedDevice.serializer()), raw)
                }.getOrNull()
            }
            .orEmpty()

    fun find(id: String): PairedDevice? = paired().firstOrNull { it.id == id }

    fun keyOf(id: String): ByteArray? = find(id)?.let {
        runCatching { Base64.decode(it.key, Base64.NO_WRAP) }.getOrNull()
    }

    fun remember(device: PairedDevice) = save(paired().filterNot { it.id == device.id } + device)

    fun rename(id: String, name: String) = save(paired().map { if (it.id == id) it.copy(name = name) else it })

    fun forget(id: String) = save(paired().filterNot { it.id == id })

    private fun save(list: List<PairedDevice>) {
        secure.edit()
            .putString(KEY_PAIRED, ConnectProtocol.json.encodeToString(ListSerializer(PairedDevice.serializer()), list))
            .commit()
    }

    companion object {
        private const val PLAIN = "raaga_connect"
        private const val SECURE = "raaga_connect_secure"
        private const val KEY_ID = "device_id"
        private const val KEY_CLOUD_SECRET = "cloud_secret"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_CLOUD_ENABLED = "cloud_enabled"
        private const val KEY_CLOUD_SERVER_URL = "cloud_server_url"
        private const val KEY_NAME = "name"
        private const val KEY_PAIRED = "paired"

        /** Returns null if encrypted Keystore prefs are unavailable (fail closed). */
        fun open(context: Context): ConnectStore? {
            val secure = EncryptedPrefs.openSecure(context, SECURE) ?: return null
            return ConnectStore(context.getSharedPreferences(PLAIN, Context.MODE_PRIVATE), secure)
        }

        fun systemName(context: Context): String {
            val named = runCatching {
                Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            }.getOrNull()?.trim()
            if (!named.isNullOrEmpty()) return named
            val model = Build.MODEL.orEmpty()
            val maker = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.titlecase() }
            return if (maker.isBlank() || model.startsWith(maker, ignoreCase = true)) model else "$maker $model"
        }
    }
}

package com.music.raaga.data.connect

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions

/**
 * Optional OS keystore wrapper (e.g., Windows DPAPI via JNA in desktopApp).
 */
interface ConnectSecretProtector {
    fun seal(plain: String): SealedBlob
    fun unseal(blob: SealedBlob): String?
}

@Serializable
data class SealedBlob(val sealed: Boolean, val data: String)

object PlainSecretProtector : ConnectSecretProtector {
    override fun seal(plain: String): SealedBlob = SealedBlob(sealed = false, data = plain)
    override fun unseal(blob: SealedBlob): String? = if (!blob.sealed) blob.data else null
}

/**
 * Desktop Connect identity & paired-phone store persisted atomically as JSON.
 */
class ConnectStore(
    private val file: File = defaultStoreFile(),
    private val protector: ConnectSecretProtector = PlainSecretProtector,
) {
    @Serializable
    private data class Stored(
        val deviceId: String? = null,
        val name: String? = null,
        val form: String? = null,
        val enabled: Boolean? = null,
        val cloudEnabled: Boolean? = null,
        val cloudServerUrl: String? = null,
        val phones: SealedBlob? = null,
        val cloudSecret: SealedBlob? = null,
    )

    private var stored: Stored = loadStored()
    private var phones: List<PairedDevice> = loadPhones(stored.phones)

    val deviceId: String
        @Synchronized
        get() = stored.deviceId ?: ConnectCrypto.randomId().also { save(stored.copy(deviceId = it)) }

    val cloudSecret: String
        @Synchronized
        get() {
            val existing = stored.cloudSecret?.let(protector::unseal)?.takeIf { it.length >= 16 }
            if (existing != null) return existing
            val generated = ConnectCrypto.randomId() + ConnectCrypto.randomId()
            save(stored.copy(cloudSecret = protector.seal(generated)))
            return generated
        }

    var enabled: Boolean
        get() = stored.enabled != false
        set(value) = save(stored.copy(enabled = value))

    var cloudEnabled: Boolean
        get() = stored.cloudEnabled != false
        set(value) = save(stored.copy(cloudEnabled = value))

    var cloudServerUrl: String?
        get() = stored.cloudServerUrl?.takeIf { it.isNotBlank() }
        set(value) = save(
            stored.copy(cloudServerUrl = value?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }),
        )

    var customName: String?
        get() = stored.name?.takeIf { it.isNotBlank() }
        set(value) = save(stored.copy(name = value?.trim()?.take(60)?.takeIf { it.isNotEmpty() }))

    var form: String
        get() = stored.form ?: "laptop"
        set(value) = save(stored.copy(form = value))

    @Synchronized
    fun paired(): List<PairedDevice> = phones

    @Synchronized
    fun find(id: String): PairedDevice? = phones.firstOrNull { it.id == id }

    @Synchronized
    fun remember(device: PairedDevice) {
        phones = phones.filterNot { it.id == device.id } + device
        savePhones()
    }

    @Synchronized
    fun updateLocation(id: String, host: String, port: Int, name: String) {
        val cur = phones.firstOrNull { it.id == id } ?: return
        if (cur.host == host && cur.port == port && cur.name == name) return
        phones = phones.map { if (it.id == id) it.copy(host = host, port = port, name = name) else it }
        savePhones()
    }

    @Synchronized
    fun rename(id: String, name: String) {
        phones = phones.map { if (it.id == id) it.copy(name = name) else it }
        savePhones()
    }

    @Synchronized
    fun forget(id: String) {
        phones = phones.filterNot { it.id == id }
        savePhones()
    }

    private fun savePhones() {
        val raw = ConnectProtocol.json.encodeToString(ListSerializer(PairedDevice.serializer()), phones)
        save(stored.copy(phones = protector.seal(raw)))
    }

    private fun loadStored(): Stored = runCatching {
        if (!file.isFile) return Stored()
        ConnectProtocol.json.decodeFromString(Stored.serializer(), file.readText(Charsets.UTF_8))
    }.getOrDefault(Stored())

    private fun loadPhones(blob: SealedBlob?): List<PairedDevice> {
        val raw = blob?.let(protector::unseal) ?: return emptyList()
        return runCatching {
            ConnectProtocol.json.decodeFromString(ListSerializer(PairedDevice.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun save(next: Stored) {
        stored = next
        runCatching {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(ConnectProtocol.json.encodeToString(Stored.serializer(), next), Charsets.UTF_8)
            runCatching {
                Files.setPosixFilePermissions(tmp.toPath(), PosixFilePermissions.fromString("rw-------"))
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    companion object {
        fun defaultStoreFile(): File {
            val os = System.getProperty("os.name", "").lowercase()
            val base = when {
                os.contains("win") -> System.getenv("APPDATA")?.let(::File) ?: File(System.getProperty("user.home"), "AppData/Roaming")
                os.contains("mac") -> File(System.getProperty("user.home"), "Library/Application Support")
                else -> System.getenv("XDG_CONFIG_HOME")?.let(::File) ?: File(System.getProperty("user.home"), ".config")
            }
            return File(File(base, "Raaga"), "connect.json")
        }
    }
}

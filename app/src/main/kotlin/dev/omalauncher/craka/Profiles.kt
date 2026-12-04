package dev.omalauncher.craka

import android.content.Context
import android.net.Uri
import dev.omalauncher.BuildConfig
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class ServerProfile(
    val id: String = UUID.randomUUID().toString(),
    val label: String = "",
    val host: String = "",
    val port: String = "22",
    val user: String = "",
    val fingerprint: String = "",
    val directory: String = ".",
) {
    val connectable: Boolean
        get() = label.isNotBlank() && HOST.matches(host) && (port.toIntOrNull() ?: 0) in 1..65535 &&
            user.isNotBlank() && user.none(Char::isISOControl) && FINGERPRINT.matches(fingerprint) &&
            directory.isNotBlank() && directory.none(Char::isISOControl)

    fun json() = JSONObject().put("id", id).put("label", label).put("host", host).put("port", port)
        .put("user", user).put("fingerprint", fingerprint).put("directory", directory)

    companion object {
        private val HOST = Regex("([A-Za-z0-9][A-Za-z0-9.-]{0,252}|[0-9A-Fa-f:]{2,45})")
        private val FINGERPRINT = Regex("SHA256:[A-Za-z0-9+/]{43}")

        fun fromJson(value: JSONObject) = ServerProfile(
            value.getString("id"), value.getString("label"), value.optString("host"), value.optString("port", "22"),
            value.optString("user"), value.optString("fingerprint"), value.optString("directory", "."),
        )
    }
}

internal data class ServerSecret(val passphrase: String = "", val privateKey: String = "")

internal class Vault(context: Context) {
    private val dir = File(context.noBackupFilesDir, "craka-vault")
    private val keys: KeyStore get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun read(name: String): JSONObject? {
        val file = file(name)
        if (!file.baseFile.exists()) return null
        val bytes = file.readFully()
        require(bytes.size >= NONCE_SIZE + 16)
        val key = keys.getKey(ALIAS, null) as SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, NONCE_SIZE))
        cipher.updateAAD(name.encodeToByteArray())
        return JSONObject(cipher.doFinal(bytes, NONCE_SIZE, bytes.size - NONCE_SIZE).decodeToString())
    }

    fun write(name: String, data: JSONObject) {
        check(dir.isDirectory || dir.mkdirs())
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(name.encodeToByteArray())
        check(cipher.iv.size == NONCE_SIZE)
        val blob = cipher.iv + cipher.doFinal(data.toString().encodeToByteArray())
        val file = file(name)
        val out = file.startWrite()
        try {
            out.write(blob)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    fun delete(name: String) = file(name).delete()

    private fun file(name: String): AtomicFile {
        require(name.matches(Regex("[a-z0-9-]+")))
        return AtomicFile(File(dir, name))
    }

    private fun key(): SecretKey = synchronized(lock) {
        (keys.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
                )
            }.generateKey()
    }

    private companion object {
        const val ALIAS = "craka-personal-vault-v1"
        const val NONCE_SIZE = 12
        val lock = Any()
    }
}

internal class ProfileStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("craka-personal", Context.MODE_PRIVATE)
    private val vault = Vault(context)
    private val _profiles = MutableStateFlow(load())
    val profiles = _profiles.asStateFlow()
    private val _active = MutableStateFlow(prefs.getString("active_server", _profiles.value.firstOrNull()?.id))
    val active = _active.asStateFlow()
    val selected get() = _profiles.value.firstOrNull { it.id == _active.value } ?: _profiles.value.firstOrNull()

    fun secret(id: String): ServerSecret {
        val value = vault.read("ssh-$id") ?: return ServerSecret()
        return ServerSecret(value.optString("passphrase"), value.optString("privateKey"))
    }

    fun select(id: String) {
        if (_profiles.value.none { it.id == id }) return
        prefs.edit().putString("active_server", id).apply()
        _active.value = id
    }

    fun save(profile: ServerProfile, secret: ServerSecret) {
        require(profile.connectable)
        vault.write("ssh-" + profile.id, JSONObject().put("passphrase", secret.passphrase).put("privateKey", secret.privateKey))
        val current = _profiles.value
        val updated = if (current.any { it.id == profile.id }) current.map { if (it.id == profile.id) profile else it } else current + profile
        write(updated)
        select(profile.id)
    }

    fun remove(profile: ServerProfile) {
        vault.delete("ssh-" + profile.id)
        val updated = _profiles.value.filterNot { it.id == profile.id }
        write(updated)
        if (_active.value == profile.id) {
            val next = updated.firstOrNull()?.id
            prefs.edit().putString("active_server", next).apply()
            _active.value = next
        }
    }

    private fun write(profiles: List<ServerProfile>) {
        prefs.edit().putString("profiles", JSONArray(profiles.map(ServerProfile::json)).toString()).apply()
        _profiles.value = profiles
    }

    private fun load(): List<ServerProfile> {
        val raw = prefs.getString("profiles", null) ?: return listOf(
            BuildConfig.CRAKA_SITE_PROFILE_ID to BuildConfig.CRAKA_SITE_URL,
            BuildConfig.CRAKA_CRM_PROFILE_ID to BuildConfig.CRAKA_CRM_URL,
        ).mapNotNull { (id, url) ->
            Uri.parse(url).host?.takeIf { id.isNotBlank() }?.let { ServerProfile(id = id, label = it) }
        }
        return runCatching {
            val json = JSONArray(raw)
            (0 until json.length()).map { ServerProfile.fromJson(json.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    companion object {
        @Volatile private var instance: ProfileStore? = null

        fun get(context: Context): ProfileStore =
            instance ?: synchronized(this) { instance ?: ProfileStore(context.applicationContext).also { instance = it } }
    }
}

internal fun sha256Fingerprint(bytes: ByteArray): String = "SHA256:" + Base64.encodeToString(
    java.security.MessageDigest.getInstance("SHA-256").digest(bytes),
    Base64.NO_PADDING or Base64.NO_WRAP,
)

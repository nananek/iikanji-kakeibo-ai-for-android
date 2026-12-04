package work.chromoly.kakeibo.ai.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import work.chromoly.kakeibo.ai.core.AppJson
import work.chromoly.kakeibo.ai.core.AppSettings
import work.chromoly.kakeibo.ai.core.SettingsStore
import work.chromoly.kakeibo.ai.core.TokenStore
import work.chromoly.kakeibo.ai.core.Tokens
import java.io.File
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal inline fun <reified T> readJsonFile(file: File, fallback: T): T = runCatching {
    if (file.isFile && file.length() > 0) {
        AppJson.decodeFromString<T>(file.readText())
    } else {
        fallback
    }
}.getOrDefault(fallback)

internal inline fun <reified T> writeJsonFile(file: File, value: T) {
    file.parentFile?.mkdirs()
    val tmp = File(file.path + ".tmp")
    tmp.writeText(AppJson.encodeToString(value))
    if (!tmp.renameTo(file)) {
        file.delete()
        tmp.renameTo(file)
    }
}

class FileSettingsStore(private val file: File) : SettingsStore {
    private val state = MutableStateFlow(AppSettings())
    private val mutex = Mutex()

    override val settings: StateFlow<AppSettings> = state

    override suspend fun load() {
        withContext(Dispatchers.IO) { state.value = readJsonFile(file, AppSettings()) }
    }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        mutex.withLock {
            val next = transform(state.value)
            state.value = next
            withContext(Dispatchers.IO) { writeJsonFile(file, next) }
        }
    }
}

/**
 * トークンは Android Keystore の AES-GCM 鍵で封をする。鍵は非エクスポートで、
 * 端末のロック解除に紐づく。SharedPreferences には暗号文しか残らない。
 */
class KeystoreTokenStore(context: Context, alias: String = "kakeibo-ai-tokens") : TokenStore {
    private val prefs = context.getSharedPreferences("auth", Context.MODE_PRIVATE)
    private val box = SecretBox(alias)

    override suspend fun read(): Tokens? = withContext(Dispatchers.IO) {
        val blob = prefs.getString(KEY, null) ?: return@withContext null
        runCatching { AppJson.decodeFromString<Tokens>(box.open(blob)) }
            .onFailure { prefs.edit().remove(KEY).apply() }
            .getOrNull()
    }

    override suspend fun write(tokens: Tokens) = withContext(Dispatchers.IO) {
        val sealed = box.seal(AppJson.encodeToString(tokens))
        prefs.edit().putString(KEY, sealed).commit()
        Unit
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        prefs.edit().remove(KEY).commit()
        Unit
    }

    private class SecretBox(private val alias: String) {
        private fun key(): SecretKey {
            val store = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (store.getEntry(alias, null) as? java.security.KeyStore.SecretKeyEntry)?.let {
                return it.secretKey
            }
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            return generator.generateKey()
        }

        fun seal(plain: String): String {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            return Base64.encodeToString(cipher.iv + body, Base64.NO_WRAP)
        }

        fun open(blob: String): String {
            val bytes = Base64.decode(blob, Base64.NO_WRAP)
            val iv = bytes.copyOfRange(0, 12)
            val body = bytes.copyOfRange(12, bytes.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            return String(cipher.doFinal(body), Charsets.UTF_8)
        }
    }

    private companion object {
        const val KEY = "tokens"
    }
}

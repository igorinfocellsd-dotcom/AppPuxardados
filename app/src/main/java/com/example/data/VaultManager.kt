package com.example.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

data class SavedVaultPlaylist(
    val id: String,
    val label: String,
    val url: String,
    val channelCount: Int = 0,
    val lastFetchedAt: Long = 0L,
)

object VaultManager {
    private const val PREFS_NAME = "streampulse_vault"
    private const val KEY_PIN_SALT = "pin_salt"
    private const val KEY_PIN_HASH = "pin_hash"
    private const val KEY_PLAYLISTS = "saved_playlists"

    private val random = SecureRandom()

    fun hasPin(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()
    }

    fun setPin(context: Context, pin: String): Boolean {
        val clean = pin.trim()
        if (clean.length !in 4..6 || !clean.all { it.isDigit() }) return false
        val salt = ByteArray(16).also { random.nextBytes(it) }.toHex()
        val hash = hashPin(clean, salt)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PIN_SALT, salt)
            .putString(KEY_PIN_HASH, hash)
            .apply()
        return true
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val storedHash = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val computed = hashPin(pin.trim(), salt)
        return MessageDigest.isEqual(computed.toByteArray(Charsets.UTF_8), storedHash.toByteArray(Charsets.UTF_8))
    }

    fun resetVault(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
    }

    fun loadSavedPlaylists(context: Context): List<SavedVaultPlaylist> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PLAYLISTS, "[]")
            .orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val url = obj.optString("url", "").trim()
                    if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) continue
                    add(
                        SavedVaultPlaylist(
                            id = obj.optString("id", "vp_$i"),
                            label = obj.optString("label", "Lista M3U+"),
                            url = url,
                            channelCount = obj.optInt("count", 0),
                            lastFetchedAt = obj.optLong("fetchedAt", 0L),
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePlaylist(context: Context, label: String, url: String, channelCount: Int): List<SavedVaultPlaylist> {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) {
            return loadSavedPlaylists(context)
        }
        val cleanLabel = label.trim().take(48).ifEmpty {
            StreamUtils.extractHost(cleanUrl).ifEmpty { "Lista M3U+" }
        }
        val current = loadSavedPlaylists(context).filterNot { it.url.equals(cleanUrl, ignoreCase = true) }
        val entry = SavedVaultPlaylist(
            id = "vp_${System.currentTimeMillis()}",
            label = cleanLabel,
            url = cleanUrl,
            channelCount = channelCount,
            lastFetchedAt = System.currentTimeMillis(),
        )
        val updated = (listOf(entry) + current).take(20)
        persistPlaylists(context, updated)
        return updated
    }

    fun deletePlaylist(context: Context, id: String): List<SavedVaultPlaylist> {
        val updated = loadSavedPlaylists(context).filterNot { it.id == id }
        persistPlaylists(context, updated)
        return updated
    }

    private fun persistPlaylists(context: Context, list: List<SavedVaultPlaylist>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("label", item.label)
                    put("url", item.url)
                    put("count", item.channelCount)
                    put("fetchedAt", item.lastFetchedAt)
                }
            )
        }
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PLAYLISTS, arr.toString())
            .apply()
    }

    private fun hashPin(pin: String, salt: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
        return digest.toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}

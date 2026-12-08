package com.discipline.assistant.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/** All settings live in EncryptedSharedPreferences (AES-256, key in Android Keystore). */
class Prefs private constructor(ctx: Context) {
    private val sp: SharedPreferences = EncryptedSharedPreferences.create(
        ctx,
        "secure_prefs",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var apiKey: String
        get() = sp.getString("api_key", "") ?: ""
        set(v) = sp.edit().putString("api_key", v.trim()).apply()

    var model: String
        get() = sp.getString("model", "claude-sonnet-5-5") ?: "claude-sonnet-5-5"
        set(v) = sp.edit().putString("model", v.trim()).apply()

    var alwaysListening: Boolean
        get() = sp.getBoolean("always_listening", false)
        set(v) = sp.edit().putBoolean("always_listening", v).apply()

    var nudgesEnabled: Boolean
        get() = sp.getBoolean("nudges", true)
        set(v) = sp.edit().putBoolean("nudges", v).apply()

    var nudgeLeadMin: Int
        get() = sp.getInt("nudge_lead", 10)
        set(v) = sp.edit().putInt("nudge_lead", v).apply()

    var alarmsJson: String
        get() = sp.getString("alarms", "[]") ?: "[]"
        set(v) = sp.edit().putString("alarms", v).apply()

    /** Apps whose notification CONTENT may be read and sent to Claude. Empty by default. */
    val readPackages: Set<String> get() = sp.getStringSet("read_pkgs", emptySet()) ?: emptySet()

    /** Apps Claude may reply in (only after you confirm each draft by voice). */
    val replyPackages: Set<String> get() = sp.getStringSet("reply_pkgs", emptySet()) ?: emptySet()

    /** Package names (no content) of apps that have posted notifications, so Settings can list them. */
    val seenPackages: Set<String> get() = sp.getStringSet("seen_pkgs", emptySet()) ?: emptySet()

    fun setRead(pkg: String, on: Boolean) {
        sp.edit().putStringSet("read_pkgs", readPackages.toMutableSet().apply { if (on) add(pkg) else remove(pkg) }).apply()
        if (!on) setReply(pkg, false)
    }

    fun setReply(pkg: String, on: Boolean) {
        sp.edit().putStringSet("reply_pkgs", replyPackages.toMutableSet().apply { if (on) add(pkg) else remove(pkg) }).apply()
    }

    fun markSeen(pkg: String) {
        val cur = seenPackages
        if (pkg !in cur) sp.edit().putStringSet("seen_pkgs", cur + pkg).apply()
    }

    fun wipe() = sp.edit().clear().apply()

    companion object {
        @Volatile private var inst: Prefs? = null
        fun get(ctx: Context): Prefs = inst ?: synchronized(this) {
            inst ?: Prefs(ctx.applicationContext).also { inst = it }
        }
    }
}

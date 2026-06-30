package com.example.data

import android.content.Context
import android.content.SharedPreferences

class SettingsManager(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("settings_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_SMTP_HOST = "smtp_host"
        private const val KEY_SMTP_PORT = "smtp_port"
        private const val KEY_SMTP_USER = "smtp_user"
        private const val KEY_SMTP_PASS = "smtp_pass"
        private const val KEY_SENDER_EMAIL = "sender_email"
        private const val KEY_RECEIVER_EMAIL = "receiver_email"
        private const val KEY_INTERVAL_MINUTES = "interval_minutes"
        private const val KEY_ENABLE_AUDIO = "enable_audio"
        private const val KEY_SESSION_ACTIVE = "session_active"
        private const val KEY_SIMULATION_MODE = "simulation_mode"
    }

    var smtpHost: String
        get() = prefs.getString(KEY_SMTP_HOST, "smtp.gmail.com") ?: "smtp.gmail.com"
        set(value) = prefs.edit().putString(KEY_SMTP_HOST, value).apply()

    var smtpPort: String
        get() = prefs.getString(KEY_SMTP_PORT, "465") ?: "465"
        set(value) = prefs.edit().putString(KEY_SMTP_PORT, value).apply()

    var smtpUser: String
        get() = prefs.getString(KEY_SMTP_USER, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SMTP_USER, value).apply()

    var smtpPass: String
        get() = prefs.getString(KEY_SMTP_PASS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SMTP_PASS, value).apply()

    var senderEmail: String
        get() = prefs.getString(KEY_SENDER_EMAIL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_SENDER_EMAIL, value).apply()

    var receiverEmail: String
        get() = prefs.getString(KEY_RECEIVER_EMAIL, "ragulyogesh7@gmail.com") ?: "ragulyogesh7@gmail.com"
        set(value) = prefs.edit().putString(KEY_RECEIVER_EMAIL, value).apply()

    var intervalMinutes: Int
        get() = prefs.getInt(KEY_INTERVAL_MINUTES, 20)
        set(value) = prefs.edit().putInt(KEY_INTERVAL_MINUTES, value).apply()

    var enableAudio: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_AUDIO, false)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_AUDIO, value).apply()

    var isSessionActive: Boolean
        get() = prefs.getBoolean(KEY_SESSION_ACTIVE, false)
        set(value) = prefs.edit().putBoolean(KEY_SESSION_ACTIVE, value).apply()

    var isSimulationMode: Boolean
        get() = prefs.getBoolean(KEY_SIMULATION_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_SIMULATION_MODE, value).apply()

    fun isSmtpConfigured(): Boolean {
        return smtpHost.isNotEmpty() && smtpPort.isNotEmpty() && smtpUser.isNotEmpty() && smtpPass.isNotEmpty()
    }
}

package com.fluidisland.app.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

private val Context.fluidStore: DataStore<Preferences> by preferencesDataStore(name = "fluid_settings")

/**
 * All settings live in one JSON blob inside DataStore. The in-memory StateFlow is the source of truth for the UI
 * (so reads never touch disk), and writes are queued on a background scope.
 */
object SettingsRepository {
    private val KEY = stringPreferencesKey("settings_json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _flow = MutableStateFlow(IslandSettings())
    private lateinit var appContext: Context

    val flow: StateFlow<IslandSettings> = _flow.asStateFlow()
    val current: IslandSettings get() = _flow.value

    fun init(context: Context) {
        appContext = context.applicationContext
        // One small blocking read at start-up so no consumer ever sees the defaults by mistake.
        val raw = runBlocking(Dispatchers.IO) {
            try {
                appContext.fluidStore.data.first()[KEY]
            } catch (e: Exception) {
                null
            }
        }
        if (raw != null) {
            try {
                _flow.value = settingsFromJson(JSONObject(raw))
            } catch (e: Exception) {
                // corrupted blob: keep defaults
            }
        }
    }

    fun update(block: (IslandSettings) -> IslandSettings) {
        val next = block(_flow.value)
        _flow.value = next
        persist(next)
    }

    private fun persist(s: IslandSettings) {
        val json = s.toJson().toString()
        scope.launch {
            try {
                appContext.fluidStore.edit { it[KEY] = json }
            } catch (e: Exception) {
                // best effort
            }
        }
    }

    fun exportJson(): String = _flow.value.toJson().toString(2)

    /** @return null when OK, otherwise an error message */
    fun importJson(text: String): String? {
        return try {
            val parsed = settingsFromJson(JSONObject(text))
            // never let a restore flip the onboarding flag back on by accident
            update { parsed.copy(onboardingDone = true) }
            null
        } catch (e: Exception) {
            e.message ?: "JSON tidak valid"
        }
    }

    fun resetAll() {
        update { IslandSettings(onboardingDone = true) }
    }
}

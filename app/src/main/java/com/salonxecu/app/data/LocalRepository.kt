package com.salonxecu.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.salonxecu.app.model.AppState
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(name = "salon_xe_cu_prefs")

class LocalRepository(private val context: Context) {
    private val gson = Gson()
    private val KEY_STATE = stringPreferencesKey("app_state_json")
    private val KEY_SESSION = stringPreferencesKey("supabase_session_json")

    suspend fun loadState(): AppState {
        val prefs = context.dataStore.data.first()
        val raw = prefs[KEY_STATE] ?: return AppState()
        return try {
            gson.fromJson(raw, AppState::class.java) ?: AppState()
        } catch (_: Exception) {
            AppState()
        }
    }

    suspend fun saveState(state: AppState) {
        val json = gson.toJson(state.copy(updatedAt = System.currentTimeMillis()))
        context.dataStore.edit { prefs ->
            prefs[KEY_STATE] = json
        }
    }

    suspend fun loadSessionJson(): String? {
        val prefs = context.dataStore.data.first()
        return prefs[KEY_SESSION]
    }

    suspend fun saveSessionJson(sessionJson: String?) {
        context.dataStore.edit { prefs ->
            if (sessionJson == null) prefs.remove(KEY_SESSION)
            else prefs[KEY_SESSION] = sessionJson
        }
    }

    fun exportJson(state: AppState): String = gson.toJson(state)

    fun importJson(json: String): AppState? = try {
        gson.fromJson(json, AppState::class.java)
    } catch (_: Exception) {
        null
    }
}

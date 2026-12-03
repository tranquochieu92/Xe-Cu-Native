package com.salonxecu.app.data

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.salonxecu.app.model.AppState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class AuthSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String
)

class SupabaseSyncManager(
    var supabaseUrl: String = "https://YOUR_PROJECT.supabase.co",
    var supabaseAnonKey: String = "YOUR_SUPABASE_ANON_KEY"
) {
    private val client = OkHttpClient()
    private val gson = Gson()
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun signIn(email: String, password: String): Result<AuthSession> = withContext(Dispatchers.IO) {
        try {
            val payload = JsonObject().apply {
                addProperty("email", email.trim())
                addProperty("password", password)
            }
            val req = Request.Builder()
                .url("${supabaseUrl.trimEnd('/')}/auth/v1/token?grant_type=password")
                .addHeader("apikey", supabaseAnonKey)
                .addHeader("Content-Type", "application/json")
                .post(gson.toJson(payload).toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception("Đăng nhập thất bại (${resp.code})"))
                }
                val obj = gson.fromJson(body, JsonObject::class.java)
                val userObj = obj.getAsJsonObject("user")
                Result.success(
                    AuthSession(
                        accessToken = obj.get("access_token").asString,
                        refreshToken = obj.get("refresh_token").asString,
                        userId = userObj.get("id").asString,
                        email = userObj.get("email").asString
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pushBackup(session: AuthSession, state: AppState): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val row = JsonObject().apply {
                addProperty("user_id", session.userId)
                add("payload", gson.toJsonTree(state))
                addProperty("updated_at", state.updatedAt)
            }
            val req = Request.Builder()
                .url("${supabaseUrl.trimEnd('/')}/rest/v1/user_backups?on_conflict=user_id")
                .addHeader("apikey", supabaseAnonKey)
                .addHeader("Authorization", "Bearer ${session.accessToken}")
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", "resolution=merge-duplicates")
                .post(gson.toJson(row).toRequestBody(jsonMedia))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Result.failure(Exception("Lỗi đồng bộ lên cloud (${resp.code})"))
                } else {
                    Result.success(Unit)
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun pullBackup(session: AuthSession): Result<AppState?> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("${supabaseUrl.trimEnd('/')}/rest/v1/user_backups?user_id=eq.${session.userId}&select=payload")
                .addHeader("apikey", supabaseAnonKey)
                .addHeader("Authorization", "Bearer ${session.accessToken}")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(Exception("Lỗi tải cloud (${resp.code})"))
                }
                val arr = gson.fromJson(body, JsonArray::class.java)
                if (arr.size() == 0) return@withContext Result.success(null)
                val payloadObj = arr[0].asJsonObject.getAsJsonObject("payload")
                Result.success(gson.fromJson(payloadObj, AppState::class.java))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

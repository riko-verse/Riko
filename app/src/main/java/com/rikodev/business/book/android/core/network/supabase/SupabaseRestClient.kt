package com.rikodev.business.book.android.core.network.supabase

import com.rikodev.business.book.android.core.security.SecretVault
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class EmailPasswordRequest(
    val email: String,
    val password: String,
)

@Serializable
private data class RefreshTokenRequest(
    val refresh_token: String,
)

data class SupabaseAuthUser(
    val userId: String,
    val email: String,
)

/**
 * Lightweight Ktor client for Supabase GoTrue Auth (`/auth/v1`) and PostgREST (`/rest/v1`).
 * Uses user-configured project URL + Anon Key stored in [SecretVault] — zero hardcoded keys!
 */
@Singleton
class SupabaseRestClient @Inject constructor(
    private val http: HttpClient,
    private val json: Json,
    private val vault: SecretVault,
) {
    suspend fun signUp(email: String, password: String): Result<SupabaseAuthUser> =
        authenticate("/auth/v1/signup", email, password)

    suspend fun signIn(email: String, password: String): Result<SupabaseAuthUser> =
        authenticate("/auth/v1/token?grant_type=password", email, password)

    suspend fun refreshAccessToken(): Boolean {
        if (!vault.hasSupabaseConfig() || vault.supabaseRefreshToken.isBlank()) return false
        return runCatching {
            val resp = http.post("${vault.supabaseUrl}/auth/v1/token?grant_type=refresh_token") {
                header("apikey", vault.supabaseAnonKey)
                contentType(ContentType.Application.Json)
                setBody(RefreshTokenRequest(vault.supabaseRefreshToken))
            }
            if (resp.status.value !in 200..299) return false
            saveTokensFromJson(resp.bodyAsText()) != null
        }.getOrDefault(false)
    }

    fun signOut() {
        vault.clearSupabaseSession()
    }

    /**
     * Upserts a batch of DTO rows via PostgREST (`Prefer: resolution=merge-duplicates,return=minimal`).
     */
    suspend fun upsertRows(table: String, jsonArrayBody: String, onConflict: String = "id") {
        val resp = postgrestPost(table, jsonArrayBody, onConflict)
        if (resp.first == 401 && refreshAccessToken()) {
            val retry = postgrestPost(table, jsonArrayBody, onConflict)
            if (retry.first !in 200..299) {
                throw IllegalStateException("Supabase push $table failed (${retry.first}): ${retry.second}")
            }
            return
        }
        if (resp.first !in 200..299) {
            throw IllegalStateException("Supabase push $table failed (${resp.first}): ${resp.second}")
        }
    }

    /**
     * Pulls incremental rows where `shop_id = eq.<shopId>` (or `id = eq.<shopId>` for `shops`)
     * and `updated_at > <sinceEpochMs>`.
     */
    suspend fun pullDeltaJson(
        tableOrView: String,
        shopId: String,
        sinceEpochMs: Long,
        shopColumn: String = "shop_id",
        timeColumn: String = "updated_at",
    ): String {
        val first = postgrestGet(tableOrView, shopId, sinceEpochMs, shopColumn, timeColumn)
        if (first.first == 401 && refreshAccessToken()) {
            val retry = postgrestGet(tableOrView, shopId, sinceEpochMs, shopColumn, timeColumn)
            if (retry.first !in 200..299) {
                throw IllegalStateException("Supabase pull $tableOrView failed (${retry.first}): ${retry.second}")
            }
            return retry.second
        }
        if (first.first !in 200..299) {
            throw IllegalStateException("Supabase pull $tableOrView failed (${first.first}): ${first.second}")
        }
        return first.second
    }

    private suspend fun authenticate(path: String, email: String, password: String): Result<SupabaseAuthUser> =
        runCatching {
            require(vault.hasSupabaseConfig()) { "Configure Supabase URL and Anon Key first" }
            val resp = http.post("${vault.supabaseUrl}$path") {
                header("apikey", vault.supabaseAnonKey)
                contentType(ContentType.Application.Json)
                setBody(EmailPasswordRequest(email.trim(), password))
            }
            val body = resp.bodyAsText()
            if (resp.status.value !in 200..299) {
                val msg = runCatching {
                    val obj = json.parseToJsonElement(body).jsonObject
                    (obj["msg"] ?: obj["error_description"] ?: obj["message"])?.jsonPrimitive?.contentOrNull
                }.getOrNull() ?: "HTTP ${resp.status.value}"
                throw IllegalStateException(msg)
            }
            saveTokensFromJson(body)
                ?: SupabaseAuthUser(userId = vault.supabaseUserId.ifBlank { email.trim() }, email = email.trim())
        }

    private fun saveTokensFromJson(body: String): SupabaseAuthUser? {
        val root = json.parseToJsonElement(body).jsonObject
        val access = root["access_token"]?.jsonPrimitive?.contentOrNull
        val refresh = root["refresh_token"]?.jsonPrimitive?.contentOrNull
        val userObj = root["user"] as? JsonObject
        val uid = userObj?.get("id")?.jsonPrimitive?.contentOrNull
        val mail = userObj?.get("email")?.jsonPrimitive?.contentOrNull.orEmpty()
        if (!access.isNullOrBlank()) vault.supabaseAccessToken = access
        if (!refresh.isNullOrBlank()) vault.supabaseRefreshToken = refresh
        if (!uid.isNullOrBlank()) vault.supabaseUserId = uid
        if (mail.isNotBlank()) vault.supabaseUserEmail = mail
        return if (!uid.isNullOrBlank()) SupabaseAuthUser(uid, mail) else null
    }

    private suspend fun postgrestPost(table: String, jsonBody: String, onConflict: String): Pair<Int, String> {
        val token = vault.supabaseAccessToken.ifBlank { vault.supabaseAnonKey }
        val resp = http.post("${vault.supabaseUrl}/rest/v1/$table") {
            parameter("on_conflict", onConflict)
            header("apikey", vault.supabaseAnonKey)
            header("Authorization", "Bearer $token")
            header("Prefer", "resolution=merge-duplicates,return=minimal")
            contentType(ContentType.Application.Json)
            setBody(jsonBody)
        }
        return resp.status.value to resp.bodyAsText()
    }

    private suspend fun postgrestGet(
        tableOrView: String,
        shopId: String,
        sinceMs: Long,
        shopColumn: String,
        timeColumn: String,
    ): Pair<Int, String> {
        val token = vault.supabaseAccessToken.ifBlank { vault.supabaseAnonKey }
        val resp = http.get("${vault.supabaseUrl}/rest/v1/$tableOrView") {
            parameter(shopColumn, "eq.$shopId")
            parameter(timeColumn, "gt.$sinceMs")
            parameter("order", "$timeColumn.asc")
            header("apikey", vault.supabaseAnonKey)
            header("Authorization", "Bearer $token")
        }
        return resp.status.value to resp.bodyAsText()
    }
}

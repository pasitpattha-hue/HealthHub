package com.example.data.remote

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

data class GoogleUserProfile(
    val email: String,
    val name: String,
    val picture: String = "",
)

data class GoogleAuthPrefsState(
    val isSignedIn: Boolean = false,
    val email: String = "",
    val name: String = "",
    val accessToken: String = "",
    val expiresAtEpochMs: Long = 0L,
)

sealed interface GoogleAuthRequestResult {
    data class Authorized(val accessToken: String) : GoogleAuthRequestResult
    data class NeedsConsent(val intentSender: IntentSender) : GoogleAuthRequestResult
    data class Failed(val message: String) : GoogleAuthRequestResult
}

/**
 * Google Sign-In & OAuth 2.0 Authorization helper for HealthHub Android.
 * Uses Play Services AuthorizationClient bound to package name + release keystore SHA-1,
 * requiring zero embedded Client Secret in the public repository APK.
 */
object HealthHubGoogleAuthManager {

    const val PREFS_NAME = "healthhub_google_auth"
    private const val KEY_IS_SIGNED_IN = "isSignedIn"
    private const val KEY_EMAIL = "email"
    private const val KEY_NAME = "name"
    private const val KEY_ACCESS_TOKEN = "accessToken"
    private const val KEY_EXPIRES_AT = "expiresAtEpochMs"

    val REQUIRED_SCOPES: List<Scope> = listOf(
        Scope("https://www.googleapis.com/auth/drive.appdata"),
        Scope("https://www.googleapis.com/auth/drive.file"),
        Scope("https://www.googleapis.com/auth/drive.readonly"),
        Scope("https://www.googleapis.com/auth/spreadsheets"),
        Scope("https://www.googleapis.com/auth/userinfo.email"),
        Scope("https://www.googleapis.com/auth/userinfo.profile"),
    )

    private const val TOKEN_TTL_MS = 50 * 60 * 1000L
    private const val TOKEN_EXPIRY_BUFFER_MS = 60 * 1000L

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun readAuthState(context: Context): GoogleAuthPrefsState {
        val p = prefs(context)
        return GoogleAuthPrefsState(
            isSignedIn = p.getBoolean(KEY_IS_SIGNED_IN, false),
            email = p.getString(KEY_EMAIL, "").orEmpty(),
            name = p.getString(KEY_NAME, "").orEmpty(),
            accessToken = p.getString(KEY_ACCESS_TOKEN, "").orEmpty(),
            expiresAtEpochMs = p.getLong(KEY_EXPIRES_AT, 0L),
        )
    }

    fun isGoogleSignedIn(context: Context): Boolean =
        prefs(context).getBoolean(KEY_IS_SIGNED_IN, false)

    fun getGoogleAccountEmail(context: Context): String =
        prefs(context).getString(KEY_EMAIL, "").orEmpty()

    fun getGoogleAccountName(context: Context): String =
        prefs(context).getString(KEY_NAME, "").orEmpty()

    fun getGoogleAccessToken(context: Context): String =
        prefs(context).getString(KEY_ACCESS_TOKEN, "").orEmpty()

    fun getGoogleTokenExpiresAt(context: Context): Long =
        prefs(context).getLong(KEY_EXPIRES_AT, 0L)

    fun saveGoogleAuth(
        context: Context,
        email: String,
        name: String,
        accessToken: String,
        expiresAtEpochMs: Long = defaultTokenExpiryEpochMs(),
    ) {
        prefs(context).edit()
            .putBoolean(KEY_IS_SIGNED_IN, true)
            .putString(KEY_EMAIL, email.trim())
            .putString(KEY_NAME, name.trim())
            .putString(KEY_ACCESS_TOKEN, accessToken.trim())
            .putLong(KEY_EXPIRES_AT, expiresAtEpochMs)
            .apply()
    }

    fun clearGoogleAuth(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_IS_SIGNED_IN, false)
            .remove(KEY_EMAIL)
            .remove(KEY_NAME)
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_EXPIRES_AT)
            .apply()
    }

    fun clearCachedAccessToken(context: Context) {
        prefs(context).edit()
            .remove(KEY_ACCESS_TOKEN)
            .putLong(KEY_EXPIRES_AT, 0L)
            .apply()
    }

    private fun buildAuthorizationRequest(): AuthorizationRequest =
        AuthorizationRequest.builder()
            .setRequestedScopes(REQUIRED_SCOPES)
            .build()

    suspend fun requestAuthorization(context: Context): GoogleAuthRequestResult =
        withContext(Dispatchers.IO) {
            try {
                suspendCancellableCoroutine<GoogleAuthRequestResult> { cont ->
                    Identity.getAuthorizationClient(context)
                        .authorize(buildAuthorizationRequest())
                        .addOnSuccessListener { result ->
                            if (!cont.isActive) return@addOnSuccessListener
                            val token = result.accessToken
                            val pending = result.pendingIntent
                            when {
                                result.hasResolution() && pending != null ->
                                    cont.resume(GoogleAuthRequestResult.NeedsConsent(pending.intentSender))
                                !token.isNullOrBlank() ->
                                    cont.resume(GoogleAuthRequestResult.Authorized(token))
                                else ->
                                    cont.resume(GoogleAuthRequestResult.Failed("Google ไม่ได้ส่ง Access Token กลับมา กรุณาลองอีกครั้ง"))
                            }
                        }
                        .addOnFailureListener { err ->
                            if (!cont.isActive) return@addOnFailureListener
                            cont.resume(GoogleAuthRequestResult.Failed(formatAuthError(err)))
                        }
                }
            } catch (e: Exception) {
                GoogleAuthRequestResult.Failed(formatAuthError(e))
            }
        }

    fun parseAuthorizationResult(context: Context, data: Intent?): Result<String> {
        if (data == null) {
            return Result.failure(IllegalStateException("ยกเลิกการเข้าสู่ระบบ Gmail"))
        }
        return runCatching {
            val result = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            val token = result.accessToken
            require(!token.isNullOrBlank()) { "ไม่พบ Access Token จากการอนุญาตสิทธิ์ Google" }
            token
        }.recoverCatching { err ->
            throw IllegalStateException(formatAuthError(err), err)
        }
    }

    fun defaultTokenExpiryEpochMs(nowMs: Long = System.currentTimeMillis()): Long =
        nowMs + TOKEN_TTL_MS

    suspend fun getValidAccessTokenSilently(context: Context): String? = withContext(Dispatchers.IO) {
        val cached = getGoogleAccessToken(context)
        val expiresAt = getGoogleTokenExpiresAt(context)
        val now = System.currentTimeMillis()
        if (cached.isNotBlank() && expiresAt > now + TOKEN_EXPIRY_BUFFER_MS) {
            return@withContext cached
        }
        if (!isGoogleSignedIn(context)) {
            return@withContext null
        }
        when (val refreshed = requestAuthorization(context)) {
            is GoogleAuthRequestResult.Authorized -> {
                saveGoogleAuth(
                    context = context,
                    email = getGoogleAccountEmail(context),
                    name = getGoogleAccountName(context),
                    accessToken = refreshed.accessToken,
                    expiresAtEpochMs = defaultTokenExpiryEpochMs(),
                )
                refreshed.accessToken
            }
            else -> null
        }
    }

    suspend fun fetchUserProfile(accessToken: String): GoogleUserProfile? = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) return@withContext null
        runCatching {
            val req = Request.Builder()
                .url("https://www.googleapis.com/oauth2/v3/userinfo")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val json = JSONObject(res.body?.string().orEmpty())
                val email = json.optString("email", "").trim()
                val name = json.optString("name", "").trim().ifBlank { email }
                val picture = json.optString("picture", "").trim()
                if (email.isBlank() && name.isBlank()) null else GoogleUserProfile(email, name, picture)
            }
        }.getOrNull()
    }

    suspend fun signOut(context: Context) = withContext(Dispatchers.IO) {
        val token = getGoogleAccessToken(context)
        if (token.isNotBlank()) {
            runCatching {
                val encoded = URLEncoder.encode(token, "UTF-8")
                val req = Request.Builder()
                    .url("https://oauth2.googleapis.com/revoke?token=$encoded")
                    .post("".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }
        clearGoogleAuth(context)
    }

    internal fun formatAuthError(err: Throwable): String {
        val apiEx = err as? ApiException
        val code = apiEx?.statusCode
        return when (code) {
            CommonStatusCodes.CANCELED -> "ยกเลิกการเข้าสู่ระบบ Gmail"
            CommonStatusCodes.DEVELOPER_ERROR, 28444 ->
                "ยังไม่ได้ผูก Android OAuth Client ID (com.aistudio.healthhub.kxmpzq + SHA-1) ใน Google Cloud Console หรือไม่ได้เพิ่มอีเมลใน Test Users (Code $code)"
            CommonStatusCodes.SIGN_IN_REQUIRED ->
                "กรุณาแตะเข้าสู่ระบบ Gmail อีกครั้งเพื่อยืนยันสิทธิ์ Google Drive"
            CommonStatusCodes.NETWORK_ERROR ->
                "เชื่อมต่อ Google Account ไม่ได้ กรุณาตรวจสอบอินเทอร์เน็ต"
            else -> "เข้าสู่ระบบ Gmail ไม่สำเร็จ: ${err.message ?: "Unknown error"}"
        }
    }
}

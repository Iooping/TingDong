package com.josh.translator

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * TingDong accounts (v0.6) — Firebase Auth + Firestore user profiles.
 *
 * Integration choice (documented tradeoff): the official Firebase
 * Android SDKs pull a very large transitive graph (Play services
 * basement/tasks, protobuf, gRPC for Firestore...). This app is built
 * with a manual aapt2/kotlinc/d8 pipeline (Gradle daemon is blocked
 * in the build sandbox), and that pipeline already caused two launch
 * crashes from silently dropped runtime libraries. Adding the SDK
 * graph would repeat that risk for zero user-facing gain, so v0.6
 * talks to Firebase's official REST APIs instead:
 *   - Identity Toolkit (accounts:signUp / signInWithPassword /
 *     sendOobCode / update / delete)
 *   - Secure Token (refresh-token exchange)
 *   - Firestore REST (users/{uid} profile document)
 * Zero new dependencies, nothing extra to package or drop.
 *
 * Offline contract: translation, speaking, and Mandarin listening
 * never touch the network. Sign-in/sign-up needs internet once; the
 * refresh token is stored encrypted with an Android Keystore key, so
 * the session persists and the app opens offline afterwards. Profile
 * sync (lastActiveAt) is best-effort whenever the phone is online.
 *
 * Passwords are never stored by the app — Firebase Auth holds them
 * (hashed) server-side; the app only keeps the refresh token.
 *
 * Config: drop `firebase-config.json` into app/src/main/assets/
 *   { "apiKey": "...", "projectId": "..." }
 * (values from the Firebase console / google-services.json; the API
 * key is a client identifier, not a secret — restrict it to this
 * app's package + signing SHA-1 in Google Cloud console).
 * Without config the public build shows a friendly setup/retry
 * screen (v0.7: no guest mode — an account is required). The owner
 * build never reaches auth at all.
 *
 * v0.7 Google sign-in: Android Credential Manager obtains a Google
 * ID token on-device, exchanged here via Identity Toolkit
 * accounts:signInWithIdp (providerId google.com). Needs the Web
 * OAuth client ID (googleWebClientId) from Firebase console after
 * enabling the Google provider; absent = friendly not-switched-on
 * message, email/password still works.
 */
object FirebaseConfig {
    data class Config(
        val apiKey: String,
        val projectId: String,
        val googleWebClientId: String = ""
    ) {
        val isConfigured: Boolean
            get() = apiKey.isNotBlank() && projectId.isNotBlank() &&
                !apiKey.contains("REPLACE") && !projectId.contains("REPLACE")
        val isGoogleConfigured: Boolean
            get() = isConfigured && googleWebClientId.isNotBlank() &&
                !googleWebClientId.contains("REPLACE") &&
                googleWebClientId.endsWith(".apps.googleusercontent.com")
    }

    @Volatile
    private var cached: Config? = null

    fun load(context: Context): Config {
        cached?.let { return it }
        val config = runCatching {
            val text = context.assets.open("firebase-config.json")
                .bufferedReader().use(BufferedReader::readText)
            val json = JSONObject(text)
            Config(
                apiKey = json.optString("apiKey").trim(),
                projectId = json.optString("projectId").trim(),
                googleWebClientId =
                    json.optString("googleWebClientId").trim()
            )
        }.getOrElse { Config("", "") }
        cached = config
        return config
    }
}

/**
 * Owner build flag: a private owner APK can carry
 * assets/owner-build.json and opens straight into the translator
 * as "Josh · Owner" — no sign-up/sign-in, no credentials. The
 * public build never contains this asset (build guard enforces).
 */
object OwnerBuild {
    @Volatile
    private var cached: Boolean? = null

    fun isOwner(context: Context): Boolean {
        cached?.let { return it }
        val owner = runCatching {
            val text = context.assets.open("owner-build.json")
                .bufferedReader().use(BufferedReader::readText)
            JSONObject(text).optBoolean("owner", false)
        }.getOrDefault(false)
        cached = owner
        return owner
    }
}

/** Pure validation + error mapping, unit-tested. */
object AuthValidation {
    private val EMAIL_REGEX =
        Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun nameError(name: String): String? = when {
        name.trim().length < 2 -> "Please enter your name."
        name.trim().length > 60 -> "That name is too long."
        else -> null
    }

    fun emailError(email: String): String? = when {
        email.isBlank() -> "Please enter your email."
        !EMAIL_REGEX.matches(email.trim()) ->
            "That email doesn't look right — check for typos."
        else -> null
    }

    fun passwordError(password: String): String? = when {
        password.isEmpty() -> "Please enter a password."
        password.length < 8 -> "Use at least 8 characters."
        password.none { it.isLetter() } || password.none { it.isDigit() } ->
            "Mix letters and numbers for a stronger password."
        else -> null
    }

    /** Map Firebase Identity Toolkit error codes to friendly text. */
    fun friendlyError(code: String?): String = when {
        code == null -> "Something went wrong. Please try again."
        code.startsWith("EMAIL_EXISTS") ->
            "That email already has an account — try signing in instead."
        code.startsWith("EMAIL_NOT_FOUND") ||
            code.startsWith("INVALID_LOGIN_CREDENTIALS") ||
            code.startsWith("INVALID_PASSWORD") ->
            "Email or password doesn't match. Check both and try again."
        code.startsWith("INVALID_EMAIL") ->
            "That email doesn't look right — check for typos."
        code.startsWith("WEAK_PASSWORD") ->
            "That password is too weak — use at least 8 characters with letters and numbers."
        code.startsWith("USER_DISABLED") ->
            "This account has been disabled. Please contact support."
        code.startsWith("TOO_MANY_ATTEMPTS") ->
            "Too many tries. Wait a few minutes, then try again."
        code.startsWith("OPERATION_NOT_ALLOWED") ->
            "That sign-in method isn't enabled yet for TingDong. " +
                "Please try another way or try again later."
        code.startsWith("ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL") ->
            "That email already has a TingDong account with a " +
                "different sign-in method — use that method instead."
        code.startsWith("INVALID_IDP_RESPONSE") ||
            code.startsWith("FEDERATED_USER_ID_ALREADY_LINKED") ->
            "Google sign-in could not be verified. Please try again."
        code.startsWith("CREDENTIAL_TOO_OLD") ||
            code.startsWith("TOKEN_EXPIRED") ||
            code.startsWith("INVALID_ID_TOKEN") ->
            "Your session expired — please sign in again."
        else -> "Something went wrong ($code). Please try again."
    }

    fun jsonEscape(value: String): String = buildString {
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
            }
        }
    }

    /**
     * Firestore REST document body for users/{uid}. Pure string
     * building so it is unit-testable without org.json stubs.
     */
    fun profileDocumentJson(
        name: String,
        email: String,
        createdAtIso: String?,
        lastActiveAtIso: String,
        appVersion: String,
        provider: String = "password"
    ): String {
        val fields = mutableListOf<String>()
        fields += "\"name\":{\"stringValue\":\"${jsonEscape(name)}\"}"
        fields += "\"email\":{\"stringValue\":\"${jsonEscape(email)}\"}"
        if (createdAtIso != null) {
            fields += "\"createdAt\":{\"timestampValue\":\"$createdAtIso\"}"
        }
        fields += "\"lastActiveAt\":{\"timestampValue\":\"$lastActiveAtIso\"}"
        fields += "\"appVersion\":{\"stringValue\":\"${jsonEscape(appVersion)}\"}"
        fields += "\"platform\":{\"stringValue\":\"android\"}"
        fields += "\"provider\":{\"stringValue\":" +
            "\"${jsonEscape(provider)}\"}"
        return "{\"fields\":{${fields.joinToString(",")}}}"
    }

    /** Identity Toolkit signInWithIdp postBody (form-encoded). */
    fun idpPostBody(providerId: String, tokenParam: String, token: String): String =
        tokenParam + "=" + java.net.URLEncoder.encode(token, "UTF-8") +
            "&providerId=" + java.net.URLEncoder.encode(providerId, "UTF-8")

    fun providerLabel(provider: String): String = when (provider) {
        "google.com", "google" -> "Google"
        else -> "Email and password"
    }
}

data class AuthSession(
    val uid: String,
    val email: String,
    val name: String,
    val idToken: String,
    val refreshToken: String,
    val provider: String = "password"
)

class AuthException(message: String) : Exception(message)

/**
 * Session storage: refresh token encrypted with an Android Keystore
 * AES-GCM key (hardware-backed where available); uid/email/name in
 * plain prefs (not secrets). No password is ever stored.
 */
object SessionStore {
    private const val PREFS = "tingdong_auth"
    private const val KEY_ALIAS = "tingdong_session_key"

    fun save(context: Context, session: AuthSession) {
        // Never crash sign-in if Keystore encryption is unavailable
        // on this device; session simply won't persist.
        runCatching {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.edit()
                .putString("uid", session.uid)
                .putString("email", session.email)
                .putString("name", session.name)
                .putString("provider", session.provider)
                .putString("refresh_token_enc", encrypt(session.refreshToken))
                .apply()
        }
    }

    fun load(context: Context): AuthSession? = runCatching {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val uid = prefs.getString("uid", null) ?: return@runCatching null
        val enc = prefs.getString("refresh_token_enc", null)
            ?: return@runCatching null
        val refresh = runCatching { decrypt(enc) }.getOrNull()
            ?: return@runCatching null
        AuthSession(
            uid = uid,
            email = prefs.getString("email", "") ?: "",
            name = prefs.getString("name", "") ?: "",
            idToken = "",
            refreshToken = refresh,
            provider = prefs.getString("provider", "password") ?: "password"
        )
    }.getOrNull()

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().clear().apply()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)
            ?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipherText, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val parts = stored.split(":", limit = 2)
        require(parts.size == 2)
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val cipherText = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE, secretKey(),
            GCMParameterSpec(128, iv)
        )
        return String(cipher.doFinal(cipherText), Charsets.UTF_8)
    }
}

object FirebaseAuthClient {
    private const val IDENTITY = "https://identitytoolkit.googleapis.com/v1"
    private const val SECURE_TOKEN = "https://securetoken.googleapis.com/v1"
    private const val FIRESTORE = "https://firestore.googleapis.com/v1"

    private fun nowIso(): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date())
    }

    private fun appVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "unknown"

    private fun postJson(url: String, body: String, bearer: String? = null): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            if (bearer != null) {
                connection.setRequestProperty("Authorization", "Bearer $bearer")
            }
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use {
                it.write(body)
            }
            return readResponse(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun request(
        method: String, url: String, body: String?, bearer: String?
    ): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            if (bearer != null) {
                connection.setRequestProperty("Authorization", "Bearer $bearer")
            }
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use {
                    it.write(body)
                }
            }
            return readResponse(connection)
        } finally {
            connection.disconnect()
        }
    }

    private fun readResponse(connection: HttpURLConnection): JSONObject {
        val code = connection.responseCode
        val stream = if (code in 200..299) connection.inputStream
        else connection.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            ?: ""
        val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
        if (code !in 200..299) {
            val errorCode = json.optJSONObject("error")?.optString("message")
            throw AuthException(AuthValidation.friendlyError(errorCode))
        }
        return json
    }

    private fun sessionFrom(
        json: JSONObject,
        fallbackName: String,
        provider: String = "password",
        fallbackEmail: String = ""
    ): AuthSession =
        AuthSession(
            uid = json.optString("localId"),
            email = json.optString("email").ifBlank { fallbackEmail },
            name = json.optString("displayName").ifBlank { fallbackName },
            idToken = json.optString("idToken"),
            refreshToken = json.optString("refreshToken"),
            provider = provider
        )

    suspend fun signUp(
        context: Context, name: String, email: String, password: String
    ): AuthSession = withContext(Dispatchers.IO) {
        val config = FirebaseConfig.load(context)
        val json = postJson(
            "$IDENTITY/accounts:signUp?key=${config.apiKey}",
            "{\"email\":\"${AuthValidation.jsonEscape(email.trim())}\"," +
                "\"password\":\"${AuthValidation.jsonEscape(password)}\"," +
                "\"returnSecureToken\":true}"
        )
        var session = sessionFrom(json, name.trim())
        // Set display name on the Firebase Auth profile too.
        runCatching {
            val updated = postJson(
                "$IDENTITY/accounts:update?key=${config.apiKey}",
                "{\"idToken\":\"${session.idToken}\"," +
                    "\"displayName\":\"${AuthValidation.jsonEscape(name.trim())}\"," +
                    "\"returnSecureToken\":true}"
            )
            session = session.copy(
                idToken = updated.optString("idToken").ifBlank { session.idToken },
                refreshToken = updated.optString("refreshToken")
                    .ifBlank { session.refreshToken },
                name = name.trim()
            )
        }
        SessionStore.save(context, session)
        // Customer profile document; best-effort if Firestore rules
        // are not deployed yet — account itself already exists.
        runCatching { writeProfile(context, session, includeCreatedAt = true) }
        session
    }

    suspend fun signIn(
        context: Context, email: String, password: String
    ): AuthSession = withContext(Dispatchers.IO) {
        val config = FirebaseConfig.load(context)
        val json = postJson(
            "$IDENTITY/accounts:signInWithPassword?key=${config.apiKey}",
            "{\"email\":\"${AuthValidation.jsonEscape(email.trim())}\"," +
                "\"password\":\"${AuthValidation.jsonEscape(password)}\"," +
                "\"returnSecureToken\":true}"
        )
        val session = sessionFrom(json, "")
        SessionStore.save(context, session)
        runCatching { writeProfile(context, session, includeCreatedAt = false) }
        session
    }

    /**
     * Exchange a Google ID token (from Credential Manager) for a
     * Firebase session via accounts:signInWithIdp. Creates the
     * account on first Google sign-in (isNewUser -> createdAt).
     */
    suspend fun signInWithGoogleIdToken(
        context: Context,
        googleIdToken: String,
        fallbackName: String,
        fallbackEmail: String
    ): AuthSession = withContext(Dispatchers.IO) {
        val config = FirebaseConfig.load(context)
        val postBody = AuthValidation.idpPostBody(
            "google.com", "id_token", googleIdToken
        )
        val json = postJson(
            "$IDENTITY/accounts:signInWithIdp?key=${config.apiKey}",
            "{\"postBody\":\"${AuthValidation.jsonEscape(postBody)}\"," +
                "\"requestUri\":\"http://localhost\"," +
                "\"returnIdpCredential\":true," +
                "\"returnSecureToken\":true}"
        )
        val session = sessionFrom(
            json, fallbackName, provider = "google",
            fallbackEmail = fallbackEmail
        )
        if (session.uid.isBlank() || session.refreshToken.isBlank()) {
            throw AuthException(
                "Google sign-in could not be verified. Please try again."
            )
        }
        SessionStore.save(context, session)
        runCatching {
            writeProfile(
                context, session,
                includeCreatedAt = json.optBoolean("isNewUser", false)
            )
        }
        session
    }

    suspend fun sendPasswordReset(context: Context, email: String) {
        withContext(Dispatchers.IO) {
            val config = FirebaseConfig.load(context)
            postJson(
                "$IDENTITY/accounts:sendOobCode?key=${config.apiKey}",
                "{\"requestType\":\"PASSWORD_RESET\"," +
                    "\"email\":\"${AuthValidation.jsonEscape(email.trim())}\"}"
            )
        }
    }

    /** Exchange the stored refresh token for a fresh ID token. */
    suspend fun refreshSession(context: Context, session: AuthSession): AuthSession =
        withContext(Dispatchers.IO) {
            val config = FirebaseConfig.load(context)
            val connection = URL("$SECURE_TOKEN/token?key=${config.apiKey}")
                .openConnection() as HttpURLConnection
            try {
                connection.requestMethod = "POST"
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                connection.doOutput = true
                connection.setRequestProperty(
                    "Content-Type", "application/x-www-form-urlencoded"
                )
                val body = "grant_type=refresh_token&refresh_token=" +
                    URLEncoder.encode(session.refreshToken, "UTF-8")
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use {
                    it.write(body)
                }
                val json = readResponse(connection)
                val refreshed = session.copy(
                    idToken = json.optString("id_token"),
                    refreshToken = json.optString("refresh_token")
                        .ifBlank { session.refreshToken }
                )
                SessionStore.save(context, refreshed)
                refreshed
            } finally {
                connection.disconnect()
            }
        }

    @Volatile private var lastTouchUid: String? = null
    @Volatile private var lastTouchAtMs: Long = 0L

    /**
     * Best-effort lastActiveAt sync; silently no-ops offline.
     * Throttled to once per 6 hours per user so recompositions,
     * screen switches, and online/offline flapping can never
     * turn analytics into a retry storm. Never crashes the app.
     */
    suspend fun touchLastActive(context: Context, session: AuthSession) {
        val now = System.currentTimeMillis()
        if (lastTouchUid == session.uid &&
            now - lastTouchAtMs < 6 * 60 * 60 * 1000L
        ) return
        lastTouchUid = session.uid
        lastTouchAtMs = now
        try {
            val fresh = if (session.idToken.isBlank()) {
                refreshSession(context, session)
            } else session
            withContext(Dispatchers.IO) {
                writeProfile(context, fresh, includeCreatedAt = false)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Analytics must never take the translator down.
        }
    }

    private fun writeProfile(
        context: Context, session: AuthSession, includeCreatedAt: Boolean
    ) {
        val config = FirebaseConfig.load(context)
        if (!config.isConfigured || session.idToken.isBlank()) return
        val now = nowIso()
        val body = AuthValidation.profileDocumentJson(
            name = session.name,
            email = session.email,
            createdAtIso = if (includeCreatedAt) now else null,
            lastActiveAtIso = now,
            appVersion = appVersion(context),
            provider = session.provider
        )
        val mask = mutableListOf(
            "name", "email", "lastActiveAt", "appVersion", "platform",
            "provider"
        )
        if (includeCreatedAt) mask += "createdAt"
        val query = mask.joinToString("&") { "updateMask.fieldPaths=$it" }
        request(
            "PATCH",
            "$FIRESTORE/projects/${config.projectId}/databases/(default)" +
                "/documents/users/${session.uid}?$query",
            body,
            session.idToken
        )
    }

    /**
     * Delete account: re-authenticate with password for email
     * accounts (Firebase requires a recent login; Google accounts
     * refresh instead), delete the Firestore profile, then
     * delete the Firebase Auth user. Local session cleared either way
     * on success.
     */
    suspend fun deleteAccount(context: Context, session: AuthSession, password: String) {
        // Social (Google) accounts have no TingDong password:
        // refresh the session and delete; Firebase may demand a
        // recent sign-in, which friendlyError explains.
        val fresh = if (session.provider == "password" &&
            password.isNotEmpty()
        ) {
            signIn(context, session.email, password)
        } else {
            refreshSession(context, session)
        }
        withContext(Dispatchers.IO) {
            val config = FirebaseConfig.load(context)
            runCatching {
                request(
                    "DELETE",
                    "$FIRESTORE/projects/${config.projectId}/databases/(default)" +
                        "/documents/users/${fresh.uid}",
                    null,
                    fresh.idToken
                )
            }
            postJson(
                "$IDENTITY/accounts:delete?key=${config.apiKey}",
                "{\"idToken\":\"${fresh.idToken}\"}"
            )
        }
        SessionStore.clear(context)
    }

    fun signOut(context: Context) {
        SessionStore.clear(context)
    }
}

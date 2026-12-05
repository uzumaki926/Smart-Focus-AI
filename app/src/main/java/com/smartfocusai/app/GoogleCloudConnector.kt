package com.smartfocusai.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID

data class GoogleAccountState(
    val email: String = "",
    val displayName: String = "",
    val isOAuthConnected: Boolean = false,
    val clientId: String = "",
    val driveUsedBytes: Long = -1L,
    val driveLimitBytes: Long = -1L,
    val driveFolderId: String = "",
    val lastBackupAtMs: Long = 0L
) {
    val hasProfileEmail: Boolean get() = email.isNotBlank()
}

data class DriveUploadResult(
    val fileId: String,
    val fileName: String,
    val webViewLink: String
)

/**
 * Google Account (Email) OAuth 2.0 + PKCE connector for 15 GB Google Drive Cloud storage,
 * native Google Slides creation, Google Docs notes, and zero-setup Android app connectors
 * for Google Keep Notes, Google Slides, and Google Drive.
 *
 * All tokens and OAuth secrets are stored exclusively inside Keystore-backed [SecurePrefs].
 */
object GoogleCloudConnector {

    const val OAUTH_REDIRECT_URI = "com.smartfocusai.app:/oauth2redirect"
    const val GOOGLE_CLOUD_CONSOLE_URL = "https://console.cloud.google.com/apis/credentials"

    const val PKG_GOOGLE_KEEP = "com.google.android.keep"
    const val PKG_GOOGLE_DRIVE = "com.google.android.apps.docs"
    const val PKG_GOOGLE_SLIDES = "com.google.android.apps.docs.editors.slides"

    private const val KEY_EMAIL = "g_account_email"
    private const val KEY_NAME = "g_account_name"
    private const val KEY_CLIENT_ID = "g_oauth_client_id"
    private const val KEY_ACCESS_TOKEN = "g_oauth_access_token"
    private const val KEY_REFRESH_TOKEN = "g_oauth_refresh_token"
    private const val KEY_TOKEN_EXPIRY = "g_oauth_token_expiry_ms"
    private const val KEY_PKCE_VERIFIER = "g_oauth_pkce_verifier"
    private const val KEY_OAUTH_STATE = "g_oauth_state"
    private const val KEY_DRIVE_USED = "g_drive_used_bytes"
    private const val KEY_DRIVE_LIMIT = "g_drive_limit_bytes"
    private const val KEY_DRIVE_FOLDER_ID = "g_drive_folder_id"
    private const val KEY_LAST_BACKUP = "g_drive_last_backup_ms"
    private const val KEY_CONNECTOR_IMAGE_ENGINE = "connector_image_engine"
    private const val KEY_CONNECTOR_AUTO_WEB = "connector_auto_web"
    private const val KEY_CONNECTOR_AUTO_IMAGES = "connector_auto_web_images"

    private const val OAUTH_SCOPES =
        "openid email profile https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/presentations"

    @Volatile
    var pendingOAuthCallbackUri: Uri? = null

    fun isPackageInstalled(context: Context, packageName: String): Boolean = try {
        context.packageManager.getPackageInfo(packageName, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }

    fun getState(context: Context): GoogleAccountState {
        val email = SecurePrefs.getString(context, KEY_EMAIL)
        val name = SecurePrefs.getString(context, KEY_NAME)
        val clientId = SecurePrefs.getString(context, KEY_CLIENT_ID)
        val access = SecurePrefs.getString(context, KEY_ACCESS_TOKEN)
        val refresh = SecurePrefs.getString(context, KEY_REFRESH_TOKEN)
        val used = SecurePrefs.getString(context, KEY_DRIVE_USED).toLongOrNull() ?: -1L
        val limit = SecurePrefs.getString(context, KEY_DRIVE_LIMIT).toLongOrNull() ?: -1L
        val folder = SecurePrefs.getString(context, KEY_DRIVE_FOLDER_ID)
        val backupMs = SecurePrefs.getString(context, KEY_LAST_BACKUP).toLongOrNull() ?: 0L
        return GoogleAccountState(
            email = email,
            displayName = name,
            isOAuthConnected = access.isNotBlank() || refresh.isNotBlank(),
            clientId = clientId,
            driveUsedBytes = used,
            driveLimitBytes = limit,
            driveFolderId = folder,
            lastBackupAtMs = backupMs
        )
    }

    fun saveEmailProfile(context: Context, email: String, displayName: String = "") {
        SecurePrefs.putString(context, KEY_EMAIL, email.trim())
        if (displayName.isNotBlank()) {
            SecurePrefs.putString(context, KEY_NAME, displayName.trim())
        }
    }

    fun saveClientId(context: Context, clientId: String) {
        SecurePrefs.putString(context, KEY_CLIENT_ID, normalizeSecretKey(clientId))
    }

    fun getPreferredImageEngine(context: Context): ImageGenEngine =
        ImageGenEngine.fromId(SecurePrefs.getString(context, KEY_CONNECTOR_IMAGE_ENGINE))

    fun setPreferredImageEngine(context: Context, engine: ImageGenEngine) {
        SecurePrefs.putString(context, KEY_CONNECTOR_IMAGE_ENGINE, engine.id)
    }

    fun isAutoWebSearchEnabled(context: Context): Boolean {
        val v = SecurePrefs.getString(context, KEY_CONNECTOR_AUTO_WEB)
        return v.isBlank() || v == "1"
    }

    fun setAutoWebSearchEnabled(context: Context, enabled: Boolean) {
        SecurePrefs.putString(context, KEY_CONNECTOR_AUTO_WEB, if (enabled) "1" else "0")
    }

    fun isAutoWebImagesEnabled(context: Context): Boolean {
        val v = SecurePrefs.getString(context, KEY_CONNECTOR_AUTO_IMAGES)
        return v.isBlank() || v == "1"
    }

    fun setAutoWebImagesEnabled(context: Context, enabled: Boolean) {
        SecurePrefs.putString(context, KEY_CONNECTOR_AUTO_IMAGES, if (enabled) "1" else "0")
    }

    fun signOut(context: Context) {
        listOf(
            KEY_EMAIL, KEY_NAME, KEY_ACCESS_TOKEN, KEY_REFRESH_TOKEN,
            KEY_TOKEN_EXPIRY, KEY_PKCE_VERIFIER, KEY_OAUTH_STATE,
            KEY_DRIVE_USED, KEY_DRIVE_LIMIT, KEY_DRIVE_FOLDER_ID
        ).forEach { SecurePrefs.putString(context, it, "") }
    }

    /** Generates an RFC 7636 PKCE verifier & S256 code challenge and opens Google Sign-In in browser. */
    fun launchGoogleOAuthSignIn(context: Context, rawClientId: String, loginHintEmail: String = ""): Result<Unit> {
        val clientId = normalizeSecretKey(rawClientId)
        if (clientId.isBlank() || !clientId.contains(".apps.googleusercontent.com")) {
            return Result.failure(
                Exception("Enter a valid Google OAuth Client ID ending in .apps.googleusercontent.com")
            )
        }
        return try {
            saveClientId(context, clientId)
            val randomBytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
            val verifier = base64UrlNoPad(randomBytes)
            val challenge = computePkceS256Challenge(verifier)
            val state = UUID.randomUUID().toString().replace("-", "")

            SecurePrefs.putString(context, KEY_PKCE_VERIFIER, verifier)
            SecurePrefs.putString(context, KEY_OAUTH_STATE, state)

            val authUrl = buildString {
                append("https://accounts.google.com/o/oauth2/v2/auth")
                append("?client_id=").append(URLEncoder.encode(clientId, "UTF-8"))
                append("&redirect_uri=").append(URLEncoder.encode(OAUTH_REDIRECT_URI, "UTF-8"))
                append("&response_type=code")
                append("&scope=").append(URLEncoder.encode(OAUTH_SCOPES, "UTF-8"))
                append("&code_challenge=").append(URLEncoder.encode(challenge, "UTF-8"))
                append("&code_challenge_method=S256")
                append("&access_type=offline")
                append("&prompt=consent")
                append("&state=").append(URLEncoder.encode(state, "UTF-8"))
                if (loginHintEmail.isNotBlank() && loginHintEmail.contains("@")) {
                    append("&login_hint=").append(URLEncoder.encode(loginHintEmail.trim(), "UTF-8"))
                }
            }

            if (FocusSessionStore.isFocusScreenLocked(context)) {
                MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                FocusSessionStore.markAllowedExternalLaunch()
            }
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception("Could not open browser for Google Sign-In: ${e.message}"))
        }
    }

    /** Exchanges the returned OAuth 2.0 authorization code using PKCE verifier and loads profile + 15 GB quota. */
    fun handleOAuthRedirect(context: Context, callbackUri: Uri): Result<GoogleAccountState> {
        val error = callbackUri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            return Result.failure(Exception("Google Sign-In cancelled or denied ($error)."))
        }
        val returnedState = callbackUri.getQueryParameter("state").orEmpty()
        val expectedState = SecurePrefs.getString(context, KEY_OAUTH_STATE)
        if (expectedState.isNotBlank() && returnedState != expectedState) {
            return Result.failure(Exception("OAuth state mismatch. Please try signing in again."))
        }
        val code = callbackUri.getQueryParameter("code").orEmpty()
        if (code.isBlank()) {
            return Result.failure(Exception("No authorization code received from Google."))
        }
        val verifier = SecurePrefs.getString(context, KEY_PKCE_VERIFIER)
        val clientId = SecurePrefs.getString(context, KEY_CLIENT_ID)
        if (verifier.isBlank() || clientId.isBlank()) {
            return Result.failure(Exception("Missing PKCE session. Please tap Sign in with Google again."))
        }

        var conn: HttpURLConnection? = null
        return try {
            conn = URL("https://oauth2.googleapis.com/token").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")

            val form = listOf(
                "code" to code,
                "client_id" to clientId,
                "redirect_uri" to OAUTH_REDIRECT_URI,
                "grant_type" to "authorization_code",
                "code_verifier" to verifier
            ).joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }

            conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            val body = (if (status in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                throw Exception("Token exchange failed ($status): ${parseGoogleApiError(body)}")
            }
            val json = JSONObject(body)
            val accessToken = json.optString("access_token")
            val refreshToken = json.optString("refresh_token")
            val expiresInSec = json.optLong("expires_in", 3500L)
            if (accessToken.isBlank()) throw Exception("Google returned an empty access token.")

            SecurePrefs.putString(context, KEY_ACCESS_TOKEN, accessToken)
            if (refreshToken.isNotBlank()) {
                SecurePrefs.putString(context, KEY_REFRESH_TOKEN, refreshToken)
            }
            SecurePrefs.putString(context, KEY_TOKEN_EXPIRY, (System.currentTimeMillis() + (expiresInSec - 60L) * 1000L).toString())
            SecurePrefs.putString(context, KEY_PKCE_VERIFIER, "")
            SecurePrefs.putString(context, KEY_OAUTH_STATE, "")

            fetchUserInfoAndQuota(context, accessToken)
            Result.success(getState(context))
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Google OAuth failed."))
        } finally {
            conn?.disconnect()
        }
    }

    /** Refreshes OAuth access token automatically when expired. */
    fun getValidAccessToken(context: Context): Result<String> {
        val access = SecurePrefs.getString(context, KEY_ACCESS_TOKEN)
        val expiry = SecurePrefs.getString(context, KEY_TOKEN_EXPIRY).toLongOrNull() ?: 0L
        if (access.isNotBlank() && System.currentTimeMillis() < expiry) {
            return Result.success(access)
        }
        val refresh = SecurePrefs.getString(context, KEY_REFRESH_TOKEN)
        val clientId = SecurePrefs.getString(context, KEY_CLIENT_ID)
        if (refresh.isBlank() || clientId.isBlank()) {
            return if (access.isNotBlank() && expiry == 0L) {
                Result.success(access)
            } else {
                Result.failure(Exception("Google Cloud session expired. Sign in again in Connectors."))
            }
        }
        var conn: HttpURLConnection? = null
        return try {
            conn = URL("https://oauth2.googleapis.com/token").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 12_000
            conn.readTimeout = 15_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            val form = listOf(
                "client_id" to clientId,
                "refresh_token" to refresh,
                "grant_type" to "refresh_token"
            ).joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }
            conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw Exception(parseGoogleApiError(body))
            val json = JSONObject(body)
            val newAccess = json.optString("access_token")
            val expiresIn = json.optLong("expires_in", 3500L)
            if (newAccess.isBlank()) throw Exception("Empty refreshed token.")
            SecurePrefs.putString(context, KEY_ACCESS_TOKEN, newAccess)
            SecurePrefs.putString(context, KEY_TOKEN_EXPIRY, (System.currentTimeMillis() + (expiresIn - 60L) * 1000L).toString())
            Result.success(newAccess)
        } catch (e: Exception) {
            Result.failure(Exception("Could not refresh Google session: ${e.message}"))
        } finally {
            conn?.disconnect()
        }
    }

    /** Manually connect using a verified Google OAuth access token (power users / OAuth Playground). */
    fun connectWithManualToken(context: Context, rawToken: String): Result<GoogleAccountState> {
        val token = normalizeSecretKey(rawToken)
        if (token.length < 20) return Result.failure(Exception("Please paste a valid Google OAuth access token."))
        return try {
            val ok = fetchUserInfoAndQuota(context, token)
            if (!ok) {
                return Result.failure(Exception("Could not verify this Google token. Ensure drive.file & email scopes are included."))
            }
            SecurePrefs.putString(context, KEY_ACCESS_TOKEN, token)
            SecurePrefs.putString(context, KEY_TOKEN_EXPIRY, (System.currentTimeMillis() + 3300_000L).toString())
            Result.success(getState(context))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun refreshQuota(context: Context): Result<GoogleAccountState> {
        val tokenRes = getValidAccessToken(context)
        if (tokenRes.isFailure) return Result.failure(tokenRes.exceptionOrNull()!!)
        val ok = fetchUserInfoAndQuota(context, tokenRes.getOrThrow())
        return if (ok) Result.success(getState(context)) else Result.failure(Exception("Could not refresh Google Drive quota."))
    }

    private fun fetchUserInfoAndQuota(context: Context, accessToken: String): Boolean {
        var anyOk = false
        val userBody = authedGet("https://www.googleapis.com/oauth2/v3/userinfo", accessToken)
        if (!userBody.isNullOrBlank()) {
            runCatching {
                val u = JSONObject(userBody)
                val email = u.optString("email").trim()
                val name = u.optString("name").trim()
                if (email.isNotBlank()) {
                    SecurePrefs.putString(context, KEY_EMAIL, email)
                    anyOk = true
                }
                if (name.isNotBlank()) SecurePrefs.putString(context, KEY_NAME, name)
            }
        }
        val quotaBody = authedGet(
            "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress,displayName),storageQuota(usage,limit)",
            accessToken
        )
        if (!quotaBody.isNullOrBlank()) {
            runCatching {
                val root = JSONObject(quotaBody)
                root.optJSONObject("user")?.let { u ->
                    u.optString("emailAddress").takeIf { it.isNotBlank() }?.let {
                        SecurePrefs.putString(context, KEY_EMAIL, it)
                    }
                    u.optString("displayName").takeIf { it.isNotBlank() }?.let {
                        SecurePrefs.putString(context, KEY_NAME, it)
                    }
                }
                root.optJSONObject("storageQuota")?.let { q ->
                    val usage = q.optString("usage").toLongOrNull() ?: -1L
                    val limit = q.optString("limit").toLongOrNull() ?: (15L * 1024L * 1024L * 1024L)
                    if (usage >= 0L) SecurePrefs.putString(context, KEY_DRIVE_USED, usage.toString())
                    if (limit > 0L) SecurePrefs.putString(context, KEY_DRIVE_LIMIT, limit.toString())
                    anyOk = true
                }
            }
        }
        return anyOk
    }

    private fun ensureAppFolderId(context: Context, accessToken: String): String? {
        val cached = SecurePrefs.getString(context, KEY_DRIVE_FOLDER_ID)
        if (cached.isNotBlank()) return cached

        val q = URLEncoder.encode(
            "name = 'Smart Focus AI' and mimeType = 'application/vnd.google-apps.folder' and trashed = false",
            "UTF-8"
        )
        val searchBody = authedGet(
            "https://www.googleapis.com/drive/v3/files?q=$q&fields=files(id,name)&pageSize=1",
            accessToken
        )
        if (!searchBody.isNullOrBlank()) {
            val foundId = runCatching {
                JSONObject(searchBody).optJSONArray("files")?.optJSONObject(0)?.optString("id")
            }.getOrNull()
            if (!foundId.isNullOrBlank()) {
                SecurePrefs.putString(context, KEY_DRIVE_FOLDER_ID, foundId)
                return foundId
            }
        }

        // Create "Smart Focus AI" folder in user's 15 GB Google Drive
        val meta = JSONObject()
            .put("name", "Smart Focus AI")
            .put("mimeType", "application/vnd.google-apps.folder")
        val created = authedPostJson(
            "https://www.googleapis.com/drive/v3/files?fields=id",
            accessToken,
            meta.toString()
        )
        val newId = created?.let { runCatching { JSONObject(it).optString("id") }.getOrNull() }
        if (!newId.isNullOrBlank()) {
            SecurePrefs.putString(context, KEY_DRIVE_FOLDER_ID, newId)
            return newId
        }
        return null
    }

    /** Uploads any file (PDF, generated/web Image, PPTX Slides, Chat Backup JSON) to Google Drive. */
    fun uploadFileToDrive(
        context: Context,
        file: File,
        mimeType: String,
        targetName: String = file.name,
        convertToMimeType: String? = null
    ): Result<DriveUploadResult> {
        if (!file.exists()) return Result.failure(Exception("File does not exist."))
        return uploadBytesToDrive(context, file.readBytes(), mimeType, targetName, convertToMimeType)
    }

    fun uploadBytesToDrive(
        context: Context,
        bytes: ByteArray,
        sourceMimeType: String,
        targetName: String,
        convertToMimeType: String? = null
    ): Result<DriveUploadResult> {
        val tokenRes = getValidAccessToken(context)
        if (tokenRes.isFailure) return Result.failure(tokenRes.exceptionOrNull()!!)
        val token = tokenRes.getOrThrow()

        var conn: HttpURLConnection? = null
        return try {
            val folderId = ensureAppFolderId(context, token)
            val metadata = JSONObject().put("name", targetName)
            if (!convertToMimeType.isNullOrBlank()) {
                metadata.put("mimeType", convertToMimeType)
            }
            if (!folderId.isNullOrBlank()) {
                metadata.put("parents", JSONArray().put(folderId))
            }

            val boundary = "smartfocus_${UUID.randomUUID().toString().replace("-", "")}"
            val bodyOut = ByteArrayOutputStream()
            fun writeStr(s: String) = bodyOut.write(s.toByteArray(Charsets.UTF_8))
            writeStr("--$boundary\r\n")
            writeStr("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            writeStr(metadata.toString())
            writeStr("\r\n--$boundary\r\n")
            writeStr("Content-Type: $sourceMimeType\r\n\r\n")
            bodyOut.write(bytes)
            writeStr("\r\n--$boundary--\r\n")

            conn = URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,webViewLink")
                .openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.doOutput = true
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            conn.outputStream.use { it.write(bodyOut.toByteArray()) }

            val code = conn.responseCode
            val resp = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw Exception("Drive upload error ($code): ${parseGoogleApiError(resp)}")
            }
            val obj = JSONObject(resp)
            val id = obj.optString("id")
            val name = obj.optString("name", targetName)
            val link = obj.optString("webViewLink").ifBlank { "https://drive.google.com/file/d/$id/view" }
            Result.success(DriveUploadResult(id, name, link))
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Google Drive upload failed."))
        } finally {
            conn?.disconnect()
        }
    }

    /** Creates a native Google Slides presentation inside the user's 15 GB Google Drive via PPTX conversion. */
    fun createNativeGoogleSlides(
        context: Context,
        title: String,
        markdownBody: String
    ): Result<DriveUploadResult> {
        val pptxRes = GuruSlidesGenerator.createPptxFile(context, title, markdownBody)
        if (pptxRes.isFailure) return Result.failure(pptxRes.exceptionOrNull()!!)
        val file = pptxRes.getOrThrow()
        val cleanTitle = title.trim().ifBlank { "Smart Focus Slides" }.take(80)
        return uploadFileToDrive(
            context = context,
            file = file,
            mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            targetName = cleanTitle,
            convertToMimeType = "application/vnd.google-apps.presentation"
        )
    }

    /** Saves clean AI study notes as a native Google Doc inside the user's Google Drive. */
    fun saveNoteAsGoogleDoc(context: Context, title: String, markdownBody: String): Result<DriveUploadResult> {
        val cleanText = GuruMathAndMarkdown.toCleanPlainText(markdownBody)
        val cleanTitle = title.trim().ifBlank { "Smart Focus Note" }.take(80)
        return uploadBytesToDrive(
            context = context,
            bytes = "$cleanTitle\n\n$cleanText".toByteArray(Charsets.UTF_8),
            sourceMimeType = "text/plain; charset=UTF-8",
            targetName = cleanTitle,
            convertToMimeType = "application/vnd.google-apps.document"
        )
    }

    /** Backs up AI Tutor chats + Focus stats + Daily Routine into `SmartFocusAI_Backup.json` on Drive. */
    fun backupAllToDrive(context: Context, chats: List<GuruChat>): Result<DriveUploadResult> {
        val backupJson = buildBackupPayload(context, chats)
        val res = uploadBytesToDrive(
            context = context,
            bytes = backupJson.toByteArray(Charsets.UTF_8),
            sourceMimeType = "application/json",
            targetName = "SmartFocusAI_Backup_${System.currentTimeMillis() / 1000L}.json"
        )
        if (res.isSuccess) {
            SecurePrefs.putString(context, KEY_LAST_BACKUP, System.currentTimeMillis().toString())
            runCatching { refreshQuota(context) }
        }
        return res
    }

    /** Saves a local JSON backup into `Downloads/SmartFocusAI` (works offline & without OAuth). */
    fun exportLocalBackupFile(context: Context, chats: List<GuruChat>): Result<File> {
        return try {
            val dir = File(context.applicationContext.filesDir, "guru_exports")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "SmartFocusAI_Backup.json")
            file.writeText(buildBackupPayload(context, chats), Charsets.UTF_8)
            Result.success(file)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Restores latest `SmartFocusAI_Backup_*.json` chat list from the user's Google Drive. */
    fun restoreLatestChatsFromDrive(context: Context): Result<List<GuruChat>> {
        val tokenRes = getValidAccessToken(context)
        if (tokenRes.isFailure) return Result.failure(tokenRes.exceptionOrNull()!!)
        val token = tokenRes.getOrThrow()
        return try {
            val q = URLEncoder.encode("name contains 'SmartFocusAI_Backup' and trashed = false", "UTF-8")
            val listBody = authedGet(
                "https://www.googleapis.com/drive/v3/files?q=$q&orderBy=modifiedTime%20desc&pageSize=1&fields=files(id,name)",
                token
            ) ?: throw Exception("Could not list Drive backups.")
            val fileId = JSONObject(listBody).optJSONArray("files")?.optJSONObject(0)?.optString("id")
                ?.takeIf { it.isNotBlank() }
                ?: return Result.failure(Exception("No Smart Focus AI backup found in your Google Drive yet."))
            val content = authedGet("https://www.googleapis.com/drive/v3/files/$fileId?alt=media", token)
                ?: throw Exception("Could not download backup file from Drive.")
            val root = JSONObject(content)
            val chatsRaw = root.optJSONArray("chats")?.toString() ?: "[]"
            Result.success(AiTutorStorage.parseChatsJson(chatsRaw))
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: "Restore failed."))
        }
    }

    internal fun buildBackupPayload(context: Context, chats: List<GuruChat>): String {
        val snap = FocusSessionStore.getSnapshot(context)
        val root = JSONObject()
            .put("app", "Smart Focus AI")
            .put("exportedAtMs", System.currentTimeMillis())
            .put(
                "focusSummary",
                JSONObject()
                    .put("todayMinutes", snap.todayFocusSeconds / 60)
                    .put("totalSessions", snap.totalCompletedSessions)
                    .put("currentStreakDays", snap.currentStreakDays)
                    .put("longestStreakDays", snap.bestStreakDays)
            )
            .put("chats", JSONArray(AiTutorStorage.serializeChatsJson(chats)))
        return root.toString(2)
    }

    /**
     * Zero-setup 1-tap connector: sends clean Unicode study note directly into the Google Keep
     * Notes app (`com.google.android.keep`), falling back gracefully to system Share sheet.
     */
    fun sendNoteToGoogleKeep(context: Context, title: String, markdownBody: String): Boolean {
        val cleanTitle = title.trim().ifBlank { "Smart Focus Note" }.take(80)
        val cleanBody = GuruMathAndMarkdown.toCleanPlainText(markdownBody)
        val installed = isPackageInstalled(context, PKG_GOOGLE_KEEP)
        return try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, cleanTitle)
                putExtra(Intent.EXTRA_TITLE, cleanTitle)
                putExtra(Intent.EXTRA_TEXT, "$cleanTitle\n\n$cleanBody")
                if (installed) setPackage(PKG_GOOGLE_KEEP)
            }
            val launch = if (installed) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } else {
                Intent.createChooser(intent, "Save Note to Google Keep / Notes")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (FocusSessionStore.isFocusScreenLocked(context)) {
                MainActivity.releaseScreenPinIfActive(forAllowedLaunch = true)
                FocusSessionStore.markAllowedExternalLaunch(packageName = if (installed) PKG_GOOGLE_KEEP else null)
            }
            context.startActivity(launch)
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Computes RFC 7636 S256 PKCE code challenge (JVM-testable). */
    internal fun computePkceS256Challenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64UrlNoPad(digest)
    }

    private fun base64UrlNoPad(bytes: ByteArray): String =
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    internal fun formatStorageGb(bytes: Long): String {
        if (bytes < 0L) return "—"
        val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) {
            String.format(Locale.US, "%.2f GB", gb)
        } else {
            val mb = bytes.toDouble() / (1024.0 * 1024.0)
            String.format(Locale.US, "%.0f MB", mb)
        }
    }

    internal fun parseGoogleApiError(body: String): String {
        return try {
            val obj = JSONObject(body)
            obj.optString("error_description").takeIf { it.isNotBlank() }
                ?: obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("error").ifBlank { body.take(160) }
        } catch (_: Exception) {
            body.take(160).ifBlank { "Unknown Google API error" }
        }
    }

    private fun authedGet(urlStr: String, accessToken: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 12_000
            conn.readTimeout = 20_000
            conn.setRequestProperty("Authorization", "Bearer $accessToken")
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun authedPostJson(urlStr: String, accessToken: String, jsonBody: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 12_000
            conn.readTimeout = 20_000
            conn.doOutput = true
            conn.setRequestProperty("Authorization", "Bearer $accessToken")
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}

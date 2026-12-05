package com.example.data.service

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private const val TAG = "GmailSenderService"
private const val GMAIL_SEND_ENDPOINT = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send"
const val GMAIL_SEND_SCOPE = "https://www.googleapis.com/auth/gmail.send"

sealed interface GmailSendResult {
    data class Sent(val messageId: String, val threadId: String) : GmailSendResult
    data class Failed(val errorMessage: String, val httpCode: Int = 0) : GmailSendResult
}

class GmailSenderService(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    /**
     * Sends a single individual 1-to-1 email via Gmail API using the user's OAuth 2.0 access token.
     * Never sends bulk CC/BCC messages. Sanitizes headers to prevent CRLF header injection.
     */
    suspend fun sendIndividualEmail(
        accessToken: String,
        fromEmail: String,
        toEmail: String,
        subject: String,
        body: String
    ): GmailSendResult = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) {
            return@withContext GmailSendResult.Failed(
                "Gmail OAuth 2.0 sending access is not authorized. Connect Gmail in Gmail Settings first."
            )
        }
        val cleanTo = sanitizeHeader(toEmail).lowercase()
        val cleanFrom = sanitizeHeader(fromEmail).lowercase()
        val cleanSubject = sanitizeHeader(subject)

        if (!LeadParser.isValidEmail(cleanTo)) {
            return@withContext GmailSendResult.Failed("Invalid recipient email address: $cleanTo")
        }
        if (cleanSubject.isBlank() || body.isBlank()) {
            return@withContext GmailSendResult.Failed("Email subject and body must not be blank.")
        }

        try {
            val encodedSubject = "=?UTF-8?B?${
                Base64.encodeToString(cleanSubject.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            }?="

            val mimeMessage = buildString {
                if (cleanFrom.isNotBlank()) {
                    append("From: $cleanFrom\r\n")
                }
                append("To: $cleanTo\r\n")
                append("Subject: $encodedSubject\r\n")
                append("MIME-Version: 1.0\r\n")
                append("Content-Type: text/plain; charset=\"UTF-8\"\r\n")
                append("Content-Transfer-Encoding: 8bit\r\n")
                append("\r\n")
                append(body.replace("\r\n", "\n").replace("\n", "\r\n"))
            }

            val rawBase64Url = Base64.encodeToString(
                mimeMessage.toByteArray(Charsets.UTF_8),
                Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
            )

            val jsonBody = JSONObject().apply {
                put("raw", rawBase64Url)
            }

            val request = Request.Builder()
                .url(GMAIL_SEND_ENDPOINT)
                .header("Authorization", "Bearer $accessToken")
                .header("Content-Type", "application/json")
                .post(jsonBody.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val responseText = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val parsed = try {
                        JSONObject(responseText)
                    } catch (_: Exception) {
                        JSONObject()
                    }
                    GmailSendResult.Sent(
                        messageId = parsed.optString("id"),
                        threadId = parsed.optString("threadId")
                    )
                } else {
                    val apiErrorMsg = try {
                        JSONObject(responseText)
                            .optJSONObject("error")
                            ?.optString("message")
                            .orEmpty()
                    } catch (_: Exception) {
                        ""
                    }
                    val friendly = when (response.code) {
                        401 -> "Gmail OAuth token expired or unauthorized. Reconnect Gmail in Gmail Settings."
                        403 -> "Gmail API access denied (${apiErrorMsg.ifBlank { "enable Gmail API and grant gmail.send scope" }})."
                        429 -> "Gmail sending rate limit reached. Increase send interval or retry later."
                        else -> "Gmail API error (HTTP ${response.code}): ${apiErrorMsg.ifBlank { "Unable to deliver email" }}"
                    }
                    Log.w(TAG, "Gmail send failed: HTTP ${response.code}")
                    GmailSendResult.Failed(friendly, response.code)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Gmail API network exception", e)
            GmailSendResult.Failed(e.localizedMessage ?: "Network error sending email via Gmail API.")
        }
    }

    private fun sanitizeHeader(value: String): String =
        value.replace("\r", " ").replace("\n", " ").trim()
}

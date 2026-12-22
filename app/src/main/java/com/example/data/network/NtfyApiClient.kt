package com.example.data.network

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.settings.ServerAuthType
import com.example.data.settings.ServerSettings
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class NtfyWireAttachment(
    val name: String? = null,
    val url: String? = null,
    val type: String? = null,
    val size: Long? = null,
    val expires: Long? = null
)

@JsonClass(generateAdapter = true)
data class NtfyWireEvent(
    val id: String? = null,
    val time: Long? = null,
    val event: String? = null,
    val topic: String? = null,
    val title: String? = null,
    val message: String? = null,
    val priority: Int? = null,
    val tags: List<String>? = null,
    val click: String? = null,
    val attachment: NtfyWireAttachment? = null
)

@JsonClass(generateAdapter = true)
data class NtfyHealthResponse(
    @Json(name = "healthy") val healthy: Boolean? = null
)

sealed class ConnectionTestResult {
    data class Success(val latencyMs: Long, val detail: String) : ConnectionTestResult()
    data class AuthError(val httpCode: Int, val detail: String) : ConnectionTestResult()
    data class Failure(val detail: String) : ConnectionTestResult()
}

data class ResolvedFileMeta(
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

class NtfyApiClient {

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val eventAdapter = moshi.adapter(NtfyWireEvent::class.java)
    private val healthAdapter = moshi.adapter(NtfyHealthResponse::class.java)

    private val apiClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val streamClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun testConnection(settings: ServerSettings): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            val baseUrl = settings.normalizedBaseUrl()
            if (baseUrl.isEmpty() || baseUrl.toHttpUrlOrNull() == null) {
                return@withContext ConnectionTestResult.Failure("Enter a valid server URL (e.g. http://192.168.1.10:8080)")
            }

            val authHeader = settings.authorizationHeader()
            val startNanos = System.nanoTime()

            try {
                // Step 1: Check /v1/health endpoint
                val healthReq = Request.Builder()
                    .url("$baseUrl/v1/health")
                    .apply { if (authHeader != null) header("Authorization", authHeader) }
                    .get()
                    .build()

                var serverHealthy = false
                var statusCode = 0

                apiClient.newCall(healthReq).execute().use { resp ->
                    statusCode = resp.code
                    val bodyStr = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val parsed = runCatching { healthAdapter.fromJson(bodyStr) }.getOrNull()
                        serverHealthy = parsed?.healthy ?: true
                    } else if (resp.code == 401 || resp.code == 403) {
                        return@withContext ConnectionTestResult.AuthError(
                            resp.code,
                            "Server rejected credentials (HTTP ${resp.code})"
                        )
                    } else if (resp.code == 404) {
                        // Fallback for older ntfy instances or proxy paths without /v1/health
                        val rootReq = Request.Builder()
                            .url("$baseUrl/")
                            .apply { if (authHeader != null) header("Authorization", authHeader) }
                            .head()
                            .build()
                        apiClient.newCall(rootReq).execute().use { rootResp ->
                            statusCode = rootResp.code
                            serverHealthy = rootResp.isSuccessful || rootResp.code in 300..399
                        }
                    }
                }

                if (!serverHealthy) {
                    return@withContext ConnectionTestResult.Failure(
                        "Server responded with HTTP $statusCode"
                    )
                }

                // Step 2: If auth is configured, verify credentials against /v1/account
                if (settings.authType != ServerAuthType.NONE && authHeader != null) {
                    val accountReq = Request.Builder()
                        .url("$baseUrl/v1/account")
                        .header("Authorization", authHeader)
                        .get()
                        .build()
                    apiClient.newCall(accountReq).execute().use { acctResp ->
                        if (acctResp.code == 401 || acctResp.code == 403) {
                            return@withContext ConnectionTestResult.AuthError(
                                acctResp.code,
                                "Reached server, but authentication failed (HTTP ${acctResp.code})"
                            )
                        }
                    }
                }

                val latencyMs = ((System.nanoTime() - startNanos) / 1_000_000L).coerceAtLeast(1L)
                val authNote = if (settings.authType != ServerAuthType.NONE && authHeader != null) {
                    "Authenticated • ${latencyMs} ms"
                } else {
                    "Healthy • ${latencyMs} ms"
                }
                ConnectionTestResult.Success(latencyMs = latencyMs, detail = authNote)
            } catch (e: IOException) {
                ConnectionTestResult.Failure(
                    e.localizedMessage ?: "Unable to reach $baseUrl"
                )
            } catch (e: Exception) {
                ConnectionTestResult.Failure(
                    e.localizedMessage ?: "Unexpected connection error"
                )
            }
        }

    suspend fun publishText(
        settings: ServerSettings,
        topic: String,
        message: String,
        title: String? = null,
        priority: Int = 3,
        clickUrl: String? = null
    ): Result<NtfyWireEvent> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = settings.normalizedBaseUrl()
            require(baseUrl.isNotEmpty() && baseUrl.toHttpUrlOrNull() != null) {
                "Configure a valid ntfy server URL in Settings first."
            }
            val encodedTopic = URLEncoder.encode(topic.trim(), "UTF-8")
            val body = message.toRequestBody("text/plain; charset=utf-8".toMediaTypeOrNull())
            val reqBuilder = Request.Builder()
                .url("$baseUrl/$encodedTopic")
                .post(body)
                .header("Priority", priority.coerceIn(1, 5).toString())

            settings.authorizationHeader()?.let { reqBuilder.header("Authorization", it) }
            title?.trim()?.takeIf { it.isNotEmpty() }?.let {
                reqBuilder.header("Title", sanitizeHeaderValue(it))
            }
            clickUrl?.trim()?.takeIf { it.isNotEmpty() }?.let {
                reqBuilder.header("Click", sanitizeHeaderValue(it))
            }

            apiClient.newCall(reqBuilder.build()).execute().use { response ->
                val respText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Publish failed (HTTP ${response.code}): ${respText.take(120)}")
                }
                parseEvent(respText) ?: NtfyWireEvent(
                    id = "local_${System.currentTimeMillis()}",
                    time = System.currentTimeMillis() / 1000L,
                    event = "message",
                    topic = topic,
                    title = title,
                    message = message,
                    priority = priority,
                    click = clickUrl
                )
            }
        }
    }

    suspend fun publishFile(
        context: Context,
        settings: ServerSettings,
        topic: String,
        uri: Uri,
        title: String? = null,
        caption: String? = null,
        priority: Int = 3
    ): Result<NtfyWireEvent> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = settings.normalizedBaseUrl()
            require(baseUrl.isNotEmpty() && baseUrl.toHttpUrlOrNull() != null) {
                "Configure a valid ntfy server URL in Settings first."
            }
            val meta = resolveFileMeta(context, uri)
            val encodedTopic = URLEncoder.encode(topic.trim(), "UTF-8")
            val contentResolver = context.contentResolver
            val mediaType = meta.mimeType.toMediaTypeOrNull()

            val streamingBody = object : RequestBody() {
                override fun contentType(): MediaType? = mediaType
                override fun contentLength(): Long = if (meta.sizeBytes > 0L) meta.sizeBytes else -1L
                override fun writeTo(sink: BufferedSink) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        sink.writeAll(input.source())
                    } ?: throw IOException("Unable to read shared file")
                }
            }

            val reqBuilder = Request.Builder()
                .url("$baseUrl/$encodedTopic")
                .put(streamingBody)
                .header("Filename", sanitizeHeaderValue(meta.displayName))
                .header("Priority", priority.coerceIn(1, 5).toString())

            settings.authorizationHeader()?.let { reqBuilder.header("Authorization", it) }
            title?.trim()?.takeIf { it.isNotEmpty() }?.let {
                reqBuilder.header("Title", sanitizeHeaderValue(it))
            }
            caption?.trim()?.takeIf { it.isNotEmpty() }?.let {
                reqBuilder.header("Message", sanitizeHeaderValue(it))
            }

            apiClient.newCall(reqBuilder.build()).execute().use { response ->
                val respText = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IOException("Upload failed (HTTP ${response.code}): ${respText.take(120)}")
                }
                parseEvent(respText) ?: NtfyWireEvent(
                    id = "local_file_${System.currentTimeMillis()}",
                    time = System.currentTimeMillis() / 1000L,
                    event = "message",
                    topic = topic,
                    title = title ?: meta.displayName,
                    message = caption?.takeIf { it.isNotBlank() } ?: "Sent file: ${meta.displayName}",
                    priority = priority,
                    attachment = NtfyWireAttachment(
                        name = meta.displayName,
                        type = meta.mimeType,
                        size = meta.sizeBytes
                    )
                )
            }
        }
    }

    suspend fun pollMessages(
        settings: ServerSettings,
        topics: List<String>,
        sinceTimestamp: Long = 0L,
        sinceOverride: String? = null
    ): Result<List<NtfyWireEvent>> = withContext(Dispatchers.IO) {
        runCatching {
            if (topics.isEmpty()) return@runCatching emptyList()
            val baseUrl = settings.normalizedBaseUrl()
            require(baseUrl.isNotEmpty() && baseUrl.toHttpUrlOrNull() != null) {
                "Invalid server URL"
            }
            val joinedTopics = topics.joinToString(",") { URLEncoder.encode(it.trim(), "UTF-8") }
            val sinceParam = sinceOverride?.takeIf { it.isNotBlank() }
                ?: if (sinceTimestamp > 0L) sinceTimestamp.toString() else "all"
            val reqBuilder = Request.Builder()
                .url("$baseUrl/$joinedTopics/json?poll=1&since=$sinceParam")
                .get()
            settings.authorizationHeader()?.let { reqBuilder.header("Authorization", it) }

            val results = mutableListOf<NtfyWireEvent>()
            apiClient.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Poll failed (HTTP ${response.code})")
                }
                val source = response.body?.source() ?: return@use
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    val parsed = parseEvent(line)
                    if (parsed != null && parsed.event == "message") {
                        results.add(parsed)
                    }
                }
            }
            results
        }
    }

    fun buildStreamCall(
        settings: ServerSettings,
        topics: List<String>,
        sinceTimestamp: Long
    ): Call? {
        if (topics.isEmpty()) return null
        val baseUrl = settings.normalizedBaseUrl()
        if (baseUrl.isEmpty() || baseUrl.toHttpUrlOrNull() == null) return null
        val joinedTopics = topics.joinToString(",") { URLEncoder.encode(it.trim(), "UTF-8") }
        val sinceParam = if (sinceTimestamp > 0L) sinceTimestamp.toString() else "all"
        val reqBuilder = Request.Builder()
            .url("$baseUrl/$joinedTopics/json?since=$sinceParam")
            .get()
        settings.authorizationHeader()?.let { reqBuilder.header("Authorization", it) }
        return streamClient.newCall(reqBuilder.build())
    }

    fun parseEvent(jsonLine: String): NtfyWireEvent? {
        val trimmed = jsonLine.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) return null
        return runCatching { eventAdapter.fromJson(trimmed) }.getOrNull()
    }

    fun resolveFileMeta(context: Context, uri: Uri): ResolvedFileMeta {
        var displayName = "shared_file"
        var size = -1L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        return ResolvedFileMeta(displayName = displayName, mimeType = mime, sizeBytes = size)
    }

    private fun sanitizeHeaderValue(raw: String): String {
        return raw.replace("\r", " ").replace("\n", " ").trim().take(256)
    }

    companion object {
        private val URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

        fun extractFirstUrl(text: String): String? {
            return URL_REGEX.find(text)?.value?.trimEnd('.', ',', ')', ']', ';')
        }
    }
}

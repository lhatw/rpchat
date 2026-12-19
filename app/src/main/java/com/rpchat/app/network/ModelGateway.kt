package com.rpchat.app.network

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.annotations.SerializedName
import com.rpchat.app.data.model.ApiProfile
import com.rpchat.app.data.model.ApiCategory
import com.rpchat.app.data.model.ChatMessage
import com.rpchat.app.data.model.MessageRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** OpenAI 兼容网关：支持 SSE 流式输出与最小连接测试 */
class ModelGateway {
    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    data class ChatResult(val content: String, val error: String? = null)

    /** 流式聊天，产出增量文本片段；出错时发出 error 片段 */
    fun chatStream(
        profile: ApiProfile,
        messages: List<ChatMessage>
    ): Flow<ChatResult> = flow {
        val url = profile.normalizedBaseUrl() + "/chat/completions"
        val body = ChatRequest(
            model = profile.model,
            messages = messages.map { Msg(role = it.role.name.lowercase(), content = it.content) },
            temperature = profile.temperature,
            top_p = profile.topP,
            max_tokens = profile.maxTokens,
            top_k = profile.topK,
            presence_penalty = profile.presencePenalty,
            frequency_penalty = profile.frequencyPenalty,
            repetition_penalty = profile.repetitionPenalty,
            stream = true
        )
        val json = gson.toJson(body)
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${profile.apiKey}")
            .header("Content-Type", "application/json")
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()

        val call = client.newCall(request)
        var gotAny = false
        var gotError = false
        fun errText(raw: String): String? = runCatching {
            val o = JsonParser.parseString(raw).asJsonObject.get("error") ?: return@runCatching null
            if (o.isJsonObject) o.asJsonObject.get("message")?.asString else o.asString
        }.getOrNull()
        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    val err = response.body?.string() ?: ""
                    gotError = true
                    emit(ChatResult("", parseError(response.code, err)))
                    return@use
                }
                val source = response.body?.source() ?: run {
                    gotError = true
                    emit(ChatResult("", "空响应体"))
                    return@use
                }
                while (!source.exhausted()) {
                    // 协程取消（用户点击停止）时立即退出，并触发下方 call.cancel()
                    currentCoroutineContext().ensureActive()
                    val line = source.readUtf8Line() ?: continue
                    val trimmed = line.trim()
                    // 兼容：部分服务忽略 stream=true 直接返回完整 JSON 或 200 返回 JSON 错误
                    if (trimmed.startsWith("{") && !trimmed.startsWith("data:")) {
                        val emsg = errText(trimmed)
                        if (!emsg.isNullOrBlank()) {
                            gotError = true
                            emit(ChatResult("", "模型返回错误：$emsg"))
                            return@use
                        }
                        val full = runCatching {
                            gson.fromJson(trimmed, NonStreamResponse::class.java)
                                ?.choices?.firstOrNull()?.message?.content
                        }.getOrNull()
                        if (!full.isNullOrBlank()) {
                            gotAny = true
                            emit(ChatResult(full))
                        }
                        continue
                    }
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    if (data.startsWith("{")) {
                        val emsg = errText(data)
                        if (!emsg.isNullOrBlank()) {
                            gotError = true
                            emit(ChatResult("", "模型返回错误：$emsg"))
                            return@use
                        }
                        val chunk = runCatching {
                            gson.fromJson(data, ChatChunk::class.java)
                        }.getOrNull()
                        val delta = chunk?.choices?.firstOrNull()?.delta?.content
                        if (!delta.isNullOrEmpty()) {
                            gotAny = true
                            emit(ChatResult(delta))
                        }
                    }
                }
            }
            if (!gotAny && !gotError) {
                emit(ChatResult("", "模型未返回内容"))
            }
        } catch (e: CancellationException) {
            // 真正取消底层 HTTP 请求，避免后台继续生成计费
            runCatching { call.cancel() }
            throw e
        } catch (e: Exception) {
            if (!gotError) emit(ChatResult("", "网络错误：${e.message ?: "未知"}"))
        }
    }.flowOn(Dispatchers.IO)

    /** 连接测试：按配置分类走对应端点，返回耗时或错误 */
    suspend fun testConnection(profile: ApiProfile): ChatResult =
        withIO {
            val isEmbedding = profile.category == ApiCategory.EMBEDDING
            val url = profile.normalizedBaseUrl() +
                if (isEmbedding) "/embeddings" else "/chat/completions"
            // 向量端点用 /embeddings 探测，对话端点用最小 chat 请求探测
            val json = if (isEmbedding) {
                gson.toJson(EmbeddingProbe(model = profile.model, input = listOf("ping")))
            } else {
                gson.toJson(
                    ChatRequest(
                        model = profile.model,
                        messages = listOf(Msg("user", "ping")),
                        temperature = 0f,
                        max_tokens = 4,
                        stream = false
                    )
                )
            }
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${profile.apiKey}")
                .header("Content-Type", "application/json")
                .post(json.toRequestBody("application/json".toMediaType()))
                .build()
            val start = System.currentTimeMillis()
            try {
                client.newCall(request).execute().use { response ->
                    val resp = response.body?.string() ?: ""
                    if (response.isSuccessful) {
                        ChatResult("连接成功（${profile.category}），耗时 ${System.currentTimeMillis() - start} ms")
                    } else {
                        ChatResult("", parseError(response.code, resp))
                    }
                }
            } catch (e: Exception) {
                ChatResult("", "网络错误：${e.message ?: "未知"}")
            }
        }

    /** 一次性问答（记忆提问用）：非流式请求，返回完整回答或错误 */
    suspend fun askOnce(
        profile: ApiProfile,
        systemPrompt: String,
        question: String
    ): ChatResult = withIO {
        val url = profile.normalizedBaseUrl() + "/chat/completions"
        val body = ChatRequest(
            model = profile.model,
            messages = listOf(
                Msg("system", systemPrompt),
                Msg("user", question)
            ),
            temperature = profile.temperature,
            top_p = profile.topP,
            max_tokens = profile.maxTokens,
            stream = false
        )
        val json = gson.toJson(body)
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${profile.apiKey}")
            .header("Content-Type", "application/json")
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val resp = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@use ChatResult("", parseError(response.code, resp))
                }
                val content = runCatching {
                    gson.fromJson(resp, NonStreamResponse::class.java)
                        ?.choices?.firstOrNull()?.message?.content
                }.getOrNull()
                if (content.isNullOrBlank()) {
                    ChatResult("", "模型未返回内容")
                } else {
                    ChatResult(content)
                }
            }
        } catch (e: Exception) {
            ChatResult("", "网络错误：${e.message ?: "未知"}")
        }
    }

    data class ToolCallResult(
        val content: String?,
        val toolCalls: List<ToolCall>,
        val error: String? = null
    )
    data class ToolCall(val id: String, val name: String, val argumentsJson: String)

    /**
     * 支持 function calling 的非流式请求。
     * @param messages 会话消息（可含 tool 角色的消息）
     * @param tools OpenAI tools 数组
     */
    suspend fun chatWithTools(
        profile: ApiProfile,
        messages: List<com.rpchat.app.data.model.ToolChatMessage>,
        tools: List<Map<String, Any>>
    ): ToolCallResult = withIO {
        val url = profile.normalizedBaseUrl() + "/chat/completions"
        val msgs = messages.map { m ->
            ToolsMsg(
                role = m.role,
                content = m.content,
                toolCallId = m.toolCallId,
                toolCalls = m.toolCalls?.map { tc ->
                    ToolsMsg.ToolCallOut(
                        id = tc.id,
                        function = ToolsMsg.FuncOut(tc.name, tc.arguments)
                    )
                }
            )
        }
        val body = ToolsRequest(
            model = profile.model,
            messages = msgs,
            temperature = profile.temperature,
            top_p = profile.topP,
            max_tokens = profile.maxTokens,
            top_k = profile.topK,
            presence_penalty = profile.presencePenalty,
            frequency_penalty = profile.frequencyPenalty,
            repetition_penalty = profile.repetitionPenalty,
            stream = false,
            tools = tools
        )
        val json = gson.toJson(body)
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${profile.apiKey}")
            .header("Content-Type", "application/json")
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()
        try {
            client.newCall(request).execute().use { response ->
                val resp = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@use ToolCallResult(null, emptyList(), parseError(response.code, resp))
                }
                val parsed = gson.fromJson(resp, ToolsResponse::class.java)
                val message = parsed?.choices?.firstOrNull()?.message
                val calls = message?.tool_calls?.map { tc ->
                    ToolCall(
                        id = tc.id ?: "",
                        name = tc.function?.name ?: "",
                        argumentsJson = tc.function?.arguments ?: "{}"
                    )
                } ?: emptyList()
                ToolCallResult(message?.content, calls)
            }
        } catch (e: Exception) {
            ToolCallResult(null, emptyList(), "网络错误：${e.message ?: "未知"}")
        }
    }

    /** 拉取 OpenAI 兼容 /models 端点的模型列表 */
    suspend fun fetchModels(profile: ApiProfile): Result<List<String>> = withIO {
        try {
            val url = profile.normalizedBaseUrl() + "/models"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${profile.apiKey}")
                .header("Content-Type", "application/json")
                .get()
                .build()
            client.newCall(request).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) return@withIO Result.failure(Exception(parseError(resp.code, body)))
                val parsed = gson.fromJson(body, ModelsResponse::class.java)
                val ids = parsed?.data?.mapNotNull { it.id }?.sorted() ?: emptyList()
                if (ids.isEmpty()) Result.failure(Exception("模型列表为空"))
                else Result.success(ids)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** 调用 OpenAI 兼容 /embeddings 端点，返回向量列表 */
    suspend fun embed(profile: ApiProfile, texts: List<String>): Result<List<List<Float>>> = withIO {
        try {
            val url = profile.normalizedBaseUrl() + "/embeddings"
            val body = mapOf("model" to profile.model, "input" to texts)
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${profile.apiKey}")
                .header("Content-Type", "application/json")
                .post(gson.toJson(body).toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request).execute().use { resp ->
                val respBody = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    return@withIO Result.failure(Exception(parseError(resp.code, respBody)))
                }
                val parsed = gson.fromJson(respBody, EmbeddingResponse::class.java)
                val vectors = parsed?.data?.sortedBy { it.index }?.map { it.embedding } ?: emptyList()
                Result.success(vectors)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun <T> withIO(block: suspend () -> T): T =
        kotlinx.coroutines.withContext(Dispatchers.IO) { block() }

    private fun parseError(code: Int, body: String): String = when (code) {
        401, 403 -> "鉴权失败：API Key 无效或无权限（$code）"
        404 -> "模型或端点不存在（404），请检查 Base URL 与模型名"
        429 -> "请求过于频繁或额度不足（429）"
        500, 502, 503 -> "服务端错误（$code）"
        else -> {
            val msg = runCatching {
                gson.fromJson(body, ErrorResponse::class.java)?.error?.message
            }.getOrNull()
            "请求失败（$code）：${msg ?: body.take(120)}"
        }
    }

    private data class ChatRequest(
        val model: String,
        val messages: List<Msg>,
        val temperature: Float,
        @SerializedName("top_p") val top_p: Float = 1f,
        @SerializedName("max_tokens") val max_tokens: Int = 2048,
        @SerializedName("top_k") val top_k: Int? = null,
        @SerializedName("presence_penalty") val presence_penalty: Float? = null,
        @SerializedName("frequency_penalty") val frequency_penalty: Float? = null,
        @SerializedName("repetition_penalty") val repetition_penalty: Float? = null,
        val stream: Boolean = true
    )

    private data class Msg(val role: String, val content: String)

    private data class ChatChunk(
        val choices: List<Choice>? = null
    ) {
        data class Choice(val delta: Delta? = null)
        data class Delta(val content: String? = null)
    }

    private data class ErrorResponse(val error: ErrorDetail? = null) {
        data class ErrorDetail(val message: String? = null)
    }

    private data class NonStreamResponse(val choices: List<Choice>? = null) {
        data class Choice(val message: Msg? = null)
    }

    // ===== Function calling DTO =====
    private class ToolsMsg(
        val role: String,
        val content: String? = null,
        @SerializedName("tool_call_id") val toolCallId: String? = null,
        @SerializedName("tool_calls") val toolCalls: List<ToolCallOut>? = null
    ) {
        class ToolCallOut(val id: String, val type: String = "function", val function: FuncOut)
        class FuncOut(val name: String, val arguments: String)
    }

    private class ToolsRequest(
        val model: String,
        val messages: List<ToolsMsg>,
        val temperature: Float,
        @SerializedName("top_p") val top_p: Float,
        @SerializedName("max_tokens") val max_tokens: Int,
        @SerializedName("top_k") val top_k: Int? = null,
        @SerializedName("presence_penalty") val presence_penalty: Float? = null,
        @SerializedName("frequency_penalty") val frequency_penalty: Float? = null,
        @SerializedName("repetition_penalty") val repetition_penalty: Float? = null,
        val stream: Boolean,
        val tools: List<Map<String, Any>>
    )

    private class ModelsResponse(val data: List<ModelItem>? = null) {
        class ModelItem(val id: String? = null)
    }

    private data class EmbeddingProbe(val model: String, val input: List<String>)

    private class EmbeddingResponse(val data: List<EmbeddingData>? = null) {
        class EmbeddingData(val index: Int = 0, val embedding: List<Float> = emptyList())
    }

    private class ToolsResponse(val choices: List<ToolsChoice>? = null) {
        class ToolsChoice(val message: ToolsAssistantMessage? = null)
    }
    private class ToolsAssistantMessage(
        val content: String? = null,
        @SerializedName("tool_calls") val tool_calls: List<ToolCallIn>? = null
    ) {
        class ToolCallIn(val id: String? = null, val function: FuncIn? = null)
        class FuncIn(val name: String? = null, val arguments: String? = null)
    }
}

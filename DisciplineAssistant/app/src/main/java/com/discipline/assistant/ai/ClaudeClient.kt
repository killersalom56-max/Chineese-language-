package com.discipline.assistant.ai

import com.discipline.assistant.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Minimal Messages API client with a tool-use loop. */
class ClaudeClient(private val prefs: Prefs) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    suspend fun run(
        system: String,
        messages: List<JSONObject>,
        tools: JSONArray,
        onTool: suspend (name: String, input: JSONObject) -> String
    ): String = withContext(Dispatchers.IO) {
        val msgs = JSONArray()
        messages.forEach { msgs.put(it) }

        repeat(6) {
            val body = JSONObject()
                .put("model", prefs.model)
                .put("max_tokens", 600)
                .put("system", system)
                .put("tools", tools)
                .put("messages", msgs)
            val req = Request.Builder()
                .url("https://api.anthropic.com/v1/messages")
                .header("x-api-key", prefs.apiKey)
                .header("anthropic-version", "2023-06-01")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val resp = http.newCall(req).execute().use { r ->
                val s = r.body?.string().orEmpty()
                if (!r.isSuccessful) error("Claude API ${r.code}: ${s.take(200)}")
                JSONObject(s)
            }

            val content = resp.getJSONArray("content")
            msgs.put(JSONObject().put("role", "assistant").put("content", content))

            if (resp.optString("stop_reason") != "tool_use") {
                return@withContext (0 until content.length())
                    .map { content.getJSONObject(it) }
                    .filter { it.getString("type") == "text" }
                    .joinToString(" ") { it.getString("text") }
                    .trim()
            }

            val results = JSONArray()
            for (i in 0 until content.length()) {
                val b = content.getJSONObject(i)
                if (b.getString("type") != "tool_use") continue
                val out = try {
                    onTool(b.getString("name"), b.getJSONObject("input"))
                } catch (e: Exception) {
                    "Error: ${e.message}"
                }
                results.put(
                    JSONObject().put("type", "tool_result")
                        .put("tool_use_id", b.getString("id")).put("content", out)
                )
            }
            msgs.put(JSONObject().put("role", "user").put("content", results))
        }
        "Sorry, that took too many steps."
    }
}

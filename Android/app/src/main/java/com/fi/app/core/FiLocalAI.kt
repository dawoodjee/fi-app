package com.fi.app.core

import android.content.Context
import com.fi.app.model.LineItem
import com.fi.app.model.ReceiptCategories
import com.fi.shared.TaxPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class OnDeviceModelSpec(
    val id: String,
    val name: String,
    val filename: String,
    val sizeMB: Int,
    val downloadUrl: String,
    val note: String
) {
    companion object {
        val catalog = listOf(
            OnDeviceModelSpec(
                id = "smollm2-360m-q4",
                name = "SmolLM2 360M (Q4_K_M)",
                filename = "smollm2-360m-instruct-q4_k_m.gguf",
                sizeMB = 270,
                downloadUrl = "https://huggingface.co/HuggingFaceTB/SmolLM2-360M-Instruct-GGUF/resolve/main/smollm2-360m-instruct-q4_k_m.gguf",
                note = "Fastest · ideal for low-storage phones"
            ),
            OnDeviceModelSpec(
                id = "qwen2.5-0.5b-q4",
                name = "Qwen 2.5 0.5B (Q4_K_M)",
                filename = "qwen2.5-0.5b-instruct-q4_k_m.gguf",
                sizeMB = 490,
                downloadUrl = "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/qwen2.5-0.5b-instruct-q4_k_m.gguf",
                note = "Recommended balance for invoices"
            ),
            OnDeviceModelSpec(
                id = "llama-3.2-1b-q4",
                name = "Llama 3.2 1B (Q4_K_M)",
                filename = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
                sizeMB = 810,
                downloadUrl = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
                note = "Highest accuracy for complex tables"
            )
        )
    }
}

object FiLocalModelManager {
    private fun modelsDir(context: Context): File =
        File(context.filesDir, "models").apply { mkdirs() }

    fun fileFor(context: Context, spec: OnDeviceModelSpec): File =
        File(modelsDir(context), spec.filename)

    fun isInstalled(context: Context, spec: OnDeviceModelSpec): Boolean {
        val f = fileFor(context, spec)
        return f.exists() && f.length() > 1_000_000L
    }

    fun delete(context: Context, spec: OnDeviceModelSpec) {
        fileFor(context, spec).delete()
    }

    suspend fun download(
        context: Context,
        spec: OnDeviceModelSpec,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dest = fileFor(context, spec)
        val tmp = File(dest.parentFile, "${spec.filename}.part")
        val conn = (URL(spec.downloadUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 30_000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("Download failed (HTTP $code)")
            val total = conn.contentLengthLong.coerceAtLeast(1L)
            var received = 0L
            conn.inputStream.use { input ->
                FileOutputStream(tmp).use { out ->
                    val buf = ByteArray(65_536)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                        received += read
                        onProgress((received.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            onProgress(1f)
            dest
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        } finally {
            conn.disconnect()
        }
    }
}

data class LocalAIConfig(
    val enabled: Boolean = false,
    val endpointUrl: String = "http://127.0.0.1:11434/v1/chat/completions",
    val model: String = "qwen2.5:1.5b",
    val selectedLocalModelId: String? = null
) {
    companion object {
        val presetModels = listOf("qwen2.5:1.5b", "llama3.2:1b", "gemma3:1b")
    }
}

data class LocalAIStructuredResult(
    val merchant: String? = null,
    val currency: String? = null,
    val subtotal: Double? = null,
    val taxAmount: Double? = null,
    val taxId: String? = null,
    val total: Double? = null,
    val category: String? = null,
    val paymentMethod: String? = null,
    val lineItems: List<LineItem> = emptyList()
)

/**
 * Zero-cloud local text-LLM structurer (Ollama / llama.cpp OpenAI-compatible endpoint).
 * Sends only coordinate-sorted OCR text (never raw images), 8s timeout, graceful fallback.
 */
object FiLocalAI {
    suspend fun structure(
        ocrText: String,
        config: LocalAIConfig,
        categories: List<String> = ReceiptCategories.defaultAll,
        taxPreset: TaxPreset = TaxPreset.ZM
    ): LocalAIStructuredResult? = withContext(Dispatchers.IO) {
        if (!config.enabled || ocrText.isBlank()) return@withContext null
        try {
            val prompt = buildString {
                append("Extract strict JSON from this receipt OCR text. Return ONLY a JSON object with keys: ")
                append("merchant, currency, subtotal, taxAmount, taxId (${taxPreset.taxIdLabel}), total, ")
                append("category (one of: ${categories.joinToString(", ")}), paymentMethod, ")
                append("lineItems (array of {description, quantity, unitPrice, amount}).\nOCR TEXT:\n")
                append(ocrText.take(3500))
            }
            val body = JSONObject().apply {
                put("model", config.model)
                put("temperature", 0)
                put("messages", JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "system")
                        put("content", "You output only valid compact JSON matching the requested receipt schema.")
                    })
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    })
                })
            }
            val resp = postJson(config.endpointUrl.trim(), body, timeoutMs = 8000)
            val content = resp.optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.optString("content").orEmpty()
            val cleaned = stripFences(content)
            if (cleaned.isBlank()) return@withContext null
            val obj = JSONObject(cleaned)
            val items = obj.optJSONArray("lineItems")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(LineItem::fromJson) }
            }.orEmpty()
            LocalAIStructuredResult(
                merchant = obj.optString("merchant").takeIf { it.isNotBlank() && it != "null" },
                currency = obj.optString("currency").takeIf { it.isNotBlank() && it != "null" },
                subtotal = obj.optDouble("subtotal").takeIf { !it.isNaN() },
                taxAmount = obj.optDouble("taxAmount").takeIf { !it.isNaN() },
                taxId = obj.optString("taxId").takeIf { it.isNotBlank() && it != "null" },
                total = obj.optDouble("total").takeIf { !it.isNaN() },
                category = obj.optString("category").takeIf { it.isNotBlank() && it != "null" },
                paymentMethod = obj.optString("paymentMethod").takeIf { it.isNotBlank() && it != "null" },
                lineItems = items
            )
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun testConnection(config: LocalAIConfig): String = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("model", config.model)
            put("max_tokens", 12)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", "Reply OK")
                })
            })
        }
        postJson(config.endpointUrl.trim(), body, timeoutMs = 6000)
        "Connected to ${config.model}"
    }

    private fun postJson(urlStr: String, body: JSONObject, timeoutMs: Int): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("Local AI error (HTTP $code)")
            return JSONObject(text.ifBlank { "{}" })
        } finally {
            conn.disconnect()
        }
    }

    private fun stripFences(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("```")) {
            val nl = s.indexOf('\n')
            if (nl >= 0) s = s.substring(nl + 1)
            val end = s.lastIndexOf("```")
            if (end >= 0) s = s.substring(0, end)
        }
        return s.trim()
    }
}

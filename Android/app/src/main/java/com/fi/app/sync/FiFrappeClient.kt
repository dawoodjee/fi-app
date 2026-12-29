package com.fi.app.sync

import android.util.Base64
import com.fi.app.model.CurrencyBudget
import com.fi.app.model.ExpenseScope
import com.fi.app.model.FrappeSession
import com.fi.app.model.ReceiptRecord
import com.fi.app.model.TeamInviteLink
import com.fi.app.model.VendorRule
import com.fi.app.model.WorkspaceStage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Pure-Kotlin Frappe v16 client (`fi.api.*`) using native Android TLS (`AndroidCAStore`).
 * Eliminates `cacert.pem` workarounds, libcurl HTTP 417 issues, and JNI blocking completely.
 */
class FiApiException(val statusCode: Int, override val message: String) : RuntimeException(message)

object FiFrappeClient {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 25_000

    fun parseDeviceLinkPayload(
        raw: String,
        fallbackSiteURL: String = "https://fi.bantoo.app"
    ): Pair<String, String>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        if (trimmed.startsWith("{")) {
            try {
                val obj = JSONObject(trimmed)
                val code = obj.optString("code", "").trim()
                if (code.isNotEmpty()) {
                    val site = obj.optString("site").ifBlank { obj.optString("site_url").ifBlank { fallbackSiteURL } }
                    return FrappeSession.normalizeSiteURL(site) to code
                }
            } catch (_: Exception) {
            }
        }

        if (trimmed.contains("code=")) {
            try {
                val uri = URI(trimmed)
                val queryMap = (uri.rawQuery ?: "").split('&').mapNotNull { part ->
                    val idx = part.indexOf('=')
                    if (idx <= 0) null
                    else URLDecoder.decode(part.substring(0, idx), "UTF-8") to URLDecoder.decode(part.substring(idx + 1), "UTF-8")
                }.toMap()
                val code = queryMap["code"]?.trim().orEmpty()
                if (code.isNotEmpty()) {
                    val site = queryMap["site"]?.takeIf { it.isNotBlank() }
                        ?: if (uri.scheme == "http" || uri.scheme == "https") {
                            val port = if (uri.port > 0) ":${uri.port}" else ""
                            "${uri.scheme}://${uri.host}$port"
                        } else fallbackSiteURL
                    return FrappeSession.normalizeSiteURL(site) to code
                }
            } catch (_: Exception) {
            }
        }

        if (!trimmed.contains(' ') && !trimmed.startsWith("{") && !trimmed.contains("://") && trimmed.length >= 8) {
            return FrappeSession.normalizeSiteURL(fallbackSiteURL) to trimmed
        }
        return null
    }

    data class ServerPingInfo(
        val version: String,
        val releaseUrl: String,
        val apkUrl: String,
        val notes: String
    )

    suspend fun fetchServerPing(siteURL: String = "https://fi.bantoo.app"): ServerPingInfo? =
        withContext(Dispatchers.IO) {
            try {
                val base = FrappeSession.normalizeSiteURL(siteURL)
                val res = requestJson("GET", "$base/api/method/fi.api.ping", null, null)
                val msg = res.optJSONObject("message") ?: return@withContext null
                val ver = msg.optString("version").trim()
                if (ver.isEmpty()) return@withContext null
                val url = msg.optString("release_url").ifBlank { "https://github.com/dawoodjee/fi-app/releases/latest" }
                val apkUrl = msg.optString("apk_url").ifBlank { "https://github.com/dawoodjee/fi-app/releases/latest/download/fi-android.apk" }
                val notes = msg.optString("release_notes").ifBlank { "A newer version of Fi is available." }
                ServerPingInfo(ver, url, apkUrl, notes)
            } catch (_: Exception) {
                null
            }
        }

    suspend fun mergeVendors(
        session: FrappeSession,
        sourceMerchants: List<String>,
        targetMerchant: String
    ): Int = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("source_merchants_json", JSONArray(sourceMerchants).toString())
            put("target_merchant", targetMerchant.trim())
        }
        val res = requestJson("POST", "${session.siteURL}/api/method/fi.api.merge_vendors", session.authorizationHeader, body)
        res.optJSONObject("message")?.optInt("updated", 0) ?: 0
    }

    suspend fun login(
        siteURL: String,
        username: String,
        password: String,
        deviceName: String = "Fi Android"
    ): FrappeSession = withContext(Dispatchers.IO) {
        val base = FrappeSession.normalizeSiteURL(siteURL)
        val body = JSONObject().apply {
            put("usr", username.trim())
            put("pwd", password)
            put("device", deviceName)
        }
        val res = requestJson("POST", "$base/api/method/fi.api.login", null, body)
        FrappeSession.fromProfileJson(res.getJSONObject("message"), base)
    }

    suspend fun redeemQRPayload(
        raw: String,
        fallbackSiteURL: String = "https://fi.bantoo.app"
    ): FrappeSession = withContext(Dispatchers.IO) {
        val parsed = parseDeviceLinkPayload(raw, fallbackSiteURL)
            ?: throw FiApiException(400, "That QR code isn't a valid Fi invite.")
        val res = requestJson(
            "POST",
            "${parsed.first}/api/method/fi.api.redeem_device_link",
            null,
            JSONObject().apply { put("code", parsed.second) }
        )
        FrappeSession.fromProfileJson(res.getJSONObject("message"), parsed.first)
    }

    suspend fun fetchProfile(session: FrappeSession): FrappeSession = withContext(Dispatchers.IO) {
        val res = requestJson("GET", "${session.siteURL}/api/method/fi.api.me", session.authorizationHeader, null)
        FrappeSession.fromProfileJson(res.getJSONObject("message"), session.siteURL, session.apiKey, session.apiSecret)
    }

    suspend fun updateSiteConfig(
        session: FrappeSession,
        companyName: String,
        workspaceStage: WorkspaceStage? = null,
        defaultCurrency: String,
        defaultScope: ExpenseScope,
        teamVisibility: String,
        aiMode: String,
        aiProvider: String = "gemini",
        aiModel: String = "gemini-2.5-flash",
        aiApiKey: String? = null,
        erpnextUrl: String? = null,
        erpnextCompany: String? = null,
        erpnextApiKey: String? = null,
        erpnextApiSecret: String? = null
    ): FrappeSession = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("company_name", companyName.trim())
            if (workspaceStage != null) put("workspace_stage", workspaceStage.rawValue)
            put("default_currency", defaultCurrency.trim().uppercase())
            put("default_scope", defaultScope.rawValue)
            put("team_visibility", teamVisibility)
            put("ai_mode", aiMode)
            put("ai_provider", aiProvider)
            put("ai_model", aiModel)
            if (!aiApiKey.isNullOrBlank()) put("ai_api_key", aiApiKey.trim())
            if (erpnextUrl != null) put("erpnext_url", erpnextUrl.trim())
            if (erpnextCompany != null) put("erpnext_company", erpnextCompany.trim())
            if (!erpnextApiKey.isNullOrBlank()) put("erpnext_api_key", erpnextApiKey.trim())
            if (!erpnextApiSecret.isNullOrBlank()) put("erpnext_api_secret", erpnextApiSecret.trim())
        }
        val res = requestJson("POST", "${session.siteURL}/api/method/fi.api.update_site_config", session.authorizationHeader, body)
        FrappeSession.fromProfileJson(res.getJSONObject("message"), session.siteURL, session.apiKey, session.apiSecret)
    }

    suspend fun testERPNextConnection(session: FrappeSession): Pair<String, String> = withContext(Dispatchers.IO) {
        val res = requestJson("POST", "${session.siteURL}/api/method/fi.api.test_erpnext_connection", session.authorizationHeader, JSONObject())
        val msg = res.optJSONObject("message") ?: JSONObject()
        msg.optString("erpnext_url", session.erpnextUrl) to msg.optString("user", "")
    }

    suspend fun saveBudgetsAndCategories(
        session: FrappeSession,
        categories: List<String>? = null,
        budgets: Map<String, CurrencyBudget>? = null
    ): FrappeSession = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            if (categories != null) put("categories_json", JSONArray(categories).toString())
            if (budgets != null) {
                put("budgets_json", JSONObject().apply { budgets.forEach { (k, v) -> put(k, v.toJson()) } }.toString())
            }
        }
        val res = requestJson("POST", "${session.siteURL}/api/method/fi.api.save_budgets_and_categories", session.authorizationHeader, body)
        FrappeSession.fromProfileJson(res.getJSONObject("message"), session.siteURL, session.apiKey, session.apiSecret)
    }

    suspend fun recordCorrection(
        session: FrappeSession,
        rawMerchant: String,
        corrected: ReceiptRecord
    ): List<VendorRule> = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("raw_merchant", rawMerchant)
            put("corrected_merchant", corrected.merchant)
            put("category", corrected.category)
            put("scope", corrected.scope.rawValue)
            put("currency", corrected.currency)
            put("ocr_snippet", corrected.ocrText?.take(240).orEmpty())
            put("receipt_id", corrected.id)
        }
        val res = requestJson("POST", "${session.siteURL}/api/method/fi.api.record_correction", session.authorizationHeader, body)
        val arr = res.optJSONObject("message")?.optJSONArray("vendor_rules") ?: return@withContext emptyList()
        val out = mutableListOf<VendorRule>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(VendorRule.fromJson(it)) }
        out
    }

    suspend fun createTeamInvite(
        session: FrappeSession,
        email: String,
        fullName: String,
        role: String
    ): TeamInviteLink = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("email", email.trim())
            put("full_name", fullName.trim())
            put("role", role)
        }
        val res = requestJson("POST", "${session.siteURL}/api/method/fi.api.create_team_invite", session.authorizationHeader, body)
        parseInvite(res.getJSONObject("message"), session.siteURL)
    }

    suspend fun createSelfDeviceLink(session: FrappeSession): TeamInviteLink = withContext(Dispatchers.IO) {
        val res = requestJson("POST", "${session.siteURL}/api/method/fi.api.create_device_link", session.authorizationHeader, JSONObject())
        parseInvite(res.getJSONObject("message"), session.siteURL)
    }

    suspend fun uploadReceipt(
        session: FrappeSession,
        record: ReceiptRecord,
        imageBytes: ByteArray?,
        deviceName: String = "Fi Android"
    ): ReceiptRecord = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("payload", record.toJson(false))
            put("device", deviceName)
            if (imageBytes != null && imageBytes.isNotEmpty()) {
                put("image_base64", Base64.encodeToString(imageBytes, Base64.NO_WRAP))
            }
        }
        val res = requestJson("POST", "${session.siteURL}/api/method/fi.api.upload_receipt", session.authorizationHeader, body)
        ReceiptRecord.fromJson(res.getJSONObject("message"))
    }

    suspend fun listReceipts(session: FrappeSession, limit: Int = 100): List<ReceiptRecord> = withContext(Dispatchers.IO) {
        val url = "${session.siteURL}/api/method/fi.api.list_receipts?limit=$limit"
        val res = requestJson("GET", url, session.authorizationHeader, null)
        val arr = res.optJSONArray("message") ?: return@withContext emptyList()
        val out = mutableListOf<ReceiptRecord>()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(ReceiptRecord.fromJson(it)) }
        out
    }

    suspend fun fetchReceiptImage(session: FrappeSession, remoteName: String): ByteArray? = withContext(Dispatchers.IO) {
        val enc = URLEncoder.encode(remoteName, "UTF-8")
        val url = "${session.siteURL}/api/method/fi.api.get_receipt?name=$enc&include_image=1"
        val res = requestJson("GET", url, session.authorizationHeader, null)
        val b64 = res.optJSONObject("message")?.optString("imageBase64").orEmpty()
        if (b64.isBlank()) null else Base64.decode(b64, Base64.DEFAULT)
    }

    suspend fun deleteRemoteReceipt(session: FrappeSession, remoteName: String) = withContext(Dispatchers.IO) {
        requestJson("POST", "${session.siteURL}/api/method/fi.api.delete_receipt", session.authorizationHeader, JSONObject().apply {
            put("name", remoteName)
        })
    }

    suspend fun setApprovalStatus(session: FrappeSession, remoteNames: List<String>, status: String) = withContext(Dispatchers.IO) {
        if (remoteNames.isEmpty()) return@withContext
        requestJson("POST", "${session.siteURL}/api/method/fi.api.set_approval_status", session.authorizationHeader, JSONObject().apply {
            put("names_json", JSONArray(remoteNames).toString())
            put("approval_status", status)
        })
    }

    suspend fun promoteReceipt(session: FrappeSession, remoteName: String, targetDoctype: String = "Purchase Invoice"): JSONObject =
        withContext(Dispatchers.IO) {
            val res = requestJson(
                "POST",
                "${session.siteURL}/api/method/fi.api.promote_receipt",
                session.authorizationHeader,
                JSONObject().apply {
                    put("name", remoteName)
                    put("target_doctype", targetDoctype)
                }
            )
            res.optJSONObject("message") ?: JSONObject()
        }

    private fun parseInvite(msg: JSONObject, fallbackSite: String): TeamInviteLink {
        val site = msg.optString("site").ifBlank { fallbackSite }
        val code = msg.optString("code")
        val enc = URLEncoder.encode(site, "UTF-8")
        return TeamInviteLink(
            site = site,
            code = code,
            qrPayload = msg.optString("qr_payload").ifBlank { "fi://link?site=$enc&code=$code" },
            user = msg.optString("user", ""),
            fullName = msg.optString("full_name", msg.optString("user", "")),
            role = msg.optString("role", "user"),
            companyName = msg.optString("company_name").ifBlank { FrappeSession.humanizedCompanyName(site) },
            expiresIn = msg.optInt("expires_in", 600)
        )
    }

    private fun requestJson(
        method: String,
        urlString: String,
        authHeader: String?,
        body: JSONObject?
    ): JSONObject {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", "application/json")
            if (authHeader != null) setRequestProperty("Authorization", authHeader)
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
            if (code !in 200..299) {
                throw FiApiException(code, extractErrorMessage(text) ?: "Server error (HTTP $code)")
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun extractErrorMessage(raw: String): String? {
        if (raw.isBlank()) return null
        return try {
            val obj = JSONObject(raw)
            val serverMsgs = obj.optString("_server_messages")
            if (serverMsgs.isNotBlank()) {
                val arr = JSONArray(serverMsgs)
                if (arr.length() > 0) {
                    val inner = JSONObject(arr.getString(0))
                    val m = inner.optString("message")
                    if (m.isNotBlank()) return m
                }
            }
            if (obj.optString("exc_type") == "AuthenticationError") return "Invalid email or password."
            obj.optString("message").takeIf { it.isNotBlank() }
                ?: obj.optString("exception").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
}

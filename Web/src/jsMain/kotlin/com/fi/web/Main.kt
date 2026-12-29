package com.fi.web

import com.fi.shared.FiSharedAccounting
import com.fi.shared.FiSharedAnalytics
import com.fi.shared.FiSharedFormat
import com.fi.shared.FiSharedInfo
import com.fi.shared.QrSvg
import com.fi.shared.SharedReceiptInput
import com.fi.shared.SharedUserReimbursement
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLInputElement
import org.w3c.fetch.Headers
import org.w3c.fetch.RequestInit
import org.w3c.files.File
import org.w3c.files.FileList
import org.w3c.files.FileReader
import kotlin.js.Date
import kotlin.js.Promise
import kotlin.js.json

private const val TOKEN_KEY = "fi_web_token_v3"
private const val PROFILE_KEY = "fi_web_profile_v3"
private const val RECEIPTS_CACHE_KEY = "fi_web_receipts_v5"

private var authToken: String = localStorage.getItem(TOKEN_KEY) ?: ""
private var profile: dynamic = try {
    val raw = localStorage.getItem(PROFILE_KEY)
    if (raw != null && raw.isNotEmpty()) JSON.parse(raw) else null
} catch (_: Throwable) { null }

private var receipts: Array<dynamic> = try {
    val raw = localStorage.getItem(RECEIPTS_CACHE_KEY)
    if (raw != null && raw.isNotEmpty()) JSON.parse(raw) as Array<dynamic> else emptyArray()
} catch (_: Throwable) { emptyArray() }
private var priceRows: Array<dynamic> = emptyArray()
private var activeTab: String = "receipts"
private var scopeFilter: String = "all"
private var searchQuery: String = ""
private var activeCurrency: String = ""
private var selectedReceipt: dynamic = null
private var selectedImageB64: String? = null
private var draftLineItems: MutableList<dynamic> = mutableListOf()
private var statusBanner: String? = null
private var errorBanner: String? = null
private var inviteLinkResult: dynamic = null
private var isLoading: Boolean = false
private var isOfflineCached: Boolean = false
private var offlineQueueCount: Int = 0
private var uploadProgress: String? = null
private var pendingDuplicateFiles: MutableList<Pair<File, String>> = mutableListOf()
private var selectedForApproval: MutableSet<String> = mutableSetOf()
private var availableUpdateVersion: String? = null
private var showWhatsNewModal: Boolean = false
private var showReviewQueueModal: Boolean = false
private var reviewQueueIndex: Int = 0
private var reviewQueueList: List<dynamic> = emptyList()
private var lastWebRefreshMs: Double = 0.0

private fun safeSetStorage(key: String, value: String) {
    try { localStorage.setItem(key, value) } catch (_: Throwable) {}
}

fun main() {
    window.onerror = { message, _, _, _, _ ->
        errorBanner = "Unexpected error: $message"
        render()
        true
    }
    window.addEventListener("unhandledrejection", { ev ->
        val reason = ev.asDynamic().reason?.message ?: ev.asDynamic().reason?.toString() ?: "Request failed"
        errorBanner = reason.toString()
        render()
    })
    injectStyles()
    window.addEventListener("online", {
        flushOfflineQueue()
        autoRefreshWeb()
    })
    document.addEventListener("visibilitychange", {
        if (document.asDynamic().visibilityState == "visible") {
            autoRefreshWeb()
        }
    })
    window.setInterval({
        if (document.asDynamic().visibilityState == "visible") {
            autoRefreshWeb()
        }
    }, 60_000)
    refreshOfflineQueueCount()
    checkForWebUpdate()
    render()
    if (authToken.isNotEmpty()) {
        loadAllData()
        flushOfflineQueue()
    }
}

private fun injectStyles() {
    if (document.getElementById("fi-styles") != null) return
    val style = document.createElement("style")
    style.id = "fi-styles"
    style.textContent = """
        :root {
            color-scheme: light dark;
            --bg: #F5F5F7;
            --card: #FFFFFF;
            --surface-2: #FAFAFC;
            --surface-hover: #F0F0F4;
            --ink: #111113;
            --ink-inv: #FAF9F6;
            --muted: #6B7280;
            --line: rgba(17,17,19,0.08);
            --chip-bg: rgba(17,17,19,0.06);
            --dotted: rgba(17,17,19,0.22);
            --dotted-hover: rgba(17,17,19,0.42);
            --dotted-focus: rgba(17,17,19,0.60);
            --dash-line: rgba(17,17,19,0.22);
            --green: #16A34A;
            --orange: #D97706;
            --indigo: #4F46E5;
            --red: #DC2626;
        }
        @media (prefers-color-scheme: dark) {
            :root {
                --bg: #0E0E11;
                --card: #1B1B20;
                --surface-2: #24242A;
                --surface-hover: #2C2C34;
                --ink: #FAF9F6;
                --ink-inv: #111113;
                --muted: #9CA3AF;
                --line: rgba(255,255,255,0.10);
                --chip-bg: rgba(255,255,255,0.08);
                --dotted: rgba(255,255,255,0.28);
                --dotted-hover: rgba(255,255,255,0.50);
                --dotted-focus: rgba(255,255,255,0.75);
                --dash-line: rgba(255,255,255,0.22);
                --green: #22C55E;
                --orange: #F59E0B;
                --indigo: #818CF8;
                --red: #F87171;
            }
        }
        * { box-sizing: border-box; }
        body {
            margin: 0;
            background: var(--bg);
            color: var(--ink);
            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
            -webkit-font-smoothing: antialiased;
        }
        @keyframes fi-spin { from { transform: rotate(0deg); } to { transform: rotate(360deg); } }
        .fi-spin { display: inline-block; animation: fi-spin 0.9s linear infinite; }
        .mono { font-family: "Space Mono", ui-monospace, SFMono-Regular, Menlo, monospace; }
        .fi-badge {
            display: inline-flex; align-items: center; justify-content: center;
            background: var(--ink); color: var(--ink-inv); border-radius: 10px;
            font-family: "Space Mono", monospace; font-weight: 400; letter-spacing: 0;
            user-select: none; flex-shrink: 0;
        }
        .topbar {
            background: var(--card); border-bottom: 1px solid var(--line);
            position: sticky; top: 0; z-index: 50;
        }
        .topbar-inner {
            max-width: 1120px; margin: 0 auto; padding: 12px 20px;
            display: flex; align-items: center; gap: 14px; flex-wrap: wrap;
        }
        .nav-tabs { display: flex; gap: 6px; margin-left: 8px; flex-wrap: wrap; }
        .container { max-width: 1120px; margin: 0 auto; padding: 26px 24px; display: flex; flex-direction: column; gap: 22px; }
        .card {
            background: var(--card); border: 1px solid var(--line);
            border-radius: 18px; padding: 22px;
        }
        .drop-zone {
            border: 1.5px dashed var(--dash-line); border-radius: 14px;
            padding: 18px 20px; text-align: center; background: var(--surface-2);
            color: var(--muted); font-size: 13px; cursor: pointer;
            transition: border-color .15s, background .15s;
        }
        .drop-zone:hover, .drop-zone.dragover {
            border-color: var(--ink); background: var(--surface-hover); color: var(--ink);
        }
        .qr-box {
            display: inline-flex; padding: 10px; background: #FFFFFF;
            border: 1px solid var(--line); border-radius: 12px;
        }
        [data-tip] { position: relative; }
        [data-tip]:hover::after,
        [data-tip]:focus-visible::after {
            content: attr(data-tip);
            position: absolute; bottom: calc(100% + 6px); left: 50%; transform: translateX(-50%);
            background: var(--ink); color: var(--ink-inv); padding: 6px 10px; border-radius: 8px;
            font-size: 11px; font-weight: 500; white-space: nowrap; z-index: 500; pointer-events: none;
            box-shadow: 0 6px 18px rgba(0,0,0,0.24);
        }
        .tip-icon {
            display: inline-flex; align-items: center; justify-content: center;
            width: 16px; height: 16px; border-radius: 50%; border: 1px solid var(--line);
            color: var(--muted); font-size: 10px; font-weight: 600; cursor: help; margin-left: 4px;
        }
        .row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
        .spacer { flex: 1; }
        .grid-3 { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 12px; }
        .btn {
            border: 1px solid var(--line); background: var(--card); color: var(--ink);
            border-radius: 10px; padding: 8px 14px; font-size: 13px; font-weight: 600;
            cursor: pointer; transition: opacity .15s;
        }
        .btn:hover { opacity: .82; }
        .btn-primary { background: var(--ink); color: var(--ink-inv); border-color: var(--ink); }
        .btn-danger { color: var(--red); border-color: rgba(220,38,38,0.25); }
        .btn-green { color: var(--green); border-color: rgba(22,163,74,0.28); }
        .chip {
            border: none; background: var(--chip-bg); color: var(--ink);
            border-radius: 999px; padding: 6px 12px; font-size: 12px; font-weight: 500; cursor: pointer;
        }
        .chip.active { background: var(--ink); color: var(--ink-inv); }
        .pill {
            display: inline-block; border-radius: 999px; padding: 2px 8px;
            font-size: 11px; font-weight: 600;
        }
        .pill-green { background: rgba(22,163,74,0.14); color: var(--green); }
        .pill-orange { background: rgba(217,119,6,0.14); color: var(--orange); }
        .pill-indigo { background: rgba(79,70,229,0.14); color: var(--indigo); }
        .pill-gray { background: var(--chip-bg); color: var(--muted); }
        input, select, textarea {
            border: 1px solid var(--line); border-radius: 10px; padding: 9px 12px;
            font-size: 13px; background: var(--card); color: var(--ink); font-family: inherit;
        }
        input:focus, select:focus, textarea:focus { outline: 2px solid var(--ink); outline-offset: -1px; }
        .inline-edit {
            border: none;
            border-bottom: 1.5px dotted var(--dotted);
            border-radius: 0;
            background: transparent;
            padding: 2px 0;
            transition: border-color .16s ease;
        }
        .inline-edit:hover {
            border-bottom-color: var(--dotted-hover);
        }
        .inline-edit:focus {
            border: none;
            border-bottom: 1.5px solid var(--dotted-focus);
            outline: none;
            background: transparent;
        }
        .table-wrap { overflow-x: auto; }
        table { width: 100%; border-collapse: collapse; font-size: 13px; }
        th { text-align: left; color: var(--muted); font-size: 11px; text-transform: uppercase; letter-spacing: .04em; padding: 10px 8px; border-bottom: 1px solid var(--line); }
        td { padding: 11px 8px; border-bottom: 1px solid var(--line); vertical-align: middle; }
        tr.clickable:hover { background: rgba(17,17,19,0.025); cursor: pointer; }
        .bar-bg { height: 7px; border-radius: 99px; background: rgba(17,17,19,0.08); overflow: hidden; }
        .bar-fill { height: 100%; border-radius: 99px; background: #111113; }
        .modal-bg {
            position: fixed; inset: 0; background: rgba(0,0,0,0.45);
            display: flex; align-items: center; justify-content: center; padding: 16px; z-index: 200;
        }
        .modal {
            background: var(--card); border-radius: 18px; max-width: 760px; width: 100%;
            max-height: 92vh; overflow-y: auto; padding: 20px; border: 1px solid var(--line);
        }
        .banner { padding: 10px 14px; border-radius: 12px; font-size: 13px; font-weight: 500; }
        .banner-ok { background: rgba(22,163,74,0.10); color: var(--green); }
        .banner-err { background: rgba(220,38,38,0.10); color: var(--red); }
        .muted { color: var(--muted); }
        .small { font-size: 12px; }
        .label { font-size: 11px; font-weight: 600; text-transform: uppercase; letter-spacing: .04em; color: var(--muted); }
        .footer {
            max-width: 1120px; margin: 16px auto 32px; padding: 0 20px;
            display: flex; justify-content: space-between; gap: 12px; flex-wrap: wrap;
            color: var(--muted); font-size: 12px;
        }
        .footer a { color: var(--ink); text-decoration: none; font-weight: 500; }
        .footer a:hover { text-decoration: underline; }
    """.trimIndent()
    document.head?.appendChild(style)
}

private fun apiCall(method: String, path: String, body: dynamic = null): Promise<dynamic> {
    val headers = Headers()
    headers.append("Accept", "application/json")
    if (authToken.isNotEmpty()) {
        headers.append("Authorization", "token $authToken")
    }
    var bodyStr: String? = null
    if (body != null) {
        headers.append("Content-Type", "application/json; charset=utf-8")
        bodyStr = JSON.stringify(body)
    }
    val init = RequestInit(method = method, headers = headers, body = bodyStr)
    return window.fetch(path, init).then { resp ->
        resp.text().then { txt ->
            val parsed: dynamic = try { if (txt.isNotEmpty()) JSON.parse(txt) else js("{}") } catch (_: Throwable) { js("{}") }
            if (!resp.ok) {
                val msg = extractError(parsed) ?: "HTTP ${resp.status}"
                throw Exception(msg)
            }
            parsed.message
        }
    }
}

private fun extractError(obj: dynamic): String? {
    try {
        val sm = obj?._server_messages as? String
        if (!sm.isNullOrEmpty()) {
            val arr: dynamic = JSON.parse(sm)
            val inner: dynamic = JSON.parse(arr[0] as String)
            val m = inner?.message as? String
            if (!m.isNullOrEmpty()) return m
        }
        val exc = obj?.exc_type as? String
        if (exc == "AuthenticationError") return "Invalid email or password."
        val msg = obj?.message as? String
        if (!msg.isNullOrEmpty()) return msg
    } catch (_: Throwable) {}
    return null
}

private fun money(amount: Double, currency: String): String = FiSharedFormat.money(amount, currency)

private fun toSharedInput(r: dynamic): SharedReceiptInput = SharedReceiptInput(
    id = (r.id as? String) ?: "",
    merchant = (r.merchant as? String) ?: "",
    category = (r.category as? String) ?: "Uncategorized",
    currency = (r.currency as? String) ?: "ZMW",
    scope = (r.scope as? String) ?: "business",
    total = (r.total as? Number)?.toDouble(),
    taxAmount = (r.taxAmount as? Number)?.toDouble(),
    dateIso = ((r.transactionDate as? String) ?: "").take(10),
    sha256 = (r.asset?.sha256 as? String),
    remoteName = (r.frappeSync?.remoteName as? String)
)

private fun downloadTextFile(filename: String, text: String, mime: String = "text/csv;charset=utf-8") {
    val blob = org.w3c.files.Blob(arrayOf(text), org.w3c.files.BlobPropertyBag(mime))
    val url = org.w3c.dom.url.URL.createObjectURL(blob)
    val a = document.createElement("a")
    a.setAttribute("href", url)
    a.setAttribute("download", filename)
    a.asDynamic().click()
}

private fun refreshOfflineQueueCount() {
    OfflineQueue.listAll().then<Unit> { list: Array<dynamic> ->
        offlineQueueCount = list.size
        render()
    }
}

private fun flushOfflineQueue() {
    if (authToken.isEmpty() || !(js("navigator.onLine") as Boolean)) return
    OfflineQueue.listAll().then<Unit> { items: Array<dynamic> ->
        offlineQueueCount = items.size
        if (items.isEmpty()) return@then
        fun sendNext(idx: Int, sent: Int) {
            if (idx >= items.size) {
                refreshOfflineQueueCount()
                if (sent > 0) {
                    statusBanner = "Synced $sent offline upload(s)."
                    loadAllData()
                }
                return
            }
            val item = items[idx]
            val id = item.id as? String ?: ""
            val payload = json(
                "documentType" to "receipt",
                "scope" to (item.scope as? String ?: "business"),
                "status" to "ready_for_ai",
                "currency" to (item.currency as? String ?: "ZMW"),
                "category" to "Uncategorized",
                "asset" to json(
                    "filename" to (item.filename as? String ?: "receipt.jpg"),
                    "mimeType" to (item.mimeType as? String ?: "image/jpeg"),
                    "originalBytes" to (item.sizeBytes ?: 0),
                    "compressedBytes" to (item.sizeBytes ?: 0),
                    "filter" to "original",
                    "sha256" to (item.sha256 as? String ?: "")
                )
            )
            apiCall("POST", "/api/method/fi.api.upload_receipt", json("payload" to payload, "image_base64" to item.base64, "device" to "Fi Web Offline"))
                .then<Unit> { _: dynamic ->
                    OfflineQueue.remove(id).then<Unit> { sendNext(idx + 1, sent + 1) }
                }
                .catch { _: Throwable -> sendNext(idx + 1, sent) }
        }
        sendNext(0, 0)
    }
}

private fun esc(s: String?): String = (s ?: "")
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private fun categoriesList(): List<String> {
    val arr = profile?.categories
    if (arr != null && (arr.length as Int) > 0) {
        val out = mutableListOf<String>()
        for (i in 0 until (arr.length as Int)) {
            val s = arr[i] as? String
            if (!s.isNullOrBlank()) out.add(s)
        }
        if (out.isNotEmpty()) return out
    }
    return listOf("Meals & Supplies", "Transport & Travel", "Software & Tools", "Office & Equipment", "Groceries", "Utilities & Internet", "Professional Services", "Health", "Uncategorized")
}

private fun loadAllData() {
    isLoading = true
    errorBanner = null
    render()
    apiCall("GET", "/api/method/fi.api.me").then<dynamic> { me: dynamic ->
        profile = me
        safeSetStorage(PROFILE_KEY, JSON.stringify(me))
        if (activeCurrency.isEmpty()) {
            activeCurrency = (me?.default_currency as? String) ?: "ZMW"
        }
        apiCall("GET", "/api/method/fi.api.list_receipts?limit=200")
    }.then<dynamic> { list: dynamic ->
        receipts = list as Array<dynamic>
        safeSetStorage(RECEIPTS_CACHE_KEY, JSON.stringify(receipts))
        isOfflineCached = false
        apiCall("GET", "/api/method/fi.api.price_comparison?limit=150")
    }.then<Unit> { prices: dynamic ->
        priceRows = prices as Array<dynamic>
        isLoading = false
        render()
    }.catch { err: Throwable ->
        isLoading = false
        if (receipts.isNotEmpty()) {
            isOfflineCached = true
        } else {
            errorBanner = err.message ?: "Failed to load data."
        }
        render()
    }
}

private fun needsReviewList(): List<dynamic> =
    receipts.filter {
        val st = (it.status as? String) ?: "ready_for_ai"
        val tot = (it.total as? Number)?.toDouble() ?: 0.0
        st == "ready_for_ai" || st == "captured" || tot <= 0.0
    }

private fun renderReviewQueueModal(): String {
    val cur = reviewQueueList.getOrNull(reviewQueueIndex) ?: return """
        <div class="modal-bg"><div class="modal" style="max-width:400px;padding:26px;text-align:center">
            <div style="font-size:18px;font-weight:700;margin-bottom:6px">All caught up</div>
            <div class="small muted" style="margin-bottom:16px">No more receipts need review.</div>
            <button class="btn btn-primary" id="btn-rq-close">Done</button>
        </div></div>
    """.trimIndent()
    val merch = esc((cur.merchant as? String) ?: "")
    val tot = (cur.total as? Number)?.toDouble()?.takeIf { it > 0.0 }?.toString() ?: ""
    val cat = (cur.category as? String) ?: "Uncategorized"
    val sc = (cur.scope as? String) ?: "business"
    val catOptions = categoriesList().joinToString("") { c ->
        """<option value="${esc(c)}" ${if (c.equals(cat, true)) "selected" else ""}>${esc(c)}</option>"""
    }
    return """
        <div class="modal-bg"><div class="modal" style="max-width:440px;padding:24px">
            <div class="row" style="margin-bottom:14px">
                <div style="font-weight:700;font-size:16px">Needs Review</div>
                <div class="spacer"></div>
                <span class="mono small muted">${reviewQueueIndex + 1} / ${reviewQueueList.size}</span>
            </div>
            <div style="display:flex;flex-direction:column;gap:10px;margin-bottom:16px">
                <div><div class="label">Merchant</div><input id="rq-merch" value="$merch" placeholder="Merchant" style="width:100%;margin-top:4px"></div>
                <div><div class="label">Total (${esc((cur.currency as? String) ?: "ZMW")})</div><input id="rq-total" type="number" step="0.01" value="$tot" placeholder="0.00" style="width:100%;margin-top:4px"></div>
                <div class="grid-3">
                    <div><div class="label">Scope</div><select id="rq-scope" style="width:100%;margin-top:4px">
                        <option value="business" ${if (sc == "business") "selected" else ""}>Business</option>
                        <option value="personal" ${if (sc == "personal") "selected" else ""}>Personal</option>
                    </select></div>
                    <div style="grid-column:span 2"><div class="label">Category</div><select id="rq-cat" style="width:100%;margin-top:4px">$catOptions</select></div>
                </div>
            </div>
            <div class="row">
                <button class="btn" id="btn-rq-close">Close</button>
                <div class="spacer"></div>
                <button class="btn" id="btn-rq-skip">Skip</button>
                <button class="btn btn-primary" id="btn-rq-save">${if (reviewQueueIndex + 1 < reviewQueueList.size) "Save &amp; Next" else "Save"}</button>
            </div>
        </div></div>
    """.trimIndent()
}

private fun bindReviewQueueModal() {
    document.getElementById("btn-rq-close")?.addEventListener("click", { showReviewQueueModal = false; loadAllData() })
    document.getElementById("btn-rq-skip")?.addEventListener("click", { reviewQueueIndex++; render() })
    document.getElementById("btn-rq-save")?.addEventListener("click", {
        val cur = reviewQueueList.getOrNull(reviewQueueIndex) ?: return@addEventListener
        val remote = cur.frappeSync?.remoteName as? String ?: return@addEventListener
        val merch = (document.getElementById("rq-merch") as? HTMLInputElement)?.value?.trim().orEmpty()
        val tot = (document.getElementById("rq-total") as? HTMLInputElement)?.value?.trim()?.toDoubleOrNull()
        val sc = (document.getElementById("rq-scope")?.asDynamic()?.value as? String) ?: "business"
        val cat = (document.getElementById("rq-cat")?.asDynamic()?.value as? String) ?: "Uncategorized"
        val nextStatus = if (merch.isNotEmpty() && (tot ?: 0.0) > 0.0) "extracted" else "ready_for_ai"
        apiCall("POST", "/api/method/fi.api.update_extraction", json(
            "name" to remote,
            "data" to json("merchant" to merch, "total" to tot, "scope" to sc, "category" to cat, "userCorrected" to true, "status" to nextStatus)
        )).then<Unit> { _: dynamic ->
            reviewQueueIndex++
            render()
        }.catch { err: Throwable -> errorBanner = err.message; render() }
    })
}

private fun autoRefreshWeb() {
    if (authToken.isEmpty() || isLoading || !(js("navigator.onLine") as Boolean)) return
    val now = Date.now()
    if (lastWebRefreshMs > 0.0 && (now - lastWebRefreshMs) < 45_000.0) return
    lastWebRefreshMs = now
    checkForWebUpdate()
    loadAllData()
}

private fun checkForWebUpdate() {
    apiCall("GET", "/api/method/fi.api.ping").then<Unit> { msg: dynamic ->
        val remoteVer = (msg?.version as? String)?.trim().orEmpty()
        if (remoteVer.isNotEmpty() && FiSharedInfo.isNewerVersion(remoteVer, FiSharedInfo.VERSION)) {
            availableUpdateVersion = remoteVer
            render()
        }
    }.catch { _: Throwable -> Unit }
}

private fun reloadWithFreshCache() {
    try {
        val cachesObj: dynamic = js("window.caches")
        if (cachesObj != null) {
            cachesObj.keys().then { keys: Array<String> ->
                for (k in keys) cachesObj.delete(k)
                window.location.reload()
            }.catch { window.location.reload() }
        } else {
            window.location.reload()
        }
    } catch (_: Throwable) {
        window.location.reload()
    }
}

private fun renderWhatsNewModal(): String {
    val entriesHtml = FiSharedInfo.whatsNew.joinToString("\n") { entry ->
        val items = entry.items.joinToString("") { """<div class="small" style="padding:1px 0">•&nbsp;&nbsp;${esc(it)}</div>""" }
        """
        <div style="margin-bottom:14px">
            <div class="row" style="gap:8px;margin-bottom:4px">
                <span class="mono small" style="font-weight:700">${esc(entry.version)}</span>
                <span class="small muted" style="font-weight:600">${esc(entry.title)}</span>
            </div>
            $items
        </div>
        """.trimIndent()
    }
    return """
        <div class="modal-bg" id="whats-new-bg">
            <div class="modal" style="max-width:420px;padding:24px">
                <div class="row" style="margin-bottom:14px">
                    <div class="fi-badge" style="width:30px;height:30px;font-size:14px">Fi</div>
                    <div>
                        <div style="font-weight:700;font-size:16px">What's New</div>
                        <div class="mono small muted">${FiSharedInfo.VERSION}</div>
                    </div>
                    <div class="spacer"></div>
                    <button class="btn" id="btn-close-whats-new">Done</button>
                </div>
                <div style="border-top:1px solid var(--line);padding-top:14px">$entriesHtml</div>
            </div>
        </div>
    """.trimIndent()
}

private fun render() {
    val root = document.getElementById("fi-root") ?: return

    if (authToken.isEmpty() || profile == null) {
        root.innerHTML = renderLogin()
        bindLogin()
        return
    }

    val company = esc((profile?.company_name as? String)?.ifBlank { "Workspace" } ?: "Workspace")
    val stage = (profile?.workspace_stage as? String) ?: "pilot"
    val fullName = esc((profile?.full_name as? String) ?: (profile?.user as? String) ?: "")
    val roleLabel = if (profile?.is_system_manager == true) "Admin" else "Member"

    val bodyHtml = when (activeTab) {
        "insights" -> renderInsights()
        "settings" -> renderSettings()
        else -> renderReceipts()
    }

    val modalHtml = if (selectedReceipt != null) renderReceiptModal(selectedReceipt) else ""
    val whatsNewHtml = if (showWhatsNewModal) renderWhatsNewModal() else ""
    val reviewModalHtml = if (showReviewQueueModal) renderReviewQueueModal() else ""
    val isFullySynced = !isLoading && offlineQueueCount == 0 && errorBanner == null
    val refreshIconHtml = when {
        isLoading -> """<span class="fi-spin" style="font-size:13px">↻</span>"""
        isFullySynced -> """<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="var(--green)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" style="vertical-align:middle"><path d="M20 17.58A5 5 0 0 0 18 8h-1.26A8 8 0 1 0 4 16.25"/><polyline points="9 16 11.5 18.5 16 14"/></svg>"""
        else -> """<span style="font-size:13px">↻</span>"""
    }
    val updatePillHtml = if (availableUpdateVersion != null) """<button class="pill pill-green" id="btn-web-update" style="border:none;cursor:pointer;font-family:'Space Mono',monospace;font-size:11px">↑ ${esc(availableUpdateVersion)}</button>""" else ""

    root.innerHTML = """
        <div class="topbar">
            <div class="topbar-inner">
                <a href="${FiSharedInfo.LANDING_URL}" style="display:flex;align-items:center;gap:10px;text-decoration:none;color:inherit">
                    <div class="fi-badge" style="width:32px;height:32px;font-size:15px">Fi</div>
                    <div>
                        <div style="font-weight:600;font-size:14px;line-height:1.1">$company <span class="pill ${if (stage == "live") "pill-green" else "pill-orange"}" style="margin-left:4px">${if (stage == "live") "Live" else "Pilot"}</span>${if (isOfflineCached) """ <span class="pill pill-gray">Offline · cached</span>""" else ""}</div>
                        <div class="small muted">$fullName · $roleLabel</div>
                    </div>
                </a>
                <div class="nav-tabs">
                    <button class="chip ${if (activeTab == "receipts") "active" else ""}" data-tab="receipts">Receipts</button>
                    <button class="chip ${if (activeTab == "insights") "active" else ""}" data-tab="insights">Insights</button>
                    <button class="chip ${if (activeTab == "settings") "active" else ""}" data-tab="settings">Team &amp; Settings</button>
                </div>
                <div class="spacer"></div>
                $updatePillHtml
                <button class="btn" id="btn-refresh" data-tip="${if (isFullySynced) "All synced · click to refresh" else "Sync receipts and check updates"}" style="display:inline-flex;align-items:center;gap:6px">$refreshIconHtml<span>${if (isLoading) "Syncing…" else if (isFullySynced) "Synced" else "Refresh"}</span></button>
                <button class="btn" id="btn-signout" data-tip="Sign out of this browser">Sign Out</button>
            </div>
        </div>
        <div class="container">
            ${if (offlineQueueCount > 0) """<div class="banner" style="background:#EEF2FF;color:#3730A3;border:1px solid #C7D2FE;display:flex;align-items:center;gap:10px"><span>$offlineQueueCount upload(s) queued offline.</span><div class="spacer"></div><button class="btn" id="btn-sync-offline">Sync Now</button></div>""" else ""}
            ${if (statusBanner != null) """<div class="banner banner-ok">${esc(statusBanner)}</div>""" else ""}
            ${if (errorBanner != null) """<div class="banner banner-err">${esc(errorBanner)}</div>""" else ""}
            $bodyHtml
        </div>
        <div class="footer">
            <div><strong style="color:var(--ink)">Fi</strong> <button class="mono" data-open-whats-new="1" data-tip="View release notes" style="border:none;background:var(--chip-bg);padding:2px 6px;border-radius:6px;cursor:pointer;color:var(--muted);font-size:12px">${FiSharedInfo.VERSION}</button> · Free &amp; open source · Bring your own AI</div>
            <div>
                <a href="${FiSharedInfo.AUTHOR_URL}" target="_blank" rel="noopener">Made by ${FiSharedInfo.AUTHOR_NAME}</a>
                &nbsp;·&nbsp;
                <a href="${FiSharedInfo.GITHUB_URL}" target="_blank" rel="noopener">GitHub</a>
                &nbsp;·&nbsp;
                <a href="/app">Frappe Desk</a>
            </div>
        </div>
        $modalHtml
        $whatsNewHtml
        $reviewModalHtml
    """.trimIndent()

    bindTopBar()
    when (activeTab) {
        "insights" -> bindInsights()
        "settings" -> bindSettings()
        else -> bindReceipts()
    }
    if (selectedReceipt != null) bindReceiptModal()
    if (showReviewQueueModal) bindReviewQueueModal()
}

private fun renderLogin(): String = """
    <div style="min-height:100vh;display:flex;align-items:center;justify-content:center;padding:20px">
        <div class="card" style="max-width:400px;width:100%;display:flex;flex-direction:column;gap:14px">
            <div class="row">
                <div class="fi-badge" style="width:44px;height:44px;font-size:20px;border-radius:12px">Fi</div>
                <div>
                    <div style="font-size:18px;font-weight:700">Sign in to Fi</div>
                    <div class="small muted">Manage receipts, budgets &amp; team</div>
                </div>
            </div>
            ${if (errorBanner != null) """<div class="banner banner-err">${esc(errorBanner)}</div>""" else ""}
            <input id="login-email" type="email" placeholder="you@company.com" autocomplete="username">
            <input id="login-pwd" type="password" placeholder="Password" autocomplete="current-password">
            <button class="btn btn-primary" id="btn-login" style="padding:11px">Sign In</button>
            <div class="small muted" style="text-align:center">
                <a href="${FiSharedInfo.LANDING_URL}" style="color:var(--ink)">← Back</a>
                &nbsp;·&nbsp;
                <a href="${FiSharedInfo.AUTHOR_URL}" target="_blank" rel="noopener" style="color:var(--ink)">Made by ${FiSharedInfo.AUTHOR_NAME}</a>
                &nbsp;·&nbsp;
                <a href="${FiSharedInfo.GITHUB_URL}" target="_blank" rel="noopener" style="color:var(--ink)">GitHub</a>
            </div>
            <div class="mono small muted" style="text-align:center">${FiSharedInfo.VERSION}</div>
        </div>
    </div>
""".trimIndent()

private fun bindLogin() {
    document.getElementById("btn-login")?.addEventListener("click", {
        val email = (document.getElementById("login-email") as? HTMLInputElement)?.value?.trim().orEmpty()
        val pwd = (document.getElementById("login-pwd") as? HTMLInputElement)?.value.orEmpty()
        if (email.isEmpty() || pwd.isEmpty()) return@addEventListener
        errorBanner = null
        apiCall("POST", "/api/method/fi.api.login", json("usr" to email, "pwd" to pwd, "device" to "Fi Web (Kotlin/JS)"))
            .then<Unit> { res: dynamic ->
                val key = res?.api_key as? String ?: ""
                val secret = res?.api_secret as? String ?: ""
                authToken = "$key:$secret"
                profile = res
                localStorage.setItem(TOKEN_KEY, authToken)
                localStorage.setItem(PROFILE_KEY, JSON.stringify(res))
                loadAllData()
            }.catch { err: Throwable ->
                errorBanner = err.message ?: "Login failed."
                render()
            }
    })
}

private fun filteredReceipts(): List<dynamic> {
    val needle = searchQuery.trim().lowercase()
    return receipts.filter { r ->
        if (scopeFilter != "all" && (r.scope as? String) != scopeFilter) return@filter false
        if (needle.isNotEmpty()) {
            val hay = "${r.merchant ?: ""} ${r.category ?: ""} ${r.notes ?: ""}".lowercase()
            if (!hay.contains(needle)) return@filter false
        }
        true
    }
}

private fun renderReceipts(): String {
    val items = filteredReceipts()
    val defCur = (profile?.default_currency as? String) ?: "ZMW"
    val curItems = items.filter { ((it.currency as? String) ?: defCur).uppercase() == defCur.uppercase() }
    val totalSpend = curItems.sumOf { (it.total as? Number)?.toDouble() ?: 0.0 }
    val bizSpend = curItems.filter { it.scope == "business" }.sumOf { (it.total as? Number)?.toDouble() ?: 0.0 }
    val perSpend = curItems.filter { it.scope == "personal" }.sumOf { (it.total as? Number)?.toDouble() ?: 0.0 }

    val isAdmin = profile?.is_admin == true || profile?.is_system_manager == true
    val rowsHtml = if (items.isEmpty()) {
        """<tr><td colspan="6" class="muted" style="text-align:center;padding:30px">No receipts found. Upload a receipt or scan with the Fi mobile app.</td></tr>"""
    } else {
        items.joinToString("\n") { r ->
            val id = esc(r.id as? String)
            val remote = esc((r.frappeSync?.remoteName as? String) ?: "")
            val merch = esc((r.merchant as? String)?.ifBlank { "Untitled" } ?: "Untitled")
            val date = esc(((r.transactionDate as? String) ?: "").take(10))
            val cat = esc((r.category as? String) ?: "Uncategorized")
            val status = (r.status as? String) ?: "ready_for_ai"
            val statusPill = when (status) {
                "extracted", "synced" -> """<span class="pill pill-green">Verified</span>"""
                "captured" -> """<span class="pill pill-gray">Saved</span>"""
                else -> """<span class="pill pill-orange">Needs review</span>"""
            }
            val ap = (r.approvalStatus as? String) ?: "pending_review"
            val apPill = when (ap) {
                "approved" -> """ <span class="pill pill-indigo">Approved</span>"""
                "reimbursed" -> """ <span class="pill pill-green">Reimbursed</span>"""
                "rejected" -> """ <span class="pill" style="background:rgba(220,38,38,0.12);color:var(--red)">Rejected</span>"""
                else -> ""
            }
            val handPill = if (r.isHandwritten == true) """ <span class="pill pill-indigo">Handwritten</span>""" else ""
            val cur = (r.currency as? String) ?: defCur
            val amt = (r.total as? Number)?.toDouble()?.let { money(it, cur) } ?: "—"
            val owner = esc((r.ownerFullName as? String) ?: "")
            val chk = if (isAdmin && remote.isNotEmpty()) {
                """<td onclick="event.stopPropagation()"><input type="checkbox" class="ap-chk" data-ap-name="$remote" ${if (remote in selectedForApproval) "checked" else ""}></td>"""
            } else if (isAdmin) """<td></td>""" else ""
            """
            <tr class="clickable" data-open-id="$id">
                $chk
                <td><strong>$merch</strong><div class="small muted">$date · $owner</div></td>
                <td><span class="pill pill-gray">$cat</span></td>
                <td>${esc((r.scope as? String ?: "business").replaceFirstChar { it.uppercaseChar() })}</td>
                <td>$statusPill$apPill$handPill</td>
                <td class="mono" style="text-align:right">$amt</td>
            </tr>
            """.trimIndent()
        }
    }
    val batchBarHtml = if (isAdmin && selectedForApproval.isNotEmpty()) {
        """<div class="banner" style="margin-bottom:12px;background:#EEF2FF;color:#3730A3;display:flex;align-items:center;gap:10px;flex-wrap:wrap">
            <span><strong>${selectedForApproval.size}</strong> selected</span>
            <div class="spacer"></div>
            <button class="btn btn-primary" id="btn-batch-approve">Approve Selected</button>
            <button class="btn" id="btn-batch-reimburse">Mark Reimbursed</button>
            <button class="btn" id="btn-batch-clear">Clear</button>
        </div>"""
    } else ""

    return """
        <div class="grid-3">
            <div class="card"><div class="label">Total ($defCur)</div><div class="mono" style="font-size:22px;margin-top:4px">${money(totalSpend, defCur)}</div></div>
            <div class="card"><div class="label">Business</div><div class="mono" style="font-size:22px;margin-top:4px">${money(bizSpend, defCur)}</div></div>
            <div class="card"><div class="label">Personal</div><div class="mono" style="font-size:22px;margin-top:4px">${money(perSpend, defCur)}</div></div>
        </div>
        <div class="card">
            <div class="row" style="margin-bottom:14px">
                <button class="chip ${if (scopeFilter == "all") "active" else ""}" data-scope="all">All</button>
                <button class="chip ${if (scopeFilter == "business") "active" else ""}" data-scope="business">Business</button>
                <button class="chip ${if (scopeFilter == "personal") "active" else ""}" data-scope="personal">Personal</button>
                ${if (needsReviewList().isNotEmpty()) """<button class="chip" id="btn-open-review" data-tip="Clear incomplete receipts" style="background:rgba(234,88,12,0.14);color:var(--orange);font-weight:600">Review ${needsReviewList().size}</button>""" else ""}
                <input id="search-input" type="search" placeholder="Search merchant or category…" value="${esc(searchQuery)}" style="min-width:220px">
                <div class="spacer"></div>
                <label class="btn btn-primary" style="display:inline-flex;align-items:center;gap:6px" data-tip="Upload one or more receipt images">
                    Upload
                    <input id="upload-file" type="file" accept="image/*" multiple style="display:none">
                </label>
            </div>
            <div id="drop-zone" class="drop-zone" style="margin-bottom:14px">
                ${if (uploadProgress != null) """<strong>${esc(uploadProgress)}</strong>""" else """Drop receipts or <strong>click to browse</strong>"""}
            </div>
            ${if (pendingDuplicateFiles.isNotEmpty()) """
                <div class="banner" style="margin-bottom:14px;background:#FEF3C7;color:#92400E;border:1px solid #FDE68A;display:flex;align-items:center;gap:10px">
                    <span>${pendingDuplicateFiles.size} file(s) match an existing receipt photo.</span>
                    <div class="spacer"></div>
                    <button class="btn" id="btn-upload-dups">Upload Anyway</button>
                    <button class="btn" id="btn-skip-dups">Skip</button>
                </div>
            """ else ""}
            $batchBarHtml
            <div class="table-wrap">
                <table>
                    <thead><tr>${if (isAdmin) "<th style=\"width:30px\"></th>" else ""}<th>Merchant</th><th>Category</th><th>Scope</th><th>Status</th><th style="text-align:right">Total</th></tr></thead>
                    <tbody>$rowsHtml</tbody>
                </table>
            </div>
        </div>
    """.trimIndent()
}

private fun renderReceiptModal(r: dynamic): String {
    val merch = esc((r.merchant as? String) ?: "")
    val cat = (r.category as? String) ?: "Uncategorized"
    val cur = esc((r.currency as? String) ?: "ZMW")
    val total = (r.total as? Number)?.toString() ?: ""
    val tax = (r.taxAmount as? Number)?.toString() ?: ""
    val taxId = esc((r.taxId as? String) ?: "")
    val scope = (r.scope as? String) ?: "business"
    val notes = esc((r.notes as? String) ?: "")
    val remoteName = esc((r.frappeSync?.remoteName as? String) ?: "")
    val imgHtml = if (!selectedImageB64.isNullOrEmpty()) {
        """<img src="data:image/jpeg;base64,$selectedImageB64" style="max-width:100%;max-height:360px;border-radius:12px;border:1px solid var(--line)" alt="Receipt">"""
    } else {
        """<div class="small muted">No preview image available</div>"""
    }
    val catOptions = categoriesList().joinToString("") { c ->
        """<option value="${esc(c)}" ${if (c.equals(cat, true)) "selected" else ""}>${esc(c)}</option>"""
    }
    val itemsRows = if (draftLineItems.isEmpty()) {
        """<div class="small muted" style="padding:8px 0">No items yet.</div>"""
    } else {
        draftLineItems.mapIndexed { idx, item ->
            val desc = esc((item.description as? String) ?: "")
            val qty = (item.quantity as? Number)?.toDouble() ?: 1.0
            val unit = (item.unitPrice as? Number)?.toDouble() ?: 0.0
            val amt = money(qty * unit, cur)
            """
            <div class="row" style="margin-bottom:8px;gap:8px">
                <input class="li-desc inline-edit" data-li-idx="$idx" value="$desc" placeholder="Item description" style="flex:2;min-width:160px">
                <input class="li-qty inline-edit" data-li-idx="$idx" type="number" step="0.01" value="$qty" placeholder="Qty" style="width:76px">
                <input class="li-unit inline-edit" data-li-idx="$idx" type="number" step="0.01" value="$unit" placeholder="Price" style="width:96px">
                <span class="mono small" style="min-width:80px;text-align:right">$amt</span>
                <button class="btn" data-li-rm="$idx" data-tip="Remove item" style="padding:6px 10px">×</button>
            </div>
            """.trimIndent()
        }.joinToString("\n")
    }
    val ldt = r.frappeSync?.linkedDoctype as? String
    val lname = r.frappeSync?.linkedName as? String
    val isAdmin = profile?.is_admin == true || profile?.is_system_manager == true
    val apStatus = (r.approvalStatus as? String) ?: "pending_review"
    val apBadgeHtml = when (apStatus) {
        "approved" -> """<span class="pill pill-indigo">Approved</span>"""
        "reimbursed" -> """<span class="pill pill-green">Reimbursed</span>"""
        "rejected" -> """<span class="pill" style="background:rgba(220,38,38,0.12);color:var(--red)">Rejected</span>"""
        else -> """<span class="pill pill-gray">Pending Review</span>"""
    }
    val approvalModalHtml = if (isAdmin && remoteName.isNotEmpty()) {
        """
        <div style="margin-bottom:14px;padding:10px 14px;background:var(--bg);border-radius:12px;display:flex;align-items:center;gap:10px;flex-wrap:wrap">
            <span class="label">Approval</span>
            $apBadgeHtml
            <div class="spacer"></div>
            ${if (apStatus != "approved") """<button class="btn" id="btn-modal-approve">Approve</button>""" else ""}
            ${if (apStatus != "reimbursed") """<button class="btn btn-green" id="btn-modal-reimburse">Mark Reimbursed</button>""" else ""}
        </div>
        """.trimIndent()
    } else ""
    val accountingHtml = if (!ldt.isNullOrEmpty() && !lname.isNullOrEmpty()) {
        """<span class="pill pill-green">Linked: ${esc(ldt)} · ${esc(lname)}</span>"""
    } else {
        """
        <span class="label">Accounting</span>
        <div class="spacer"></div>
        <button class="btn" id="btn-promote-pi" data-tip="Create ERPNext Purchase Invoice or download import CSV">→ Purchase Invoice</button>
        <button class="btn" id="btn-promote-ec" data-tip="Create ERPNext Expense Claim or download import CSV">→ Expense Claim</button>
        """.trimIndent()
    }
    return """
        <div class="modal-bg" id="modal-bg">
            <div class="modal" style="padding:26px">
                <div class="row" style="margin-bottom:18px">
                    <div style="flex:1;min-width:220px">
                        <input id="edit-merch" class="inline-edit" value="$merch" placeholder="Merchant name" style="font-size:18px;font-weight:700;width:100%" data-tip="Click to edit">
                        <div class="small muted mono" style="margin-top:4px">$remoteName</div>
                    </div>
                    <div class="spacer"></div>
                    <button class="btn" id="btn-close-modal" data-tip="Close inspector">Close</button>
                </div>
                <div style="text-align:center;margin-bottom:18px;background:var(--bg);padding:14px;border-radius:14px">$imgHtml</div>
                <div class="grid-3" style="margin-bottom:14px">
                    <div><div class="label">Total</div><input id="edit-total" class="inline-edit mono" value="$total" placeholder="0.00" style="width:100%;margin-top:4px"></div>
                    <div><div class="label">Tax / VAT</div><input id="edit-tax" class="inline-edit mono" value="$tax" placeholder="0.00" style="width:100%;margin-top:4px"></div>
                    <div><div class="label">Tax ID / TPIN</div><input id="edit-tax-id" class="inline-edit mono" value="$taxId" placeholder="Optional" style="width:100%;margin-top:4px"></div>
                    <div><div class="label">Currency</div><input id="edit-cur" class="inline-edit mono" value="$cur" style="width:100%;margin-top:4px"></div>
                </div>
                <div class="grid-3" style="margin-bottom:16px">
                    <div><div class="label">Category</div><select id="edit-cat" style="width:100%;margin-top:4px">$catOptions</select></div>
                    <div><div class="label">Scope</div><select id="edit-scope" style="width:100%;margin-top:4px">
                        <option value="business" ${if (scope == "business") "selected" else ""}>Business</option>
                        <option value="personal" ${if (scope == "personal") "selected" else ""}>Personal</option>
                    </select></div>
                    <div><div class="label">Notes</div><input id="edit-notes" class="inline-edit" value="$notes" placeholder="Add note" style="width:100%;margin-top:4px"></div>
                </div>
                <div style="margin-bottom:18px;padding:14px;background:var(--bg);border-radius:14px">
                    <div class="row" style="margin-bottom:10px">
                        <span class="label">Items</span>
                        <span class="tip-icon" data-tip="Edit or add items for unit-price tracking">i</span>
                        <div class="spacer"></div>
                        <button class="btn" id="btn-add-li" data-tip="Add a new line item" style="padding:5px 10px;font-size:12px">+ Add</button>
                    </div>
                    $itemsRows
                </div>
                $approvalModalHtml
                <div style="margin-bottom:16px;padding:12px 14px;background:var(--bg);border-radius:12px;display:flex;align-items:center;gap:10px;flex-wrap:wrap">
                    $accountingHtml
                </div>
                <div class="row">
                    <button class="btn btn-danger" id="btn-delete-receipt" data-tip="Delete this receipt">Delete</button>
                    <div class="spacer"></div>
                    <button class="btn btn-primary" id="btn-save-receipt" data-tip="Save changes and train future scans">Save</button>
                </div>
            </div>
        </div>
    """.trimIndent()
}

private fun renderInsights(): String {
    val curs = receipts.mapNotNull { (it.currency as? String)?.uppercase()?.takeIf { c -> c.isNotBlank() } }.distinct().ifEmpty { listOf("ZMW") }
    if (activeCurrency !in curs) activeCurrency = curs.first()
    val scoped = receipts.filter { ((it.currency as? String) ?: "ZMW").uppercase() == activeCurrency }
    val total = scoped.sumOf { (it.total as? Number)?.toDouble() ?: 0.0 }
    val tax = scoped.sumOf { (it.taxAmount as? Number)?.toDouble() ?: 0.0 }
    val biz = scoped.filter { it.scope == "business" }.sumOf { (it.total as? Number)?.toDouble() ?: 0.0 }
    val per = scoped.filter { it.scope == "personal" }.sumOf { (it.total as? Number)?.toDouble() ?: 0.0 }
    val bizPct = if (total > 0) ((biz / total) * 100.0).toInt().coerceIn(2, 98) else 50

    val budgetObj = profile?.budgets?.get(activeCurrency)
    val monthlyLimit = (budgetObj?.monthlyLimit as? Number)?.toDouble() ?: 0.0
    val budgetPct = if (monthlyLimit > 0) ((total / monthlyLimit) * 100.0).toInt() else 0
    val nowDate = Date()
    val dayOfMonth = nowDate.getDate().coerceAtLeast(1)
    val daysInMonth = Date(nowDate.getFullYear(), nowDate.getMonth() + 1, 0).getDate().coerceAtLeast(28)
    val pace = FiSharedAnalytics.computeBudgetPace(total, monthlyLimit, dayOfMonth, daysInMonth, activeCurrency, "total")
    val projectedTotal = pace.projectedMonthEnd
    val isPaceWarning = pace.isPaceWarning

    val recurringBills = FiSharedAnalytics.detectRecurringBills(receipts.map { toSharedInput(it) }, activeCurrency)
    val recurringHtml = if (recurringBills.isEmpty()) {
        """<div class="small muted">No recurring bills detected yet.</div>"""
    } else {
        val rows = recurringBills.take(8).joinToString("") { b ->
            """<tr><td><strong>${esc(b.merchant)}</strong></td><td>${esc(b.category)}</td><td>~${b.cadenceDays}d (${b.occurrences}x) · Next ${esc(b.nextExpectedDateIso)}</td><td class="mono" style="text-align:right">${money(b.averageAmount, b.currency)}</td></tr>"""
        }
        """<div class="table-wrap"><table><thead><tr><th>Merchant</th><th>Category</th><th>Cadence</th><th style="text-align:right">Avg</th></tr></thead><tbody>$rows</tbody></table></div>"""
    }

    val reimbRows = computeReimbursements(activeCurrency)
    val reimbHtml = if (reimbRows.isEmpty()) {
        """<div class="small muted">No team reimbursements yet.</div>"""
    } else {
        val rows = reimbRows.joinToString("") { b ->
            val capText = if (b.monthlyCap > 0.0) money(b.monthlyCap, b.currency) else "—"
            val capStyle = if (b.isOverCap) "color:var(--red);font-weight:700" else ""
            """<tr><td><strong>${esc(b.fullName)}</strong><div class="small muted">${esc(b.user)}</div></td><td class="mono">${money(b.pendingTotal, b.currency)}</td><td class="mono" style="color:var(--indigo)">${money(b.approvedTotal, b.currency)}</td><td class="mono" style="color:var(--green)">${money(b.reimbursedTotal, b.currency)}</td><td class="mono" style="$capStyle">$capText</td></tr>"""
        }
        """<div class="table-wrap"><table><thead><tr><th>Member</th><th>Pending</th><th>Approved</th><th>Reimbursed</th><th>Cap</th></tr></thead><tbody>$rows</tbody></table></div>"""
    }

    val curChips = curs.joinToString("") { c ->
        """<button class="chip ${if (c == activeCurrency) "active" else ""}" data-cur="$c">$c</button>"""
    }

    val priceHtml = if (priceRows.isEmpty()) {
        """<div class="small muted">Scan itemized receipts to compare vendor unit prices.</div>"""
    } else {
        val rows = priceRows.take(15).joinToString("") { p ->
            val name = esc(p.displayName as? String)
            val pCur = (p.currency as? String) ?: activeCurrency
            val low = money((p.lowestUnitPrice as? Number)?.toDouble() ?: 0.0, pCur)
            val lowM = esc(p.lowestMerchant as? String)
            val latest = money((p.latestUnitPrice as? Number)?.toDouble() ?: 0.0, pCur)
            val count = p.observationCount ?: 1
            """<tr><td><strong>$name</strong></td><td>$lowM</td><td class="mono" style="color:var(--green)">$low</td><td class="mono">$latest</td><td>${count}x</td></tr>"""
        }
        """<div class="table-wrap"><table><thead><tr><th>Item</th><th>Best Vendor</th><th>Lowest</th><th>Latest</th><th>Seen</th></tr></thead><tbody>$rows</tbody></table></div>"""
    }

    return """
        <div class="row">
            $curChips
            <div class="spacer"></div>
            <button class="btn" id="btn-export-erpnext" data-tip="Download ERPNext Data Import CSV bundle">ERPNext Bundle</button>
            <button class="btn" id="btn-export-csv">Export CSV</button>
        </div>
        <div class="grid-3">
            <div class="card"><div class="label">Total Spend ($activeCurrency)</div><div class="mono" style="font-size:26px;margin-top:6px">${money(total, activeCurrency)}</div><div class="small muted" style="margin-top:4px">Tax: ${money(tax, activeCurrency)}</div></div>
            <div class="card">
                <div class="label">Business vs Personal</div>
                <div class="bar-bg" style="margin:12px 0"><div class="bar-fill" style="width:${bizPct}%"></div></div>
                <div class="row small"><span>Business <strong class="mono">${money(biz, activeCurrency)}</strong></span><div class="spacer"></div><span>Personal <strong class="mono">${money(per, activeCurrency)}</strong></span></div>
            </div>
            <div class="card">
                <div class="label">Monthly Budget ($activeCurrency)</div>
                <div class="row" style="margin-top:8px">
                    <input id="budget-limit" type="number" step="10" placeholder="Limit" value="${if (monthlyLimit > 0) monthlyLimit.toInt().toString() else ""}" style="width:120px">
                    <button class="btn btn-primary" id="btn-save-budget">Save</button>
                </div>
                ${if (monthlyLimit > 0) """<div class="bar-bg" style="margin:10px 0"><div class="bar-fill" style="width:${budgetPct.coerceIn(0,100)}%;background:${if (budgetPct > 100) "var(--red)" else if (isPaceWarning) "var(--orange)" else "#111113"}"></div></div><div class="small muted">${budgetPct}% of ${money(monthlyLimit, activeCurrency)}</div>""" else ""}
                ${if (isPaceWarning) """<div class="small" style="color:var(--orange);font-weight:600;margin-top:4px">At this pace, hits ${money(projectedTotal, activeCurrency)} by month end</div>""" else ""}
            </div>
        </div>
        <div class="card">
            <div class="row" style="margin-bottom:10px">
                <div class="label">Recurring Bills</div>
                <span class="tip-icon" data-tip="Merchants billed in 2+ distinct months with similar totals (±15%)">i</span>
            </div>
            $recurringHtml
        </div>
        <div class="card">
            <div class="row" style="margin-bottom:10px">
                <div class="label">Reimbursements ($activeCurrency)</div>
                <div class="spacer"></div>
                <button class="btn" id="btn-export-reimb" style="padding:5px 10px;font-size:12px">Export CSV</button>
                <button class="btn" id="btn-print-reimb" style="padding:5px 10px;font-size:12px">Print / PDF</button>
            </div>
            $reimbHtml
        </div>
        <div class="card">
            <div class="label" style="margin-bottom:10px">Price Comparison</div>
            $priceHtml
        </div>
    """.trimIndent()
}

private fun renderSettings(): String {
    val isAdmin = profile?.is_system_manager == true
    val company = esc((profile?.company_name as? String) ?: "")
    val stage = (profile?.workspace_stage as? String) ?: "pilot"
    val vis = (profile?.team_visibility as? String) ?: "own_only"
    val aiMode = (profile?.ai_mode as? String) ?: "shared_mcp"
    val defCur = esc((profile?.default_currency as? String) ?: "ZMW")
    val catsHtml = categoriesList().joinToString("") { c ->
        val rm = if (!c.equals("uncategorized", true)) """ <button class="btn" data-rm-cat="${esc(c)}" style="padding:2px 6px;font-size:11px;margin-left:4px">×</button>""" else ""
        """<span class="pill pill-gray" style="margin:2px;display:inline-flex;align-items:center">${esc(c)}$rm</span>"""
    }
    val inviteHtml = if (inviteLinkResult != null) {
        val qrPayload = inviteLinkResult.qr_payload as? String ?: ""
        val qrSvg = QrSvg.encodeToSvg(qrPayload, pixelSize = 168)
        """
        <div class="banner banner-ok" style="margin-top:12px;display:flex;gap:16px;align-items:center;flex-wrap:wrap">
            ${if (qrSvg.isNotEmpty()) """<div class="qr-box">$qrSvg</div>""" else ""}
            <div style="flex:1;min-width:200px">
                <div>Invite ready for <strong>${esc(inviteLinkResult.user as? String)}</strong> (${esc(inviteLinkResult.role as? String)}).</div>
                <div class="small muted" style="margin-top:4px">Scan this QR code in the Fi mobile app, or copy the link:</div>
                <div class="mono small" style="word-break:break-all;margin-top:6px;background:rgba(255,255,255,0.7);padding:6px 8px;border-radius:8px">${esc(qrPayload)}</div>
            </div>
        </div>
        """.trimIndent()
    } else ""

    val erpUrl = esc((profile?.erpnext_url as? String) ?: "")
    val erpComp = esc((profile?.erpnext_company as? String) ?: "")
    val hasErpCreds = profile?.has_erpnext_credentials == true
    val taxCountry = ((profile?.tax_country as? String) ?: "ZM").uppercase()
    val adminSection = if (isAdmin) """
        <div class="card">
            <div class="row" style="margin-bottom:12px">
                <div class="label">Workspace &amp; Company (Admin)</div>
                <div class="spacer"></div>
                <span class="pill ${if (stage == "live") "pill-green" else "pill-orange"}">${if (stage == "live") "Live (Locked)" else "Pilot (Editable)"}</span>
            </div>
            <div class="grid-3">
                <div><div class="label">Company Name</div><input id="cfg-company" value="$company" ${if (stage == "live") "disabled" else ""} style="width:100%;margin-top:4px"></div>
                <div><div class="label">Default Currency</div><input id="cfg-cur" value="$defCur" style="width:100%;margin-top:4px"></div>
                <div><div class="label">Tax Preset</div><select id="cfg-tax" style="width:100%;margin-top:4px">
                    <option value="ZM" ${if (taxCountry == "ZM") "selected" else ""}>ZM · ZRA 16%</option>
                    <option value="ZA" ${if (taxCountry == "ZA") "selected" else ""}>ZA · SARS 15%</option>
                    <option value="KE" ${if (taxCountry == "KE") "selected" else ""}>KE · KRA 16%</option>
                    <option value="GB" ${if (taxCountry == "GB") "selected" else ""}>GB · HMRC 20%</option>
                    <option value="US" ${if (taxCountry == "US") "selected" else ""}>US · Sales Tax</option>
                    <option value="NONE" ${if (taxCountry == "NONE") "selected" else ""}>None / Custom</option>
                </select></div>
                <div><div class="label">Team Visibility</div><select id="cfg-vis" style="width:100%;margin-top:4px">
                    <option value="own_only" ${if (vis == "own_only") "selected" else ""}>Members see own</option>
                    <option value="everyone" ${if (vis == "everyone") "selected" else ""}>Everyone sees all</option>
                </select></div>
            </div>
            <div style="margin-top:16px;padding-top:14px;border-top:1px solid var(--line)">
                <div class="row" style="margin-bottom:8px">
                    <div class="label">ERPNext Site of Choice</div>
                    <span class="tip-icon" data-tip="Promoted receipts push directly to this ERPNext site">i</span>
                </div>
                <div class="grid-3">
                    <div><div class="label">ERPNext URL</div><input id="cfg-erp-url" value="$erpUrl" placeholder="https://erp.company.com" style="width:100%;margin-top:4px"></div>
                    <div><div class="label">ERPNext Company</div><input id="cfg-erp-company" value="$erpComp" placeholder="My Company" style="width:100%;margin-top:4px"></div>
                    <div><div class="label">API Key</div><input id="cfg-erp-key" placeholder="Optional" style="width:100%;margin-top:4px"></div>
                </div>
                <div class="row" style="margin-top:8px">
                    <input id="cfg-erp-secret" type="password" placeholder="${if (hasErpCreds) "API Secret (saved — enter to replace)" else "API Secret"}" style="flex:1;min-width:200px">
                    ${if (hasErpCreds) """<button class="btn" id="btn-test-erp">Test Connection</button>""" else ""}
                </div>
            </div>
            <div class="row" style="margin-top:14px">
                <select id="cfg-ai"><option value="shared_mcp" ${if (aiMode == "shared_mcp") "selected" else ""}>Shared MCP (1 admin)</option><option value="server_api" ${if (aiMode == "server_api") "selected" else ""}>Server AI API</option></select>
                <div class="spacer"></div>
                ${if (stage == "pilot") """<button class="btn btn-green" id="btn-go-live">Go Live (Lock Company)</button>""" else """<button class="btn" id="btn-to-pilot">Switch to Pilot</button>"""}
                <button class="btn btn-primary" id="btn-save-cfg">Save Settings</button>
            </div>
        </div>
        <div class="card">
            <div class="label" style="margin-bottom:10px">Invite Team Member (QR / Link)</div>
            <div class="row">
                <input id="inv-email" type="email" placeholder="teammate@company.com" style="flex:1;min-width:180px">
                <input id="inv-name" placeholder="Full Name" style="flex:1;min-width:140px">
                <select id="inv-role"><option value="user">Member</option><option value="admin">Admin</option></select>
                <button class="btn btn-primary" id="btn-create-invite">Create Invite</button>
            </div>
            $inviteHtml
        </div>
    """ else ""

    return """
        $adminSection
        <div class="card">
            <div class="label" style="margin-bottom:10px">Categories</div>
            <div style="margin-bottom:12px">$catsHtml</div>
            <div class="row">
                <input id="new-cat" placeholder="Add category…" style="max-width:260px">
                <button class="btn btn-primary" id="btn-add-cat">Add</button>
            </div>
        </div>
        <div class="card">
            <div class="label" style="margin-bottom:10px">Merge Duplicate Vendors</div>
            <div class="row">
                <input id="merge-src" placeholder="Source names (comma-separated)" style="flex:1;min-width:200px">
                <input id="merge-tgt" placeholder="Target canonical name" style="flex:1;min-width:180px">
                <button class="btn btn-primary" id="btn-merge-vendors" data-tip="Combine duplicate merchant spellings">Merge</button>
            </div>
        </div>
        <div class="card">
            <div class="row">
                <div class="fi-badge" style="width:40px;height:40px;font-size:18px">Fi</div>
                <div>
                    <div style="font-weight:700">Fi Management Web App</div>
                    <div class="small muted"><button class="mono" data-open-whats-new="1" style="border:none;background:rgba(17,17,19,0.06);padding:2px 6px;border-radius:6px;cursor:pointer;color:var(--muted);font-size:11px">Version ${FiSharedInfo.VERSION} · What's new</button> · Free &amp; open source · Bring your own AI</div>
                </div>
                <div class="spacer"></div>
                <a class="btn" href="${FiSharedInfo.AUTHOR_URL}" target="_blank" rel="noopener">Made by ${FiSharedInfo.AUTHOR_NAME}</a>
                <a class="btn" href="${FiSharedInfo.GITHUB_URL}" target="_blank" rel="noopener">GitHub</a>
            </div>
        </div>
    """.trimIndent()
}

private fun bindTopBar() {
    val tabs = document.querySelectorAll("[data-tab]")
    for (i in 0 until tabs.length) {
        val el = tabs.item(i) as? Element ?: continue
        el.addEventListener("click", {
            activeTab = el.getAttribute("data-tab") ?: "receipts"
            statusBanner = null; errorBanner = null
            render()
        })
    }
    document.getElementById("btn-refresh")?.addEventListener("click", { checkForWebUpdate(); loadAllData() })
    document.getElementById("btn-open-review")?.addEventListener("click", {
        reviewQueueList = needsReviewList()
        reviewQueueIndex = 0
        showReviewQueueModal = true
        render()
    })
    document.getElementById("btn-web-update")?.addEventListener("click", { reloadWithFreshCache() })
    document.getElementById("btn-close-whats-new")?.addEventListener("click", { showWhatsNewModal = false; render() })
    val wnBtns = document.querySelectorAll("[data-open-whats-new]")
    for (i in 0 until wnBtns.length) {
        val el = wnBtns.item(i) as? Element ?: continue
        el.addEventListener("click", { showWhatsNewModal = true; render() })
    }
    document.getElementById("btn-sync-offline")?.addEventListener("click", { flushOfflineQueue() })
    document.getElementById("btn-signout")?.addEventListener("click", {
        authToken = ""; profile = null; receipts = emptyArray()
        localStorage.removeItem(TOKEN_KEY); localStorage.removeItem(PROFILE_KEY)
        render()
    })
}

private fun bindReceipts() {
    val scopes = document.querySelectorAll("[data-scope]")
    for (i in 0 until scopes.length) {
        val el = scopes.item(i) as? Element ?: continue
        el.addEventListener("click", {
            scopeFilter = el.getAttribute("data-scope") ?: "all"
            render()
        })
    }
    document.getElementById("search-input")?.addEventListener("input", { e ->
        searchQuery = (e.target as? HTMLInputElement)?.value ?: ""
        render()
    })
    document.getElementById("upload-file")?.addEventListener("change", { e ->
        val input = e.target as? HTMLInputElement ?: return@addEventListener
        val files = input.files ?: return@addEventListener
        processBatchFiles(files)
        input.value = ""
    })
    val dropZone = document.getElementById("drop-zone")
    dropZone?.addEventListener("click", {
        (document.getElementById("upload-file") as? HTMLInputElement)?.click()
    })
    dropZone?.addEventListener("dragover", { e ->
        e.preventDefault()
        dropZone.classList.add("dragover")
    })
    dropZone?.addEventListener("dragleave", {
        dropZone.classList.remove("dragover")
    })
    dropZone?.addEventListener("drop", { e ->
        e.preventDefault()
        dropZone.classList.remove("dragover")
        val dt: dynamic = e.asDynamic().dataTransfer
        val files = dt?.files as? FileList ?: return@addEventListener
        processBatchFiles(files)
    })
    document.getElementById("btn-skip-dups")?.addEventListener("click", {
        pendingDuplicateFiles.clear()
        render()
    })
    document.getElementById("btn-upload-dups")?.addEventListener("click", {
        val copy = pendingDuplicateFiles.toList()
        pendingDuplicateFiles.clear()
        uploadFilesSequentially(copy, 0, copy.size)
    })
    val chks = document.querySelectorAll(".ap-chk")
    for (i in 0 until chks.length) {
        val el = chks.item(i) as? HTMLInputElement ?: continue
        el.addEventListener("change", {
            val nm = el.getAttribute("data-ap-name") ?: return@addEventListener
            if (el.checked) selectedForApproval.add(nm) else selectedForApproval.remove(nm)
            render()
        })
    }
    fun runBatchApproval(status: String) {
        val names = selectedForApproval.toTypedArray()
        if (names.isEmpty()) return
        apiCall("POST", "/api/method/fi.api.set_approval_status", json("names_json" to JSON.stringify(names), "approval_status" to status))
            .then<Unit> { _: dynamic ->
                selectedForApproval.clear()
                statusBanner = "Updated ${names.size} receipt(s) to $status."
                loadAllData()
            }.catch { err: Throwable -> errorBanner = err.message; render() }
    }
    document.getElementById("btn-batch-approve")?.addEventListener("click", { runBatchApproval("approved") })
    document.getElementById("btn-batch-reimburse")?.addEventListener("click", { runBatchApproval("reimbursed") })
    document.getElementById("btn-batch-clear")?.addEventListener("click", { selectedForApproval.clear(); render() })
    val rows = document.querySelectorAll("[data-open-id]")
    for (i in 0 until rows.length) {
        val el = rows.item(i) as? Element ?: continue
        el.addEventListener("click", {
            val id = el.getAttribute("data-open-id") ?: return@addEventListener
            val found = receipts.firstOrNull { (it.id as? String) == id } ?: return@addEventListener
            selectedReceipt = found
            selectedImageB64 = null
            draftLineItems = mutableListOf()
            val arr = found.lineItems
            if (arr != null) {
                for (j in 0 until (arr.length as Int)) {
                    val row = arr[j]
                    draftLineItems.add(json(
                        "description" to ((row?.description as? String) ?: ""),
                        "quantity" to ((row?.quantity as? Number)?.toDouble() ?: 1.0),
                        "unitPrice" to ((row?.unitPrice as? Number)?.toDouble() ?: 0.0),
                        "amount" to ((row?.amount as? Number)?.toDouble() ?: 0.0)
                    ))
                }
            }
            render()
            val remote = found.frappeSync?.remoteName as? String
            if (!remote.isNullOrEmpty()) {
                apiCall("GET", "/api/method/fi.api.get_receipt?name=$remote&include_image=1").then<Unit> { rec: dynamic ->
                    selectedImageB64 = rec?.imageBase64 as? String
                    render()
                }
            }
        })
    }
}

private fun bindReceiptModal() {
    document.getElementById("btn-close-modal")?.addEventListener("click", {
        selectedReceipt = null; selectedImageB64 = null; draftLineItems = mutableListOf(); render()
    })
    val descs = document.querySelectorAll(".li-desc")
    for (i in 0 until descs.length) {
        val el = descs.item(i) as? HTMLInputElement ?: continue
        el.addEventListener("input", {
            val idx = el.getAttribute("data-li-idx")?.toIntOrNull() ?: return@addEventListener
            if (idx in draftLineItems.indices) draftLineItems[idx].description = el.value
        })
    }
    val qtys = document.querySelectorAll(".li-qty")
    for (i in 0 until qtys.length) {
        val el = qtys.item(i) as? HTMLInputElement ?: continue
        el.addEventListener("input", {
            val idx = el.getAttribute("data-li-idx")?.toIntOrNull() ?: return@addEventListener
            if (idx in draftLineItems.indices) {
                val q = (el.value.toDoubleOrNull() ?: 1.0).coerceAtLeast(0.01)
                draftLineItems[idx].quantity = q
                draftLineItems[idx].amount = q * ((draftLineItems[idx].unitPrice as? Number)?.toDouble() ?: 0.0)
            }
        })
    }
    val units = document.querySelectorAll(".li-unit")
    for (i in 0 until units.length) {
        val el = units.item(i) as? HTMLInputElement ?: continue
        el.addEventListener("input", {
            val idx = el.getAttribute("data-li-idx")?.toIntOrNull() ?: return@addEventListener
            if (idx in draftLineItems.indices) {
                val u = (el.value.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                draftLineItems[idx].unitPrice = u
                draftLineItems[idx].amount = u * ((draftLineItems[idx].quantity as? Number)?.toDouble() ?: 1.0)
            }
        })
    }
    val rmBtns = document.querySelectorAll("[data-li-rm]")
    for (i in 0 until rmBtns.length) {
        val el = rmBtns.item(i) as? Element ?: continue
        el.addEventListener("click", {
            val idx = el.getAttribute("data-li-rm")?.toIntOrNull() ?: return@addEventListener
            if (idx in draftLineItems.indices) { draftLineItems.removeAt(idx); render() }
        })
    }
    document.getElementById("btn-add-li")?.addEventListener("click", {
        draftLineItems.add(json("description" to "", "quantity" to 1.0, "unitPrice" to 0.0, "amount" to 0.0))
        render()
    })
    document.getElementById("btn-save-receipt")?.addEventListener("click", {
        val r = selectedReceipt ?: return@addEventListener
        val merch = (document.getElementById("edit-merch") as? HTMLInputElement)?.value?.trim().orEmpty()
        val total = (document.getElementById("edit-total") as? HTMLInputElement)?.value?.trim()?.toDoubleOrNull()
        val tax = (document.getElementById("edit-tax") as? HTMLInputElement)?.value?.trim()?.toDoubleOrNull()
        val taxId = (document.getElementById("edit-tax-id") as? HTMLInputElement)?.value?.trim()?.uppercase() ?: ""
        val cat = (document.getElementById("edit-cat")?.asDynamic()?.value as? String) ?: "Uncategorized"
        val sc = (document.getElementById("edit-scope")?.asDynamic()?.value as? String) ?: "business"
        val cur = (document.getElementById("edit-cur") as? HTMLInputElement)?.value?.trim()?.uppercase().orEmpty().ifBlank { "ZMW" }
        val notes = (document.getElementById("edit-notes")?.asDynamic()?.value as? String) ?: ""
        val remoteName = r.frappeSync?.remoteName as? String

        val cleanItems = draftLineItems.filter { ((it.description as? String) ?: "").trim().isNotEmpty() }.map { it ->
            val q = (it.quantity as? Number)?.toDouble() ?: 1.0
            val u = (it.unitPrice as? Number)?.toDouble() ?: 0.0
            json("description" to (it.description as String).trim(), "quantity" to q, "unitPrice" to u, "amount" to (q * u))
        }.toTypedArray()

        val updateData = json(
            "merchant" to merch, "total" to total, "taxAmount" to tax, "taxId" to taxId,
            "category" to cat, "scope" to sc, "currency" to cur,
            "notes" to notes, "lineItems" to cleanItems,
            "userCorrected" to true, "status" to "extracted"
        )
        apiCall("POST", "/api/method/fi.api.update_extraction", json("name" to remoteName, "data" to updateData))
            .then<dynamic> { _: dynamic ->
                apiCall("POST", "/api/method/fi.api.record_correction", json(
                    "raw_merchant" to (r.merchant ?: merch), "corrected_merchant" to merch,
                    "category" to cat, "scope" to sc, "currency" to cur, "receipt_id" to r.id
                ))
            }.then<Unit> { _: dynamic ->
                selectedReceipt = null; statusBanner = "Saved & remembered."
                loadAllData()
            }.catch { err: Throwable -> errorBanner = err.message; render() }
    })
    document.getElementById("btn-delete-receipt")?.addEventListener("click", {
        val r = selectedReceipt ?: return@addEventListener
        if (!window.confirm("Delete this receipt?")) return@addEventListener
        val remoteName = r.frappeSync?.remoteName as? String ?: return@addEventListener
        apiCall("POST", "/api/method/fi.api.delete_receipt", json("name" to remoteName)).then<Unit> { _: dynamic ->
            selectedReceipt = null; statusBanner = "Deleted."
            loadAllData()
        }.catch { err: Throwable -> errorBanner = err.message; render() }
    })
    fun promote(target: String) {
        val r = selectedReceipt ?: return
        val remoteName = r.frappeSync?.remoteName as? String ?: return
        apiCall("POST", "/api/method/fi.api.promote_receipt", json("name" to remoteName, "target_doctype" to target))
            .then<Unit> { res: dynamic ->
                if (res?.promoted == true) {
                    statusBanner = "Linked to ${res.linkedDoctype}: ${res.linkedName}"
                    selectedReceipt = null
                    loadAllData()
                } else {
                    val csv = res?.csv as? String ?: ""
                    if (csv.isNotEmpty()) {
                        downloadTextFile("fi-${remoteName}-${target.lowercase().replace(" ", "-")}.csv", csv)
                    }
                    statusBanner = (res?.message as? String) ?: "Downloaded ERPNext import CSV."
                    render()
                }
            }.catch { err: Throwable -> errorBanner = err.message; render() }
    }
    document.getElementById("btn-promote-pi")?.addEventListener("click", { promote("Purchase Invoice") })
    document.getElementById("btn-promote-ec")?.addEventListener("click", { promote("Expense Claim") })
    fun setSingleApproval(nextStatus: String) {
        val r = selectedReceipt ?: return
        val remoteName = r.frappeSync?.remoteName as? String ?: return
        apiCall("POST", "/api/method/fi.api.set_approval_status", json("name" to remoteName, "approval_status" to nextStatus))
            .then<Unit> { _: dynamic ->
                selectedReceipt = null
                statusBanner = "Marked ${nextStatus.replace("_", " ")}."
                loadAllData()
            }.catch { err: Throwable -> errorBanner = err.message; render() }
    }
    document.getElementById("btn-modal-approve")?.addEventListener("click", { setSingleApproval("approved") })
    document.getElementById("btn-modal-reimburse")?.addEventListener("click", { setSingleApproval("reimbursed") })
}

private fun bindInsights() {
    val chips = document.querySelectorAll("[data-cur]")
    for (i in 0 until chips.length) {
        val el = chips.item(i) as? Element ?: continue
        el.addEventListener("click", {
            activeCurrency = el.getAttribute("data-cur") ?: activeCurrency
            render()
        })
    }
    document.getElementById("btn-save-budget")?.addEventListener("click", {
        val lim = (document.getElementById("budget-limit") as? HTMLInputElement)?.value?.trim()?.toDoubleOrNull() ?: 0.0
        val buds: dynamic = profile?.budgets ?: js("{}")
        buds[activeCurrency] = json("currency" to activeCurrency, "monthlyLimit" to lim, "categoryLimits" to json())
        apiCall("POST", "/api/method/fi.api.save_budgets_and_categories", json("budgets_json" to JSON.stringify(buds)))
            .then<Unit> { me: dynamic ->
                profile = me; localStorage.setItem(PROFILE_KEY, JSON.stringify(me))
                statusBanner = "Budget updated."; render()
            }.catch { err: Throwable -> errorBanner = err.message; render() }
    })
    document.getElementById("btn-export-erpnext")?.addEventListener("click", {
        val rows = receipts.map { toSharedInput(it) }.filter { it.currency.equals(activeCurrency, true) }
        val csv = FiSharedAccounting.buildErpNextCsv(rows, "Purchase Invoice")
        downloadTextFile("fi-erpnext-purchase-invoices-${activeCurrency.lowercase()}.csv", csv)
        statusBanner = "Downloaded ERPNext Purchase Invoice bundle (${rows.size} rows)."
        render()
    })
    document.getElementById("btn-export-reimb")?.addEventListener("click", {
        val rows = computeReimbursements(activeCurrency)
        downloadTextFile("fi-reimbursements-${activeCurrency.lowercase()}.csv", FiSharedAccounting.buildReimbursementCsv(rows))
        statusBanner = "Downloaded reimbursement summary CSV."
        render()
    })
    document.getElementById("btn-print-reimb")?.addEventListener("click", { window.print() })
    document.getElementById("btn-export-csv")?.addEventListener("click", {
        val header = "date,merchant,category,scope,status,currency,tax,total\n"
        val lines = receipts.joinToString("\n") { r ->
            val d = ((r.transactionDate as? String) ?: "").take(10)
            val m = "\"${((r.merchant as? String) ?: "").replace("\"", "\"\"")}\""
            val c = "\"${((r.category as? String) ?: "").replace("\"", "\"\"")}\""
            "$d,$m,$c,${r.scope ?: ""},${r.status ?: ""},${r.currency ?: ""},${r.taxAmount ?: ""},${r.total ?: ""}"
        }
        val blob = org.w3c.files.Blob(arrayOf(header + lines), org.w3c.files.BlobPropertyBag("text/csv;charset=utf-8"))
        val url = org.w3c.dom.url.URL.createObjectURL(blob)
        val a = document.createElement("a")
        a.setAttribute("href", url)
        a.setAttribute("download", "fi-receipts.csv")
        a.asDynamic().click()
    })
}

private fun bindSettings() {
    document.getElementById("btn-add-cat")?.addEventListener("click", {
        val name = (document.getElementById("new-cat") as? HTMLInputElement)?.value?.trim().orEmpty()
        if (name.isEmpty()) return@addEventListener
        val list = categoriesList().filterNot { it.equals("uncategorized", true) }.toMutableList()
        if (list.none { it.equals(name, true) }) list.add(name)
        list.add("Uncategorized")
        apiCall("POST", "/api/method/fi.api.save_budgets_and_categories", json("categories_json" to JSON.stringify(list.toTypedArray())))
            .then<Unit> { me: dynamic -> profile = me; localStorage.setItem(PROFILE_KEY, JSON.stringify(me)); statusBanner = "Category added."; render() }
    })
    document.getElementById("btn-merge-vendors")?.addEventListener("click", {
        val srcRaw = (document.getElementById("merge-src") as? HTMLInputElement)?.value?.trim().orEmpty()
        val tgt = (document.getElementById("merge-tgt") as? HTMLInputElement)?.value?.trim().orEmpty()
        val srcs = srcRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toTypedArray()
        if (srcs.isEmpty() || tgt.isEmpty()) return@addEventListener
        apiCall("POST", "/api/method/fi.api.merge_vendors", json("source_merchants_json" to JSON.stringify(srcs), "target_merchant" to tgt))
            .then<Unit> { res: dynamic ->
                statusBanner = "Merged ${res?.updated ?: 0} receipt(s) into $tgt."
                loadAllData()
            }.catch { err: Throwable -> errorBanner = err.message; render() }
    })
    val rmBtns = document.querySelectorAll("[data-rm-cat]")
    for (i in 0 until rmBtns.length) {
        val el = rmBtns.item(i) as? Element ?: continue
        el.addEventListener("click", {
            val target = el.getAttribute("data-rm-cat") ?: return@addEventListener
            val list = categoriesList().filterNot { it.equals(target, true) }
            apiCall("POST", "/api/method/fi.api.save_budgets_and_categories", json("categories_json" to JSON.stringify(list.toTypedArray())))
                .then<Unit> { me: dynamic -> profile = me; localStorage.setItem(PROFILE_KEY, JSON.stringify(me)); render() }
        })
    }
    fun saveCfg(nextStage: String?) {
        val comp = (document.getElementById("cfg-company") as? HTMLInputElement)?.value?.trim() ?: (profile?.company_name as? String ?: "")
        val cur = (document.getElementById("cfg-cur") as? HTMLInputElement)?.value?.trim()?.uppercase() ?: "ZMW"
        val taxC = (document.getElementById("cfg-tax")?.asDynamic()?.value as? String) ?: "ZM"
        val vis = (document.getElementById("cfg-vis")?.asDynamic()?.value as? String) ?: "own_only"
        val ai = (document.getElementById("cfg-ai")?.asDynamic()?.value as? String) ?: "shared_mcp"
        val erpUrl = (document.getElementById("cfg-erp-url") as? HTMLInputElement)?.value?.trim() ?: ""
        val erpComp = (document.getElementById("cfg-erp-company") as? HTMLInputElement)?.value?.trim() ?: ""
        val erpKey = (document.getElementById("cfg-erp-key") as? HTMLInputElement)?.value?.trim() ?: ""
        val erpSecret = (document.getElementById("cfg-erp-secret") as? HTMLInputElement)?.value?.trim() ?: ""
        apiCall("POST", "/api/method/fi.api.update_site_config", json(
            "company_name" to comp, "workspace_stage" to (nextStage ?: profile?.workspace_stage ?: "pilot"),
            "default_currency" to cur, "tax_country" to taxC, "team_visibility" to vis, "ai_mode" to ai,
            "erpnext_url" to erpUrl, "erpnext_company" to erpComp,
            "erpnext_api_key" to erpKey, "erpnext_api_secret" to erpSecret
        )).then<Unit> { me: dynamic ->
            profile = me; localStorage.setItem(PROFILE_KEY, JSON.stringify(me))
            statusBanner = "Workspace settings saved."; render()
        }.catch { err: Throwable -> errorBanner = err.message; render() }
    }
    document.getElementById("btn-test-erp")?.addEventListener("click", {
        apiCall("POST", "/api/method/fi.api.test_erpnext_connection", json())
            .then<Unit> { res: dynamic ->
                statusBanner = "Connected to ${res.erpnext_url} as ${res.user}"
                render()
            }.catch { err: Throwable -> errorBanner = err.message; render() }
    })
    document.getElementById("btn-save-cfg")?.addEventListener("click", { saveCfg(null) })
    document.getElementById("btn-go-live")?.addEventListener("click", { saveCfg("live") })
    document.getElementById("btn-to-pilot")?.addEventListener("click", { saveCfg("pilot") })
    document.getElementById("btn-create-invite")?.addEventListener("click", {
        val email = (document.getElementById("inv-email") as? HTMLInputElement)?.value?.trim().orEmpty()
        val name = (document.getElementById("inv-name") as? HTMLInputElement)?.value?.trim().orEmpty()
        val role = (document.getElementById("inv-role")?.asDynamic()?.value as? String) ?: "user"
        if (!email.contains("@")) return@addEventListener
        apiCall("POST", "/api/method/fi.api.create_team_invite", json("email" to email, "full_name" to name, "role" to role))
            .then<Unit> { res: dynamic -> inviteLinkResult = res; statusBanner = "Invite created."; render() }
            .catch { err: Throwable -> errorBanner = err.message; render() }
    })
}

private fun computeReimbursements(currency: String): List<SharedUserReimbursement> {
    val target = currency.uppercase()
    val caps: dynamic = profile?.user_caps ?: js("{}")
    val map = mutableMapOf<String, MutableList<dynamic>>()
    for (r in receipts) {
        if (((r.currency as? String) ?: "ZMW").uppercase() != target) continue
        val owner = ((r.owner as? String) ?: "unknown").lowercase()
        map.getOrPut(owner) { mutableListOf() }.add(r)
    }
    return map.map { (owner, list) ->
        val fullName = (list.firstOrNull()?.ownerFullName as? String)?.ifBlank { owner } ?: owner
        var pend = 0.0; var app = 0.0; var reimb = 0.0
        for (r in list) {
            val tot = (r.total as? Number)?.toDouble() ?: 0.0
            when ((r.approvalStatus as? String) ?: "pending_review") {
                "approved" -> app += tot
                "reimbursed" -> reimb += tot
                "pending_review" -> pend += tot
            }
        }
        val cap = (caps[owner] as? Number)?.toDouble() ?: 0.0
        SharedUserReimbursement(owner, fullName, target, pend, app, reimb, cap)
    }.sortedByDescending { it.totalClaimed }
}

private fun existingShaSet(): Set<String> =
    receipts.mapNotNull { (it.asset?.sha256 as? String)?.trim()?.lowercase()?.takeIf { s -> s.isNotEmpty() } }.toSet()

private fun computeSha256Hex(file: File): Promise<String> {
    val subtle: dynamic = js("window.crypto && window.crypto.subtle")
    if (subtle == null) return Promise.resolve("")
    return Promise { resolve, _ ->
        val reader = FileReader()
        reader.onload = {
            val buf = reader.result
            val p: Promise<dynamic> = subtle.digest("SHA-256", buf)
            p.then<Unit> { hashBuf: dynamic ->
                val arr = js("new Uint8Array(hashBuf)")
                val hex = StringBuilder()
                val len = arr.length as Int
                for (i in 0 until len) {
                    val v = (arr[i] as Int) and 0xFF
                    hex.append(v.toString(16).padStart(2, '0'))
                }
                resolve(hex.toString())
            }.catch { _: Throwable -> resolve("") }
            Unit
        }
        reader.onerror = { resolve(""); Unit }
        reader.readAsArrayBuffer(file)
    }
}

private fun processBatchFiles(files: FileList) {
    val list = mutableListOf<File>()
    for (i in 0 until files.length) {
        files.item(i)?.let { if (it.type.startsWith("image/") || it.name.lowercase().endsWith(".jpg") || it.name.lowercase().endsWith(".jpeg") || it.name.lowercase().endsWith(".png")) list.add(it) }
    }
    if (list.isEmpty()) return
    val existing = existingShaSet()
    val toUpload = mutableListOf<Pair<File, String>>()
    val dups = mutableListOf<Pair<File, String>>()

    fun checkNext(idx: Int) {
        if (idx >= list.size) {
            if (dups.isNotEmpty()) pendingDuplicateFiles.addAll(dups)
            if (toUpload.isNotEmpty()) {
                uploadFilesSequentially(toUpload, 0, toUpload.size)
            } else {
                uploadProgress = null
                render()
            }
            return
        }
        val f = list[idx]
        computeSha256Hex(f).then<Unit> { sha: String ->
            if (sha.isNotEmpty() && sha in existing) {
                dups.add(f to sha)
            } else {
                toUpload.add(f to sha)
            }
            checkNext(idx + 1)
        }
    }
    uploadProgress = "Checking ${list.size} file(s)…"
    render()
    checkNext(0)
}

private fun uploadFilesSequentially(queue: List<Pair<File, String>>, idx: Int, total: Int) {
    if (idx >= queue.size) {
        uploadProgress = null
        statusBanner = "Uploaded $total receipt(s)."
        loadAllData()
        return
    }
    val (file, sha) = queue[idx]
    uploadProgress = "Uploading ${idx + 1} of $total…"
    render()
    val reader = FileReader()
    reader.onload = {
        val dataUrl = reader.result as? String ?: ""
        val b64 = dataUrl.substringAfter(",", "")
        if (b64.isEmpty()) {
            uploadFilesSequentially(queue, idx + 1, total)
        } else {
            val scopeStr = (profile?.default_scope as? String) ?: "business"
            val curStr = (profile?.default_currency as? String) ?: "ZMW"
            val online = js("navigator.onLine") as Boolean
            if (!online) {
                OfflineQueue.enqueue(file.name, file.type, file.size.toInt(), b64, sha, scopeStr, curStr).then<Unit> {
                    offlineQueueCount++
                    statusBanner = "Offline — queued ${file.name} locally."
                    uploadFilesSequentially(queue, idx + 1, total)
                }
            } else {
                val payload = json(
                    "documentType" to "receipt",
                    "scope" to scopeStr,
                    "status" to "ready_for_ai",
                    "currency" to curStr,
                    "category" to "Uncategorized",
                    "asset" to json(
                        "filename" to file.name,
                        "mimeType" to file.type,
                        "originalBytes" to file.size,
                        "compressedBytes" to file.size,
                        "filter" to "original",
                        "sha256" to sha
                    )
                )
                apiCall("POST", "/api/method/fi.api.upload_receipt", json("payload" to payload, "image_base64" to b64, "device" to "Fi Web"))
                    .then<Unit> { _: dynamic -> uploadFilesSequentially(queue, idx + 1, total) }
                    .catch { _: Throwable ->
                        OfflineQueue.enqueue(file.name, file.type, file.size.toInt(), b64, sha, scopeStr, curStr).then<Unit> {
                            offlineQueueCount++
                            statusBanner = "Connection lost — queued ${file.name} offline."
                            uploadFilesSequentially(queue, idx + 1, total)
                        }
                    }
            }
        }
        Unit
    }
    reader.readAsDataURL(file)
}

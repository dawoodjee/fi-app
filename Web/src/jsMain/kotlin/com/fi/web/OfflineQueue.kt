package com.fi.web

import kotlin.js.Promise
import kotlin.js.json

/**
 * Lightweight IndexedDB-backed upload queue for offline-first `/manage` usage.
 * Saves failed/offline receipt uploads locally and flushes them automatically once back online.
 */
object OfflineQueue {
    private const val DB_NAME = "fi_offline_v1"
    private const val STORE_NAME = "uploads"

    private fun openDb(): Promise<dynamic> = Promise { resolve, reject ->
        val idb: dynamic = js("window.indexedDB")
        if (idb == null) {
            reject(IllegalStateException("IndexedDB unavailable"))
            return@Promise
        }
        val req = idb.open(DB_NAME, 1)
        req.onupgradeneeded = {
            val db: dynamic = req.result
            if (!db.objectStoreNames.contains(STORE_NAME)) {
                db.createObjectStore(STORE_NAME, json("keyPath" to "id"))
            }
        }
        req.onsuccess = { resolve(req.result) }
        req.onerror = { reject(IllegalStateException("Failed to open IndexedDB")) }
    }

    fun enqueue(filename: String, mimeType: String, sizeBytes: Int, base64: String, sha256: String, scope: String, currency: String): Promise<Unit> =
        openDb().then<Unit> { db: dynamic ->
            val p = Promise<Unit> { resolve, reject ->
                val tx = db.transaction(STORE_NAME, "readwrite")
                val store = tx.objectStore(STORE_NAME)
                val id = "${js("Date.now()")}_${(js("Math.random()") as Double).toString().substring(2, 8)}"
                val rec = json(
                    "id" to id,
                    "filename" to filename,
                    "mimeType" to mimeType,
                    "sizeBytes" to sizeBytes,
                    "base64" to base64,
                    "sha256" to sha256,
                    "scope" to scope,
                    "currency" to currency
                )
                val req = store.put(rec)
                req.onsuccess = { resolve(Unit) }
                req.onerror = { reject(IllegalStateException("Queue write failed")) }
            }
            p.asDynamic()
        }

    fun listAll(): Promise<Array<dynamic>> =
        openDb().then<Array<dynamic>> { db: dynamic ->
            val p = Promise<Array<dynamic>> { resolve, reject ->
                val tx = db.transaction(STORE_NAME, "readonly")
                val store = tx.objectStore(STORE_NAME)
                val req = store.getAll()
                req.onsuccess = {
                    val res = req.result as? Array<dynamic> ?: emptyArray()
                    resolve(res)
                }
                req.onerror = { reject(IllegalStateException("Queue read failed")) }
            }
            p.asDynamic()
        }.catch { _: Throwable -> emptyArray() }

    fun remove(id: String): Promise<Unit> =
        openDb().then<Unit> { db: dynamic ->
            val p = Promise<Unit> { resolve, reject ->
                val tx = db.transaction(STORE_NAME, "readwrite")
                val store = tx.objectStore(STORE_NAME)
                val req = store.delete(id)
                req.onsuccess = { resolve(Unit) }
                req.onerror = { reject(IllegalStateException("Queue delete failed")) }
            }
            p.asDynamic()
        }.catch { _: Throwable -> Unit }
}

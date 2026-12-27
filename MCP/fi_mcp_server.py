#!/usr/bin/env python3
"""Fi Desktop MCP Server (stdio, JSON-RPC 2.0).

Zero external dependencies (Python 3.10+ stdlib only) so it runs reliably out of the box
in Claude Desktop, Cursor, Antigravity, Zed, Windsurf, and ChatGPT Desktop.

Connects to a Frappe v16 site running the `fi` app (default: https://fi.bantoo.app) so your
desktop AI chat subscription can:
  1. List pending (`ready_for_ai`) receipts captured on iOS, iPadOS, or Android
  2. Pull each receipt's compressed JPEG directly as a multimodal MCP `image` content block
  3. Save structured extractions (merchant, date, tax, total, category, line items) back to Frappe
  4. Upload local desktop receipt images, generate spend reports, and export CSVs

Authentication (checked in order):
  1. `FI_API_TOKEN` ("<api_key>:<api_secret>") or `FI_API_KEY` + `FI_API_SECRET`
  2. `FI_USERNAME` + `FI_PASSWORD` (exchanged via `fi.api.login`)
  3. `~/.config/fi/config.json` (`{"site_url": "...", "api_key": "...", "api_secret": "..."}`)
"""

from __future__ import annotations

import base64
import csv
import io
import json
import mimetypes
import os
import ssl
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid
import calendar
from collections import defaultdict
from datetime import datetime, timedelta
from pathlib import Path
from typing import Any

SERVER_NAME = "fi-receipts"
SERVER_VERSION = "0.6.0"
SUPPORTED_PROTOCOLS = ("2025-03-26", "2024-11-05")
DEFAULT_SITE_URL = "https://fi.bantoo.app"
CONFIG_PATH = Path.home() / ".config" / "fi" / "config.json"

CATEGORIES = [
    "Meals & Supplies",
    "Transport & Travel",
    "Software & Tools",
    "Office & Equipment",
    "Groceries",
    "Utilities & Internet",
    "Professional Services",
    "Health",
    "Uncategorized",
]


def _log(msg: str) -> None:
    sys.stderr.write(f"[fi-mcp] {msg}\n")
    sys.stderr.flush()


class FrappeBackendError(RuntimeError):
    pass


class FiFrappeClient:
    """Lightweight Frappe v16 client speaking to `fi.api.*`."""

    def __init__(
        self,
        site_url: str | None = None,
        api_token: str | None = None,
        username: str | None = None,
        password: str | None = None,
    ) -> None:
        file_cfg = self._load_config_file()
        raw_url = (
            site_url
            or os.environ.get("FI_SITE_URL")
            or file_cfg.get("site_url")
            or file_cfg.get("siteURL")
            or DEFAULT_SITE_URL
        )
        self.site_url = self._normalize_url(raw_url)

        env_token = api_token or os.environ.get("FI_API_TOKEN")
        env_key = os.environ.get("FI_API_KEY")
        env_secret = os.environ.get("FI_API_SECRET")
        if not env_token and env_key and env_secret:
            env_token = f"{env_key}:{env_secret}"

        env_user = username or os.environ.get("FI_USERNAME")
        env_pass = password or os.environ.get("FI_PASSWORD")

        if not env_token and not (env_user and env_pass):
            fk = file_cfg.get("api_key") or file_cfg.get("apiKey")
            fs = file_cfg.get("api_secret") or file_cfg.get("apiSecret")
            if fk and fs:
                env_token = f"{fk}:{fs}"

        self._token: str | None = env_token
        self._username = env_user or file_cfg.get("username")
        self._password = env_pass or file_cfg.get("password")

    @staticmethod
    def _load_config_file() -> dict[str, Any]:
        custom = os.environ.get("FI_CONFIG_PATH")
        path = Path(custom).expanduser() if custom else CONFIG_PATH
        if not path.is_file():
            return {}
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
            return data if isinstance(data, dict) else {}
        except Exception as exc:
            _log(f"Warning: could not parse {path}: {exc}")
            return {}

    @staticmethod
    def _normalize_url(url: str) -> str:
        u = url.strip()
        if not u:
            return DEFAULT_SITE_URL
        if not u.startswith(("http://", "https://")):
            u = f"https://{u}"
        return u.rstrip("/")

    @property
    def is_authenticated(self) -> bool:
        return bool(self._token or (self._username and self._password))

    def _ensure_token(self) -> str:
        if self._token:
            return self._token
        if self._username and self._password:
            res = self._request(
                "POST",
                "/api/method/fi.api.login",
                body={"usr": self._username, "pwd": self._password, "device": "Fi Desktop MCP"},
                require_auth=False,
            )
            msg = res.get("message") or {}
            key = msg.get("api_key")
            secret = msg.get("api_secret")
            if not key or not secret:
                raise FrappeBackendError("Login succeeded without returning API credentials.")
            self._token = f"{key}:{secret}"
            return self._token
        raise FrappeBackendError(
            "No Frappe credentials configured. Set FI_API_TOKEN='<key>:<secret>' "
            "(or FI_USERNAME & FI_PASSWORD), or export credentials from Fi Desktop Settings "
            f"to {CONFIG_PATH}."
        )

    def _request(
        self,
        method: str,
        path: str,
        params: dict[str, Any] | None = None,
        body: dict[str, Any] | None = None,
        require_auth: bool = True,
    ) -> dict[str, Any]:
        url = f"{self.site_url}{path}"
        if params:
            clean = {k: v for k, v in params.items() if v is not None}
            if clean:
                url = f"{url}?{urllib.parse.urlencode(clean)}"

        headers = {
            "Accept": "application/json",
            "User-Agent": f"{SERVER_NAME}/{SERVER_VERSION}",
        }
        if require_auth:
            headers["Authorization"] = f"token {self._ensure_token()}"

        payload_bytes: bytes | None = None
        if body is not None:
            headers["Content-Type"] = "application/json; charset=utf-8"
            payload_bytes = json.dumps(body).encode("utf-8")

        req = urllib.request.Request(url, data=payload_bytes, headers=headers, method=method)
        ctx = ssl.create_default_context()
        try:
            with urllib.request.urlopen(req, timeout=30, context=ctx) as resp:
                raw = resp.read().decode("utf-8")
                return json.loads(raw) if raw else {}
        except urllib.error.HTTPError as err:
            raw_err = err.read().decode("utf-8", errors="replace")
            detail = self._extract_frappe_error(raw_err) or f"HTTP {err.code}: {err.reason}"
            raise FrappeBackendError(detail) from err
        except urllib.error.URLError as err:
            raise FrappeBackendError(f"Could not reach {self.site_url}: {err.reason}") from err

    @staticmethod
    def _extract_frappe_error(raw: str) -> str | None:
        try:
            obj = json.loads(raw)
        except Exception:
            return raw.strip()[:300] or None
        if not isinstance(obj, dict):
            return None
        server_msgs = obj.get("_server_messages")
        if isinstance(server_msgs, str):
            try:
                arr = json.loads(server_msgs)
                if arr and isinstance(arr, list):
                    inner = json.loads(arr[0])
                    if isinstance(inner, dict) and inner.get("message"):
                        return str(inner["message"])
            except Exception:
                pass
        for key in ("message", "exception", "exc_type"):
            if obj.get(key):
                return str(obj[key])
        return None

    def ping(self) -> dict[str, Any]:
        return (self._request("GET", "/api/method/fi.api.ping", require_auth=False).get("message") or {})

    def me(self) -> dict[str, Any]:
        return (self._request("GET", "/api/method/fi.api.me", require_auth=True).get("message") or {})

    def list_receipts(self, status: str | None = None, limit: int = 100) -> list[dict[str, Any]]:
        params: dict[str, Any] = {"limit": max(1, min(int(limit), 500))}
        if status and status != "all":
            params["status"] = status
        res = self._request("GET", "/api/method/fi.api.list_receipts", params=params)
        msg = res.get("message")
        return msg if isinstance(msg, list) else []

    def get_receipt(
        self,
        name: str | None = None,
        client_id: str | None = None,
        include_image: bool = True,
    ) -> dict[str, Any]:
        params: dict[str, Any] = {"include_image": 1 if include_image else 0}
        if name:
            params["name"] = name
        if client_id:
            params["client_id"] = client_id
        res = self._request("GET", "/api/method/fi.api.get_receipt", params=params)
        msg = res.get("message")
        if not isinstance(msg, dict):
            raise FrappeBackendError("Receipt not found.")
        return msg

    def update_extraction(
        self,
        data: dict[str, Any],
        name: str | None = None,
        client_id: str | None = None,
    ) -> dict[str, Any]:
        body: dict[str, Any] = {"data": data}
        if name:
            body["name"] = name
        if client_id:
            body["client_id"] = client_id
        res = self._request("POST", "/api/method/fi.api.update_extraction", body=body)
        return res.get("message") or {}

    def price_comparison(
        self,
        query: str | None = None,
        currency: str | None = None,
        limit: int = 100,
    ) -> list[dict[str, Any]]:
        params: dict[str, Any] = {"limit": max(1, min(int(limit), 300))}
        if query:
            params["query"] = query
        if currency and currency.upper() != "ALL":
            params["currency"] = currency.upper()
        res = self._request("GET", "/api/method/fi.api.price_comparison", params=params)
        msg = res.get("message")
        return msg if isinstance(msg, list) else []

    def record_correction(
        self,
        raw_merchant: str = "",
        corrected_merchant: str = "",
        category: str = "",
        scope: str = "",
        currency: str = "",
        ocr_snippet: str = "",
        receipt_id: str = "",
    ) -> dict[str, Any]:
        body = {
            "raw_merchant": raw_merchant,
            "corrected_merchant": corrected_merchant,
            "category": category,
            "scope": scope,
            "currency": currency,
            "ocr_snippet": ocr_snippet,
            "receipt_id": receipt_id,
        }
        res = self._request("POST", "/api/method/fi.api.record_correction", body=body)
        return res.get("message") or {}

    def promote_receipt(
        self,
        name: str | None = None,
        client_id: str | None = None,
        target_doctype: str = "Purchase Invoice",
        company: str | None = None,
        employee: str | None = None,
    ) -> dict[str, Any]:
        body: dict[str, Any] = {"target_doctype": target_doctype}
        if name:
            body["name"] = name
        if client_id:
            body["client_id"] = client_id
        if company:
            body["company"] = company
        if employee:
            body["employee"] = employee
        res = self._request("POST", "/api/method/fi.api.promote_receipt", body=body)
        return res.get("message") or {}

    def export_accounting_bundle(
        self,
        target_doctype: str = "Purchase Invoice",
        scope: str = "business",
        currency: str | None = None,
        from_date: str | None = None,
        to_date: str | None = None,
    ) -> dict[str, Any]:
        params: dict[str, Any] = {"target_doctype": target_doctype, "scope": scope}
        if currency:
            params["currency"] = currency
        if from_date:
            params["from_date"] = from_date
        if to_date:
            params["to_date"] = to_date
        res = self._request("GET", "/api/method/fi.api.export_accounting_bundle", params=params)
        return res.get("message") or {}

    def set_approval_status(self, remote_names: list[str], approval_status: str = "approved") -> dict[str, Any]:
        body = {"names_json": json.dumps(remote_names), "approval_status": approval_status}
        res = self._request("POST", "/api/method/fi.api.set_approval_status", body=body)
        return res.get("message") or {}

    def reimbursement_summary(
        self,
        from_date: str | None = None,
        to_date: str | None = None,
        currency: str | None = None,
        approval_status: str | None = None,
    ) -> dict[str, Any]:
        params: dict[str, Any] = {}
        if from_date:
            params["from_date"] = from_date
        if to_date:
            params["to_date"] = to_date
        if currency:
            params["currency"] = currency
        if approval_status:
            params["approval_status"] = approval_status
        res = self._request("GET", "/api/method/fi.api.reimbursement_summary", params=params)
        return res.get("message") or {}

    def upload_local_file(
        self,
        file_path: Path,
        scope: str = "business",
        document_type: str = "receipt",
        notes: str = "",
    ) -> tuple[dict[str, Any], str, str]:
        if not file_path.is_file():
            raise FrappeBackendError(f"File does not exist: {file_path}")
        raw_bytes = file_path.read_bytes()
        mime_type, _ = mimetypes.guess_type(file_path.name)
        mime_type = mime_type or "image/jpeg"
        b64 = base64.b64encode(raw_bytes).decode("ascii")
        now_iso = datetime.utcnow().strftime("%Y-%m-%dT%H:%M:%SZ")
        payload = {
            "id": str(uuid.uuid4()).upper(),
            "documentType": document_type,
            "scope": scope,
            "status": "ready_for_ai",
            "merchant": "",
            "transactionDate": now_iso,
            "currency": "USD",
            "category": "Uncategorized",
            "paymentMethod": "",
            "notes": notes,
            "lineItems": [],
            "asset": {
                "filename": file_path.name,
                "mimeType": mime_type,
                "originalBytes": len(raw_bytes),
                "compressedBytes": len(raw_bytes),
                "width": 0,
                "height": 0,
                "filter": "original",
                "sha256": "",
            },
            "createdAt": now_iso,
        }
        res = self._request(
            "POST",
            "/api/method/fi.api.upload_receipt",
            body={"payload": payload, "image_base64": b64, "device": "Fi Desktop MCP"},
        )
        return (res.get("message") or {}, b64, mime_type)


# ---------------------------------------------------------------------------
# Tool Definitions
# ---------------------------------------------------------------------------

TOOLS: list[dict[str, Any]] = [
    {
        "name": "fi_status",
        "description": (
            "Check connectivity and authentication with the Fi Frappe backend "
            "(default https://fi.bantoo.app) and return queue counts."
        ),
        "inputSchema": {"type": "object", "properties": {}, "additionalProperties": False},
    },
    {
        "name": "fi_list_receipts",
        "description": (
            "List captured receipts and invoices from Fi. Filter by status='ready_for_ai' "
            "to find items waiting for AI OCR/extraction."
        ),
        "inputSchema": {
            "type": "object",
            "properties": {
                "status": {
                    "type": "string",
                    "enum": ["all", "ready_for_ai", "extracted", "synced", "captured"],
                    "description": "Filter by processing lifecycle status (default: 'all').",
                },
                "scope": {
                    "type": "string",
                    "enum": ["all", "business", "personal"],
                    "description": "Optional scope filter.",
                },
                "limit": {
                    "type": "integer",
                    "minimum": 1,
                    "maximum": 200,
                    "description": "Max records to return (default 50).",
                },
            },
            "additionalProperties": False,
        },
    },
    {
        "name": "fi_get_receipt_for_extraction",
        "description": (
            "Fetch a single Fi Receipt by remote name (e.g. 'FI-RCPT-2026-00001') or client_id UUID, "
            "returning its metadata AND the compressed receipt image as a multimodal image block "
            "so you can visually read all fields and line items."
        ),
        "inputSchema": {
            "type": "object",
            "properties": {
                "name": {
                    "type": "string",
                    "description": "Frappe document name, e.g. 'FI-RCPT-2026-00001'.",
                },
                "client_id": {
                    "type": "string",
                    "description": "Client UUID if Frappe document name is not provided.",
                },
                "include_image": {
                    "type": "boolean",
                    "description": "Include compressed receipt image block (default true).",
                },
            },
            "additionalProperties": False,
        },
    },
    {
        "name": "fi_save_extraction",
        "description": (
            "Save structured data extracted from a receipt/invoice back to Fi on Frappe and "
            "mark its status as 'extracted'."
        ),
        "inputSchema": {
            "type": "object",
            "properties": {
                "name": {"type": "string", "description": "Frappe Fi Receipt name (e.g. FI-RCPT-2026-00001)."},
                "client_id": {"type": "string", "description": "Client UUID (alternative to name)."},
                "merchant": {"type": "string", "description": "Merchant or vendor name."},
                "transactionDate": {"type": "string", "description": "Transaction date in YYYY-MM-DD format."},
                "currency": {"type": "string", "description": "ISO 4217 currency code (e.g. USD, ZMW, EUR, GBP)."},
                "subtotal": {"type": "number", "description": "Pre-tax subtotal."},
                "taxAmount": {"type": "number", "description": "Tax / VAT amount."},
                "total": {"type": "number", "description": "Final total amount paid."},
                "category": {
                    "type": "string",
                    "description": f"Category (suggested: {', '.join(CATEGORIES)}).",
                },
                "scope": {"type": "string", "enum": ["business", "personal"]},
                "documentType": {"type": "string", "enum": ["receipt", "invoice"]},
                "paymentMethod": {"type": "string", "description": "Card, Cash, Bank Transfer, Apple Pay, etc."},
                "notes": {"type": "string"},
                "lineItems": {
                    "type": "array",
                    "items": {
                        "type": "object",
                        "properties": {
                            "description": {"type": "string"},
                            "quantity": {"type": "number"},
                            "unitPrice": {"type": "number"},
                            "amount": {"type": "number"},
                        },
                        "required": ["description", "amount"],
                    },
                },
            },
            "required": ["merchant", "total"],
            "additionalProperties": False,
        },
    },
    {
        "name": "fi_upload_local_receipt",
        "description": (
            "Upload a local receipt image file from the desktop into Fi on Frappe and return "
            "the image block immediately for AI extraction."
        ),
        "inputSchema": {
            "type": "object",
            "properties": {
                "file_path": {"type": "string", "description": "Absolute or ~ path to a local receipt image."},
                "scope": {"type": "string", "enum": ["business", "personal"]},
                "documentType": {"type": "string", "enum": ["receipt", "invoice"]},
                "notes": {"type": "string"},
            },
            "required": ["file_path"],
            "additionalProperties": False,
        },
    },
    {
        "name": "fi_spending_report",
        "description": (
            "Generate a structured multi-currency spending & tax report across Fi receipts, "
            "broken down separately per currency by Business vs. Personal scope, category, and top merchants."
        ),
        "inputSchema": {
            "type": "object",
            "properties": {
                "scope": {"type": "string", "enum": ["all", "business", "personal"]},
                "currency": {"type": "string", "description": "Optional ISO 4217 currency filter (e.g. USD, ZMW)."},
                "from_date": {"type": "string", "description": "Optional start date YYYY-MM-DD (inclusive)."},
                "to_date": {"type": "string", "description": "Optional end date YYYY-MM-DD (inclusive)."},
            },
            "additionalProperties": False,
        },
    },
    {
        "name": "fi_export_csv",
        "description": "Export Fi receipts as CSV text (and optionally save to a local desktop path).",
        "inputSchema": {
            "type": "object",
            "properties": {
                "scope": {"type": "string", "enum": ["all", "business", "personal"]},
                "currency": {"type": "string", "description": "Optional ISO 4217 currency filter (e.g. USD, ZMW)."},
                "from_date": {"type": "string", "description": "Optional start date YYYY-MM-DD (inclusive)."},
                "to_date": {"type": "string", "description": "Optional end date YYYY-MM-DD (inclusive)."},
                "output_path": {"type": "string", "description": "Optional file path to save the CSV on disk."},
            },
            "additionalProperties": False,
        },
    },
    {
        "name": "fi_price_comparison",
        "description": (
            "Compare item unit prices across scanned receipts and invoices to find the lowest-cost vendor, "
            "latest price, and average price."
        ),
        "inputSchema": {
            "type": "object",
            "properties": {
                "query": {"type": "string", "description": "Optional item or merchant search term."},
                "currency": {"type": "string", "description": "Optional ISO 4217 currency filter (e.g. ZMW, USD)."},
                "limit": {"type": "integer", "minimum": 1, "maximum": 300},
            },
            "additionalProperties": False,
        },
    },
    {
        "name": "fi_promote_receipt",
        "description": (
            "Promote a verified Fi Receipt into an ERPNext Purchase Invoice or Expense Claim "
            "(or return an ERPNext Data Import-ready CSV bundle when ERPNext/HRMS is not installed)."
        ),
        "inputSchema": {
            "type": "object",
            "properties": {
                "name": {"type": "string", "description": "Frappe Fi Receipt name."},
                "client_id": {"type": "string", "description": "Client UUID alternative to name."},
                "target_doctype": {"type": "string", "enum": ["Purchase Invoice", "Expense Claim"]},
                "company": {"type": "string"},
                "employee": {"type": "string"},
            },
            "additionalProperties": False,
        },
    },
    {
        "name": "fi_export_accounting_bundle",
        "description": "Export Fi Receipts as an ERPNext Data Import-ready CSV bundle for Purchase Invoice or Expense Claim.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "target_doctype": {"type": "string", "enum": ["Purchase Invoice", "Expense Claim"]},
                "scope": {"type": "string", "enum": ["all", "business", "personal"]},
                "currency": {"type": "string"},
                "from_date": {"type": "string"},
                "to_date": {"type": "string"},
            },
            "additionalProperties": False,
        },
    },
    {
        "name": "fi_set_approval_status",
        "description": "Approve, reimburse, reject, or reset one or more Fi Receipts (Admin / Accounts Manager only).",
        "inputSchema": {
            "type": "object",
            "properties": {
                "names": {"type": "array", "items": {"type": "string"}, "description": "List of Fi Receipt names."},
                "approval_status": {"type": "string", "enum": ["pending_review", "approved", "reimbursed", "rejected"]},
            },
            "required": ["names", "approval_status"],
            "additionalProperties": False,
        },
    },
    {
        "name": "fi_reimbursement_summary",
        "description": "Generate per-user Pending / Approved / Reimbursed totals and spending cap status with CSV export.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "from_date": {"type": "string"},
                "to_date": {"type": "string"},
                "currency": {"type": "string"},
                "approval_status": {"type": "string", "enum": ["all", "pending_review", "approved", "reimbursed", "rejected"]},
            },
            "additionalProperties": False,
        },
    },
]

PROMPTS: list[dict[str, Any]] = [
    {
        "name": "process-pending-receipts",
        "description": "Inspect every 'ready_for_ai' receipt image in Fi, extract structured line items, and save back to Frappe.",
        "arguments": [],
    },
    {
        "name": "expense-report",
        "description": "Summarize extracted Business and Personal expenses with category totals and tax breakdown.",
        "arguments": [
            {"name": "scope", "description": "all, business, or personal", "required": False},
        ],
    },
]


# ---------------------------------------------------------------------------
# MCP Request Handlers
# ---------------------------------------------------------------------------


class FiMCPServer:
    def __init__(self, client: FiFrappeClient | None = None) -> None:
        self.client = client or FiFrappeClient()

    def handle_message(self, msg: dict[str, Any]) -> dict[str, Any] | None:
        method = msg.get("method")
        msg_id = msg.get("id")
        params = msg.get("params") or {}

        # Notifications have no `id` and must not emit a response.
        if msg_id is None:
            return None

        try:
            result = self._dispatch(method, params)
            return {"jsonrpc": "2.0", "id": msg_id, "result": result}
        except Exception as exc:
            return {
                "jsonrpc": "2.0",
                "id": msg_id,
                "error": {"code": -32603, "message": str(exc)},
            }

    def _dispatch(self, method: str | None, params: dict[str, Any]) -> dict[str, Any]:
        if method == "initialize":
            requested = str(params.get("protocolVersion") or "")
            version = requested if requested in SUPPORTED_PROTOCOLS else SUPPORTED_PROTOCOLS[0]
            return {
                "protocolVersion": version,
                "capabilities": {
                    "tools": {"listChanged": False},
                    "prompts": {"listChanged": False},
                    "resources": {"listChanged": False},
                },
                "serverInfo": {"name": SERVER_NAME, "version": SERVER_VERSION},
            }
        if method == "ping":
            return {}
        if method == "tools/list":
            return {"tools": TOOLS}
        if method == "tools/call":
            return self._call_tool(str(params.get("name") or ""), params.get("arguments") or {})
        if method == "prompts/list":
            return {"prompts": PROMPTS}
        if method == "prompts/get":
            return self._get_prompt(str(params.get("name") or ""), params.get("arguments") or {})
        if method == "resources/list":
            return {"resources": []}
        if method == "resources/templates/list":
            return {"resourceTemplates": []}
        raise ValueError(f"Unsupported MCP method: {method}")

    def _call_tool(self, name: str, args: dict[str, Any]) -> dict[str, Any]:
        try:
            if name == "fi_status":
                return self._tool_status()
            if name == "fi_list_receipts":
                return self._tool_list_receipts(args)
            if name == "fi_get_receipt_for_extraction":
                return self._tool_get_receipt(args)
            if name == "fi_save_extraction":
                return self._tool_save_extraction(args)
            if name == "fi_upload_local_receipt":
                return self._tool_upload_local(args)
            if name == "fi_spending_report":
                return self._tool_spending_report(args)
            if name == "fi_export_csv":
                return self._tool_export_csv(args)
            if name == "fi_price_comparison":
                return self._tool_price_comparison(args)
            if name == "fi_promote_receipt":
                return self._tool_promote_receipt(args)
            if name == "fi_export_accounting_bundle":
                return self._tool_export_accounting_bundle(args)
            if name == "fi_set_approval_status":
                return self._tool_set_approval_status(args)
            if name == "fi_reimbursement_summary":
                return self._tool_reimbursement_summary(args)
            return self._error_content(f"Unknown tool: {name}")
        except FrappeBackendError as err:
            return self._error_content(str(err))

    @staticmethod
    def _text_content(obj: Any) -> dict[str, Any]:
        text = obj if isinstance(obj, str) else json.dumps(obj, indent=2)
        return {"content": [{"type": "text", "text": text}], "isError": False}

    @staticmethod
    def _error_content(message: str) -> dict[str, Any]:
        return {"content": [{"type": "text", "text": f"Error: {message}"}], "isError": True}

    def _tool_status(self) -> dict[str, Any]:
        ping_info = self.client.ping()
        result: dict[str, Any] = {
            "site_url": self.client.site_url,
            "ping": ping_info,
            "authenticated": False,
        }
        if self.client.is_authenticated:
            me = self.client.me()
            receipts = self.client.list_receipts(limit=200)
            by_status: dict[str, int] = defaultdict(int)
            for r in receipts:
                by_status[str(r.get("status") or "unknown")] += 1
            result["authenticated"] = True
            result["user"] = me
            result["counts_by_status"] = dict(by_status)
        else:
            result["setup_hint"] = (
                f"Set FI_API_TOKEN or save credentials via Fi Desktop Settings ({CONFIG_PATH})."
            )
        return self._text_content(result)

    def _tool_list_receipts(self, args: dict[str, Any]) -> dict[str, Any]:
        status = args.get("status")
        scope = args.get("scope")
        limit = int(args.get("limit") or 50)
        items = self.client.list_receipts(status=status, limit=limit)
        if scope and scope != "all":
            items = [r for r in items if r.get("scope") == scope]

        compact = [
            {
                "remoteName": (r.get("frappeSync") or {}).get("remoteName"),
                "clientId": r.get("id"),
                "status": r.get("status"),
                "scope": r.get("scope"),
                "documentType": r.get("documentType"),
                "merchant": r.get("merchant") or "(Pending AI)",
                "transactionDate": str(r.get("transactionDate") or "")[:10],
                "currency": r.get("currency"),
                "total": r.get("total"),
                "category": r.get("category"),
                "owner": r.get("ownerFullName") or r.get("owner") or "",
                "hasImage": bool(r.get("imageUrl")),
                "compressedBytes": (r.get("asset") or {}).get("compressedBytes"),
            }
            for r in items
        ]
        return self._text_content({"count": len(compact), "receipts": compact})

    def _tool_get_receipt(self, args: dict[str, Any]) -> dict[str, Any]:
        name = args.get("name")
        client_id = args.get("client_id")
        if not name and not client_id:
            return self._error_content("Provide either 'name' (e.g. FI-RCPT-2026-00001) or 'client_id'.")
        include_image = bool(args.get("include_image", True))
        rec = self.client.get_receipt(name=name, client_id=client_id, include_image=include_image)
        image_b64 = rec.pop("imageBase64", None)
        mime_type = ((rec.get("asset") or {}).get("mimeType")) or "image/jpeg"

        categories = list(CATEGORIES)
        learned_rules: list[dict[str, Any]] = []
        try:
            profile = self.client.me()
            if isinstance(profile.get("categories"), list) and profile["categories"]:
                categories = [str(c) for c in profile["categories"] if c]
            if isinstance(profile.get("vendor_rules"), list):
                learned_rules = [r for r in profile["vendor_rules"] if isinstance(r, dict)][:20]
        except Exception:
            pass

        guide: dict[str, Any] = {
            "receipt": rec,
            "workspace_categories": categories,
            "extraction_instructions": (
                "Inspect the attached receipt image carefully. Extract merchant, transactionDate (YYYY-MM-DD), "
                "currency, subtotal, taxAmount, total, paymentMethod, category "
                f"(one of: {', '.join(categories)}), and every line item (description, quantity, unitPrice, amount). "
                "Apply any matching learned_user_preferences, cross-check against on_device_ocr_transcript if present, "
                "and call `fi_save_extraction` to persist the structured record."
            ),
        }
        if learned_rules:
            guide["learned_user_preferences"] = learned_rules
        if rec.get("isHandwritten") or ((rec.get("asset") or {}).get("filter") == "enhanced"):
            guide["handwritten_notice"] = (
                "This scan may contain handwritten text or faint pen/pencil ink. Read digits, decimals, "
                "and totals carefully, verify arithmetic (sum of line items + tax == total), and include "
                "any ambiguous fields in notes or uncertainFields."
            )
        if rec.get("ocrText"):
            guide["on_device_ocr_transcript"] = rec["ocrText"]
        content: list[dict[str, Any]] = [{"type": "text", "text": json.dumps(guide, indent=2)}]
        if image_b64:
            content.append({"type": "image", "data": image_b64, "mimeType": mime_type})
        return {"content": content, "isError": False}

    def _tool_save_extraction(self, args: dict[str, Any]) -> dict[str, Any]:
        name = args.get("name")
        client_id = args.get("client_id")
        if not name and not client_id:
            return self._error_content("Provide either 'name' or 'client_id' to update.")
        payload = {k: v for k, v in args.items() if k not in ("name", "client_id")}
        payload["status"] = "extracted"
        updated = self.client.update_extraction(data=payload, name=name, client_id=client_id)
        return self._text_content({"saved": True, "receipt": updated})

    def _tool_upload_local(self, args: dict[str, Any]) -> dict[str, Any]:
        path = Path(str(args["file_path"])).expanduser().resolve()
        rec, b64, mime = self.client.upload_local_file(
            file_path=path,
            scope=str(args.get("scope") or "business"),
            document_type=str(args.get("documentType") or "receipt"),
            notes=str(args.get("notes") or ""),
        )
        remote_name = (rec.get("frappeSync") or {}).get("remoteName")
        content: list[dict[str, Any]] = [
            {
                "type": "text",
                "text": json.dumps(
                    {
                        "uploaded": True,
                        "remoteName": remote_name,
                        "receipt": rec,
                        "next_step": f"Extract fields from the attached image and call fi_save_extraction(name='{remote_name}', ...).",
                    },
                    indent=2,
                ),
            },
            {"type": "image", "data": b64, "mimeType": mime},
        ]
        return {"content": content, "isError": False}

    def _filter_for_report(self, args: dict[str, Any]) -> list[dict[str, Any]]:
        scope = args.get("scope")
        currency = str(args.get("currency") or "").strip().upper()
        from_d = str(args.get("from_date") or "").strip()
        to_d = str(args.get("to_date") or "").strip()
        items = self.client.list_receipts(limit=500)
        out = []
        for r in items:
            if scope and scope != "all" and r.get("scope") != scope:
                continue
            cur = str(r.get("currency") or "USD").strip().upper()
            if currency and currency != "ALL" and cur != currency:
                continue
            d = str(r.get("transactionDate") or "")[:10]
            if from_d and d and d < from_d:
                continue
            if to_d and d and d > to_d:
                continue
            out.append(r)
        return out

    def _tool_spending_report(self, args: dict[str, Any]) -> dict[str, Any]:
        items = self._filter_for_report(args)
        by_currency: dict[str, float] = defaultdict(float)
        by_tax: dict[str, float] = defaultdict(float)
        grouped: dict[str, list[dict[str, Any]]] = defaultdict(list)
        pending_ai = 0

        for r in items:
            if r.get("status") in ("ready_for_ai", "captured") or r.get("total") is None:
                pending_ai += 1
            cur = str(r.get("currency") or "USD").strip().upper() or "USD"
            grouped[cur].append(r)
            total = float(r.get("total") or 0.0)
            tax = float(r.get("taxAmount") or 0.0)
            by_currency[cur] = round(by_currency[cur] + total, 2)
            by_tax[cur] = round(by_tax[cur] + tax, 2)

        currencies_detail: dict[str, dict[str, Any]] = {}
        for cur, group_items in grouped.items():
            c_scope: dict[str, float] = defaultdict(float)
            c_cat: dict[str, float] = defaultdict(float)
            c_merch: dict[str, float] = defaultdict(float)
            c_extracted = 0
            for r in group_items:
                if r.get("total") is None:
                    continue
                c_extracted += 1
                total = float(r.get("total") or 0.0)
                sc = str(r.get("scope") or "business")
                c_scope[sc] = round(c_scope[sc] + total, 2)
                cat = str(r.get("category") or "Uncategorized")
                c_cat[cat] = round(c_cat[cat] + total, 2)
                merch = str(r.get("merchant") or "").strip() or "(Pending AI)"
                c_merch[merch] = round(c_merch[merch] + total, 2)
            currencies_detail[cur] = {
                "receipt_count": len(group_items),
                "extracted_count": c_extracted,
                "total": by_currency[cur],
                "tax": by_tax[cur],
                "totals_by_scope": dict(c_scope),
                "totals_by_category": dict(sorted(c_cat.items(), key=lambda kv: kv[1], reverse=True)),
                "top_merchants": dict(sorted(c_merch.items(), key=lambda kv: kv[1], reverse=True)[:10]),
            }

        ordered_currencies = sorted(
            currencies_detail.keys(),
            key=lambda c: (-currencies_detail[c]["extracted_count"], -currencies_detail[c]["total"], c),
        )
        ordered_detail = {c: currencies_detail[c] for c in ordered_currencies}
        requested_cur = str(args.get("currency") or "").strip().upper()
        primary_cur = (
            requested_cur
            if requested_cur in ordered_detail
            else (ordered_currencies[0] if ordered_currencies else "USD")
        )
        primary_info = ordered_detail.get(
            primary_cur,
            {"totals_by_scope": {}, "totals_by_category": {}, "top_merchants": {}},
        )

        report = {
            "receipt_count": len(items),
            "pending_ai_count": pending_ai,
            "primary_currency": primary_cur,
            "totals_by_currency": {c: by_currency[c] for c in ordered_currencies},
            "tax_by_currency": {c: by_tax[c] for c in ordered_currencies},
            "currencies": ordered_detail,
            "totals_by_scope": primary_info["totals_by_scope"],
            "totals_by_category": primary_info["totals_by_category"],
            "top_merchants": primary_info["top_merchants"],
        }
        try:
            profile = self.client.me()
            budgets = profile.get("budgets")
            if isinstance(budgets, dict) and budgets:
                now = datetime.now()
                days_in_month = calendar.monthrange(now.year, now.month)[1]
                day_of_month = now.day
                budget_status: dict[str, Any] = {}
                pace_warnings: list[dict[str, Any]] = []
                for cur, b_cfg in budgets.items():
                    if not isinstance(b_cfg, dict):
                        continue
                    limit = float(b_cfg.get("monthlyLimit") or 0)
                    spent = float(by_currency.get(cur, 0.0))
                    if limit > 0:
                        projected = round((spent / max(day_of_month, 1)) * days_in_month, 2) if day_of_month >= 3 else 0.0
                        is_pace_warning = bool(day_of_month >= 3 and spent <= limit and projected > limit)
                        budget_status[cur] = {
                            "monthlyLimit": round(limit, 2),
                            "spent": round(spent, 2),
                            "remaining": round(limit - spent, 2),
                            "usagePercent": round((spent / limit) * 100.0, 1),
                            "projectedMonthEnd": projected,
                            "isPaceWarning": is_pace_warning,
                        }
                        if is_pace_warning:
                            pace_warnings.append(
                                {
                                    "currency": cur,
                                    "category": "Monthly Total",
                                    "projectedMonthEnd": projected,
                                    "limit": round(limit, 2),
                                    "message": f"At this pace, {cur} spend hits {projected:,.0f} by month end (limit {limit:,.0f}).",
                                }
                            )
                    cat_limits = b_cfg.get("categoryLimits") or {}
                    cur_cats = (currencies_detail.get(cur) or {}).get("totals_by_category") or {}
                    if isinstance(cat_limits, dict):
                        for cat_name, cat_limit_raw in cat_limits.items():
                            c_limit = float(cat_limit_raw or 0)
                            c_spent = float(cur_cats.get(cat_name, 0.0))
                            if c_limit > 0 and day_of_month >= 3:
                                c_proj = round((c_spent / max(day_of_month, 1)) * days_in_month, 2)
                                if c_spent <= c_limit and c_proj > c_limit:
                                    pace_warnings.append(
                                        {
                                            "currency": cur,
                                            "category": cat_name,
                                            "projectedMonthEnd": c_proj,
                                            "limit": round(c_limit, 2),
                                            "message": f"At this pace, {cat_name} hits {c_proj:,.0f} by month end (limit {c_limit:,.0f}).",
                                        }
                                    )
                if budget_status:
                    report["budgets"] = budget_status
                if pace_warnings:
                    report["budget_pace_warnings"] = pace_warnings
        except Exception:
            pass

        # Detect recurring bills (merchants appearing in >=2 distinct months with totals within +-15%)
        bill_buckets: dict[tuple[str, str], list[tuple[datetime, float, str]]] = defaultdict(list)
        for r in items:
            merch = str(r.get("merchant") or "").strip()
            total_val = float(r.get("total") or 0.0)
            date_str = str(r.get("transactionDate") or "")[:10]
            if not merch or total_val <= 0 or len(date_str) < 10:
                continue
            try:
                dt = datetime.strptime(date_str, "%Y-%m-%d")
            except ValueError:
                continue
            cur = str(r.get("currency") or "USD").strip().upper() or "USD"
            cat = str(r.get("category") or "Uncategorized")
            norm = " ".join(merch.lower().split())
            bill_buckets[(norm, cur)].append((dt, total_val, cat))

        recurring_bills: list[dict[str, Any]] = []
        for (norm, cur), entries in bill_buckets.items():
            months = {(e[0].year, e[0].month) for e in entries}
            if len(months) < 2:
                continue
            amounts = [e[1] for e in entries]
            avg_amt = sum(amounts) / len(amounts)
            if avg_amt <= 0 or any(abs(a - avg_amt) / avg_amt > 0.15 for a in amounts):
                continue
            entries_sorted = sorted(entries, key=lambda e: e[0])
            diffs = [
                max(1, (entries_sorted[i][0] - entries_sorted[i - 1][0]).days)
                for i in range(1, len(entries_sorted))
            ]
            cadence_days = round(sum(diffs) / len(diffs))
            last_dt = entries_sorted[-1][0]
            next_dt = last_dt + timedelta(days=cadence_days)
            display_merch = next(
                (str(r.get("merchant") or "").strip() for r in items if " ".join(str(r.get("merchant") or "").lower().split()) == norm),
                norm.title(),
            )
            recurring_bills.append(
                {
                    "merchant": display_merch,
                    "category": entries_sorted[-1][2],
                    "currency": cur,
                    "averageAmount": round(avg_amt, 2),
                    "occurrences": len(entries_sorted),
                    "lastDate": last_dt.strftime("%Y-%m-%d"),
                    "cadenceDays": cadence_days,
                    "nextExpectedDate": next_dt.strftime("%Y-%m-%d"),
                }
            )
        recurring_bills.sort(key=lambda b: (b["occurrences"], b["averageAmount"]), reverse=True)
        report["recurring_bills"] = recurring_bills
        return self._text_content(report)

    def _tool_price_comparison(self, args: dict[str, Any]) -> dict[str, Any]:
        query = args.get("query")
        currency = args.get("currency")
        limit = int(args.get("limit") or 100)
        rows = self.client.price_comparison(
            query=str(query) if query else None,
            currency=str(currency) if currency else None,
            limit=limit,
        )
        return self._text_content({"count": len(rows), "items": rows})

    def _tool_promote_receipt(self, args: dict[str, Any]) -> dict[str, Any]:
        name = args.get("name")
        client_id = args.get("client_id")
        if not name and not client_id:
            return self._error_content("Provide either 'name' or 'client_id'.")
        res = self.client.promote_receipt(
            name=str(name) if name else None,
            client_id=str(client_id) if client_id else None,
            target_doctype=str(args.get("target_doctype") or "Purchase Invoice"),
            company=str(args["company"]) if args.get("company") else None,
            employee=str(args["employee"]) if args.get("employee") else None,
        )
        return self._text_content(res)

    def _tool_export_accounting_bundle(self, args: dict[str, Any]) -> dict[str, Any]:
        res = self.client.export_accounting_bundle(
            target_doctype=str(args.get("target_doctype") or "Purchase Invoice"),
            scope=str(args.get("scope") or "business"),
            currency=str(args["currency"]) if args.get("currency") else None,
            from_date=str(args["from_date"]) if args.get("from_date") else None,
            to_date=str(args["to_date"]) if args.get("to_date") else None,
        )
        return self._text_content(res)

    def _tool_set_approval_status(self, args: dict[str, Any]) -> dict[str, Any]:
        names = args.get("names") or []
        if not isinstance(names, list) or not names:
            return self._error_content("Provide a non-empty 'names' array.")
        res = self.client.set_approval_status(
            remote_names=[str(x) for x in names if x],
            approval_status=str(args.get("approval_status") or "approved"),
        )
        return self._text_content(res)

    def _tool_reimbursement_summary(self, args: dict[str, Any]) -> dict[str, Any]:
        res = self.client.reimbursement_summary(
            from_date=str(args["from_date"]) if args.get("from_date") else None,
            to_date=str(args["to_date"]) if args.get("to_date") else None,
            currency=str(args["currency"]) if args.get("currency") else None,
            approval_status=str(args["approval_status"]) if args.get("approval_status") else None,
        )
        return self._text_content(res)

    def _tool_export_csv(self, args: dict[str, Any]) -> dict[str, Any]:
        items = self._filter_for_report(args)
        buf = io.StringIO()
        writer = csv.writer(buf)
        writer.writerow(
            [
                "remote_name",
                "date",
                "type",
                "scope",
                "status",
                "merchant",
                "category",
                "currency",
                "subtotal",
                "tax",
                "total",
                "payment_method",
                "notes",
                "owner",
            ]
        )
        for r in items:
            writer.writerow(
                [
                    (r.get("frappeSync") or {}).get("remoteName") or "",
                    str(r.get("transactionDate") or "")[:10],
                    r.get("documentType") or "receipt",
                    r.get("scope") or "business",
                    r.get("status") or "",
                    r.get("merchant") or "",
                    r.get("category") or "",
                    r.get("currency") or "USD",
                    r.get("subtotal") if r.get("subtotal") is not None else "",
                    r.get("taxAmount") if r.get("taxAmount") is not None else "",
                    r.get("total") if r.get("total") is not None else "",
                    r.get("paymentMethod") or "",
                    r.get("notes") or "",
                    r.get("ownerFullName") or r.get("owner") or "",
                ]
            )
        csv_text = buf.getvalue()
        out_path_str = args.get("output_path")
        if out_path_str:
            out_path = Path(str(out_path_str)).expanduser().resolve()
            out_path.parent.mkdir(parents=True, exist_ok=True)
            out_path.write_text(csv_text, encoding="utf-8")
            return self._text_content({"saved_to": str(out_path), "rows": len(items), "csv": csv_text})
        return self._text_content(csv_text)

    @staticmethod
    def _get_prompt(name: str, args: dict[str, Any]) -> dict[str, Any]:
        if name == "process-pending-receipts":
            return {
                "description": "Extract structured data from all pending Fi receipts.",
                "messages": [
                    {
                        "role": "user",
                        "content": {
                            "type": "text",
                            "text": (
                                "Call `fi_list_receipts` with status='ready_for_ai'. For each pending receipt, "
                                "call `fi_get_receipt_for_extraction` to inspect the receipt image, carefully read "
                                "merchant, date, currency, subtotal, tax/VAT, total, payment method, category, and "
                                "all line items, then persist them with `fi_save_extraction`. Finally, show me a "
                                "clean table of everything processed and flag anything ambiguous."
                            ),
                        },
                    }
                ],
            }
        if name == "expense-report":
            scope = args.get("scope") or "all"
            return {
                "description": "Generate an expense report from Fi receipts.",
                "messages": [
                    {
                        "role": "user",
                        "content": {
                            "type": "text",
                            "text": (
                                f"Run `fi_spending_report` for scope='{scope}' and `fi_list_receipts` to produce "
                                "a concise financial summary with totals, tax/VAT, Business vs. Personal split, "
                                "category breakdown, and any pending receipts still awaiting extraction."
                            ),
                        },
                    }
                ],
            }
        raise ValueError(f"Unknown prompt: {name}")


def main() -> None:
    server = FiMCPServer()
    for raw_line in sys.stdin:
        line = raw_line.strip()
        if not line:
            continue
        try:
            msg = json.loads(line)
        except json.JSONDecodeError as exc:
            err_resp = {
                "jsonrpc": "2.0",
                "id": None,
                "error": {"code": -32700, "message": f"Parse error: {exc}"},
            }
            sys.stdout.write(json.dumps(err_resp) + "\n")
            sys.stdout.flush()
            continue

        resp = server.handle_message(msg)
        if resp is not None:
            sys.stdout.write(json.dumps(resp) + "\n")
            sys.stdout.flush()


if __name__ == "__main__":
    main()

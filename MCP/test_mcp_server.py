"""Automated test suite for `fi_mcp_server.py` (stdio JSON-RPC 2.0 + mock Frappe + live ping)."""

from __future__ import annotations

import base64
import json
import subprocess
import sys
import tempfile
import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

SERVER_SCRIPT = Path(__file__).resolve().parent / "fi_mcp_server.py"
TINY_JPEG_B64 = base64.b64encode(b"\xff\xd8\xff\xe0\x00\x10JFIF\x00\x01\x01\x00\x00\x01\x00\x01\x00\x00\xff\xd9").decode()


class _MockFrappeHandler(BaseHTTPRequestHandler):
    store: dict[str, dict] = {}

    def log_message(self, fmt: str, *args) -> None:  # quiet test output
        return

    def _send(self, code: int, payload: dict) -> None:
        raw = json.dumps(payload).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def _check_auth(self) -> bool:
        if self.headers.get("Authorization") != "token test_key:test_secret":
            self._send(401, {"exc_type": "AuthenticationError", "message": "Unauthorized"})
            return False
        return True

    def do_GET(self) -> None:
        if self.path.startswith("/api/method/fi.api.ping"):
            self._send(200, {"message": {"app": "fi", "version": "0.1.0", "status": "ok"}})
            return
        if not self._check_auth():
            return
        if self.path.startswith("/api/method/fi.api.me"):
            self._send(
                200,
                {
                    "message": {
                        "user": "adam@bantoo.app",
                        "full_name": "Adam",
                        "receipt_count": len(self.store),
                        "categories": ["Meals & Supplies", "Software & Tools", "Uncategorized"],
                        "vendor_rules": [
                            {
                                "pattern": "blue bottle",
                                "merchant": "Blue Bottle Roasters",
                                "category": "Meals & Supplies",
                                "scope": "business",
                                "currency": "USD",
                                "count": 2,
                            }
                        ],
                        "budgets": {"USD": {"monthlyLimit": 100.0, "categoryLimits": {"Meals & Supplies": 50.0}}},
                    }
                },
            )
            return
        if self.path.startswith("/api/method/fi.api.price_comparison"):
            self._send(
                200,
                {
                    "message": [
                        {
                            "normalizedName": "pour over x2",
                            "displayName": "Pour Over x2",
                            "currency": "USD",
                            "lowestUnitPrice": 8.55,
                            "lowestMerchant": "Blue Bottle Roasters",
                            "highestUnitPrice": 8.55,
                            "latestUnitPrice": 8.55,
                            "latestMerchant": "Blue Bottle Roasters",
                            "averageUnitPrice": 8.55,
                            "observationCount": 1,
                        }
                    ]
                },
            )
            return
        if self.path.startswith("/api/method/fi.api.list_receipts"):
            items = list(self.store.values())
            if "status=ready_for_ai" in self.path:
                items = [r for r in items if r["status"] == "ready_for_ai"]
            self._send(200, {"message": items})
            return
        if self.path.startswith("/api/method/fi.api.get_receipt"):
            rec = dict(next(iter(self.store.values())))
            if "include_image=1" in self.path:
                rec["imageBase64"] = TINY_JPEG_B64
            self._send(200, {"message": rec})
            return
        if self.path.startswith("/api/method/fi.api.export_accounting_bundle"):
            self._send(200, {"message": {"targetDoctype": "Purchase Invoice", "count": len(self.store), "csv": "fi_receipt,supplier,posting_date\nFI-1,Blue Bottle,2026-12-21\n"}})
            return
        if self.path.startswith("/api/method/fi.api.reimbursement_summary"):
            self._send(200, {"message": {"rows": [{"user": "adam@bantoo.app", "currency": "USD", "approvedTotal": 18.4, "pendingTotal": 0.0, "reimbursedTotal": 0.0, "isOverCap": False}], "csv": "user,full_name,currency\nadam@bantoo.app,Adam,USD\n"}})
            return
        self._send(404, {"message": "Not found"})

    def do_POST(self) -> None:
        length = int(self.headers.get("Content-Length") or 0)
        body = json.loads(self.rfile.read(length).decode("utf-8")) if length else {}
        if self.path.startswith("/api/method/fi.api.login"):
            if body.get("usr") == "adam@bantoo.app" and body.get("pwd") == "secret":
                self._send(
                    200,
                    {
                        "message": {
                            "user": "adam@bantoo.app",
                            "full_name": "Adam",
                            "api_key": "test_key",
                            "api_secret": "test_secret",
                        }
                    },
                )
            else:
                self._send(401, {"exc_type": "AuthenticationError", "message": "Invalid login"})
            return

        if not self._check_auth():
            return

        if self.path.startswith("/api/method/fi.api.update_extraction"):
            name = body.get("name")
            data = body.get("data") or {}
            rec = self.store[name]
            rec.update(data)
            rec["status"] = "extracted"
            self._send(200, {"message": rec})
            return

        if self.path.startswith("/api/method/fi.api.upload_receipt"):
            payload = body["payload"]
            remote_name = f"FI-RCPT-2026-0000{len(self.store) + 1}"
            payload["frappeSync"] = {"remoteDocType": "Fi Receipt", "remoteName": remote_name}
            payload["imageUrl"] = f"http://127.0.0.1/private/files/{remote_name}.jpg"
            self.store[remote_name] = payload
            self._send(200, {"message": payload})
            return

        if self.path.startswith("/api/method/fi.api.promote_receipt"):
            name = body.get("name")
            target = body.get("target_doctype") or "Purchase Invoice"
            self._send(200, {"message": {"promoted": False, "erpnext_installed": False, "targetDoctype": target, "csv": f"fi_receipt,supplier\n{name},Blue Bottle\n"}})
            return

        if self.path.startswith("/api/method/fi.api.set_approval_status"):
            self._send(200, {"message": {"updated": 1, "approvalStatus": body.get("approval_status") or "approved"}})
            return

        self._send(404, {"message": "Not found"})


class FiMCPServerTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        _MockFrappeHandler.store = {
            "FI-RCPT-2026-00001": {
                "id": "11111111-2222-3333-4444-555555555555",
                "documentType": "receipt",
                "scope": "business",
                "status": "ready_for_ai",
                "merchant": "",
                "transactionDate": "2026-12-21T10:00:00Z",
                "currency": "USD",
                "subtotal": None,
                "taxAmount": None,
                "total": None,
                "category": "Uncategorized",
                "paymentMethod": "",
                "notes": "Sprint coffee",
                "ocrText": "BLUE BOTTLE ROASTERS\nTOTAL $18.40",
                "isHandwritten": True,
                "lineItems": [],
                "asset": {"filename": "r1.jpg", "mimeType": "image/jpeg", "compressedBytes": 184000},
                "frappeSync": {"remoteDocType": "Fi Receipt", "remoteName": "FI-RCPT-2026-00001"},
                "imageUrl": "http://127.0.0.1/private/files/r1.jpg",
            }
        }
        cls.httpd = HTTPServer(("127.0.0.1", 0), _MockFrappeHandler)
        cls.port = cls.httpd.server_address[1]
        cls.thread = threading.Thread(target=cls.httpd.serve_forever, daemon=True)
        cls.thread.start()

    @classmethod
    def tearDownClass(cls) -> None:
        cls.httpd.shutdown()

    def _run_rpc(self, requests: list[dict]) -> list[dict]:
        env = {
            "PATH": "/usr/bin:/bin:/opt/homebrew/bin",
            "FI_CONFIG_PATH": "/tmp/nonexistent_fi_mcp_config.json",
            "FI_SITE_URL": f"http://127.0.0.1:{self.port}",
            "FI_USERNAME": "adam@bantoo.app",
            "FI_PASSWORD": "secret",
        }
        stdin_text = "\n".join(json.dumps(r) for r in requests) + "\n"
        proc = subprocess.run(
            [sys.executable, str(SERVER_SCRIPT)],
            input=stdin_text,
            text=True,
            capture_output=True,
            env=env,
            timeout=15,
            check=True,
        )
        return [json.loads(line) for line in proc.stdout.splitlines() if line.strip()]

    def test_full_mcp_extraction_and_reporting_lifecycle(self) -> None:
        with tempfile.NamedTemporaryFile(suffix=".jpg", delete=False) as tmp:
            tmp.write(base64.b64decode(TINY_JPEG_B64))
            tmp_path = tmp.name

        responses = self._run_rpc(
            [
                {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2024-11-05"}},
                {"jsonrpc": "2.0", "method": "notifications/initialized"},
                {"jsonrpc": "2.0", "id": 2, "method": "tools/list"},
                {"jsonrpc": "2.0", "id": 3, "method": "tools/call", "params": {"name": "fi_status", "arguments": {}}},
                {
                    "jsonrpc": "2.0",
                    "id": 4,
                    "method": "tools/call",
                    "params": {"name": "fi_list_receipts", "arguments": {"status": "ready_for_ai"}},
                },
                {
                    "jsonrpc": "2.0",
                    "id": 5,
                    "method": "tools/call",
                    "params": {
                        "name": "fi_get_receipt_for_extraction",
                        "arguments": {"name": "FI-RCPT-2026-00001"},
                    },
                },
                {
                    "jsonrpc": "2.0",
                    "id": 6,
                    "method": "tools/call",
                    "params": {
                        "name": "fi_save_extraction",
                        "arguments": {
                            "name": "FI-RCPT-2026-00001",
                            "merchant": "Blue Bottle Roasters",
                            "transactionDate": "2026-12-21",
                            "currency": "USD",
                            "subtotal": 17.10,
                            "taxAmount": 1.30,
                            "total": 18.40,
                            "category": "Meals & Supplies",
                            "lineItems": [{"description": "Pour Over x2", "quantity": 2, "unitPrice": 8.55, "amount": 17.10}],
                        },
                    },
                },
                {
                    "jsonrpc": "2.0",
                    "id": 7,
                    "method": "tools/call",
                    "params": {"name": "fi_upload_local_receipt", "arguments": {"file_path": tmp_path}},
                },
                {
                    "jsonrpc": "2.0",
                    "id": 8,
                    "method": "tools/call",
                    "params": {"name": "fi_spending_report", "arguments": {}},
                },
                {
                    "jsonrpc": "2.0",
                    "id": 9,
                    "method": "tools/call",
                    "params": {"name": "fi_export_csv", "arguments": {}},
                },
                {
                    "jsonrpc": "2.0",
                    "id": 10,
                    "method": "tools/call",
                    "params": {"name": "fi_price_comparison", "arguments": {"currency": "USD"}},
                },
            ]
        )

        Path(tmp_path).unlink(missing_ok=True)
        # 10 requests with ids (notification has no response)
        self.assertEqual(len(responses), 10)

        # 1. initialize
        self.assertEqual(responses[0]["result"]["serverInfo"]["name"], "fi-receipts")

        # 2. tools/list has all 12 tools
        tool_names = [t["name"] for t in responses[1]["result"]["tools"]]
        self.assertEqual(len(tool_names), 12)
        self.assertIn("fi_price_comparison", tool_names)
        self.assertIn("fi_promote_receipt", tool_names)
        self.assertIn("fi_export_accounting_bundle", tool_names)
        self.assertIn("fi_set_approval_status", tool_names)
        self.assertIn("fi_reimbursement_summary", tool_names)

        # 3. fi_status authenticated via username/password login exchange
        status_obj = json.loads(responses[2]["result"]["content"][0]["text"])
        self.assertTrue(status_obj["authenticated"])

        # 4. fi_list_receipts found ready_for_ai item
        listed = json.loads(responses[3]["result"]["content"][0]["text"])
        self.assertEqual(listed["count"], 1)

        # 5. fi_get_receipt_for_extraction returned multimodal image block, transcript, rules & handwritten notice!
        get_blocks = responses[4]["result"]["content"]
        guide_obj = json.loads(get_blocks[0]["text"])
        self.assertIn("BLUE BOTTLE ROASTERS", guide_obj["on_device_ocr_transcript"])
        self.assertIn("learned_user_preferences", guide_obj)
        self.assertIn("handwritten_notice", guide_obj)
        self.assertEqual(get_blocks[1]["type"], "image")
        self.assertEqual(get_blocks[1]["data"], TINY_JPEG_B64)

        # 6. fi_save_extraction flipped status to extracted
        saved = json.loads(responses[5]["result"]["content"][0]["text"])
        self.assertTrue(saved["saved"])
        self.assertEqual(saved["receipt"]["merchant"], "Blue Bottle Roasters")

        # 7. fi_upload_local_receipt uploaded and returned image block
        up_blocks = responses[6]["result"]["content"]
        self.assertEqual(up_blocks[1]["type"], "image")

        # 8. fi_spending_report reflects $18.40 and budget progress
        report = json.loads(responses[7]["result"]["content"][0]["text"])
        self.assertEqual(report["totals_by_currency"]["USD"], 18.40)
        self.assertIn("budgets", report)
        self.assertEqual(report["budgets"]["USD"]["monthlyLimit"], 100.0)

        # 9. fi_export_csv includes Blue Bottle Roasters
        csv_out = responses[8]["result"]["content"][0]["text"]
        self.assertIn("Blue Bottle Roasters", csv_out)

        # 10. fi_price_comparison returns vendor price entry
        prices = json.loads(responses[9]["result"]["content"][0]["text"])
        self.assertEqual(prices["count"], 1)
        self.assertEqual(prices["items"][0]["lowestMerchant"], "Blue Bottle Roasters")

    def test_multicurrency_report_and_filters(self) -> None:
        _MockFrappeHandler.store["FI-RCPT-2026-00099"] = {
            "id": "99999999-2222-3333-4444-555555555555",
            "documentType": "invoice",
            "scope": "personal",
            "status": "extracted",
            "merchant": "Bread Cafe Mukuba",
            "transactionDate": "2026-10-30T10:00:00Z",
            "currency": "ZMW",
            "subtotal": 118.97,
            "taxAmount": 19.03,
            "total": 138.00,
            "category": "Meals & Supplies",
            "paymentMethod": "Cash",
            "notes": "",
            "lineItems": [],
            "frappeSync": {"remoteDocType": "Fi Receipt", "remoteName": "FI-RCPT-2026-00099"},
        }
        try:
            responses = self._run_rpc(
                [
                    {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2024-11-05"}},
                    {"jsonrpc": "2.0", "id": 2, "method": "tools/call", "params": {"name": "fi_spending_report", "arguments": {}}},
                    {
                        "jsonrpc": "2.0",
                        "id": 3,
                        "method": "tools/call",
                        "params": {"name": "fi_export_csv", "arguments": {"currency": "ZMW", "from_date": "2026-10-01", "to_date": "2026-10-31"}},
                    },
                ]
            )
            report = json.loads(responses[1]["result"]["content"][0]["text"])
            self.assertIn("ZMW", report["currencies"])
            self.assertEqual(report["currencies"]["ZMW"]["total"], 138.0)
            self.assertEqual(report["currencies"]["ZMW"]["tax"], 19.03)
            self.assertEqual(report["currencies"]["ZMW"]["totals_by_scope"]["personal"], 138.0)
            # Ensure primary currency top-level scope totals do not mix ZMW into USD (or vice versa)
            primary = report["primary_currency"]
            self.assertEqual(report["totals_by_scope"], report["currencies"][primary]["totals_by_scope"])

            csv_zmw = responses[2]["result"]["content"][0]["text"]
            self.assertIn("Bread Cafe Mukuba", csv_zmw)
            self.assertNotIn("Blue Bottle Roasters", csv_zmw)
        finally:
            _MockFrappeHandler.store.pop("FI-RCPT-2026-00099", None)

    def test_recurring_bills_and_pace_warnings(self) -> None:
        _MockFrappeHandler.store["FI-RCPT-2026-00101"] = {
            "id": "aaaaaaaa-1111-2222-3333-444444444401",
            "documentType": "invoice",
            "scope": "business",
            "status": "extracted",
            "merchant": "Cloud Hosting Ltd",
            "transactionDate": "2026-10-05T10:00:00Z",
            "currency": "USD",
            "total": 45.00,
            "category": "Software & Tools",
            "lineItems": [],
            "frappeSync": {"remoteDocType": "Fi Receipt", "remoteName": "FI-RCPT-2026-00101"},
        }
        _MockFrappeHandler.store["FI-RCPT-2026-00102"] = {
            "id": "aaaaaaaa-1111-2222-3333-444444444402",
            "documentType": "invoice",
            "scope": "business",
            "status": "extracted",
            "merchant": "Cloud Hosting Ltd",
            "transactionDate": "2026-11-05T10:00:00Z",
            "currency": "USD",
            "total": 47.00,
            "category": "Software & Tools",
            "lineItems": [],
            "frappeSync": {"remoteDocType": "Fi Receipt", "remoteName": "FI-RCPT-2026-00102"},
        }
        try:
            responses = self._run_rpc(
                [
                    {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2024-11-05"}},
                    {"jsonrpc": "2.0", "id": 2, "method": "tools/call", "params": {"name": "fi_spending_report", "arguments": {}}},
                ]
            )
            report = json.loads(responses[1]["result"]["content"][0]["text"])
            bills = report.get("recurring_bills", [])
            self.assertTrue(any(b["merchant"] == "Cloud Hosting Ltd" and b["occurrences"] == 2 for b in bills))
            self.assertIn("projectedMonthEnd", report["budgets"]["USD"])
        finally:
            _MockFrappeHandler.store.pop("FI-RCPT-2026-00101", None)
            _MockFrappeHandler.store.pop("FI-RCPT-2026-00102", None)

    def test_accounting_promotion_and_bundle(self) -> None:
        responses = self._run_rpc(
            [
                {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2024-11-05"}},
                {"jsonrpc": "2.0", "id": 2, "method": "tools/call", "params": {"name": "fi_promote_receipt", "arguments": {"name": "FI-RCPT-2026-00001", "target_doctype": "Purchase Invoice"}}},
                {"jsonrpc": "2.0", "id": 3, "method": "tools/call", "params": {"name": "fi_export_accounting_bundle", "arguments": {"target_doctype": "Purchase Invoice"}}},
            ]
        )
        promoted = json.loads(responses[1]["result"]["content"][0]["text"])
        self.assertEqual(promoted["targetDoctype"], "Purchase Invoice")
        self.assertIn("csv", promoted)
        bundle = json.loads(responses[2]["result"]["content"][0]["text"])
        self.assertIn("fi_receipt,supplier", bundle["csv"])

    def test_approvals_and_reimbursement_summary(self) -> None:
        responses = self._run_rpc(
            [
                {"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {"protocolVersion": "2024-11-05"}},
                {"jsonrpc": "2.0", "id": 2, "method": "tools/call", "params": {"name": "fi_set_approval_status", "arguments": {"names": ["FI-RCPT-2026-00001"], "approval_status": "approved"}}},
                {"jsonrpc": "2.0", "id": 3, "method": "tools/call", "params": {"name": "fi_reimbursement_summary", "arguments": {"currency": "USD"}}},
            ]
        )
        ap = json.loads(responses[1]["result"]["content"][0]["text"])
        self.assertEqual(ap["approvalStatus"], "approved")
        reimb = json.loads(responses[2]["result"]["content"][0]["text"])
        self.assertEqual(reimb["rows"][0]["approvedTotal"], 18.4)


if __name__ == "__main__":
    unittest.main()

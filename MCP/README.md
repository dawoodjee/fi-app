# Fi Desktop MCP Server

Zero-dependency Python 3 stdio MCP server (`JSON-RPC 2.0`) connecting your desktop AI chat subscription (**Claude Desktop**, **Cursor**, **Antigravity**, **Zed**, **Windsurf**, etc.) to your **`Fi Receipt`** queue on Frappe v16 (`https://fi.bantoo.app`).

## 1. Configure Credentials

Pick any one of these options (checked in order):

1. **Environment token:** `FI_API_TOKEN="<api_key>:<api_secret>"` (or `FI_API_KEY` + `FI_API_SECRET`)
2. **Environment login:** `FI_USERNAME` + `FI_PASSWORD` (exchanged automatically via `fi.api.login`)
3. **Config file (recommended):** Sign in inside **Fi on macOS → Settings (`⌘,`)** and click **Save Local MCP Credentials**, which writes `~/.config/fi/config.json` with `chmod 600`:
   ```json
   {
     "site_url": "https://fi.bantoo.app",
     "api_key": "<your-api-key>",
     "api_secret": "<your-api-secret>"
   }
   ```

Optional override: `FI_SITE_URL` (defaults to `https://fi.bantoo.app`) and `FI_CONFIG_PATH`.

## 2. Register in Claude Desktop / Cursor / Antigravity

Add this entry to your MCP client config:

```json
{
  "mcpServers": {
    "fi-receipts": {
      "command": "/Users/quan/Swift/MCP/fi-mcp"
    }
  }
}
```

## 3. Available Tools

| Tool | Purpose |
|---|---|
| `fi_status` | Verify connectivity & auth with `https://fi.bantoo.app` and return receipt counts by status |
| `fi_list_receipts` | List receipts (`status`: `all` / `ready_for_ai` / `extracted` / `synced` / `captured`, optional `scope`) |
| `fi_get_receipt_for_extraction` | Fetch a receipt's metadata **and** compressed JPEG as a multimodal `image` block for visual reading |
| `fi_save_extraction` | Write extracted merchant, date, currency, subtotal, tax/VAT, total, category, payment method & line items back to Frappe (`status` → `extracted`) |
| `fi_upload_local_receipt` | Upload a local desktop receipt image to Frappe and immediately return it as an `image` block for extraction |
| `fi_spending_report` | Aggregate spend, tax/VAT, Business vs. Personal split, category totals & top merchants (optional date/scope filters) |
| `fi_export_csv` | Export receipts as CSV text (optionally save directly to a desktop file path) |

## 4. Built-in Prompts

- `process-pending-receipts` — lists all `ready_for_ai` items, inspects each image, extracts structured fields & line items, saves them back to Frappe, and summarizes everything processed.
- `expense-report` — generates a concise Business/Personal spend, tax, and category summary.

## 5. Run Tests

```bash
python3 -m unittest -v /Users/quan/Swift/MCP/test_mcp_server.py
```

Quick live ping check:

```bash
printf '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"fi_status","arguments":{}}}\n' | /Users/quan/Swift/MCP/fi-mcp
```

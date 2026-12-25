# Read-Only Causal Bus v1 Contract

Cross-app, on-tap, read-only diagnostics connecting:
- **PhantomID** (`com.neuromaniac.phantom.causal`)
- **PhantomRoot** (`df.root.causal`)
- **FastInstaller** (`com.custom.fastinstaller.causal`)
- **ADBlocker** (`li.mercury.adblocker.causal`)

## Principles
- **Zero background load:** No daemon, no polling, no broadcast receiver, no `sharedUserId`. Providers respond only when the user explicitly taps the diagnostics button.
- **Strictly read-only:** `query` / `insert` / `update` / `delete` / `getType` are rejected or return empty/null. Only `ContentProvider.call("causal.v1.query", packageNameOrNull, null)` is supported.
- **Signature-protected:** Every provider requires `com.neuromaniac.permission.READ_CAUSAL_BUS` with `android:protectionLevel="signature"` (shared `CN=Neuromaniac AI` release keystore, works on Android 8–17).
- **Zero secrets / PII:** Never emit raw Android IDs, IMEIs, IMSI, ICCID, serials, cookies, tokens, passwords, or full URLs. Emit only safe diagnostic codes, severity, timestamps, and short summaries.

## IPC Call
- **Method:** `causal.v1.query`
- **Arg:** target package name (e.g. `"com.example.app"`), or `null`/blank for device-wide clues only.
- **Return `Bundle`:** key `"json"` containing UTF-8 JSON (capped at 16 KiB, max 24 clues per source):

```json
{
  "schema": 1,
  "source": "phantom_id",
  "package": "com.example.app",
  "generatedAtMs": 1735145678000,
  "clues": [
    {
      "code": "PHANTOM_PROFILE_MISMATCH",
      "severity": "warn",
      "summary": "2 parameter mismatches (sim_operator, subscriber_id)",
      "tsMs": 1735145600000
    }
  ]
}
```

## Severity & Ranking
- `error` = 300, `warn` = 100, `info` = 20
- Recency bonus: `<= 15m` (+40), `<= 2h` (+20), `<= 24h` (+10)
- Cross-app corroboration: `+30` when ≥2 distinct sources emit `warn`/`error` for the same package within 1 hour.

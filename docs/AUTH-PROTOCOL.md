# Megh — Companion → TV Token Transfer Protocol

Companion document to `M1-DESIGN.md`. This is the exact protocol the M1
pairing implementation follows. Security goal: a refresh token (long-lived
Drive credential) moves from phone to TV with no backend, no cloud relay,
resistant to a passive LAN eavesdropper and to an active LAN impersonator,
without depending on Google Play Services.

## Roles

- **TV (receiver):** runs the pairing server, displays code + fingerprint.
- **Phone (sender):** holds OAuth tokens, discovers the TV, verifies, sends.

## Step by step

### 1. TV enters pairing mode (user: TV → Settings → Add account)

1. TV generates:
   - an EC P-256 keypair + self-signed certificate in AndroidKeyStore
     (generated once, reused across pairings; the private key never leaves
     the keystore);
   - a cryptographically random 6-digit pairing code, single-use, 5-minute TTL.
2. TV starts NanoHTTPD on all interfaces (IPv4 + IPv6) on an OS-chosen port,
   TLS with the self-signed cert. One endpoint only: `POST /pair`. Not one
   interface address: on many TVs the first address found belongs to Wi-Fi
   Direct, Ethernet or a VPN, not the Wi-Fi the phone is on. TLS + the code
   protect the endpoint, not the bind address.
3. TV registers NSD service type `_meghpair._tcp`, service name
   `Megh-<4 random hex chars>`, TXT record `{ v: "1" }`.
4. TV screen shows: the 6-digit code, the SHA-256 fingerprint of the cert
   (grouped hex, e.g. `A3:F1:…`), and "Keep this screen visible. Use the Megh
   phone app on the same Wi-Fi network."

### 2a. QR code (the usual path)

The TV also shows a QR code holding `megh://pair?host=…&port=…&fp=…&code=…`
(`core` `PairingLink`). Scanning it with the phone's camera opens Megh with the
address, certificate fingerprint and code already known, so nothing is typed or
compared by hand, and the phone pins that fingerprint for the handoff in step 3.

Anything can open a link, not only the TV's screen, and pairing sends a Drive
token to the link's host. So: (1) only private-network hosts parse (10/8,
172.16/12, 192.168/16, 169.254/16, fc00::/7), which stops a web link aiming
tokens at the internet; and (2) the phone always asks "Connect this TV?", naming
the address and account, before sending anything. A malicious link from someone
on the same network would still need the user to accept that prompt.

### 2b. Phone discovers and verifies (fallback)

1. Phone browses `_meghpair._tcp` via `NsdManager`, lists found TVs by service
   name. User taps theirs. Resolves run one at a time (Android < 14 rejects
   concurrent ones). Address choice: IPv4 first, then routable IPv6 (in
   brackets in the URL); link-local IPv6 only is reported as an error, since
   Android's HTTPS stack can't carry its zone id.
2. Phone opens a TLS connection to the TV's host:port. Certificate validation
   is **manual**: the app computes the SHA-256 fingerprint of the presented
   cert and shows it next to a field for the 6-digit code, with the instruction
   "Check this matches the code on your TV."
3. User compares both values against the TV screen and taps Confirm. This is
   TOFU with explicit user verification — a LAN attacker cannot silently
   substitute their own cert because the fingerprint on the TV screen would
   not match.

### 3. Token handoff

Phone POSTs (JSON, TLS):

```json
{
  "protocol_version": 1,
  "pairing_code": "482910",
  "account": {
    "email": "user@gmail.com",
    "refresh_token": "1//0g…",
    "access_token": "ya29.…",
    "access_token_expiry_unix": 1790630400
  }
}
```

TV behavior:

1. Constant-time compare of `pairing_code`; reject after 3 failed attempts
   (invalidate the code, require the user to restart pairing on TV).
2. On success: write the account record to `EncryptedSharedPreferences` under
   key `account:<email>`; mark the code consumed; respond `200 { "ok": true }`;
   shut down the pairing server and unregister NSD.
3. On expiry (5 min) or success: server stops. Pairing mode is never left
   running unattended.

### 4. After pairing

- TV uses the access token until near expiry, then refreshes via
  `POST https://oauth2.googleapis.com/token`
  (`grant_type=refresh_token`, `client_id`, `refresh_token`) — standard HTTPS,
  no GMS.
- Adding a second account = run pairing again; records are keyed per email.
- Removing an account (TV home → Settings row → the account's card → Remove
  account) = delete record + best-effort
  `POST https://oauth2.googleapis.com/revoke?token=<refresh_token>`.
- Drive calls that get a 401 refresh once and retry, so a wrong TV clock or a
  stale stored expiry can't break the library.

## Threat model (what this does and doesn't cover)

| Threat | Covered? |
|---|---|
| Passive LAN sniffing of the refresh token | Yes — TLS with verified cert |
| Active LAN impersonator (evil twin TV) | Yes — fingerprint check on the TV screen |
| Someone guessing the 6-digit code | Rate-limited (3 tries), 5-min TTL, single-use |
| Malware on the phone or TV reading tokens | No — out of scope; OS sandbox is the boundary |
| Pairing when phone and TV are on different networks | Not supported in M1 — the TV says so on screen |

## Why not simpler alternatives

- **Plain HTTP + code as bearer secret:** vulnerable to passive sniffing on
  open/shared Wi-Fi (hotels, apartments). Rejected.
- **Manual token typing:** refresh tokens are ~200 chars. Rejected on UX.
- **Cloud relay / QR via backend:** violates the no-server thesis. Rejected.
- **Bluetooth:** extra permission surface, worse UX, no security gain. Rejected.

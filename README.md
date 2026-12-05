# GOOX Secure (Android)

**GOOX Secure** is a transparent, consent-based Android companion and Android Enterprise device-management application for company-owned or explicitly enrolled devices, communicating over a versioned HTTPS REST API (`/v1`).

---

## Clearly Separated Modes

### 1. Personal Companion Mode
- **Account Login & One-Time Pairing**: Short-lived one-time pairing codes / `goox://pair?session=...&code=...` QR payloads or account sign-in via `POST /v1/pairing-sessions/{id}/claim`, followed by a mandatory **Confirm Link** screen showing the exact account name, email, and device name before storing tokens.
- **Visible Consent Controls**: Granular toggles for `Device Health`, `Optional Location` (approximate-first with optional precise/foreground service), `Scoped App Inventory` (launcher-visible `<queries>` MAIN/LAUNCHER only — never `QUERY_ALL_PACKAGES`), and `Optional Security Events`, plus one-tap **Pause Collection**, **Unlink Device**, **Revoke Session**, **Export Data Instructions**, and **Delete Collected Data**.
- **Safe Personal Allowlisted Commands**: `REFRESH_STATUS`, `REQUEST_LOCATION` (only when consented & unpaused), `RING_DEVICE`, and `LOCK_SCREEN` (only when supported by the device's Android role; otherwise transparently reported as `"Not supported on this device"`). Enterprise-only commands are strictly blocked (`DENIED_BY_MODE`).

### 2. Enterprise Managed-Device Mode
- **Documented Android Enterprise Provisioning Only**: Supports Android Enterprise **Work Profile** (`Profile Owner` via `ACTION_PROVISION_MANAGED_PROFILE`) and **Company-Owned Device** (`Device Owner` via QR/Zero-Touch provisioning handling `ACTION_GET_PROVISIONING_MODE` and `ACTION_ADMIN_POLICY_COMPLIANCE` through `EnterpriseProvisioningActivity` and `GooxDeviceAdminReceiver`).
- **Visible Management Status**: Always shows the active mode, Android Enterprise role (`Device Owner`, `Profile Owner`, or `Not Enrolled (Reduced Mode)`), and organization name.
- **Documented Enterprise Capabilities** (each with a plain-language explanation, explicit user/admin confirmation dialog, documented Android requirement, visible status badge, and audit logging):
  - **Organization Policies** (`GET/PUT /v1/enterprise/devices/{deviceId}/policies`)
  - **Managed Wi-Fi Configuration** (`WifiNetworkSuggestion`, Android 10+ & DO/PO)
  - **Selected App Restrictions** (`DevicePolicyManager.setPackagesSuspended`, DO/PO)
  - **Screen-Lock Policy** (`DevicePolicyManager.setRequiredPasswordComplexity`, Android 12+ & DO/PO)
  - **Camera Restriction** (`DevicePolicyManager.setCameraDisabled`, DO/PO)
  - **USB File-Transfer Restriction** (`UserManager.DISALLOW_USB_FILE_TRANSFER`, strictly **Device Owner** only)
  - **Remote Lock** (`DevicePolicyManager.lockNow`, DO/PO)
  - **Managed-Device Wipe** (`DevicePolicyManager.wipeData`, strictly **Enterprise Mode** + DO/PO only)
- **Honest Capability Reporting**: Never simulates success. Whenever Android or the device's current enrollment role does not support an action, GOOX Secure displays **`Not supported on this device`** and reports `UNSUPPORTED` in the audit log and command acknowledgement.

---

## Stepped Onboarding & Zero-Surveillance Guarantees

- **No "Allow All" Button**: First-launch onboarding walks through Mode & Transparency Disclosure, Device Health, Optional Approximate Location, Scoped App Inventory (Personal) or Documented Enterprise Enrollment (Enterprise), and Optional Alert Notifications **one by one**. Declining any step continues cleanly in reduced-functionality mode.
- **Hardware-Backed Encryption**: App-scoped tokens and encrypted offline Room queue payloads use AES-256-GCM backed by Android Keystore (`KeystoreCryptoManager`) and are excluded from Android Auto Backup and Device Transfer.
- **Strictly Allowlisted Commands & Ownership Checks**: Every command verifies `deviceId`, `accountId`, and `organizationId` (for Enterprise commands). Arbitrary shell commands, accessibility actions, arbitrary file paths/traversal, and commands attempting to disable Android security controls are explicitly rejected (`REJECTED_FORBIDDEN_COMMAND`).
- **Zero Surveillance / Prohibited APIs**: Never collects passwords, keystrokes, private chat content, SMS, call logs, contacts, call audio, microphone recordings, camera recordings, or screen contents. No `AccessibilityService`, no `QUERY_ALL_PACKAGES`, no hidden icons or calculator camouflage, no shutdown/factory-reset prevention, and no silent permission changes.

---

## API Configuration (Debug vs. Production)

API endpoints and links are injected via `BuildConfig` (`app/build.gradle.kts`):

| BuildConfig Field | Source Property / Env Var | Default Placeholder |
| --- | --- | --- |
| `BuildConfig.API_BASE_URL` (debug) | `GOOX_DEBUG_API_BASE_URL` | `https://api-dev.gooxsecure.example.com/` |
| `BuildConfig.API_BASE_URL` (release) | `GOOX_API_BASE_URL` | `https://api.gooxsecure.example.com/` |
| `BuildConfig.PRIVACY_POLICY_URL` | `GOOX_PRIVACY_POLICY_URL` | `https://gooxsecure.example.com/privacy` |
| `BuildConfig.SUPPORT_URL` | `GOOX_SUPPORT_URL` | `https://gooxsecure.example.com/support` |

Configure secrets via the **Secrets panel in AI Studio** (never commit `.env` or keystore files; see `.env.example` for placeholders). Release builds enforce HTTPS (`cleartextTrafficPermitted="false"`, `ConnectionSpec.MODERN_TLS`, and OkHttp `HttpsEnforcementInterceptor`).

---

## REST API Contract Summary (`/v1`)

- `POST /v1/auth/sign-in` — Authenticate user credentials and initiate device link confirmation.
- `POST /v1/pairing-sessions/{id}/claim` — Claim short-lived pairing code/QR with device metadata and mode/role info.
- `POST /v1/pairing-sessions/{id}/confirm` — Finalize device link after explicit user confirmation; returns app-scoped tokens.
- `POST /v1/auth/refresh` / `POST /v1/auth/logout` — Rotate or revoke app-scoped session tokens.
- `GET /v1/devices/{deviceId}/status` — Fetch device link status.
- `PUT /v1/devices/{deviceId}/consents` — Sync user-approved data categories and pause state.
- `POST /v1/devices/{deviceId}/telemetry` — Upload batched, consent-allowlisted telemetry samples.
- `GET /v1/devices/{deviceId}/commands/pending` — Fetch server-owned pending allowlisted commands.
- `POST /v1/devices/{deviceId}/commands/{commandId}/ack` — Acknowledge command result (`EXECUTED`, `UNSUPPORTED`, `DENIED_BY_CONSENT`, `DENIED_BY_MODE`, `REJECTED_FORBIDDEN_COMMAND`).
- `GET /v1/enterprise/devices/{deviceId}/policies` — Fetch organization policy bundle (Enterprise mode).
- `PUT /v1/enterprise/devices/{deviceId}/policies` — Report applied enterprise policy state.
- `POST /v1/devices/{deviceId}/audit-events` — Upload privacy & enterprise audit events.
- `POST /v1/devices/{deviceId}/unlink` — Unlink device from user/organization account.
- `GET /v1/devices/{deviceId}/data/export-instructions` & `POST /v1/devices/{deviceId}/data/delete-request` — Data export and deletion endpoints.
- `POST /v1/devices/{deviceId}/push-token` — Register FCM wake-up token.

---

## Running Unit & Compose UI Tests

All unit tests and Robolectric Compose UI tests run locally on the JVM:

```bash
gradle :app:testDebugUnitTest
```

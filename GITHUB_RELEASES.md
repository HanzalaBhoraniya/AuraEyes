# AuraEyes — Automated GitHub Releases

Every push to `main` (excluding `*.md`, `LICENSE`, and `.gitignore` edits), every `v*` tag push, and any manual trigger from the **Actions** tab automatically builds an installable `arm64-v8a` Android `.apk` and publishes it straight to this repository's **Releases** tab.

Each release includes:
- `AuraEyes-<tag>-arm64.apk` — versioned installer
- `AuraEyes-latest-arm64.apk` — stable filename for quick downloading
- `SHA256SUMS.txt` — SHA-256 checksums for verification

> **Note:** The workflow automatically detects whether the Gradle project lives at the repository root (`.`) or under `android/`. When `gradle/wrapper/gradle-wrapper.jar` is absent, it automatically installs Gradle `8.11.1` and builds directly.

---

## Optional: One-Time Permanent Release Keystore (Smooth In-Place Updates)

Without GitHub Secrets configured, the workflow still builds an installable **auto-signed debug APK** and caches a consistent `debug.keystore` across builds so new releases update **in place** without uninstalling (note: GitHub Actions evicts unused caches after 7 days of inactivity, and upgrading from an older random-key build requires one final uninstall).

To publish **signed release APKs** with your own permanent key (never expires, survives any gap between updates), do this once on your computer:

### 1. Generate a private keystore (keep it offline — never commit it)
```bash
keytool -genkeypair -v \
  -keystore auraeyes-release.jks \
  -alias auraeyes \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000
```

### 2. Encode the keystore as single-line Base64
- **macOS / Linux:**
  ```bash
  base64 -i auraeyes-release.jks | tr -d '\n' > auraeyes-release.b64
  ```
- **Windows (PowerShell):**
  ```powershell
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("auraeyes-release.jks")) | Set-Content auraeyes-release.b64
  ```

### 3. Add the 4 GitHub Repository Secrets
Open **GitHub Repo → Settings → Secrets and variables → Actions → New repository secret** and add:

| Secret Name | Value |
| --- | --- |
| `KEYSTORE_BASE64` | Full contents of `auraeyes-release.b64` |
| `KEYSTORE_PASSWORD` | Password you chose for the `.jks` keystore |
| `KEY_ALIAS` | `auraeyes` (or your chosen alias) |
| `KEY_PASSWORD` | Key password (often same as keystore password) |

Delete `auraeyes-release.b64` after saving the secrets, and back up `auraeyes-release.jks` safely offline. Once all 4 secrets are set, the next push to `main` or `v*` tag automatically switches from `auto-signed debug` to `signed-release`.

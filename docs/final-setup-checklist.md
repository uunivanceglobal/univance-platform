# Final Univance setup checklist

This is the remaining owner-side configuration required before live Firebase verification and the final signed APK. Do not commit private keys or configuration secrets.

## 1. Create one permanent Android signing key

On a trusted computer with Java keytool installed, run:

```bash
keytool -genkeypair -v -keystore univance-release.keystore -alias univance -keyalg RSA -keysize 4096 -validity 10000
```

Keep the keystore and passwords in a secure backup. The same key must be used for every future Android update.

Print its certificate fingerprints:

```bash
keytool -list -v -keystore univance-release.keystore -alias univance
```

In Firebase Console → Project settings → Your Android app (`com.univance.global`), register the SHA-1 and SHA-256 fingerprints. Then download the updated `google-services.json`.

## 2. Add protected GitHub Actions secrets

Open GitHub → repository Settings → Secrets and variables → Actions. Add:

| Secret | Value |
|---|---|
| `GOOGLE_SERVICES_JSON` | Base64 encoding of the updated `google-services.json` |
| `ANDROID_KEYSTORE_BASE64` | Base64 encoding of `univance-release.keystore` |
| `ANDROID_KEYSTORE_PASSWORD` | Keystore password |
| `ANDROID_KEY_ALIAS` | `univance` |
| `ANDROID_KEY_PASSWORD` | Key password |

Linux/macOS base64 examples:

```bash
base64 -w 0 google-services.json
base64 -w 0 univance-release.keystore
```

On macOS, use `base64 < file` if `-w` is unavailable. On PowerShell:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("google-services.json"))
[Convert]::ToBase64String([IO.File]::ReadAllBytes("univance-release.keystore"))
```

Never paste the passwords or keystore contents into chat or commit them to GitHub.

## 3. Configure the Firebase Web App for Admin Console

In Firebase Console for the existing `univance` project:
1. Add a Web App.
2. Enable Google as an Authentication provider.
3. Add the eventual Firebase Hosting domain to Authorized domains.
4. Copy `admin-panel/firebase-config.example.js` to `admin-panel/firebase-config.js` locally and fill in the Web App configuration.
5. Keep the real config file out of Git; it is already git-ignored.

## 4. Set the protected Super Admin UID

Find the owner's Firebase Authentication UID in Firebase Console → Authentication → Users. Create a local file named `.env.univance` inside `backend/functions/`:

```dotenv
UNIVANCE_SUPER_ADMIN_UID=THE_VERIFIED_OWNER_UID
```

This file is ignored by Git. Only the configured UID can bootstrap the first Super Admin.

## 5. Deploy Firebase services

After reviewing the selected Firebase project, run from the repository root:

```bash
firebase deploy --only functions,firestore:rules,firestore:indexes,storage,hosting
```

The local Admin Console Web App config must exist before Hosting deployment.

## 6. Verify, then request final APK

- Sign in to the Admin Console with the Google account whose UID was configured.
- Confirm first-owner bootstrap creates the Super Admin record.
- Confirm ticket, support, content, announcement, user-upgrade and audit workflows.
- Confirm Android Google Sign-In on a real device with the registered signing fingerprints.
- Only after the owner explicitly approves, run GitHub Actions → Univance CI → Run workflow and set `build_final_apk` to true.

The workflow runs backend type-checking, Android debug/release compilation, Admin Console syntax validation and Firestore/Storage emulator tests first. It then builds one signed release APK and uploads the artifact named `univance-final-apk`. Normal commits do not generate APKs.

# Univance

Android-first global platform with a Jetpack Compose app, Firebase backend and responsive web Admin Console.

## Development branch

- Repository: `uunivanceglobal/univance-platform`
- Working branch: `univance/v1-build`
- Android package: `com.univance.global`
- Firebase project: `univance`
- JDK 17 for Android builds, Node.js 24 for CI/deployment tooling and Node.js 22 for the Cloud Functions runtime, Android SDK 35 and Gradle 8.9

The project is under active implementation. Source checks are run through GitHub Actions. Routine commits do **not** build or publish APKs. The final APK workflow is manual and requires the owner to set the explicit approval input.

## Current Android capabilities in source

- Premium global dashboard with animated globe/network artwork, service cards, bottom navigation and dark/light preference.
- Google Sign-In and Firebase Authentication session wiring (requires local Firebase Android configuration).
- User profile creation and language preference persistence.
- Admin-published content discovery for live destinations, brands, promotions, daily activities and global opportunities.
- Request-based intercity travel form for accounts with server-granted upgraded entitlement.
- Support request creation, live support conversations and attachment links, request/activity history, notification history and FCM message receiver.
- English, Urdu, Arabic, Spanish, Chinese and Hindi translation dictionary foundation; RTL direction for Urdu and Arabic.

The Android app accepts validated internal links using `univance://open?page=PageName` for supported destinations such as `Home`, `Search`, `Notifications`, `Marketplace` and `Help%20%26%20Support`.

## Admin Console

The responsive Firebase-backed Admin Console lives in `admin-panel/`. It supports Google sign-in, active admin verification, scoped navigation, ticket status updates, support replies, managed content and image uploads, announcements, scoped broadcast notifications, Super Admin user access and upgrade entitlement management, and audit-log viewing.

To configure the Firebase Web App:
1. Register a Web App in the existing Firebase project `univance`.
2. Copy `admin-panel/firebase-config.example.js` to `admin-panel/firebase-config.js`.
3. Fill the public Firebase Web App configuration values from Firebase Console. The local file is git-ignored.
4. Enable Google as a Firebase Authentication provider and authorize the Admin Console domain.

## Android Firebase configuration

Keep `app/google-services.json` out of Git. The app applies the Google Services Gradle plugin only when this file is present. For the final APK workflow, add a GitHub repository secret named `GOOGLE_SERVICES_JSON` containing the base64-encoded complete Android configuration file. The release workflow validates the project ID and Android package before building.

A stable signing key is required for an installable release that can receive future in-place updates. Add protected repository secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`. The workflow prints the key fingerprints so the SHA-1 and SHA-256 can be registered in Firebase Authentication. Never upload the keystore into the repository.

The Google OAuth Web Client ID used by Android is configured in the app. Register the final debug/release SHA-1 and SHA-256 signing fingerprints in Firebase Authentication before testing sign-in on device.

To create a release keystore locally (keep it backed up securely and never commit it), run:

```bash
keytool -genkeypair -v -keystore univance-release.keystore -alias univance -keyalg RSA -keysize 4096 -validity 10000
base64 -w 0 univance-release.keystore
```

On Windows PowerShell, use:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes('univance-release.keystore'))
```

Store the base64 output and keystore passwords only in the four protected `ANDROID_KEYSTORE_*` GitHub Actions secrets. Keep the original keystore file in a secure backup; the same signing key is needed for future in-place app updates.

## Backend and deployment

Cloud Functions source: `backend/functions/src/index.ts`.

Cloud Functions deployment requires the Firebase project to be on the Blaze (pay-as-you-go) plan with billing enabled. Review Firebase and Google Cloud usage costs before deploying. Before deployment, create a local `backend/functions/.env.univance` file containing the verified owner's Firebase Auth UID:

```dotenv
UNIVANCE_SUPER_ADMIN_UID=YOUR_VERIFIED_FIREBASE_AUTH_UID
```

Never commit that local environment file, service-account keys, signing keys or passwords. Bootstrap the Super Admin only after confirming the UID belongs to the owner.

From the repository root, deploy after reviewing the target Firebase project and current rules:

```bash
firebase deploy --only functions,firestore:rules,firestore:indexes,storage,hosting
```

Firebase Hosting serves the Admin Console from `admin-panel/`. Make sure the local `admin-panel/firebase-config.js` exists before deploying Hosting.

For an owner-approved deployment from GitHub Actions, use the manual **Univance Firebase Deployment** workflow and set its `deploy_firebase` input to true. Before running it, add these repository Actions secrets:
- `FIREBASE_SERVICE_ACCOUNT_UNIVANCE`: service-account JSON for the existing Firebase project, with deployment permissions.
- `UNIVANCE_SUPER_ADMIN_UID`: the verified owner's Firebase Authentication UID.
- `FIREBASE_WEB_CONFIG_JSON`: the Firebase Web App configuration JSON (public client config, not a service-account key).

The workflow writes local deployment configuration only during the runner job and does not commit credentials or config files. It is separate from the Android APK workflow.

## Product integrity constraints

- Streaming is watch-only and only configured authorized destinations may be shown.
- Ticketing is an enquiry workflow, not instant issuance or a fare/availability guarantee. Univance does not collect advance payment in this flow.
- Upgraded entitlements are granted only by Super Admin through server-side functions.
- Discovery opportunities do not promise earnings. Daily activity participation does not award money or points until a published rewards policy exists.
- Brand assets and live-stream destinations must be legitimate and must not imply unauthorized partnerships.
- No service-account credentials or private signing keys belong in the repository.

See `docs/implementation-status.md` for the current delivery checklist and remaining verification work.

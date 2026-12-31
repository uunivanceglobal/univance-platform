# Univance

Android-first global services platform with Firebase backend foundations and a planned responsive web admin console.

## Current status

The initial repository contained only this README. The current implementation adds an Android Compose dashboard foundation, initial Firebase rules, and an Android CI workflow. This is **not yet a complete production release**. Google authentication, server-side privileged workflows, admin UI, Cloud Functions, push notifications, ticket submission and end-to-end tests remain outstanding and must not be represented as working.

## Android

- Package: `com.univance.global`
- Kotlin + Jetpack Compose + Material 3
- JDK 17 and Android SDK platform 35 required
- Build: `gradle assembleDebug`
- APK output: `app/build/outputs/apk/debug/app-debug.apk`

A GitHub Actions workflow builds and uploads the debug APK when it succeeds.

## Firebase setup

Firebase project: `univance`. Keep `google-services.json` out of Git. Add it locally at `app/google-services.json` and configure the Google Services Gradle plugin before enabling Firebase SDK integrations. For CI, add repository secret `GOOGLE_SERVICES_JSON` containing the complete JSON. Register debug and release SHA-1/SHA-256 fingerprints in Firebase before Google Sign-In can work.

Deploy rules with Firebase CLI only after reviewing them against the final data model:
`firebase deploy --only firestore:rules,storage`.

## Security

The included rules are an initial deny-by-default foundation, not a completed security audit. Bootstrap the first Super Admin only through a trusted server-side process after verifying the owner's Firebase identity. Never grant roles from the Android client. Do not put service-account keys, signing keys, or passwords in this repository.

## Product constraints

- Streaming is watch-only and requires authorized destinations and licensing.
- Ticketing is request-based; no prices, availability, transport partner or pickup guarantee is represented.
- Upgrade entitlements and rewards remain disabled until policy and server-side grant flows are defined.
- Marketplace brand display requires legitimate assets and must not imply endorsement.

See `docs/implementation-status.md` for delivered foundations, outstanding work and external requirements.

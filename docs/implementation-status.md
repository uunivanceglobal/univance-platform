# Univance implementation status

This document is updated as repository work is completed. A checked item means source code is present; it does not imply production deployment or live-service verification.

## Implemented in the current development branch
- Android Kotlin + Jetpack Compose application foundation.
- Premium dark-first global dashboard with a custom animated globe/network hero, branded launcher icon, feature cards, active announcement ticker, global content search, bottom navigation, internal deep links and light/dark preference.
- Accessibility foundations: user-adjustable text scaling, larger touch controls, screen-reader labels on key controls and animated empty states.
- Persisted language preference with expanded translations for English, Urdu, Arabic, Spanish, Chinese and Hindi, including RTL layout for Urdu and Arabic; full screen-by-screen localization still needs completion.
- Feature destinations for authorized watch-only streaming links, upgraded-account travel requests, upgraded-only global opportunities, per-brand marketplace detail/catalogue pages, daily activity participation and history, promotions, support and profile.
- Explicit non-misleading states for services that have no licensed provider, configured catalog, reward policy or operational availability.
- Backend callable functions for secure Super Admin bootstrap, admin assignment, user upgrade/account controls, validated travel enquiry creation/status, support ticket creation/replies/attachments, activity participation, announcements, app update policy, managed content and FCM device registration/push delivery.
- Admin backend checks active status and scoped permissions; protected Super Admin target cannot be changed through admin assignment.
- Firestore rules deny direct client writes to privileged collections and protect entitlement fields.
- Storage rules limit support uploads by owner, file type and size, permit scoped content administrators to upload managed images, and protect support attachments.
- Responsive Firebase-backed Admin Console with Google authentication, first-owner bootstrap, role verification, permission-aware navigation, ticket/support conversation and attachment views, managed image uploads, content/brand management, announcements and broadcast notifications, user upgrade/account management, app update policy and audit views.
- Firebase Hosting configuration for the Admin Console and a local-only web Firebase config template.
- Firestore composite indexes for admin and user notification/request-history query paths.
- Opt-in anonymous analytics setting; collection is disabled by default and can be enabled or disabled in Profile.
- CI syntax-checks the Admin Console JavaScript module, runs Admin Console integration smoke tests, verifies every Firebase callable referenced by Android and the Admin Console is exported by the backend, type-checks backend TypeScript and compiles Android Kotlin.
- CI compiles Android Kotlin, type-checks the Node.js 22 Cloud Functions source, runs Admin Console and client/backend callable contract tests, and runs Firestore/Storage emulator security tests without generating an APK. The GitHub Actions toolchain uses Node.js 24; the deployed Cloud Functions runtime remains Node.js 22. Final signed release APK build is a separate manual workflow input requiring explicit owner approval. Final signed release APK build is a separate manual workflow input requiring explicit owner approval.
- A separate manual Firebase deployment workflow is available and requires owner approval plus protected service-account, Web App config and Super Admin UID secrets.

## Still being implemented / verified
- Live-device verification of Google Sign-In, Firebase Auth, FCM delivery and account session behaviour after Firebase configuration is installed.
- Full screen-by-screen localization and RTL review for all supported languages.
- End-to-end Admin Console verification against the deployed Firebase project, including role scopes, content image upload and all privileged workflows.
- User-side support attachment preview/open testing across real Android devices and networks.
- Operational settings expansion and review of audit metadata and admin management workflows.
- App update, opt-in analytics and crash diagnostics verification on a real install.
- Device-size, accessibility, offline/slow-network and full UI regression tests.
- Deployment and live Firebase integration verification.

## External configuration / real-world dependencies
- A Firebase Web App configuration is needed for Admin Console sign-in; admin-panel/firebase-config.example.js is the template. The local firebase-config.js is intentionally ignored by Git.
- Android Firebase configuration must be supplied securely before native sign-in and Firebase runtime features can be activated. Do not commit service-account keys or private credentials.
- Register final debug/release signing SHA-1 and SHA-256 fingerprints with Firebase.
- The verified owner's Firebase Auth UID must be configured as UNIVANCE_SUPER_ADMIN_UID before Super Admin bootstrap.
- Cloud Functions, Firestore rules/indexes, Storage rules and Hosting must be deployed to the existing Firebase project.
- Licensed streaming destinations, transport partners, published reward policy, privacy/terms and any brand asset permissions must be supplied before those real services can be advertised as available.
- A protected Android release signing key is required for a signed release APK; the final workflow expects ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS and ANDROID_KEY_PASSWORD secrets. No signing key should be committed to the repository.

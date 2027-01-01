# Univance implementation status

This document is updated as repository work is completed. A checked item means source code is present; it does not imply production deployment or live-service verification.

## Implemented in the current development branch
- Android Kotlin + Jetpack Compose application foundation.
- Premium dark-first global dashboard with a custom animated globe/network hero, feature cards, active announcement ticker, global content search, bottom navigation and light/dark preference.
- Accessibility foundations: user-adjustable text scaling, larger touch controls, screen-reader labels on key controls and animated empty states.
- Persisted language preference with starter translations for English, Urdu, Arabic, Spanish, Chinese and Hindi, including RTL layout for Urdu and Arabic; translation coverage is still being expanded.
- Feature destinations for authorized watch-only streaming links, upgraded-account travel requests, global opportunities, per-brand marketplace detail/catalogue pages, daily activity participation, promotions, support and profile.
- Explicit non-misleading states for services that have no licensed provider, configured catalog, reward policy or operational availability.
- Backend callable functions for secure Super Admin bootstrap, admin assignment, user upgrade/account controls, travel enquiry creation/status, support ticket creation/replies/attachments, activity participation, announcements, app update policy, managed content and FCM device registration/push delivery.
- Admin backend checks active status and scoped permissions; protected Super Admin target cannot be changed through admin assignment.
- Firestore rules deny direct client writes to privileged collections and protect entitlement fields.
- Storage rules limit support uploads by owner, file type and size, and permit active administrators to read support attachments.
- Responsive Firebase-backed Admin Console with Google authentication, first-owner bootstrap, role verification, ticket/support conversation and attachment views, content/brand management, announcements, user upgrade/account management, app update policy and audit views.
- Firebase Hosting configuration for the Admin Console and a local-only web Firebase config template.
- Firestore composite indexes for admin and user notification/request-history query paths.
- Opt-in anonymous analytics setting; collection is disabled by default and can be enabled or disabled in Profile.
- CI syntax-checks the Admin Console JavaScript module as well as backend TypeScript and Android Kotlin.
- CI now compiles Android Kotlin, type-checks backend, syntax-checks the Admin Console and runs Firestore/Storage emulator security tests without generating an APK. Final signed release APK build is a separate manual workflow input requiring explicit owner approval.

## Still being implemented / verified
- Native Google Sign-In and Firebase Auth session flow in Android.
- More complete repository/state architecture and real-time data refresh for user profile, content, notifications, history and support.
- Working ticket request UI submission, eligibility checks and status tracking.
- FCM token registration and push notification dispatch.
- Complete localization across every screen and RTL verification.
- Admin Console permission-aware navigation and end-to-end workflows.
- Support attachment preview/retrieval for users and further end-to-end attachment testing.
- User management, audit metadata review and operational settings.
- App update notice flow, analytics/technical monitoring with privacy controls.
- Unit, rules-emulator, integration, UI, accessibility, offline and device-size tests.
- Deployment and live Firebase integration verification.

## External configuration / real-world dependencies
- A Firebase Web App configuration is needed for Admin Console sign-in; admin-panel/firebase-config.example.js is the template. The local firebase-config.js is intentionally ignored by Git.
- Android Firebase configuration must be supplied securely before native sign-in and Firebase runtime features can be activated. Do not commit service-account keys or private credentials.
- Register final debug/release signing SHA-1 and SHA-256 fingerprints with Firebase.
- The verified owner's Firebase Auth UID must be configured as UNIVANCE_SUPER_ADMIN_UID before Super Admin bootstrap.
- Cloud Functions, Firestore rules/indexes, Storage rules and Hosting must be deployed to the existing Firebase project.
- Licensed streaming destinations, transport partners, published reward policy, privacy/terms and any brand asset permissions must be supplied before those real services can be advertised as available.
- A protected Android release signing key is required for a signed release APK; the final workflow expects ANDROID_KEYSTORE_BASE64, ANDROID_KEYSTORE_PASSWORD, ANDROID_KEY_ALIAS and ANDROID_KEY_PASSWORD secrets. No signing key should be committed to the repository.

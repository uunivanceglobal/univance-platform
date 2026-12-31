# Implementation status

## Implemented in this repository
- Android Gradle project and package `com.univance.global`.
- Compose dashboard with primary service sections and explicit Coming Soon / locked states.
- Basic language selector UI (English, Urdu, Chinese, Hindi); full localization is not yet wired.
- Initial Firestore and Storage rules.
- Android debug build workflow and secret-safe .gitignore.

## Not yet implemented or verified
- Google Sign-In, Firebase Auth session persistence and logout.
- Firestore-backed user/content repositories and entitlement enforcement.
- Ticket request creation, tracking, notifications and admin responses.
- Cloud Functions, FCM token registration and notification dispatch.
- Responsive web admin panel, server-enforced admin APIs, permission management and audit logs.
- Central search, support threads, history, admin content management.
- Automated unit, rules, integration and UI tests.
- Successful CI run and downloadable APK.

## External requirements
- Firebase project access and `google-services.json` supplied through a protected secret.
- Firebase SHA-1/SHA-256 signing fingerprints for Google authentication.
- Verified owner Firebase UID for secure Super Admin bootstrap.
- Authorized streaming rights or embed destinations.
- Transport partner operations and service terms for ticket fulfillment.
- Legal approval, privacy policy, terms, data-retention and support-upload policy.
- Brand logo usage permissions where applicable.
- Android release signing key stored outside source control.

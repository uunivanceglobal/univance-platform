# Univance backend

Firebase Cloud Functions v2 source for trusted operations.

## Callable workflows in source
- Secure first Super Admin bootstrap using the configured owner UID.
- Super Admin admin-role assignment and scoped permission checks.
- Super Admin upgrade entitlement and account enable/disable controls.
- Ticket enquiry creation, server-side eligibility checks and status transitions.
- Support ticket creation and authenticated conversation replies.
- Admin-published content create/update/remove for brands, catalog, promotions, activities, live destinations and discovery opportunities.
- Single-active-announcement replacement transaction.
- FCM device token registration and ticket/support push notifications.
- Daily activity participation records without enabling unapproved rewards.
- Audit log entries for privileged changes.

## Deployment configuration

The Firebase Functions source is `backend/functions`. Create a local `.env.univance` file in that directory with:

```dotenv
UNIVANCE_SUPER_ADMIN_UID=YOUR_VERIFIED_FIREBASE_AUTH_UID
```

This UID must be verified as the owner's Firebase Authentication UID. Never commit the file or any service-account private key.

## Security

The Android client cannot assign roles or upgraded entitlements. Every privileged callable verifies Firebase Authentication, active admin status, and required permission scope. Firestore and Storage rules deny direct client writes to privileged collections. Super Admin protection and audit logging are enforced server-side.

These functions are source code and have not yet been deployed to the live Firebase project. Deployment and end-to-end authorization testing remain required.

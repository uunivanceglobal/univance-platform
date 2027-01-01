# Univance backend

This directory is reserved for trusted server-side operations.

## Required services
- Firebase Authentication identity verification.
- Super Admin bootstrap callable function, restricted to a verified owner UID configured outside source control.
- Admin role and permission checks on every privileged operation.
- Ticket request status transitions and notification dispatch.
- Single-active-announcement transaction.
- Support ticket messaging and audit logging.

## Security requirements
Never grant admin or upgraded entitlements from an Android client. Never store service-account credentials in this repository. Use Firebase Functions runtime credentials and environment/secret configuration. Validate all inputs and ownership on the server.

No production functions are claimed as implemented yet.
# LFC Rebirth — Build and Scope Plan
Status: development scope amended by owner | Version 0.0.1 | Transaction 000.01

## Governing directives
Rule 1: If LFC can own it, we own it.
Rule 1.1: If it has not been built, then we adapt an existing outside item UNTIL one can be built to serve its purpose by us.
Use LFC-owned application frameworks and payment platform; document transitional dependencies, licensing, interfaces and replacement criteria. Use established safe cryptographic implementations and required platform APIs. Permitted technologies include Java, HTML, Python, C, C+, C++, JS, EJS, CSS, Node and others as appropriate; C+ remains pending clarification. Final network configuration TBD as needs arise; self-hosted services, direct encrypted connections and proxy avoidance where practical. Clean-room rebuild, no legacy code dependencies.
## Integration and security
Registration owns attendee profiles, tickets, orders, payments, badges and admission. Staff owns events, personnel, permissions and operations. Website is one browser interface with attendee and staff sides. Native clients consume versioned authenticated APIs, never access backend databases directly. API and identity standards remain provisional; agree contracts before integration. Backend enforces event-scoped permissions; use secure OS credential storage, short-lived sessions, staff MFA, revocation and audit. No production secrets or real personal data in public repositories, fixtures or logs. No direct card handling; use LFC payment service, with live settlement gated on compliance and network arrangements. Offline datasets must be minimal, encrypted, expiring and device-scoped; queued writes use idempotency, conflict resolution and audit. No unrestricted offline privileged operations.
## Development governance
Transaction 000 approves scope, stack, interfaces and threat model. Each subsequent transaction delivers working code, tests, documentation and rollback notes. No placeholders counted as complete. Independent semantic releases, reproducible builds, pinned dependencies, CI, synthetic fixtures, linked cross-repo PRs and compatible rollout. No production deployment without owner approval. Release gates: clean build, unit/integration/contract tests, authorization and event isolation, dependency/secret scans, accessibility, offline recovery, device loss/revocation, signed distribution and rollback verification.

## Mission
Native Android application connecting to LFC services. Thor approved both attendee and staff experiences within one app on 2026-12-22. Keep separate identity realms, backend audience proofs, sessions, event-scoped privileges and private storage; public information remains accessible without identity. No automatic privilege inheritance or cross-realm credentials. Support phones, tablets and foldables as appropriate. No independent authoritative data store.
## Build roadmap
| Transaction | Deliverable and acceptance |
|---|---|
| 001 | Android project scaffold, reproducible APK build, configuration and emulator/device smoke test. |
| 002 | LFC-owned mobile application framework, navigation, responsive layouts, accessibility and lifecycle handling; rotation/foldable tests. |
| 003 | API clients, identity/session handling, secure OS credential storage, account recovery handoff and event selection; contract and session tests. |
| 004 | Public convention information, schedules, maps and announcements from authoritative services; cache freshness and offline read tests. |
| 005 | Attendee account, registration, ticket selection and LFC checkout handoff; no direct card handling; end-to-end sandbox tests. |
| 006 | Attendee digital badges, receipts and registration history; revocation, privacy and offline display tests. |
| 007 | Notifications, preferences and emergency announcements; consent, delivery and duplicate handling tests. |
| 008 | Staff mode: MFA, device enrollment, event-scoped roles, dashboard and assignments; backend authorization tests. |
| 009 | Staff scanning, check-in and operational tools; duplicate scans, revoked badges and permission tests. |
| 010 | Offline encrypted cache, queued authorized operations, conflict resolution and synchronization; network loss and device revocation drills. |
| 011 | Signed APK/AAB distribution, update/rollback strategy, accessibility, battery/network performance, security and device compatibility testing. |
## Exclusions and open decisions
Owner approved both attendee and staff development scope; this does not authorize production issuer, actual enrolment, live payments, official signing, deployment or device acceptance. Real notification transport and offline operation policy remain gated. Java and other suitable Android languages are candidates; minimum Android version, distribution channels, notification transport, signing, offline permissions and device support TBD. Use platform APIs where necessary under Rule 1.1; document replaceable dependencies. No direct card processing, independent identity authority or iOS implementation.

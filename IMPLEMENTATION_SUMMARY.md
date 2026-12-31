# Implementation status against merged master specification v3

This branch extends the existing Student and Parent portals without discarding the original pages. It introduces a warm ivory/cypress/brass visual identity and professional responsive staff workspace, a public landing screen, account settings and consistent role routing.

## Implemented and connected to local H2-backed REST APIs

- Development seed accounts for ten roles, role-restricted routes/APIs, institution scope, explicit faculty and coordinator class scope, HOD department filtering and leadership summary views.
- Student/parent academic records, attendance, QR recording, timetable, notices, assignment status, placement applications, campus requests and fee records.
- Staff attendance, assignment grading, timetable scheduling, notice publication, placement drives and application status, project review, exam marks entry/two-person verification, service-request status, admin account creation, guardian linking and audit history.
- Removed browser-only parent payment/receipt simulation and local-storage request simulation. Fee status and guardian requests now originate from backend state.
- Removed local process execution of submitted student code. Configurable isolated Judge0 adapter.
- Fixed cross-tenant/closed placement application checks, assignment scope and deadline checks, student self-approval of projects and self-edit of guardian email.
- Responsive shared theme and staff navigation, public landing page, sign-in, staff/student settings, data-driven staff metrics and searchable data tables.

## Partially implemented / requires further work

- Payments: Razorpay hosted payment link initiation and HMAC-signed webhook processing with duplicate protection. Credentials and live provider tests absent. Need real reconciliation, retry/reissue after expiry, refund approval and sequential official receipts.
- Coding: Judge0 adapter present, but no configured/verified judge, hidden test case/contest server or provider integration acceptance.
- Exam results: draft/independent verification works for a simple example policy, but exam schedule, hall ticket/seat allocation, assessments, revaluation, official grading policies and university exports require server workflows. Legacy screens contain illustrative/static schedules.
- Projects: basic guide/coordinator/HOD state transitions/audit. Milestones, team identity verification, rubric, weekly updates, showcase and repository filters are incomplete. Previously seeded projects lack verified guide IDs.
- Student services: verified requests/status workflow, no signed certificate storage or official PDF verification.
- Public college site: landing and portal access only, not full site CMS/admissions workflow.
- Onboarding: staff/parent account and guardian mapping, not self-registration, student bulk import or promotion.
- Notifications: in-app only; no actual SMS, WhatsApp, Firebase or email.
- Attendance: QR tokens expire, cryptographic identity and class scope checked. A student sharing a live token can still bypass physical presence; multi-instance token keys, session revocation, duplicate-race handling and campus-location policy need hardening. The demo timetable/attendance datasets aren't an official college schedule.
- Tenant readiness: institution is checked at API/service boundaries on newly connected flows; not comprehensive database row-level security or a completed tenant-ready production schema.

## Not implemented

Google/Microsoft SSO, mandatory MFA, distributed session revocation and rate limits; complete admissions, recruiter self-service, full LMS/tests with proctoring, library, hostel, transport/GPS, alumni, leave and payroll, accreditation/OBE, AI insights, complete grievance escalation, calendar integration, dedicated documents/object storage, PWA offline support, Redis, full analytics, automated academic rollover, backups and operational monitoring. The old UI includes illustrative content in some student/parent pages and must be reviewed before real use.

## Verification

Run `mvn test` in backend and `npm ci && npm run build` in frontend. Automated checks cover core role security, faculty scope, attendance across portals, guardian linking, notice publication, parent request persistence, project-review permissions, payment HMAC and repeated delivery, QR class checks/duplicates, and separation of exam mark entry/verification. These tests use a seeded H2 database. They do not establish production readiness, full accessibility compliance or live provider interoperability.

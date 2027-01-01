# CampusConnect — implementation status against merged master specification v3

This branch builds on commit 6839654, preserves the original student/parent/staff portals and expands the single-college product to all 18 authenticated roles. It adds a responsive cypress, ivory and brass campus workspace, role-filtered navigation, protected API actions, database-backed records, public admissions and public document-verification routes. It is a **development/testable application**, not a production-certified college ERP or a completed acceptance test of every requirement in the 51-section v3 specification.

## Module coverage

| Specification area | Implemented in this source | Further acceptance / implementation |
|---|---|---|
| Public website and admissions | Public landing, intake/application, private tracking token, verification, closed-intake merit offers, manually verified matriculation | Full college CMS, uploads, applicant identity verification, institutional quotas, admission payment and reconciliation |
| Identity and 18 roles | Local development accounts, JWT role routing, institution-scoped services, account lockout, session revocation, encrypted TOTP enrollment and replay checks, required privileged MFA in prod | SSO, verified onboarding, forced password rotation, recovery, distributed rate limits, full permission/security audit |
| Academic core | Existing student, parent, faculty, coordinator, HOD, principal, management workflows; live marks, timetable, assignments, QR attendance | Official academic policies, campus-location verification, durable QR signing across instances, comprehensive accessibility and regression testing |
| Examinations | Scheduled examinations/overlap checks, seat allocation, eligibility checks, published marks, revaluation request/fee/review | Official hall-ticket and grade-card formats/signatures, semester-specific eligibility, university exports and marking rules |
| Learning | Author/publish courses and lessons, enrollment/progress, timed assessments, shuffled questions/options, autosave, flag logging and auto-submit/score | Multimedia storage, advanced question types, rubric/manual subjective grading, accommodation and proctoring review |
| Coding | Existing editor, problem authoring, hidden/sample tests, timed availability, persisted verdict history; isolated Judge0 adapter | Configured/verified judge, full contests, leaderboard, anti-plagiarism, load testing |
| Projects | Guide/coordinator/HOD approval, milestones, weekly progress, evidence review and approved showcase | Verified team memberships, complete rubric, repository uploads/integration |
| Placement/recruitment | Existing drives and application status; recruiter company/job approval, applicant consent and scoped candidates | Institute-specific eligibility, recruiter verification/interviews/offer reconciliation and placement policy |
| Library | Catalogue, copies, reserve/issue/renew/return, overdue fee records | ISBN/barcode integrations, acquisition and inventory audit, college fine/renewal policy |
| Hostel | Room capacity, allocation, outpass/maintenance requests and ledger charges | Room transfers, visitor/security integration, mess and occupancy policies |
| Transport | Routes, stops, allocation, fee charges, authorized manually reported vehicle position | Real GPS device/app, maps, geofencing and telemetry freshness |
| Alumni | Alumni profiles, verification, mentoring and referral records | Membership, donation and reunion processes, verified real connectivity |
| Grievance | Confidential complaints, role-scoped handling, status and response, deadline | Committee-specific case workflow, escalation jobs, anonymous safe reporting process |
| Events | Create events, limited registrations, scoped calendars/records | Calendar provider synchronization and attendance/check-in |
| Finance | Ledger charges and aggregates; hosted Razorpay payment link and verified webhook from prior branch | Live test credentials, reconciliation/refunds, sequential official receipts, Tally/accounting |
| Faculty HR | Leave requests and two-step approval, externally sourced payroll entry and approval | Leave balance policies, attendance/HR integration, real payroll/pay-slip and Tally exports |
| Documents | Record issuance, verification code/token, public verification, print/QR | Signed PDF/object storage/DigiLocker and revocation lifecycle acceptance |
| Master data | Admin CSV preview/import (valid rows, row errors, generated temporary credentials), manually verified promotion/hold records | Full master-data CRUD, large imports/export, policy-driven rollover, archive and rollback |
| Accreditation and insights | Course outcome and program outcome mapping, recorded assessment evidence, calculated attainment, rule-based academic warning summaries | Official NBA/NAAC/NIRF exports, validated attainment rules, data completeness, ML (not implemented) |
| System administration | Restricted system metadata and scoped role access | Operational health, delegated provisioning, backups/restores, incident management |
| UI / PWA | Responsive campus workspace, role-specific forms and tables, status feedback, manifest/icon | Full browser/device/a11y acceptance, complete individual bespoke module screens, offline service worker and notifications |

## Integration requirements

See README and .env.example for local and provider configuration. Student/parent/staff data is persisted in the selected backend database, with seed demo data in the H2 development profile. PostgreSQL is configured but production PostgreSQL has not been exercised here; schema generation is not a substitute for reviewed, versioned migrations. Real payments and isolated judge execution must be tested with actual test providers. No external SSO, cloud storage, live GPS, email/SMS/WhatsApp/FCM, DigiLocker, Tally or university integrations are claimed.

MFA uses an encrypted authenticator secret, replay rejection and password-based first enrollment. For production use configure an independent persistent 32-byte encryption key, verify the account holder before enrollment, and establish an audited recovery and key-management policy. Do not deploy demo users or real student data with the development profile.

The application retains older screens and legacy illustrative content outside the upgraded workflows; review all data sources and UI before institutional use. The new workspace is a functional shared design, not a claim that every v3 page has a bespoke design. Parent exam navigation uses database-backed schedules instead of the old sample calendar. Some functions use a single-instance database lock and unpaginated institution-scoped queries; production load, distributed concurrency, performance, security, privacy, backups and accessibility are separate acceptance gates.

## Verification

Run `mvn test` under backend and `npm ci && npm run build` under frontend. The automated tests exercise local H2 workflows and negative access/validation cases; they do not demonstrate live provider interoperability, production data safety or full visual regression coverage. The production frontend build may report large JavaScript chunks, especially the isolated coding workspace. CI also runs these checks when pushed.

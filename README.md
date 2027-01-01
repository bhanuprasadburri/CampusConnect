# CampusConnect — College Digital Ecosystem

CampusConnect is a single-college, role-based application built with React, TypeScript, Spring Boot, Spring Security and JPA. This branch extends the integrated campus-core release to all 18 authenticated roles and adds 20 database-backed campus workspaces. It is **not** a complete implementation of all four releases in the merged v3 documentation and must not be deployed with real student, financial or examination data until the remaining security and operations requirements are met.

## Quick start (local development)

Requirements: JDK 17+, Node.js 20+ and Maven 3.9+. H2 is automatically seeded in the `dev` profile; no external database or credentials are required. Demo data is fictional/testing data (including existing sample profiles), and resets on backend restart.

Terminal 1:

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Linux/macOS:
```sh
cd backend
mvn spring-boot:run
```

The backend listens on **http://localhost:8088**. Development API documentation is at http://localhost:8088/swagger-ui.html.

Terminal 2:

```sh
cd frontend
npm ci
npm run dev
```

Open **http://localhost:5173/welcome** (public landing page), or **http://localhost:5173/login**. Vite proxies /api to port 8088. For a separately hosted frontend, set `VITE_API_BASE_URL` to the backend HTTPS URL including `/api/v1` at build time. Set the backend CORS origins to the exact frontend origins.

## Local demo users

These accounts work **only with the development seed**. On first run, the backend generates and prints separate random demo passwords for students, parents and staff in the local development console. To choose your own local test passwords, set `DEMO_STUDENT_PASSWORD`, `DEMO_PARENT_PASSWORD` and `DEMO_STAFF_PASSWORD` before starting the backend. Never use these demo accounts or log-generated passwords beyond your own local environment.

| Role | Username | Password category |
|---|---|---|
| Student | 22CS001 | Student |
| Second student | 24CS042 | Student |
| Parent | parent@college.edu | Parent |
| College administrator | admin | Staff |
| Faculty | faculty | Staff |
| Class coordinator | coordinator | Staff |
| Head of department | hod | Staff |
| Principal | principal | Staff |
| Management | management | Staff |
| Placement officer | placement | Staff |
| Examination officer | examination | Staff |
| Admissions officer | admissions | Staff |
| Librarian | librarian | Staff |
| Hostel warden | warden | Staff |
| Transport coordinator | transport | Staff |
| LMS instructor | instructor | Staff |
| Alumni | alumni | Staff |
| Recruiter | recruiter | Staff |
| System administrator | system_admin | Staff |

The demo faculty has CSE-B, semester 5, CS501 scope. The demo coordinator sees that section only; the HOD sees CSE; administrators can create a second exam officer for independent verification.

## Integrated workflows

- Single login, role routing, verified JWT sessions, database identity/status verification, and role/department/class checks.
- Student and linked guardian portals with live academic records, attendance, timetable, assignments, fee ledger, notices, placement and requests.
- Staff dashboards with scoped records, search, responsive layouts, and real API actions.
- Faculty attendance updates, 24-hour edit guard, rotating 30-second QR tokens with duplicate protection, student camera/image scan, and immediate student/guardian visibility. QR tokens are local-instance signed; a code can still be shared and is not proof of physical presence.
- HOD/admin timetable scheduling with overlapping room, faculty and same-class conflict checks (single backend instance).
- Principal/admin/HOD publishing of notices and in-app student notifications.
- Faculty assignment grading; placement officer drive creation and allowed application-stage transitions; department/admin service-request review; verified parent requests.
- Admin staff/parent account provisioning and guardian-link verification; authenticated audit trail for staff changes.
- Project proposal → assigned guide approval → coordinator → HOD → work → final submission → final HOD approval. Reviews are audited and visible to students.
- Exam-office marks draft and independent verification/publication. Default demo marks scale is 30 internal + 70 external and a simple illustrative grading policy; replace with official university rules before use.
- Student/parent fee checkout uses a configurable Razorpay hosted Payment Link and signature-verified paid webhook, not client-side simulated payment. The callback does not directly update status. Repeated webhooks are idempotent per verified order; payment link creation uses the fee ID reference. Receipt identifiers are unique, not yet sequential official tax/accounting receipts.
- Coding practice calls a configured isolated Judge0 host; arbitrary student code is never executed on the main web server.

- Admissions, library, hostel, transport, events, confidential grievance, alumni, recruiter, learning and assessments, examination scheduling and revaluation, digital documents, finance, leave, master data and import, coding challenges, project milestones, accreditation, academic insights, payroll and system administration have integrated workspace screens with corresponding backend APIs.
- Password failure lockout, JWT session revocation, encrypted TOTP enrollment and replay protection; mandatory privileged MFA in the production profile.
- Public admissions application and private tracking; public document record verification.

## Provider configuration (optional in dev)

Configure environment variables in the shell/hosting platform (see `.env.example`; Spring Boot does not automatically load a root .env).

### Database

```
SPRING_PROFILES_ACTIVE=prod
SPRING_DATASOURCE_URL=jdbc:postgresql://host:5432/campusconnect
SPRING_DATASOURCE_USERNAME=...
SPRING_DATASOURCE_PASSWORD=...
APP_JWT_SECRET=<base64 encoded random 32+ bytes>
APP_MFA_ENCRYPTION_KEY=<separate base64 encoded random 32 bytes>
APP_CORS_ALLOWED_ORIGINS=https://your-frontend.example
```

Production profile uses PostgreSQL, disables H2 console and Swagger and does not seed demo accounts. Hibernate `ddl-auto:update` is retained for development compatibility; **create reviewed versioned migrations, backups and a provisioning process before connecting production records.** The older schema-postgres.sql is a legacy starter schema, not a complete migration for this branch. PostgreSQL profile configuration is provided but PostgreSQL itself has not been integration-tested here.

### Payments (Razorpay)

Set `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, and `RAZORPAY_WEBHOOK_SECRET` on the backend only. Start with Razorpay test credentials. Configure HTTPS webhook `POST /api/v1/payments/webhook` for `payment_link.paid`. Use the same webhook secret on both ends. See [Payment Links API](https://razorpay.com/docs/api/payments/payment-links/) and [webhook validation](https://razorpay.com/docs/webhooks/validate-test/). Leave variables blank to disable online payments safely.

The adapter validates raw webhook HMAC, currency, exact amount, reference and stored payment-link ID, then writes the fee ledger and audit event transactionally. Live payment links, cancellation/reissue, reconciliation, refunds and official accounting receipts need test-account acceptance and finance approval. Do not enable live keys yet.

### Coding (Judge0)

Set `JUDGE0_BASE_URL` to your isolated Judge0 CE API base, and `JUDGE0_AUTH_TOKEN` if required. The adapter uses synchronous submissions (`wait=true`), standard CE language IDs, a bounded queue and requested CPU/memory/network limits. Confirm these settings on the actual Judge0 host; the provider must enforce container isolation. No live Judge0 instance is bundled.

## Tests and builds

```sh
cd backend && mvn test
cd ../frontend && npm ci && npm run build
```

GitHub Actions also runs Java tests and the TypeScript/Vite build. See [implementation status](IMPLEMENTATION_SUMMARY.md) for remaining requirements and known limitations.

## Security boundaries

Use development only until production SSO, verified MFA onboarding/recovery, distributed rate limiting, institutional provisioning, comprehensive auditing/permissions, versioned DB migrations, load/penetration tests and data privacy review are implemented and accepted. TOTP can be enabled locally from the sign-in screen; configure a persistent encryption key for any persistent database (the default development key is process-local). Do not publish H2 or demo credentials to a public deployment. Production JWT secrets must be newly generated; do not reuse the old committed example.

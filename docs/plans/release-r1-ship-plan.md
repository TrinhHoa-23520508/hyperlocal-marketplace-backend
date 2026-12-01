# Release R1 ship plan (all remaining modules)

Status: **v1, 2026-12-01, approved** (S-1 local WIP commits, S-2 approval per module; S-3..S-5 open). Deadline: **2026-12-12**, every R1 feature shipped with a green build, tests, contract, OpenAPI, Postman and frontend prompts. SOT: `docs-local/SRS_Hyperlocal_Marketplace_LaTeX/`. Re-read the exact passages at the start of every phase (skill `nearby-feature-delivery`, golden rule 1).

## 1. Gap matrix: SRS R1 scope against the code (2026-12-01)

The FR and UC lists come from `ch3_features.tex` (`^FR-xx-nn &` rows) and `appC.tex` (`^UC-xx-nn &` rows). Status comes from the code, the migrations and `references/01-project-status.md`.

| Group | R1 FRs | Built | Gap |
|---|---|---|---|
| Identity (FR-ID) | 01–05, 07, 08, 11–16, 18–20 | All, plus 09 early | 12/13: score, tier, reviews, response rate (ID-W2, Reputation); `locality_name` source (X-W1) |
| Area (FR-AR) | 01–10 | All | NFR-07 load test; `IP_MISMATCH` soft signal (no GeoIP) |
| Listing + Discovery (FR-LS, FR-DC) | LS-01..04, 06..14; DC-01..08, 12 | All | LS-W7 seller score/tier (Reputation); LS-W8 Report button, seller card; LS-W9 moderator removal (Moderation); NFR-05 load test |
| Chat + Notification (FR-CH, FR-NT) | CH-01..08, 11, 12; NT-01..06 | All | CH-W1 payment system messages; CH-W2/W3 report and transcript (Moderation); NT-W2/W3/W4 payment, review and moderation notifications; NT-W5 worker role |
| Transaction (FR-TX) | 01, 03–15 | T0–T5 done (**not committed**) | **T6**: `docs/api/transaction-api.md`, OpenAPI, Postman, checklist 07, report. TX-W1..W3 disputes (Moderation); TX-W4/W5 penalties and review window (Reputation) |
| Payment (FR-PM) | 01–10, 12 | **Nothing** (plan v1.1 approved) | Whole module: V18, ledger, VietQR, Safe Payment with VNPAY, IPN, release, payout, refund, history, limits; UC-PM-01..07, UC-SY-13; screens A22–A25; ID-W3 payment part, CH-W1 payment part, NT-W2 |
| Reputation (FR-RP) | 01–09, 11 | **Nothing** (empty package, stale V6 tables) | Whole module: plan, migration, calculator (appD "Điểm uy tín"), reviews, publication job UC-SY-04, recompute UC-SY-01 (events + nightly 03:00), tiers (OI-05), A26; closes ID-W2, LS-W7, LS-W8 seller card, TX-W4, TX-W5, NT-W3 |
| Moderation (FR-MD) | 01, 02, 03, 05, 06, 07, 09 | Sanctions only (suspend/ban in identity) | Plan, `moderation` module, reports (UC-SP-01), queue (UC-AD-02), penalties, appeals (UC-SP-04, UC-AD-05), disputes (UC-SP-02/03, UC-AD-06), User 360 (UC-AD-07); closes CH-W2, CH-W3, LS-W8 Report, LS-W9, TX-W1..W3, PM-W1, NT-W4; OI-07 |
| Admin console (FR-AD) | 01 TOTP, 02 RBAC, 03 audit log, 04 statistics (C), 09 finance | Admin user search and sanctions; `audit_log` writes | TOTP login (UC-AD-01), `user_roles` RBAC with Moderator / Finance Operator / Support Agent / Super Admin (UC-AD-17), audit log read API (UC-AD-16), statistics (UC-AD-15), finance operations W08 (UC-AD-08, PM-W2) |
| Platform | NFR-12, NFR-20, ADR-12 | Per-feature limits; jobs idempotent | X-W2 ShedLock; X-W3 global public-read limit; NT-W5 / PM-W5 worker role |

Out of R1 and not built unless asked: TX-02, PM-11, PM-13, RP-10/12/13, MD-04/08/10, AD-05..08/10, ID-06/10/17, CH-09/10, LS-05/15, DC-09..11/13, UC-SY-07/08/09/14/17.

## 2. Dependency order

```
transaction (T6) ──► payment (P0–P6) ──┐
        │                              ├──► moderation + admin (M0–M6) ──► release hardening
        └──────► reputation (R0–R6) ───┘
```

- Payment and Reputation both depend only on `transaction` and earlier modules, so they can be **built in parallel**.
- Moderation closes rows of Payment (`payment.RefundRequests`, PM-W1), Reputation (hide/overturn reviews, FR-RP-11) and Transaction (`TransactionHold`), so it comes after both.
- **Cycle check (to settle in the Moderation plan):** Reputation must react to `ReportUpheld`, `ReviewHidden` and `DisputeResolved` from Moderation, and Moderation must read and hide reviews. Recommended: Reputation owns the SPI `reputation.ReviewModeration` (hide, restore, read for the W03 report view) that Moderation calls; Reputation never listens to Moderation. Moderation passes outcomes through that facade, the same way Reputation pushes scores into listing (`SellerScores`).

## 3. Schedule (11 working days)

| Day | Date | Track A (main tree) | Track B (parallel agent) |
|---|---|---|---|
| 1 | Tue 12-01 | Gap analysis, this plan; verify the build of T0–T5; **T6 contract** | Reputation plan (read-only SRS work) |
| 2 | Wed 12-02 | Payment P0 (V18, params, error codes, AES key, banks) + P1 domain (ledger property test) | Moderation + Admin plan (read-only) |
| 3 | Thu 12-03 | Payment P2 (methods, payout account, VietQR, Safe Payment, VNPAY adapter, IPN, refund, payout jobs) | Reputation R0 + R1 (V19, calculator pure function with the appD table) |
| 4 | Fri 12-04 | Payment P2 cont., P3 (facades, ID-W3 payment part) | Reputation R2 (reviews, publication UC-SY-04, recompute UC-SY-01) |
| 5 | Sat 12-05 | Payment P4 web, P5 chat rows (CH-W1, NT-W2) | Reputation R3–R4 (SPIs: `ProfileReputation`, `SellerScores`; web A26) |
| 6 | Sun 12-06 | Payment P6 contract, VNPAY sandbox manual test (needs your account) | Reputation R5 contract; close ID-W2, LS-W7, TX-W4/W5, NT-W3 |
| 7 | Mon 12-07 | Moderation M0–M1 (V20, reports, appeals, disputes domain) | Admin A0–A1 (`user_roles`, TOTP enrolment and login, audit log read) |
| 8 | Tue 12-08 | Moderation M2 (queue, penalties, sanctions, disputes with hold/refund) | Admin A2 (statistics, finance W08 on `payment.FinanceOperations`) |
| 9 | Wed 12-09 | Moderation M3–M4 (facades, web, close CH-W2/W3, LS-W8/W9, TX-W1..W3, PM-W1, NT-W4) | Admin A3 web + contract |
| 10 | Thu 12-10 | Platform: ShedLock (X-W2), global read limit (X-W3), `locality_name` (X-W1, if decided) | Full contract pass: `openapi.yml`, Postman for every module, frontend prompts updated |
| 11 | Fri 12-11 | Release regression: `./gradlew build`, checklist 07 on all new code, Postman runs against `bootRun`, register: every row Closed or explicitly R2 | Release report and acceptance traceability (appI) |
| — | Sat 12-12 | **Ship.** Buffer only | |

Each phase ends with a green `./gradlew build`, the dependency gate (skill step 13), and a stop for your go-ahead (memory: ask between phases). To keep to the dates, you can approve a module's phases as one block.

## 4. How the parallel work runs

- **Planning agents** (Reputation, Moderation + Admin) only read the SRS and the code and write `docs/plans/*.md`. They do not touch the tree otherwise, so they are safe to run in parallel now.
- **Implementation agents** need isolation: two Gradle builds with Testcontainers in one working tree collide (build dir, file locks, Docker ports). Git worktrees start from a commit, and the T0–T5 work is **not committed**, so a worktree would not see it. Pick one (decision S-1).
- **Shared files** that every track edits (`ErrorCodes`, `ApiPaths`, `NearbyBackendApplicationTests`, `openapi.yml`, the status register) are merged by the main session only. Migration numbers are reserved up front: **V18 payment, V19 reputation, V20 moderation, V21 admin (`user_roles`, TOTP), V22 platform (ShedLock)**.

## 5. Decisions to confirm

| # | Question | Recommendation |
|---|---|---|
| S-1 | Parallel implementation needs worktrees, which need a commit of T0–T5 | Let me make a local WIP commit on `feature/payment` (no push) so worktrees can branch from it; otherwise everything runs one module at a time and the schedule has no slack |
| S-2 | Phase approvals | Approve each module's plan once, then I run its phases back to back and stop only at the module's end or on an SRS question |
| S-3 | Admin console scope | Backend APIs for W01–W08/W15/W16 R1 parts plus an updated `docs/prompts/admin-web.md`; the admin web UI itself is built from that prompt |
| S-4 | X-W1 `locality_name` source | Reverse geocoding is not in the SRS; keep NULL in R1 and let the app show the range label, or name a source (Nominatim / Goong / VN admin boundaries) |
| S-5 | VNPAY sandbox account (PM-W4) | Needed by day 6 for the real manual test; until then `SandboxPaymentGateway` plus signed-callback tests |

## 6. Definition of done for the release

- Every R1 FR in section 1 has its acceptance criteria traced to a test (as in `chat-plan.md`).
- The register in `references/01-project-status.md` has no row in Planned or Open except R2 items and platform items you accept as deferred.
- `./gradlew build` is green with Docker (coverage gates hold), `ApplicationModules.verify()` passes, `openapi.yml` is regenerated from the running app, and there is one Postman collection per module.
- `docs/prompts/android-user-app.md` and `docs/prompts/admin-web.md` cover every endpoint and screen flow.
- Manual setup guides exist for every new technology (AES key, VNPAY sandbox and tunnel, TOTP, ShedLock). The report says what was run by hand and what was not.

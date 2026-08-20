# KYC-Lite

**Client Onboarding & Sanctions Screening**

KYC-Lite is a scaled-down client lifecycle platform of the kind a corporate and
institutional bank runs behind its onboarding desk. A relationship manager (the
*maker*) prepares a client application — the legal entity, its ultimate
beneficial owners, its FATCA and CRS tax residencies — and submits it. The
platform scores it against a weighted Customer Risk Assessment model, screens
the entity and every beneficial owner against sanctions lists, and puts it in
front of an independent compliance officer (the *checker*), who dispositions
each potential match and then approves or declines the relationship. Every state
change and every analyst verdict is written to an append-only audit journal that
the database itself refuses to let anyone alter. The four-eyes principle is
enforced throughout: the person who prepared a case can never be the person who
signs it off.

---

## Contents

- [Architecture](#architecture)
- [How a case flows through the system](#how-a-case-flows-through-the-system)
- [Application lifecycle](#application-lifecycle)
- [Quick start](#quick-start)
- [Screenshots](#screenshots)
- [The interesting parts](#the-interesting-parts)
- [Testing](#testing)
- [Skills demonstrated](#skills-demonstrated)
- [Glossary](#glossary)
- [Out of scope and production gaps](#out-of-scope-and-production-gaps)
- [Decisions and deviations](#decisions-and-deviations)

---

## Architecture

Two Spring Boot services, one React application, one Oracle database, one NGINX
edge. Deliberately no more than that: the interesting engineering here is depth
in the domain, not a service count.

```mermaid
flowchart TB
    Browser["Browser<br/>React 18 · Redux Toolkit · Webpack 5"]

    subgraph Edge["NGINX edge (port 8080)"]
        Nginx["Static bundle + reverse proxy<br/>CSP · HSTS · gzip · login rate limit"]
    end

    subgraph Services["Application services"]
        Onboarding["onboarding-service :8081<br/>Case file · CRA · maker-checker · audit<br/>REST + GraphQL"]
        Screening["screening-service :8082<br/>Watchlist · fuzzy name matching"]
    end

    subgraph Data["Oracle XE"]
        SchemaOn[("KYC_ONBOARDING<br/>applications · UBOs · tax residency<br/>audit journal · PKG_RISK_ASSESSMENT")]
        SchemaScr[("KYC_SCREENING<br/>watchlist entries · aliases<br/>screening runs")]
    end

    OFAC["OFAC SDN list<br/>sanctionslist.ofac.treas.gov"]

    Browser -->|HTTPS| Nginx
    Nginx -->|"/api/v1/**  ·  /graphql"| Onboarding
    Nginx -->|"/api/v1/screening  ·  /api/v1/watchlist"| Screening
    Onboarding -->|"RestClient<br/>circuit breaker + retry"| Screening
    Onboarding --> SchemaOn
    Screening --> SchemaScr
    Screening -.->|"POST /watchlist/refresh<br/>falls back to bundled sample"| OFAC

    classDef svc fill:#e7edf4,stroke:#1f3a5f,stroke-width:1px
    classDef db fill:#eef1f4,stroke:#5a6772,stroke-width:1px
    classDef ext fill:#fbf1dc,stroke:#8a5a00,stroke-width:1px,stroke-dasharray:4 3
    class Onboarding,Screening,Nginx svc
    class SchemaOn,SchemaScr db
    class OFAC ext
```

Each service owns its own Oracle schema. The onboarding service physically
cannot read `WATCHLIST_ENTRY`, so a future shortcut that joins across the
boundary fails at the database rather than quietly working and becoming
load-bearing.

## How a case flows through the system

```mermaid
sequenceDiagram
    autonumber
    actor Maker
    actor Checker
    participant UI as React UI
    participant On as onboarding-service
    participant DB as Oracle
    participant Scr as screening-service

    Maker->>UI: Complete the four-step wizard
    UI->>On: POST /applications
    On->>DB: INSERT client application, UBOs, tax residency
    On->>DB: AUDIT_EVENT · APPLICATION_CREATED
    On-->>UI: 201 with the case file

    Maker->>UI: Submit for approval
    UI->>On: POST /applications/{id}/submit
    Note over On: DraftState allows the transition only for<br/>the owning maker, and only from DRAFT

    On->>DB: CALL PKG_RISK_ASSESSMENT.CALC_RISK_SCORE(:id)
    DB-->>On: 0-100 CRA score
    Note over On: The Java engine scores it too, and<br/>a divergence is logged loudly

    On->>Scr: POST /screening/screen<br/>entity + every beneficial owner
    Note over Scr: Normalise → block on 3-char token prefixes<br/>→ Jaro-Winkler 0.6 + Levenshtein 0.4
    Scr->>Scr: Record the run
    Scr-->>On: Hits with scores and programmes

    On->>DB: Copy the hits onto the case file
    On->>DB: AUDIT_EVENT · APPLICATION_SUBMITTED (DRAFT → PENDING_APPROVAL)
    On-->>UI: Case now PENDING_APPROVAL

    Checker->>UI: Open the case
    UI->>On: GET /applications/{id}
    On-->>UI: CRA breakdown + hits panel

    Checker->>UI: "False positive — different jurisdiction and date of birth"
    UI->>On: POST /applications/{id}/hits/{hitId}/disposition
    On->>DB: Record the verdict, re-derive the rating
    On->>DB: AUDIT_EVENT · HIT_DISPOSITIONED
    On-->>UI: Refreshed case file

    Checker->>UI: Approve
    UI->>On: POST /applications/{id}/approve
    Note over On: 403 if the checker is the maker<br/>409 if any hit is a confirmed match<br/>422 if any hit is still pending
    On->>DB: status = APPROVED, checkerId recorded
    On->>DB: AUDIT_EVENT · APPLICATION_APPROVED
    On-->>UI: 200 · client onboarded
```

## Application lifecycle

```mermaid
stateDiagram-v2
    [*] --> DRAFT: maker creates

    DRAFT --> SUBMITTED: submit<br/>(owning maker only)
    DRAFT --> REJECTED: withdraw<br/>(owning maker)

    SUBMITTED --> SCREENING: automatic

    SCREENING --> PENDING_APPROVAL: screening result recorded
    SCREENING --> SCREENING: retry<br/>(screening service unavailable)

    PENDING_APPROVAL --> APPROVED: approve<br/>(independent checker)
    PENDING_APPROVAL --> REJECTED: reject<br/>(independent checker)

    APPROVED --> [*]
    REJECTED --> [*]

    note right of SCREENING
        A case parks here when the circuit
        breaker opens. It is never advanced
        unscreened: an unscreened approval
        is the failure this system exists
        to prevent.
    end note

    note right of PENDING_APPROVAL
        Approval is refused when
        - the checker is the maker (403)
        - a hit is a confirmed match (409)
        - a hit is undispositioned (422)
        Rejection is always available.
    end note
```

Every transition not on this diagram is rejected with
`409 INVALID_STATE_TRANSITION`. Each status is a class implementing
`ApplicationState`, and anything a state does not explicitly permit is illegal
by default.

---

## Quick start

**Requirements:** Docker with Compose v2, and about 6 GB of memory free —
Oracle XE alone wants 2 GB.

```bash
git clone https://github.com/Tharun0127/KYC-Lite.git
cd KYC-Lite

make up      # builds and starts everything; waits for the edge to be healthy
make seed    # loads ~25 demonstration applications through the public API
```

Oracle takes a minute or two on a cold first start. `make up` waits for it.

### Where things are

| | URL |
| --- | --- |
| Application | <http://localhost:8080> |
| Onboarding Swagger UI | <http://localhost:8080/swagger-ui.html> |
| Screening Swagger UI | <http://localhost:8082/swagger-ui.html> |
| Onboarding Actuator | <http://localhost:8081/actuator/health> |
| Screening Actuator | <http://localhost:8082/actuator/health> |
| Circuit breaker state | <http://localhost:8081/actuator/circuitbreakers> |
| GraphQL | <http://localhost:8080/graphql> |
| Edge health | <http://localhost:8080/healthz> |

### Signing in

Any username is accepted; pick a role. There is no password — see
[Out of scope](#out-of-scope-and-production-gaps).

| Username | Role | What they can do |
| --- | --- | --- |
| `alice.maker` | MAKER | Prepared most of the seeded portfolio |
| `carol.maker` | MAKER | Prepared the rest |
| `bob.checker` | CHECKER | Can review and decide |
| `dana.checker` | CHECKER | A second independent checker |

### Worth looking at first

After `make seed`, sign in as **`bob.checker`** as a CHECKER:

1. **Volkov Petrochemical Trading LLC** — a sanctions hit awaiting a verdict.
   Approval is blocked until you disposition it. Mark it a false positive and
   approval unlocks; mark it a true match and it is blocked permanently.
2. **Orion Maritime Logistics Ltd** — already confirmed as a true match. The
   rating is forced to HIGH and approval returns `409 SANCTIONS_MATCH_BLOCK`.
   Rejection still works.
3. Sign in as **`alice.maker`** and try to approve a case she prepared:
   `403 SEGREGATION_OF_DUTIES_VIOLATION`.
4. Open any case's **audit trail** to see the full journal, including what was
   submitted at each step.

### Other useful commands

```bash
make test          # every test suite, both coverage gates
make logs          # follow all four services
make down          # stop, keeping the database
make clean         # stop and discard the database volume
make analyze       # frontend bundle treemap
```

## Screenshots

Add real captures to `docs/screenshots/` and they will appear here.

| | |
| --- | --- |
| ![Applications queue](docs/screenshots/01-applications-queue.png)<br/>**Applications queue** — status and risk filters, coloured risk badges, open-hit counts | ![New application wizard](docs/screenshots/02-wizard-ubos.png)<br/>**Wizard, step 2** — beneficial owners, with the >100% ownership warning |
| ![Case file](docs/screenshots/03-case-detail.png)<br/>**Case file** — CRA score with its factor-by-factor breakdown | ![Hits panel](docs/screenshots/04-hits-panel.png)<br/>**Hits panel** — a checker recording a verdict with a written rationale |
| ![Sanctions block](docs/screenshots/05-sanctions-block.png)<br/>**Sanctions block** — approval refused on a confirmed match | ![Audit trail](docs/screenshots/06-audit-trail.png)<br/>**Audit trail** — the append-only journal as a timeline |

---

## The interesting parts

### The Customer Risk Assessment, written twice

The CRA model is specified once and implemented twice: as an Oracle PL/SQL
package and as a Java service. Six weighted factors summing to 100:

| Factor | Weight | Rule |
| --- | ---: | --- |
| Country risk | 30 | The worse of incorporation and operation, from `COUNTRY_RISK`. FATF-listed = 5. |
| Entity structure | 15 | Listed and sole trader 1, private limited and partnership 2, NGO 4, trust 5. |
| Industry risk | 20 | From `INDUSTRY_RISK`. Crypto, MSB, gambling, bullion, defence and arms = 5. |
| Ownership opacity | 15 | `min(layers, 5) / 5 × 10`, plus a flat 5 if no owner holds 25% or more. |
| PEP exposure | 10 | All or nothing, on the applicant or on any beneficial owner. |
| Transaction profile | 10 | Banded on expected monthly volume: 2 / 6 / 8 / 10. |

Bands: **0–33 LOW**, **34–66 MEDIUM**, **67–100 HIGH**. A hit dispositioned
`TRUE_MATCH` forces HIGH regardless of the score, and the UI shows that as an
override rather than disguising it as a high number.

Every weight divides evenly into its 1–5 input scale, so both engines work in
whole points and cannot drift on rounding — a deliberate property of the
weighting, not a coincidence. `RiskParityOracleIT` asserts the two agree across
twenty fixtures chosen to span the model: every entity type, both ends of the
country and sector scales, PEP at the applicant and at an owner, opaque and
transparent ownership, and each volume band. At runtime the PL/SQL total is
authoritative and the Java engine still runs; a disagreement is logged as an
error, because silent divergence between a documented model and its
implementation is exactly what a model-risk review exists to catch.

The Java engine is also the only one that can *explain* a score, so the
factor-by-factor breakdown the checker sees always comes from it.

### The screening engine

Matching is a four-step pipeline in `screening-service`:

1. **Normalise** — uppercase, strip diacritics, remove intra-word punctuation so
   `S.A.` becomes `SA`, collapse whitespace, then strip trailing corporate-form
   tokens (`LTD`, `LIMITED`, `LLC`, `GMBH`, `PVT`, …), repeatedly, but never the
   last surviving token.
2. **Block** — an in-memory inverted index on the first three characters of every
   name token, built at startup. A screen touches the handful of rows that could
   plausibly match rather than the whole list.
3. **Score** — Jaro-Winkler (weight 0.6) blended with a normalised Levenshtein
   ratio (0.4), on a 0–100 scale, against the primary name and every alias, best
   result wins. Both metrics are implemented in the repository rather than pulled
   from a text library: the scoring rule is the regulated part of the system, so
   it is version-controlled and unit-tested against the reference values
   published with the original papers.
4. **Threshold** — below 85 discarded, 85–94 a potential match, 95 or above makes
   the run a confirmed match.

Subject type is a hard filter: a corporate applicant is never matched against a
natural-person listing, which is the single largest source of false positives in
a name-only engine.

`ScreeningPerformanceTest` screens an entity plus twelve beneficial owners
against a ten-thousand-row list and asserts it completes inside two seconds.
That test is what keeps the blocking index honest — remove it and screening
degrades to a full scan, which still passes every correctness test.

The bundled list is 500 synthetic rows so the platform works fully offline.
`POST /api/v1/watchlist/refresh` downloads the live OFAC SDN list; if the feed is
unreachable the previous list is left in force and the response is flagged
`degraded: true`, because a screening engine that empties its own list on a
network blip is worse than one running on yesterday's data.

### The audit journal really is append-only

`AUDIT_EVENT` is written by a Spring AOP aspect, not by scattered service calls:
nothing in `WorkflowService` mentions an audit event. The aspect resolves the
application, captures the status either side of the transition, journals who
acted and what they submitted, and writes only on success — a refused transition
is a failed request, not a state change.

Ordering matters more than it looks. `@EnableTransactionManagement` is pinned to
highest precedence and the aspect to lowest, so the transaction proxy sits
*outside* the advice and the audit row commits or rolls back with the change it
describes. If the aspect ran outside the transaction, a rolled-back approval
would leave a journal row claiming it happened.

The guarantee itself is in the database. `TRG_AUDIT_EVENT_IMMUTABLE` raises
ORA-20010 on UPDATE and ORA-20011 on DELETE. `AuditImmutabilityOracleIT` proves
it by going around JPA entirely and issuing raw SQL — because that is the threat
model: a control that only holds when you use the right ORM annotation is not a
control a regulator would accept.

### Degrading safely when screening is down

The inter-service call is a `RestClient` wrapped in Resilience4j. Retry sits
outside the circuit breaker, which is the default nesting and the correct one
here: each attempt is counted by the breaker, a transient blip is absorbed by the
retries, and a sustained outage trips the breaker, after which
`CallNotPermittedException` is not retryable and the fallback runs immediately
instead of queueing threads against a dead service. The fallback hangs off
`@Retry` rather than `@CircuitBreaker` for the same reason — on the inner
annotation it would fire on the first failure and the retries would never happen.

The fallback returns an empty result rather than throwing, because "we could not
screen this case" is an ordinary operational outcome with defined handling: the
case parks in `SCREENING` and stays retryable through
`POST /applications/{id}/retry-screening`. What it must never do is return a
clean result.

### GraphQL, for the reads REST serves badly

One read-only schema, alongside REST rather than replacing it. Fetching a case
with its beneficial owners, tax residencies and audit trail is four REST round
trips or one over-fetching endpoint; here it is one query for exactly what the
caller needs.

The nested collections resolve through `@BatchMapping`, not `@SchemaMapping`.
That distinction is the whole point: a page of twenty applications each selecting
`beneficialOwners` resolves through a per-item mapping as twenty separate
queries, and adding two more collections makes it sixty. Batch mapping collects
the page and issues one `where application_id in (…)` per collection — three
queries regardless of page size. `GraphQlApiIntegrationTest` counts the SQL
statements Hibernate actually issues and asserts the count does not grow with the
page.

Nothing that mutates is exposed. A four-eyes approval carries too many
preconditions to sit behind a generic mutation field, and splitting the workflow
across two protocols would mean maintaining two sets of the same controls.
GraphiQL is enabled on the `dev` profile only.

### Design patterns, where they earn their place

- **State** — one class per `ApplicationStatus`, each owning the transitions
  legal from it. The alternative is a switch inside the workflow service that
  puts every rule for every status in one method. Here, "what can happen from
  PENDING_APPROVAL?" is answered by reading `PendingApprovalState`, and
  `AbstractApplicationState` denies everything by default so a new status cannot
  silently inherit permissions.
- **Strategy** — `RiskScoringService` with a PL/SQL and a Java implementation,
  selected by configuration. It is what lets the parity test exist at all.
- **Ports and adapters** — `SanctionsFeedClient` is an interface with an HTTP
  adapter, so "what happens when the feed is down" is testable without a
  transport stub, and an SFTP or S3 delivery channel would be a new adapter
  rather than a rewrite.
- **Registry** — `ApplicationStateFactory` builds itself from the injected list
  of states and fails at startup if a status has no state or two states claim
  one, rather than at the first request that hits the gap.
- **Aspect** — audit journalling, as above.

### The frontend

React 18 with TypeScript in strict mode, Redux Toolkit 2 with RTK Query for
every server call, React Router 6, and a hand-written Webpack 5 configuration —
no Create React App, no Vite.

Four feature slices (`auth`, `applications`, `screening`, `reference`) hold UI
state only. Everything the server owns lives in the RTK Query cache, so there is
exactly one copy of it and no synchronisation code. Tag invalidation is the part
worth reading: a workflow action invalidates the case *and* the queue, because
dispositioning a hit changes the risk badge in the list too. There is a test that
counts requests to prove it.

Styling is plain CSS Modules with a hand-written token layer — no Tailwind, no
component library. The palette is narrow and desaturated on purpose: this is
internal compliance software, and the only colour that should draw the eye is a
risk rating or a sanctions hit.

Accessibility is treated as a requirement rather than a pass at the end. Every
control is reachable and operable from the keyboard with a visible focus ring
set once globally; the queue is a real `<table>` with a caption and scoped
headers; form controls are associated with their labels, hints and error
messages by id, so a screen reader announces "Legal name, required, invalid:
enter the registered legal name"; the wizard's step list carries `aria-current`;
risk ratings are stated in words as well as colour. The tests query by
accessible role and label rather than by test id — if a control cannot be found
by the name a screen reader would announce, the test fails.

Webpack does route-level code splitting via `React.lazy`, content hashing on
every asset, a separate `framework` chunk so a routine deploy leaves React
cached, and `webpack-bundle-analyzer` behind `npm run analyze`.

### NGINX

`nginx/nginx.conf` is hand-written and heavily commented. It serves the bundle
with an SPA fallback, proxies `/api/v1/screening` and `/api/v1/watchlist` to the
screening service and everything else under `/api/v1` to onboarding, gzips text
assets, sets `Cache-Control: immutable` for a year on hashed bundles and
`no-cache` on `index.html`, rate-limits `/api/v1/auth/login`, and sets CSP,
`X-Frame-Options: DENY`, `X-Content-Type-Options`, `Referrer-Policy`, HSTS and
`Permissions-Policy` on every response including error pages.

---

## Testing

```bash
make test              # everything, both coverage gates
make test-backend      # JUnit 5 + Testcontainers, JaCoCo gate at 75%
make test-frontend     # Jest + React Testing Library + MSW, gate at 70%
```

| Suite | Tests | Line coverage |
| --- | ---: | ---: |
| `screening-service` | 79 + 3 Oracle IT | 92.7% |
| `onboarding-service` | 118 + 8 Oracle IT | 92.3% |
| Frontend | 69 | 83.9% |
| **Total** | **277** | |

The Testcontainers suites (`*OracleIT`) self-disable when no Docker daemon is
available, so the fast suite runs on any machine; CI always has one, so they run
there. They use `ddl-auto=validate`, which means a drift between the Flyway DDL
and the JPA entities fails the build.

Controls with a test that proves them:

| Control | Test |
| --- | --- |
| A maker cannot approve their own case (403) | `MakerCheckerWorkflowIntegrationTest.refusesSelfApproval` |
| Approval blocked while any hit is pending (422) | `…refusesApprovalWithPendingHits` |
| Approval blocked on a confirmed match (409) | `…refusesApprovalOnAConfirmedMatch` |
| CRA band boundaries at 33/34 and 66/67 | `RiskScoringIntegrationTest` |
| PL/SQL and Java agree across 20 fixtures | `RiskParityOracleIT` |
| `UPDATE` on `AUDIT_EVENT` raises the trigger | `AuditImmutabilityOracleIT.refusesUpdate` |
| Every invalid state transition is rejected | `ApplicationStateTest` (full 6 × 5 matrix) |
| Screening 10,000 entries in under 2 seconds | `ScreeningPerformanceTest` |
| Circuit breaker parks the case correctly | `ScreeningResilienceIntegrationTest` |
| Optimistic lock conflict returns 409 | `ApplicationApiIntegrationTest.rejectsAStaleWrite` |
| Wizard step validation | `ApplicationWizardPage.test.tsx` |
| Ownership over 100% warning | `…blocks progress while the total exceeds 100 per cent` |
| Hit disposition flow | `ApplicationDetailPage.test.tsx` |
| Maker/checker conditional rendering | `…maker and checker see different screens` |
| RTK Query cache invalidation | `api.test.tsx` |

The backend integration tests use WireMock rather than a mocked `ScreeningClient`
so the RestClient, the JSON contract and the Resilience4j wrapping are all
exercised — a mocked bean would pass even if the two services disagreed about
the shape of a screening response, which is the failure most worth catching at a
service boundary.

---

## Skills demonstrated

| Capability | Where it lives |
| --- | --- |
| **Java 21** | Records, sealed data carriers, text blocks, pattern matching, `Math.clamp` throughout `backend/` |
| **Spring Boot 3.3** | `backend/onboarding-service`, `backend/screening-service` |
| **Microservices** | Two services, separate Oracle schemas, contract in `backend/common/src/main/java/com/kyclite/common/dto` |
| **REST integration** | `backend/onboarding-service/…/client/ScreeningClient.java` |
| **Resilience patterns** | Circuit breaker, retry and fallback — `ScreeningClient`, `application.yml` |
| **GraphQL** | `backend/onboarding-service/src/main/resources/graphql/schema.graphqls`, `…/graphql/ApplicationGraphQlController.java` (`@BatchMapping`, no N+1) |
| **PL/SQL** | `PKG_RISK_ASSESSMENT` — `backend/onboarding-service/src/main/resources/db/migration/V5__risk_package.sql` |
| **Oracle triggers** | `V4__audit_immutability_trigger.sql` |
| **Flyway** | `backend/*/src/main/resources/db/migration/` |
| **Spring Data JPA** | Repositories, `Specification`s, `@EntityGraph`, batch fetching — `…/repository/` |
| **MapStruct** | `…/mapper/ApplicationMapper.java`, `…/mapper/WatchlistMapper.java` |
| **Design patterns** | State (`…/state/`), Strategy (`…/risk/`), Ports & Adapters (`SanctionsFeedClient`), Registry (`ApplicationStateFactory`), Aspect (`AuditAspect`) |
| **Spring AOP** | `backend/onboarding-service/…/audit/AuditAspect.java` |
| **Spring Security** | `…/security/SecurityConfig.java`, `JwtAuthenticationFilter`, `@PreAuthorize` |
| **Algorithms** | Jaro-Winkler and Levenshtein by hand, inverted-index blocking — `screening-service/…/match/`, `…/index/` |
| **React 18** | `frontend/src/features/` |
| **Redux Toolkit + RTK Query** | `frontend/src/app/api.ts`, `frontend/src/features/*/[a-z]*Slice.ts` |
| **Webpack 5** | `frontend/webpack.common.js`, `webpack.dev.js`, `webpack.prod.js` |
| **CSS3 / HTML5** | CSS Modules with a token layer — `frontend/src/styles/global.css`, `**/*.module.css` |
| **Accessibility** | Landmarks, labelled controls, `aria-current`, focus rings, `role="meter"` — throughout `frontend/src` |
| **Jest / RTL / MSW** | `frontend/src/**/*.test.tsx`, `frontend/src/test/` |
| **JUnit 5 / Mockito / AssertJ** | `backend/*/src/test/java/` |
| **Testcontainers** | `backend/*/src/test/java/**/*OracleIT.java` |
| **WireMock** | `backend/onboarding-service/…/integration/AbstractApiIntegrationTest.java` |
| **NGINX** | `nginx/nginx.conf`, `nginx/api_proxy.conf` |
| **Security headers** | CSP, HSTS, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy` — `nginx/nginx.conf` |
| **Docker** | Multi-stage, distroless-style Alpine runtimes, non-root — `backend/*/Dockerfile`, `nginx/Dockerfile` |
| **Docker Compose** | `docker-compose.yml`, with healthchecks and dependency conditions |
| **Kubernetes** | `k8s/` — Deployments, StatefulSet, Services, ConfigMap, Secret, Ingress, HPA, NetworkPolicy, PDB, probes on Actuator |
| **GitHub Actions** | `.github/workflows/ci.yml` |
| **Jenkins** | `Jenkinsfile` |
| **SonarQube** | `sonar-project.properties` |
| **OpenAPI** | springdoc annotations throughout `…/controller/` |

---

## Glossary

| Term | Meaning |
| --- | --- |
| **KYC** | Know Your Customer. The regulatory obligation to establish and verify who a client is before doing business with them. |
| **CDD** | Customer Due Diligence. The evidence-gathering that satisfies KYC; enhanced due diligence (EDD) applies to higher-risk clients. |
| **AML** | Anti-Money Laundering. The regime KYC and screening exist to serve. |
| **CRA** | Customer Risk Assessment. The weighted model that scores a client 0–100 and bands them LOW, MEDIUM or HIGH. |
| **PEP** | Politically Exposed Person. Someone entrusted with a prominent public function, or their close associate; attracts enhanced scrutiny. |
| **UBO** | Ultimate Beneficial Owner. The natural person who ultimately owns or controls a client. A holding of 25% or more is treated as controlling. |
| **FATCA** | US Foreign Account Tax Compliance Act. Requires reporting on accounts held by US persons. |
| **CRS** | Common Reporting Standard. The OECD's multilateral equivalent of FATCA. |
| **SDN** | Specially Designated Nationals. The US Treasury OFAC list of sanctioned individuals and entities. |
| **FATF** | Financial Action Task Force. Publishes the grey and black lists of jurisdictions with strategic AML deficiencies. |
| **Maker-checker** | A control in which one person prepares a transaction and a second, independent person approves it. |
| **Four-eyes principle** | The same idea stated as a rule: no consequential action is taken on the say-so of one person alone. |
| **Disposition** | An analyst's verdict on a screening hit: a true match, or a false positive. |
| **False positive** | A hit the analyst judges not to be the sanctioned party — the overwhelming majority of hits in any real system. |

---

## Out of scope and production gaps

Listing these honestly is the point; every one is a deliberate decision, not an
oversight.

**Authentication is a stub.** `POST /api/v1/auth/login` accepts any username with
whatever role it asks for, and issues a real, signed, expiring JWT. There is no
password storage, no user registration, no MFA and no directory. Everything
*downstream* of the token is real — the filter, the role checks, the expiry
handling, the four-eyes enforcement — so swapping in a corporate IdP means
replacing `JwtService` and the login endpoint, and nothing else. The login screen
says so in as many words, because anyone evaluating this needs to see which parts
are real.

**No encryption at rest and no PII masking.** Names, dates of birth and TINs are
stored in the clear and appear in full in logs and in the audit payload. A
production system would use Oracle Transparent Data Encryption, mask PII in logs,
and restrict the audit payload by role.

**No list-refresh scheduling.** `POST /watchlist/refresh` exists and works, but
nothing calls it. A real deployment would run it on a schedule with alerting on
staleness, and would keep list *versions* so a past decision could be reproduced
against the list as it stood.

**Name matching is string similarity only.** No transliteration tables, no
phonetic algorithms beyond what Jaro-Winkler implies, no date-of-birth or
nationality corroboration, no ML-based scoring. Real vendors combine all of
these; the two-metric blend here is a defensible, explainable baseline, not a
production matching engine.

**Single tenant.** No bank, branch or booking-entity dimension, no per-tenant
data segregation, no configurable risk models per jurisdiction.

**No workflow beyond one approval step.** Real onboarding has escalation tiers,
periodic review cycles, remediation queues and dual approval above a threshold.
KYC-Lite models one maker and one checker.

**Screening is synchronous.** A submission blocks on the screening call. At
scale this belongs on a queue with an asynchronous callback — which is precisely
the design in which the `SCREENING` parked state stops being an edge case and
becomes the normal path.

**No observability stack.** Actuator exposes Prometheus metrics and health
probes, but there is no distributed tracing, no log aggregation and no dashboard.

**Oracle runs as a container.** Fine for a demonstration, wrong for production,
where it would be an external managed instance.

**No load or soak testing.** There is a two-second budget test for screening; no
sustained-load profile, no connection-pool tuning under contention.

---

## Decisions and deviations

Everything below is a choice made during the build, recorded so the reasoning is
visible.

**Screening results are stored on both sides of the boundary.** The screening
service keeps its own record of what its engine returned; the onboarding service
keeps the case-file copy, and *that* is the one carrying analyst dispositions.
Whether a hit blocks approval is an onboarding decision, and the screening
service should never be asked. The two projections of the same concept are
deliberate, and are the clearest illustration of the bounded-context split.

**The application id is taken from the caller, not from the response.** When
recording a screening result, the onboarding service uses the id it sent rather
than the one echoed back. A case file must not depend on a remote service
returning the right identifier.

**Two test databases.** The fast suite runs on H2 in Oracle compatibility mode
with the schema generated from the entity model; the Testcontainers suite runs
the real Flyway migrations against real Oracle with `ddl-auto=validate`. Country
and industry reference data has one source: the H2 profile replays the very same
`V2__` and `V3__` migration files, which is why those two contain nothing but
plain `INSERT` statements.

**The CRA engine is configurable.** `kyc.risk.engine` selects PL/SQL or Java.
Production uses PL/SQL; the H2 test profile uses Java because there is no
package to call. This is what makes the parity test possible rather than
hypothetical.

**Reading a case reloads it.** `ApplicationAssembler.toDetail` takes an id and
reloads inside its own transaction rather than accepting the entity a write just
returned. That entity is detached — its transaction has committed — so touching a
lazy collection would fail. One extra query removes a whole class of
`LazyInitializationException` from every write endpoint.

**`LIKE` uses an explicit escape character.** SQL `LIKE` has no default escape,
and a user searching for "50%" means the literal string, not every row. The name
filter escapes `%`, `_` and the escape character itself and declares `ESCAPE
'\'`. (Without the explicit clause, Hibernate emits `ESCAPE ''`, which H2 in
Oracle mode treats as matching nothing — found the hard way.)

**The API base URL is origin-qualified.** `window.location.origin + '/api/v1'`
rather than a bare relative path. It is same-origin either way, but a relative
URL has no meaning outside a document and undici — which backs `fetch` under
Jest — rejects it outright.

**The whole CSS loader chain lives in `webpack.common.js`.** `webpack-merge`
appends rules, so splitting the chain between the dev and prod configs produces
two rules matching the same files rather than one working chain.

**The sanctions sample is synthetic.** `scripts/generate-watchlist-sample.mjs`
generates the 500-row bundled list from a fixed seed. Redistributing OFAC's
published list inside a public portfolio repository invites someone to mistake it
for a maintained copy, and a stale sanctions list is worse than an obviously
fictional one. The first five rows are pinned because the demo seed screens
against them.

**FATF status is a point-in-time snapshot.** The `COUNTRY_RISK` seed reflects a
plenary statement at a moment in time and is not maintained. 111 jurisdictions
are seeded, against a requirement of 60; 30 industries, against 25.

**`INDIVIDUAL_RISK` read as `INDUSTRY_RISK`.** The original specification
mentioned both names for what is clearly one table; it is implemented once, as
`INDUSTRY_RISK`.

**A retry endpoint was added.** `POST /applications/{id}/retry-screening` is the
recovery path for a case parked by the circuit breaker, so it can be recovered
without the maker resubmitting and without resetting the audit trail.

**Oracle XE 21 is the pinned image.** `gvenzl/oracle-xe:21-slim` throughout. If it
will not start on a given host, `gvenzl/oracle-free:23-slim` is a drop-in
replacement: change the image in `docker-compose.yml`, `k8s/02-oracle.yaml` and
the `*OracleIT` base classes. No fallback was needed during development.

**All pinned dependency versions resolved.** Spring Boot 3.3.13, MapStruct
1.6.3, Lombok 1.18.34, springdoc 2.6.0, Resilience4j 2.2.0, Testcontainers
1.20.4, React 18.3.1, Redux Toolkit 2.2.7, Webpack 5.94.0, MSW 2.4.9. Nothing
had to be moved to a nearer release.

**Known limitation: no end-to-end browser run was performed by the author of the
initial build.** The full backend and frontend suites pass, the production bundle
builds, and the Docker and Compose definitions are complete — but `docker compose
up` was not executed, because no Docker daemon was available on the machine the
project was built on. The Testcontainers suites were skipped for the same reason.
Both run in CI. See [CONTRIBUTING.md](CONTRIBUTING.md) for how to verify locally.

---

## Documentation

- [docs/architecture.md](docs/architecture.md) — the decisions behind the design and what each cost
- [k8s/README.md](k8s/README.md) — running on minikube
- [CONTRIBUTING.md](CONTRIBUTING.md) — branching model, commit convention, PR checklist

## Licence

MIT — see [LICENSE](LICENSE). © 2026 Tharun Varada.

The sanctions data in this repository is synthetic and must not be relied on for
any real screening decision.

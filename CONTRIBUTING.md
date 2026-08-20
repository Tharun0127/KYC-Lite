# Contributing to KYC-Lite

## Branching model

A trimmed Git Flow: long-lived `main` and `develop`, short-lived `feature/*`
branches merged back with `--no-ff`.

```
main       ────●──────────────────────────●─────────►  released, tagged
                \                        /
develop    ──●───●────●────●────●────●──●───────────►  integration
              \       \    \    \    \
feature/*      ●───●───●    ●────●    ●                short-lived
```

| Branch | Purpose | Merges into |
| --- | --- | --- |
| `main` | Released code. Tagged `v1.0.0`, `v1.1.0`, … | — |
| `develop` | Integration. Always green. | `main`, at release |
| `feature/<slug>` | One change. Deleted after merge. | `develop` |
| `fix/<slug>` | A bug fix that is not urgent. | `develop` |
| `hotfix/<slug>` | An urgent production fix. | `main` **and** `develop` |

Feature branches are **short-lived** — days, not weeks. A branch that cannot be
merged within a week is usually two changes.

```bash
git checkout develop && git pull
git checkout -b feature/watchlist-alias-matching

# … work, committing as you go …

git checkout develop && git pull
git merge --no-ff feature/watchlist-alias-matching
git branch -d feature/watchlist-alias-matching
```

`--no-ff` is not decoration. It keeps the merge commit, so the history shows
which commits belonged to one piece of work and lets the whole thing be reverted
as a unit.

## Commit convention

[Conventional Commits](https://www.conventionalcommits.org/). The type and scope
are what make the log skimmable a year later.

```
<type>(<scope>): <subject in the imperative, lower case, no full stop>

<body: why, not what — the diff already says what>

<footer: BREAKING CHANGE, or a ticket reference>
```

**Types:** `feat`, `fix`, `refactor`, `perf`, `test`, `docs`, `build`, `ci`,
`chore`, `style`.

**Scopes:** `onboarding`, `screening`, `common`, `frontend`, `db`, `nginx`,
`k8s`, `ci`, `docs`.

```
feat(screening): block candidates on three-character token prefixes

A full scan was O(list) per subject, and a case with a dozen beneficial
owners multiplied that. An inverted index on the first three characters of
each name token reduces the candidate set to the rows that could plausibly
score above the threshold.

The trade-off is explicit: a candidate is only reachable if it shares a
token prefix with the query, so a misspelling in the first three characters
of every token is invisible. That is why the discard threshold is 85.
```

```
fix(onboarding): declare an escape character on the legal-name filter

SQL LIKE has no default escape, so Hibernate emitted `ESCAPE ''`, which H2
in Oracle mode treats as matching nothing. Escaping % and _ explicitly also
stops a user searching for "50%" from matching every row.
```

Subject lines stay under 72 characters. One logical change per commit: a
refactor and a behaviour change in the same commit cannot be reviewed, and
cannot be reverted separately.

## Pull request checklist

Before requesting review:

- [ ] `make test` passes — both suites, both coverage gates
- [ ] `make lint` passes — ESLint, `tsc --noEmit` and the Mermaid diagram check
- [ ] New behaviour has a test that fails without the change
- [ ] New compliance controls have a test naming the specific error code, not
      just the status
- [ ] Comments explain *why*, not *what*
- [ ] No `TODO`, no commented-out code, no stubbed method
- [ ] Public API changes are reflected in the OpenAPI annotations
- [ ] Schema changes are a new `V<n>__` migration — never an edit to an applied one
- [ ] Entity changes keep `ddl-auto=validate` passing on the Oracle suite
- [ ] Frontend changes are keyboard-operable with a visible focus ring
- [ ] Frontend tests query by accessible role and label, not by test id
- [ ] The README's "Decisions and deviations" records anything surprising

Reviewers should ask: *what happens when this fails?* Most of this codebase is
about the failure paths.

## Local development

```bash
make up                          # the whole stack on :8080
make seed                        # ~25 demonstration applications

# Backend only, against the compose Oracle
cd backend && mvn spring-boot:run -pl screening-service
cd backend && mvn spring-boot:run -pl onboarding-service -Dspring-boot.run.profiles=dev

# Frontend dev server on :3000, proxying to both services
cd frontend && npm start
```

The `dev` profile enables GraphiQL at <http://localhost:8081/graphiql>.

### Running the tests

```bash
make test-backend-fast   # no Docker needed; Oracle suites self-skip
make test-backend        # everything, including Testcontainers
make test-frontend
```

The `*OracleIT` classes disable themselves when no Docker daemon is available.
That keeps the fast suite runnable anywhere, but it means **a green local run is
not proof the Oracle-specific code works** — the PL/SQL package, the audit
trigger and the schema validation are only covered when Docker is present. CI
always has it.

### Verifying the full stack end to end

```bash
make up
make seed
open http://localhost:8080
```

Sign in as `bob.checker` (CHECKER) and work through the two seeded sanctions
cases described in the README.

## Adding to the domain

**A new lifecycle status.** Add it to `ApplicationStatus`, add a class
implementing `ApplicationState`, and add a row to the `LEGAL` set in
`ApplicationStateTest`. `ApplicationStateFactory` fails at startup if a status
has no state, so this cannot be half-done.

**A new CRA factor.** It must be changed in *both* engines —
`JavaRiskScoringService` and `PKG_RISK_ASSESSMENT` — and the weights must still
sum to 100 and still divide evenly into the 1–5 input scale. `RiskParityOracleIT`
fails if the two disagree; `RiskScoringIntegrationTest` fails if the weights
stop summing to 100.

**A new audited action.** Add a value to `AuditEventType` and `@Audited` to the
service method. Do not call the audit repository directly.

**A schema change.** A new `V<n>__` migration, never an edit to one already
applied. If it touches reference data, keep it to plain `INSERT` statements —
the H2 test profile replays those files.

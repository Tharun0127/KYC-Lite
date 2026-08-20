# Architecture

The decisions behind KYC-Lite, and what each one cost. The
[README](../README.md) describes what the system does; this describes why it is
shaped the way it is.

---

## 1. Two services, and where the line falls

The split is not by layer or by team but by **who owns a decision**.

**`onboarding-service`** owns the client case file: the application, its
beneficial owners, its tax residencies, the risk assessment, the workflow, the
audit journal. It answers "may this client be onboarded?".

**`screening-service`** owns the sanctions lists and the matching engine. It
answers "does this name resemble anything on a list, and how closely?". It has
no opinion on what should happen next.

Each has its own Oracle user. `kyc_onboarding` has no grant on
`WATCHLIST_ENTRY`, so a future shortcut that joins across the boundary fails at
the database rather than quietly working and becoming load-bearing.

### The consequence: screening results exist twice

The screening service records what its engine returned. The onboarding service
keeps its own copy on the case file, and *that* one carries analyst
dispositions. Two projections of the same concept.

This is deliberate. Whether a hit blocks approval is an onboarding decision,
taken by a checker, and the screening service must never be asked. If the
disposition lived on the screening side, the approval check would be a
cross-service call in the middle of a transaction, and the four-eyes rule would
depend on another service being up.

The cost is a copy that could in principle diverge. It is bounded: the copy is
written once, at screening time, and only the disposition columns change
afterwards.

### Why not more services

A risk-scoring service, a document service, a notification service — each would
be defensible, and together they would make this a distributed-systems exercise
rather than a domain one. Two services is the smallest number that makes the
integration real: a synchronous inter-service call, a circuit breaker, a
degraded mode, and a bounded context with its own storage.

---

## 2. The CRA model, written twice

The Customer Risk Assessment exists as an Oracle package and as a Java service.

**Why PL/SQL.** The reference data it reads (`COUNTRY_RISK`, `INDUSTRY_RISK`)
and the case data it scores live in the same database. Running the model next to
the data avoids six round trips per application and keeps the regulator-facing
calculation in one auditable, version-controlled object. This is genuinely
common in banking, where the model may be owned by a risk function rather than
by engineering.

**Why also Java.** Three reasons. Only the Java engine can *explain* a score,
and the checker needs the factor breakdown. The fast test suite runs on H2,
which has no PL/SQL. And a model implemented twice can be checked against
itself.

**What makes the check possible.** Every weight divides evenly into its 1–5
input scale — country 30 becomes `raw × 6`, entity 15 becomes `raw × 3`,
industry 20 becomes `raw × 4`, layers 10 becomes `min × 2`. Both engines
therefore work in whole points and cannot drift on rounding. That is a property
of the weighting chosen for exactly this reason, not a coincidence, and it is
why the parity test can assert equality rather than a tolerance.

**At runtime.** PL/SQL is authoritative; the Java engine still runs and a
disagreement is logged as an error. Silent divergence between a documented model
and its implementation is precisely what a model-risk review exists to catch, so
it is made noisy rather than impossible.

**The cost.** Two implementations to keep in step, and a test that fails if
anyone changes one without the other. That is the point.

---

## 3. Screening: correctness, then speed

### Normalisation

Sanctions lists and client static data disagree about accents, punctuation and
incorporation suffixes far more often than they disagree about the name.
Normalising both sides first is what turns "Banque Générale d'Investissement
S.A." and "BANQUE GENERALE D INVESTISSEMENT SA" into the same string, leaving
the fuzzy scorer to absorb only genuine spelling variation.

One subtlety earned its own code path: full stops and apostrophes are *deleted*
rather than replaced with a space, because they sit inside tokens. `S.A.` has to
collapse to `SA` for the suffix stripper to recognise it; splitting it into
`S A` defeats that.

### Blocking

Screening a name against a full list is O(list) per subject, and a case with a
dozen beneficial owners multiplies that. The engine builds an in-memory inverted
index on the first three characters of every name token at startup, so a screen
touches the handful of rows that could plausibly score above the threshold.

**The trade-off is explicit.** A candidate is only reachable if it shares a
three-character token prefix with the query, so a misspelling in the first three
characters of *every* token is invisible. That is the standard blocking
compromise, and it is why the discard threshold sits at 85 rather than lower:
the index is tuned for near matches, and the threshold is set where the index
can still find them.

Reads are lock-free. A rebuild constructs a fresh immutable snapshot and
publishes it through a volatile field, so a list refresh never blocks an
in-flight screen.

### Scoring

Jaro-Winkler at weight 0.6, normalised Levenshtein at 0.4. The two fail in
opposite directions: Jaro-Winkler rewards a shared prefix and forgives
transposition, handling transliteration variants well but being over-generous on
short strings; Levenshtein counts real edits and so penalises insertions the way
an analyst would, but has no notion of *where* the difference falls. Blending
them is more defensible than picking one.

Both are implemented in the repository rather than pulled from a text library.
The scoring rule is the regulated part of the system: it is version-controlled
and unit-tested against the reference values published with the original papers,
rather than tracking a third-party release.

### Subject type is a hard filter

A corporate applicant is never matched against a natural-person listing. This is
the single largest source of false positives in a name-only engine, and
filtering is both cheaper and more correct than scoring and discarding.

---

## 4. The workflow as objects, not a switch

Each `ApplicationStatus` is a class implementing `ApplicationState`, and
`AbstractApplicationState` denies every transition. A concrete state overrides
only what it permits.

The alternative — a switch over the status enum inside the workflow service —
puts every rule for every status in one method, and makes "what can happen from
PENDING_APPROVAL?" a question you answer by reading the whole thing. Worse,
adding a status to the enum silently inherits whatever the `default` branch
does.

Here, the answer is the class named `PendingApprovalState`, and a new status
with no state fails at startup because `ApplicationStateFactory` checks the enum
is fully covered.

**Where the business rules live.** The states hold the rules; the service layer
gathers the context they need. `PendingApprovalState.approve` receives a
`TransitionContext` carrying the actor, their role, and the pending and
confirmed hit counts — so the state object decides without touching a
repository, and can be unit-tested with no Spring context at all
(`ApplicationStateTest` covers the full 6 × 5 matrix in milliseconds).

**Ordering of the approval gates** is itself a decision: four-eyes first
(authorisation), then the confirmed-match block (permanent), then
undispositioned hits (incomplete work). A case with both a confirmed match and
open hits reports the permanent block, rather than sending the checker off to
finish dispositioning hits that cannot change the outcome.

---

## 5. Audit: an aspect, and a trigger

### Why an aspect

The alternative is an `auditRepository.save(...)` at the end of every workflow
method. That works until someone adds a seventh method and forgets one — and a
missing audit row is not something a functional test notices.

`@Audited` on the service method; `AuditAspect` resolves the application,
captures the status either side, journals the actor and the payload, and writes
only on success. Nothing in `WorkflowService` mentions an audit event, which is
why `AuditTrailIntegrationTest` exists: only a test can show that removing the
aspect has broken the regulatory record.

### The ordering problem

Spring's default is to run transaction advice at *lowest* precedence, which
would put it inside the audit aspect: the audited method would commit, and only
then would the audit row be written, in a transaction of its own. A crash
between the two leaves an approved application with no record of who approved
it.

`AopConfig` pins `@EnableTransactionManagement` to highest precedence and the
aspect to lowest, so the transaction proxy sits outside the advice and the audit
row commits or rolls back with the change it describes.

### Why a trigger as well

`@Immutable` on the entity stops Hibernate issuing an UPDATE. That is a
convenience, not a control: it holds only for code that goes through this ORM
with this annotation intact.

`TRG_AUDIT_EVENT_IMMUTABLE` raises ORA-20010 on UPDATE and ORA-20011 on DELETE,
whatever the client. `AuditImmutabilityOracleIT` goes around JPA entirely and
issues raw SQL, because that is the threat model. The only way to alter an audit
row is to drop the trigger, which is itself an auditable DDL event.

---

## 6. Failure at the service boundary

The requirement is narrow and absolute: **an unscreened case must never reach a
state a checker can approve from.** Everything else about the degradation is
tuning.

`ScreeningClient` wraps a `RestClient` in Resilience4j. Retry sits *outside* the
circuit breaker — the library default, and the right nesting here. Each attempt
is counted by the breaker, so a transient blip is absorbed by the retries while
a sustained outage trips the breaker; after that `CallNotPermittedException` is
not retryable and the fallback runs immediately rather than queueing threads
against a dead service.

The fallback hangs off `@Retry` rather than `@CircuitBreaker` for the same
reason: on the inner annotation it would fire on the first failure and the
retries would never happen.

**The fallback returns an empty `Optional`, not an exception.** "We could not
screen this case" is an ordinary operational outcome with defined handling — the
case parks in `SCREENING` and stays retryable — not an error every caller must
remember to catch. What it must never do is return a clean result.

`SCREENING` therefore is not a transient state that happens to exist; it is the
safe harbour the whole design depends on. `POST /applications/{id}/retry-screening`
is the recovery path, and it exists so a stuck case can be recovered without the
maker resubmitting and without resetting the audit trail.

Both timeouts are set explicitly. The JDK default is *no* read timeout, which
turns a hung screening service into exhausted request threads and a breaker that
never sees a failure to count.

---

## 7. GraphQL, narrowly

One read-only schema, alongside REST rather than replacing it.

**What it is for.** Fetching a case with its beneficial owners, tax residencies
and audit trail is four REST round trips or one over-fetching endpoint. GraphQL
serves that shape well.

**What it is not for.** Nothing that mutates is exposed. A four-eyes approval
carries too many preconditions — role, ownership, hit state — to sit behind a
generic mutation field, and splitting the workflow across two protocols would
mean maintaining two sets of the same controls and testing both.

**The N+1 problem, which GraphQL reintroduces.** A page of twenty applications
each selecting `beneficialOwners` resolves through a per-item `@SchemaMapping`
as twenty separate queries; adding `taxResidencies` and `auditEvents` makes it
sixty. `@BatchMapping` collects the page and issues one `where application_id in
(…)` per collection — three queries regardless of page size.
`GraphQlApiIntegrationTest` counts the statements Hibernate actually issues and
asserts the count does not grow with the page, because this is exactly the kind
of regression that passes every functional test.

**Scalars.** Monetary amounts and timestamps are `String` in the schema, and
rendered explicitly in the resolver. An exact decimal must not be coerced
through a float, and ISO-8601 instants are unambiguous without a custom scalar.

---

## 8. Persistence choices

**Flyway owns the schema; `ddl-auto` is `none` in every deployed profile.** The
Oracle integration tests run with `validate`, which is where entity/DDL drift is
caught — at build time, with a clear message, rather than at container start.

**Two test databases.** The fast suite runs H2 in Oracle compatibility mode with
the schema generated from the entity model, so it needs no Docker. The
Testcontainers suite runs the real migrations against real Oracle. Reference
data has one source: the H2 profile replays the same `V2__` and `V3__` migration
files, which is why those contain nothing but plain `INSERT` statements.

**`default_batch_fetch_size: 25`.** Turns the per-application collection lookups
on a queue page from one query per row into one batched query per collection —
a one-line configuration change that removes an N+1 without a fetch join, and
without the in-memory pagination a collection fetch join would force.

**Optimistic locking, checked twice.** `@Version` on the aggregate catches two
writes racing inside the same instant. An explicit version comparison in
`ApplicationService.update` catches the commoner case — a client editing a stale
copy — and turns it into a deterministic 409 rather than a race whose outcome
depends on arrival order.

**`LIKE` with an explicit escape character.** SQL `LIKE` has no default escape,
and a user searching for "50%" means the literal string, not every row. The name
filter escapes `%`, `_` and the escape character itself. Without an explicit
`ESCAPE` clause, Hibernate emits `ESCAPE ''`, which H2 in Oracle mode treats as
matching nothing — a bug found by a test that expected two rows and got zero.

**No foreign key from `AUDIT_EVENT` to `CLIENT_APPLICATION`.** The audit trail
must survive the deletion of anything it describes.

---

## 9. The frontend

**Server state lives in exactly one place.** Every server call goes through the
single RTK Query service; the four feature slices hold UI state only. No
component keeps server data in local state, so there is never a second copy and
no synchronisation code.

**Tag invalidation is a domain decision, not plumbing.** A workflow action
invalidates the case *and* the queue, because dispositioning a hit changes the
risk badge in the list. Getting that wrong produces the worst kind of bug: the
request succeeds, and the checker keeps looking at a stale badge. `api.test.tsx`
counts requests to prove the invalidation happens.

**Errors are translated once.** The backend returns RFC 7807 with a
machine-readable `errorCode`; `Feedback.tsx` maps each code to a sentence an
analyst can act on. This is why the code exists at all — three of the failures
are HTTP 409, and "Conflict" tells a checker nothing about whether to finish
their review, reload, or escalate.

**Validation is duplicated deliberately.** The wizard validates each step in the
browser and the server validates again. The browser copy is a courtesy — it
stops a maker filling in four screens before being told the ownership totals
115% — and the server copy is the control. `wizardModel.ts` keeps the browser
rules in a plain module so they can be tested without rendering anything.

**Accessibility is structural, not a pass at the end.** The focus ring is set
once globally rather than per component, because removing it is the commonest
regression in an internal tool. Form controls are associated with their labels,
hints and errors by id, which is what makes a screen reader announce "Legal
name, required, invalid: enter the registered legal name" instead of just
"edit". The queue is a real `<table>` with a caption and scoped headers. Risk
ratings are stated in words as well as colour. The tests query by accessible
role and label rather than by test id — if a control cannot be found by the name
a screen reader would announce, the test fails.

**Webpack by hand.** The two things this project needs from a bundler —
route-level code splitting and long-term asset caching — are exactly the
decisions a scaffold hides. Content hashing on every asset plus `immutable`
caching in NGINX and `no-cache` on `index.html` means a deploy changes the
hashes, the document points at the new names, and no client is left holding a
stale bundle. A separate `framework` chunk keeps React cached across ordinary
deploys.

---

## 10. The edge

NGINX is the only thing a browser reaches. The frontend and the API therefore
share an origin: no CORS preflight, no third-party cookie problem, and no
service reachable from outside. In Kubernetes a default-deny NetworkPolicy makes
that structural rather than conventional — otherwise the login rate limit and
the security headers would be decorative, bypassable by calling a service
directly.

`proxy_next_upstream_tries 1` is worth noting: a failed write is never retried.
A POST that reached the service and then timed out may already have approved the
application, and sending it again could produce a second audit event for a
decision taken once.

---

## 11. What this design would cost at scale

Honest limits of the shape, distinct from the
[unimplemented features](../README.md#out-of-scope-and-production-gaps):

**Synchronous screening.** A submission blocks on the screening call. At volume
this belongs on a queue with an asynchronous callback — at which point the
`SCREENING` parked state stops being an edge case and becomes the normal path,
which is the main reason it is modelled as a first-class state rather than as a
flag.

**The index is per-instance.** Each screening replica holds its own copy of the
list, and a refresh on one does not reach the others. Fine at this size; beyond
it, the index belongs in a shared store or behind a coordinated reload.

**The audit journal grows without bound.** No partitioning, no archival. A real
system would partition by month and move cold partitions to cheaper storage —
never deleting them, which is why the append-only trigger is on rows rather than
on the table.

**One approval step.** Real onboarding has escalation tiers, periodic review
cycles and dual approval above a threshold. The state machine would extend to
them cleanly — that is the benefit of the pattern — but it does not model them
today.

# Argus

AI-assisted fraud monitoring built on **Java 25** and **Oracle Database 26ai**. Argus scores transactions in real
time, groups alerts into cases, finds fraud rings in a property graph, finds similar past cases and policy text with
vector search, and gives investigators a Claude-powered copilot that answers from that data with citations. It drafts
Suspicious Activity Reports for an analyst to edit and a manager to approve, and keeps a tamper-evident audit trail.

## Quick start: run everything

You need Java 25, Docker, and (optionally) an Anthropic API key. Maven is bundled as `./mvnw`.

**1. Start Oracle** (first start takes a minute or two):

```bash
docker compose up -d
docker compose ps                    # wait until the oracle service says "healthy"
```

**2. Build** (downloads dependencies on the first run; the embedding model is bundled):

```bash
./mvnw clean verify
```

**3. Choose your secrets** in the shell you will start the API from. Everything except the first line is optional,
but read the notes:

```bash
export ANTHROPIC_API_KEY=sk-ant-...        # copilot and report drafting; or run: ant auth login
export ARGUS_ADMIN_PASSWORD='choose-a-long-password'   # first admin "admin", 12+ characters, must not contain "admin"
export ARGUS_INGEST_KEY='any-long-random-string'       # lets the simulator post transactions
export ARGUS_AUDIT_KEY='another-long-random-string'    # keys the audit chain; keep it, you cannot change it later
```

Without `ANTHROPIC_API_KEY` everything works except the copilot and report drafting (they answer 503). If you leave
the admin password or ingest key unset, random ones are printed in the API log. Without an audit key the audit chain
is only SHA-256 and a warning is logged. Once you have started with an audit key you must always start with the same one.

**4. Start the API** (database migrations run automatically; four sample policies load on first start):

```bash
java -jar argus-api/target/argus-api-0.1.0-SNAPSHOT.jar
```

Wait for the log line `Started ArgusApplication`. The API and web app are on **http://localhost:8090**
(set `ARGUS_PORT` to use another port).

**5. Feed it transactions** from a second terminal, with the same ingest key:

```bash
ARGUS_INGEST_KEY='any-long-random-string' \
  java -jar argus-simulator/target/argus-simulator-0.1.0-SNAPSHOT.jar http://localhost:8090 300
```

About one transaction in ten is fraudulent, and three fraud rings are seeded. Cases appear within seconds; case
summaries are embedded in the background a few seconds later, and similar-case search needs those.

**6. Open http://localhost:8090 and sign in** as `admin` with your admin password. A short tour:

1. **Dashboard**: counts, cases by status, alerts by score. It refreshes itself.
2. **Cases**, then open the riskiest: the ring graph, the rules that fired, similar past cases, and the copilot scoped to that case ("Why was this flagged?", "Is this account part of a ring?").
3. Set the case to **Investigating**, or close it as *confirmed fraud* or *false positive*. Closed cases become evidence for future similar-case searches.
4. **Draft a report** on the case page. Edit the text and save.
5. **Users** (admin): add a Manager and an Analyst. Sign in as the manager and **approve** the report: only managers can, and it is signed with their name.
6. **Audit** (manager): see every step so far, press **Verify integrity**, and download an anchor.
7. **Rings**, **Policies** (add a policy and search it by meaning), and the full-page **Copilot**.

**7. Stop or reset:**

```bash
# stop the API with Ctrl+C
docker compose down        # stop Oracle, keep the data
docker compose down -v     # stop Oracle and delete all data (fresh start; the audit log is reset too)
```

### Troubleshooting

| Symptom | Fix |
|---|---|
| `permission denied` talking to Docker | Add yourself to the `docker` group, then log out and back in |
| `Port 8090 was already in use` | Start with `ARGUS_PORT=8095` and use that port everywhere |
| API cannot connect to the database | Oracle is still starting; check `docker compose ps`, then start the API again |
| Simulator prints `rejected the ingest key` | `ARGUS_INGEST_KEY` must be identical for the API and the simulator |
| Cannot sign in | Wrong password, or five failures locked that name for five minutes. A forgotten admin password means resetting the data (`docker compose down -v`) |
| Copilot or report drafting says 503 | `ANTHROPIC_API_KEY` is missing or wrong; set it and restart the API |
| API refuses to start about `ARGUS_AUDIT_KEY` | The audit log was written with a key; start with that same key (see [Tamper-evident audit](#tamper-evident-audit)) |
| Similar cases is empty | Summaries are embedded a few seconds after new alerts; wait and reload |

To run from source instead of the jar: `./mvnw -pl argus-api spring-boot:run`.

## Modules and features

Argus scores each transaction with four rules (high amount, high-risk country, velocity, shared device), stores it in
Oracle, raises an alert for MEDIUM and HIGH scores, and groups HIGH alerts into one active case per account.

| Module | Purpose |
|---|---|
| `argus-common` | Shared domain records (`Transaction`, `RiskAssessment`, `RuleHit`) |
| `argus-api` | Spring Boot 4 service: scores, stores and escalates transactions; serves alerts and cases |
| `argus-simulator` | Streams synthetic transactions, including seeded fraud patterns |

### Vector search

Cases and policy text are turned into 384-dimension embeddings and stored in Oracle `VECTOR` columns
(Flyway `V4`). Similarity is ranked in SQL with `VECTOR_DISTANCE(..., COSINE)`.

- **Case summaries:** each case is described in plain text (account, rules triggered, countries, ring)
  and embedded. Summaries are rebuilt in the background a few seconds after new alerts arrive.
- **Policies:** four sample policies load on first start. Text is split into chunks of about 600
  characters and each chunk is embedded.
- **Embedding model:** `all-MiniLM-L6-v2` through LangChain4j and ONNX Runtime, in-process (the model is
  bundled in the dependency jar, so it works offline). It sits behind the `Embedder` interface, so
  Oracle's in-database `VECTOR_EMBEDDING` can replace it later.

#### Vector indexes

Flyway `V8` adds an IVF (inverted file) vector index on case summaries and on policy chunks. IVF groups vectors around
centroids and a query scans only the nearest groups, so it reads a fraction of the table. Queries use
`FETCH APPROX FIRST n ROWS ONLY WITH TARGET ACCURACY 95`: the result is approximate by design.

Measured on this machine (Oracle Free in Docker), 60,000 synthetic clustered 384-dimension vectors, top 10:

| | Time per query | Recall of the true top 10 |
|---|---|---|
| Exact scan | 67 ms | 100% |
| IVF index, target accuracy 80 to 99 | 8 ms | 100% |

Recall is 100% here because the synthetic data forms tight clusters. Real embeddings are looser, so expect lower
recall at a lower target. Building the index took 92 seconds; with the 12 cases in a fresh install, the optimizer
simply scans the table, and the index starts to matter in the tens of thousands of rows.

- If a filter leaves a similar-cases query short of the requested count, Argus repeats it as an exact scan, so the index never shortens a result.
- `ARGUS_VECTOR_APPROXIMATE=false` switches back to exact scans; `ARGUS_VECTOR_ACCURACY` (50 to 99, default 95) sets the target.
- `GET /api/vector/indexes` shows each index, its status and row count. `POST /api/vector/indexes/rebuild` (admin) rebuilds
  them; an IVF index keeps the centroids it was built with, so rebuild after the data has grown or changed a lot.
- I used IVF because it needs no database setting. The in-memory HNSW index is faster but needs `VECTOR_MEMORY_SIZE`, which is 0 by default.

### Investigator copilot

A chat assistant for analysts, built on the Claude API (Anthropic Java SDK). It answers from Argus data only:
it calls read-only tools (`list_cases`, `get_case`, `get_ring`, `similar_cases`, `search_policies`) that
query Oracle, cites what it used, and advises rather than decides. Each question, its answer, the tools it
called and the token usage are stored in `copilot_audit` (Flyway `V5`).

Set `ANTHROPIC_API_KEY` (or run `ant auth login`) before starting the API, sign in, and use the Copilot page or the
panel on any case. Over HTTP, `POST /api/copilot/chat` with a session cookie and the CSRF header takes
`{"message":"Which open case is riskiest, and have we seen anything like it before?"}`.

Pass the returned `conversationId` to continue a chat; conversations live in memory (last 200) and reset on
restart. Without credentials the endpoint returns 503 and the rest of Argus works as normal.

| Setting | Default |
|---|---|
| `ARGUS_COPILOT_MODEL` | `claude-opus-5-5` |
| `ARGUS_COPILOT_EFFORT` | `medium` |

## API reference

Everything under `/api` needs a signed-in session cookie (`POST /api/auth/login`) except transaction ingest, which
takes the `X-Api-Key` header instead. See [Security](#security) for who may call what. Score one transaction:

```bash
curl -s localhost:8090/api/transactions -H 'Content-Type: application/json' -H "X-Api-Key: $ARGUS_INGEST_KEY" \
  -d '{"accountId":"ACC-1","counterpartyId":"ACC-2","amount":25000,"currency":"USD","country":"KP","deviceId":"DEV-9"}'
```

| Endpoint | Purpose |
|---|---|
| `POST /api/transactions` | Score and store a transaction; returns the assessment, `alertId` and `caseId` |
| `GET /api/alerts?limit=50` | Recent alerts, newest first |
| `GET /api/cases?status=OPEN` | Cases, riskiest first |
| `GET /api/cases/{id}` | One case with its alerts |
| `PATCH /api/cases/{id}/status` | Body `{"status":"INVESTIGATING"}`; OPEN, INVESTIGATING, ESCALATED or CLOSED. Closing needs `"resolution":"CONFIRMED_FRAUD"` or `"FALSE_POSITIVE"` |
| `GET /api/rings?minSize=3` | Detected fraud rings, largest first, with devices, transfer loops, alert stats and active case ids |
| `GET /api/rings/by-account/{id}` | The ring an account belongs to (404 if none) |
| `GET /api/cases/{id}/similar?limit=5&resolvedOnly=false` | Past cases that look like this one, with their outcome |
| `GET /api/search/cases?q=...` | Find cases from a plain-language description |
| `GET /api/policies/search?q=...` | Find the policy passages that answer a question |
| `GET /api/stats` | Headline numbers and chart data for the dashboard |
| `GET /api/rings/by-account/{id}/graph` | Nodes and edges of a ring, ready to draw |
| `POST /api/copilot/chat` | Ask the copilot a question. Body `{"message":"...","conversationId":"optional","caseId":"optional"}` |
| `GET/POST /api/policies`, `DELETE /api/policies/{id}` | List, add (`{"title","content"}`) and remove policy documents |
| `/api/auth/*`, `/api/users` | Sign in and out, change password; user administration (admins) |
| `/api/cases/{id}/sar`, `/api/sar/{id}/*` | Report drafting, editing, approval, export, integrity (see below) |
| `/api/vector/indexes` | Vector index status and rebuild |
| `/api/audit`, `/api/audit/verify`, `/api/audit/anchor` | Audit log, verification, anchor (managers) |

### Web UI

Open **http://localhost:8090/** once the API is running and sign in. It is plain HTML, CSS and JavaScript served by the
API (no build step), with light and dark themes.

| Page | What it shows |
|---|---|
| Dashboard | Transaction, alert, case and ring counts; cases by status; alerts by risk score; riskiest cases; latest alerts. Refreshes every 10 seconds. |
| Cases | Case queue, riskiest first, filterable by status and account |
| Case | Ring graph, alerts with the rules that fired, similar past cases, status and outcome controls, and the copilot scoped to that case |
| Rings | All detected rings and a drawn graph of each |
| Policies | Search policy by meaning, add and delete policy documents |
| Copilot | Full-page chat |
| Audit | Managers and admins browse the audit log, verify its integrity and download an anchor |
| Users | Administrators add people, change roles, reset passwords, disable accounts |
| Account | Change your own password |

### Graph ring detection

Accounts and devices are graph vertices; account-to-device usage and account-to-account transfers are
edges. They are kept current on every ingest and exposed to Oracle as the SQL property graph
`ARGUS_GRAPH` (Flyway `V3`), queried with `GRAPH_TABLE` (SQL/PGQ).

- **Ring** = accounts tied by a hub device (used by 3+ accounts) or by a loop of transfers (length 2 or 3).
- **Live rule** `SHARED_DEVICE` adds 25 points when a transaction's device is already used by 2+ other accounts.
- The simulator seeds 3 rings (`ACC-R1-*` to `ACC-R3-*`): 4 accounts each sharing one device, with a transfer loop.

Stream traffic:

```bash
ARGUS_INGEST_KEY=<the same key the API uses> \
  java -jar argus-simulator/target/argus-simulator-0.1.0-SNAPSHOT.jar http://localhost:8090 200
```

The schema is managed by Flyway (`argus-api/src/main/resources/db/migration`) and is applied automatically when the API starts.

### Security

People sign in with a username and password (BCrypt hashes in Oracle) and get an HttpOnly, SameSite session cookie
that lasts 8 hours; state-changing requests also need the CSRF token (the web app handles this). Argus
re-reads the account on every request, so disabling a user or changing a role takes effect immediately.
Five failed sign-ins lock a username for five minutes. Sign-ins, failures and account changes go to the
[audit log](#tamper-evident-audit), and each copilot question records who asked it. A signed report names the person who approved it.

| Role | Can |
|---|---|
| Viewer | Read cases, rings, policies, reports and the dashboard |
| Analyst | Plus update cases, use the copilot, draft and edit reports |
| Manager | Plus approve reports and add or delete policies |
| Admin | Plus manage users (`/api/users`) |

`POST /api/transactions` accepts only the ingest key (`X-Api-Key`), which grants nothing else. Every other `/api`
path is closed unless a rule opens it. Not yet covered: single sign-on, multi-factor, and a limit on sign-in
attempts by address (the lockout is per username and in memory).

### Tamper-evident audit

Every sign-in, failed sign-in, user change, case status change, report generation, edit and approval, policy change,
index rebuild and copilot question is written to `audit_log` (Flyway `V9`). The log has two independent protections:

1. **Oracle blockchain table.** The database itself refuses `UPDATE`, `DELETE`, `TRUNCATE` and `ALTER` on it
   (`ORA-05715`), even for the owner, and chains each row to the previous one with SHA2-512.
   `DBMS_BLOCKCHAIN_TABLE.VERIFY_ROWS` re-checks that chain.
2. **Argus's own chain.** Each entry carries `HMAC-SHA256(key, previous hash + its own fields)`. The key
   (`ARGUS_AUDIT_KEY`) lives outside the database, so someone with full database access cannot rebuild a log that
   still verifies. Without a key the chain is plain SHA-256 and the API logs a warning.

Entries are written in the same transaction as the action they describe: if the action rolls back, so does its entry,
and if the entry cannot be written the action does not happen. The only exception is the copilot, which never loses
an answer over a failed audit write and logs an error instead.

**Verification** (`GET /api/audit/verify`, managers and admins, also the Verify button on the Audit page) recomputes every
hash, walks the chain from the first entry, asks Oracle to verify its own chain, and cross-checks records the log
vouches for: copilot questions and answers (fingerprints in the log) and every approved report (a fingerprint of its
text and evidence). A report whose text is edited with plain SQL after approval shows "Changed since logged" on its page.

**Anchors.** A chain cannot show that entries were cut off its end. `GET /api/audit/anchor` returns the latest link; keep
a copy outside the database (the API also logs one every ten minutes, so ship logs away). Pass it back as
`/api/audit/verify?anchorSeq=..&anchorMac=..` to prove the log still contains that entry unchanged.

Try it: change a copilot answer with SQL (`update copilot_audit set answer = '...'`) or an approved report's text in
`sar_drafts`, then press Verify.

Limits to know:
- Argus refuses to start if `ARGUS_AUDIT_KEY` is missing or wrong for an existing HMAC chain, rather than append entries nothing could verify. Rotating the key is not supported: earlier entries need the key they were written with.
- The table is created with `NO DROP UNTIL 0 DAYS IDLE` so a development database can be reset. For production run `ALTER TABLE audit_log NO DROP UNTIL 365 DAYS IDLE;` and ship the anchors.
- Transactions ingested through `/api/transactions` are not audited (volume); their alerts and cases are in the database as before.
- The recorded address is the connection's remote address, which is the proxy's address behind a reverse proxy.
- Anyone who holds both the database and `ARGUS_AUDIT_KEY` can still forge entries; keep the key somewhere the database administrator cannot reach.

### Suspicious activity reports

From a case page, "Draft a report" produces a Suspicious Activity Report (SAR) draft. Argus gathers the evidence
deterministically (case, alerts, totals, ring, similar resolved cases, policy passages) and Claude writes only the
narrative sections from it, constrained to a JSON schema. The analyst edits the text, then a manager approves it,
which locks that version and signs it with their name. The model's original text is kept next to the edited text, and every report can be downloaded as Markdown.

| Endpoint | Purpose |
|---|---|
| `POST /api/cases/{id}/sar` | Draft a new version with Claude (takes up to a minute) |
| `GET /api/cases/{id}/sar` | All versions, newest first |
| `GET /api/sar/{id}` | One version |
| `PUT /api/sar/{id}` | Save the analyst's edits (drafts only) |
| `POST /api/sar/{id}/approve` | Managers and admins; signed with the caller's name; locks the version |
| `GET /api/sar/{id}/export` | Markdown download |

Needs `ANTHROPIC_API_KEY`, like the copilot. Drafts are AI-generated and must be checked before filing.

## Roadmap

All phases are built: core scoring and cases, graph rings, vector search and indexes, copilot, web UI, SAR drafting,
authentication with roles, and tamper-evident audit.

Not built yet: single sign-on and multi-factor sign-in, audit-key rotation, Select AI (natural language to SQL), and
embeddings computed inside Oracle with `VECTOR_EMBEDDING`.

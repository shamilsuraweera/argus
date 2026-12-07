# Argus

AI-assisted fraud monitoring built on **Java 25** and **Oracle Database 26ai**.
Argus scores transactions in real time, groups alerts into cases, and (planned) lets investigators
ask questions in plain language, answered from graph, vector and policy data with citations.

## Status

Phase 1: rules-based scoring, persistence to Oracle, alerts and cases, transaction simulator.

| Module | Purpose |
|---|---|
| `argus-common` | Shared domain records (`Transaction`, `RiskAssessment`, `RuleHit`) |
| `argus-api` | Spring Boot 4 service: scores, stores and escalates transactions; serves alerts and cases |
| `argus-simulator` | Streams synthetic transactions, including seeded fraud patterns |

## Requirements

Java 25, Maven 3.9+ (or `./mvnw`), Docker (for Oracle Free).

## Run

```bash
docker compose up -d           # Oracle Free on localhost:1521 (wait for "DATABASE IS READY TO USE!")
./mvnw clean verify            # build + tests
./mvnw -pl argus-api spring-boot:run
```

Score one transaction:

```bash
curl -s localhost:8090/api/transactions -H 'Content-Type: application/json' \
  -d '{"accountId":"ACC-1","counterpartyId":"ACC-2","amount":25000,"currency":"USD","country":"KP","deviceId":"DEV-9"}'
```

MEDIUM and HIGH scores raise an alert. HIGH alerts are grouped into one active case per account.

| Endpoint | Purpose |
|---|---|
| `POST /api/transactions` | Score and store a transaction; returns the assessment, `alertId` and `caseId` |
| `GET /api/alerts?limit=50` | Recent alerts, newest first |
| `GET /api/cases?status=OPEN` | Cases, riskiest first |
| `GET /api/cases/{id}` | One case with its alerts |
| `PATCH /api/cases/{id}/status` | Body `{"status":"INVESTIGATING"}`; OPEN, INVESTIGATING, ESCALATED or CLOSED |

Stream traffic:

```bash
java -jar argus-simulator/target/argus-simulator-0.1.0-SNAPSHOT.jar http://localhost:8090 200
```

The schema is managed by Flyway (`argus-api/src/main/resources/db/migration`) and is applied automatically when the API starts.

## Roadmap

1. Core: ingest, rules, persistence, alerts and cases
2. Graph: ring detection with SQL/PGQ property graphs
3. Vectors: embeddings, similar-case search, policy retrieval
4. Copilot: tool-using assistant and chat UI
5. Polish: audit trail, report drafting, dashboards

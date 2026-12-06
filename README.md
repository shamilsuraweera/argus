# Argus

AI-assisted fraud monitoring built on **Java 25** and **Oracle Database 26ai**.
Argus scores transactions in real time, groups alerts into cases, and (planned) lets investigators
ask questions in plain language, answered from graph, vector and policy data with citations.

## Status

Phase 1 scaffold: rules-based scoring API, transaction simulator, Oracle schema.

| Module | Purpose |
|---|---|
| `argus-common` | Shared domain records (`Transaction`, `RiskAssessment`, `RuleHit`) |
| `argus-api` | Spring Boot 4 service: `POST /api/transactions` returns a risk assessment |
| `argus-simulator` | Streams synthetic transactions, including seeded fraud patterns |
| `db/init` | Oracle schema, applied automatically by Docker Compose |

## Requirements

Java 25, Maven 3.9+ (or `./mvnw`), Docker (for Oracle Free).

## Run

```bash
docker compose up -d           # Oracle Free on localhost:1521 (optional for now)
./mvnw clean verify            # build + tests
./mvnw -pl argus-api spring-boot:run
```

Score one transaction:

```bash
curl -s localhost:8090/api/transactions -H 'Content-Type: application/json' \
  -d '{"accountId":"ACC-1","counterpartyId":"ACC-2","amount":25000,"currency":"USD","country":"KP","deviceId":"DEV-9"}'
```

Stream traffic:

```bash
java -jar argus-simulator/target/argus-simulator-0.1.0-SNAPSHOT.jar http://localhost:8090 200
```

The scoring endpoint does not persist to Oracle yet; that arrives with the next phase.

## Roadmap

1. Core: ingest, rules, persistence, alerts and cases
2. Graph: ring detection with SQL/PGQ property graphs
3. Vectors: embeddings, similar-case search, policy retrieval
4. Copilot: tool-using assistant and chat UI
5. Polish: audit trail, report drafting, dashboards

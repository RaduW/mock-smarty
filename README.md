# mock-smarty

A real Spring Boot application (Kotlin, Java 25) standing in for the smarty services, with a real environment
in Docker: PostgreSQL, Kafka, S3-compatible object storage and Temporal. It is the system that Cocoon and Vivarium
observe. Everything needed to build and run it is in this repository.

One codebase, several services: each instance runs with a **service profile** that makes it one of the smarty
services, with its own name, port and database schema.

| Service                    | Profile             | Port | Database schema     |
|----------------------------|---------------------|------|---------------------|
| `smarty-claims`            | `claims`            | 8081 | `claims`            |
| `smarty-document-provider` | `document-provider` | 8082 | `document_provider` |
| `smarty-integration`       | `integration`       | 8083 | `integration`       |

## What runs where

| Container  | Image                 | On your machine                                   | From other containers |
|------------|-----------------------|---------------------------------------------------|-----------------------|
| `smarty-claims`, `smarty-document-provider`, `smarty-integration` | built from this repository | http://localhost:8081, 8082, 8083 | `smarty-claims:8081`, … |
| `postgres` | `postgres:18.6`       | `localhost:5432`, database / user / password `smarty`; `wal_level=logical` (for Mycelium) | `postgres:5432`   |
| `kafka`    | `apache/kafka:4.4.0` (KRaft, no ZooKeeper) | `localhost:9092`             | `kafka:19092`         |
| `rustfs`   | `rustfs/rustfs:1.0.4` (S3 API) | http://localhost:9000                    | `http://rustfs:9000`  |
|            | RustFS console        | http://localhost:9001, login `smarty` / `smarty-secret` |                 |
| `temporal` | `temporalio/temporal:1.10.1` (the dev server, namespace `smarty`) | `localhost:7233` (gRPC) | `temporal:7233` |
|            | Temporal UI           | http://localhost:8233                             |                       |

[RustFS](https://github.com/rustfs/rustfs) is an S3-compatible store and a drop-in replacement for MinIO,
which no longer publishes container images. The application only uses the S3 API, so MinIO or AWS S3 work
the same (set `MOCK_SMARTY_S3_ENDPOINT` and the credentials).

## Prerequisites

- Docker (Docker Desktop) running. Nothing else: the application is built inside Docker.
- Optionally [just](https://github.com/casey/just): `just` lists shortcuts for the commands below (`just up`,
  `just down`, `just run claims`, …).
- To build or run it outside Docker (IDE, `./gradlew`): a JDK 25. Gradle itself comes with the wrapper.
- Ports 8081–8083, 5432, 9092, 9000, 9001, 7233 and 8233 free on your machine (stop a local PostgreSQL or Kafka first).

## Run everything in Docker

```bash
docker compose up -d --build     # build the application image and start all containers
docker compose ps                # all should be "running"; postgres, kafka and rustfs "healthy"
curl localhost:8081/api/instance # {"name":"smarty-claims","port":8081}
curl localhost:8082/api/instance # {"name":"smarty-document-provider","port":8082}
curl localhost:8083/actuator/health
```

Logs: `docker compose logs -f smarty-claims` (or any other container name).

After changing the code, `docker compose up -d --build` again rebuilds and restarts the application.

## Run the application from the IDE

Start only the environment, then run `MockSmartyApplication` from IntelliJ with a service profile (in the run
configuration: *Active profiles* `claims`), or with Gradle:

```bash
docker compose up -d postgres kafka rustfs temporal
./gradlew bootRun --args='--spring.profiles.active=claims'      # http://localhost:8081
```

Each service has its own port, so all three can run from the IDE at the same time. Without a profile the
application stops right away and says so. The hosts in `src/main/resources/application.yaml` point to the
containers' ports on localhost. Stop the container of a service first if it is running
(`docker compose stop smarty-claims`), since it uses the same port.

## Services and profiles

`src/main/resources/application.yaml` holds what all services share; `application-<profile>.yaml` makes an
instance a particular service:

```yaml
# application-claims.yaml
spring:
  application:
    name: smarty-claims        # service name: logs, Kafka consumer group, GET /api/instance
server:
  port: 8081
mock-smarty:
  database-schema: claims      # its schema and migrations (db/migration/claims)
```

In `compose.yaml` each service is a block that only picks its profile and publishes its port; the rest comes
from the shared `x-mock-smarty` blocks:

```yaml
  smarty-claims:
    <<: *mock-smarty
    environment:
      <<: *mock-smarty-environment
      SPRING_PROFILES_ACTIVE: claims
    ports: ["8081:8081"]
```

To add a service: a new `application-<profile>.yaml` (name, port, schema), a migration folder
`src/main/resources/db/migration/<schema>` with a `V1__init.sql`, a block in `compose.yaml`, and the profile in
`SERVICE_PROFILES` (`MockSmartyApplication.kt`).

As the services start to differ in what they do (endpoints, Kafka listeners), switch components on with
properties in the profile files (`@ConditionalOnBooleanProperty("mock-smarty.<feature>.enabled")`) rather
than with `@Profile`: a profile then lists the features of its service, and the code doesn't depend on the
service names.

What a service takes from its environment (compose.yaml sets these to the container names):

| Variable / property | Default | Meaning |
|---------------------|---------|---------|
| `SPRING_PROFILES_ACTIVE` | — (required) | service profile: `claims`, `document-provider` or `integration` |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/smarty` | database |
| `SPRING_KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka |
| `MOCK_SMARTY_S3_ENDPOINT` | `http://localhost:9000` | S3 API; credentials `MOCK_SMARTY_S3_ACCESS_KEY` / `MOCK_SMARTY_S3_SECRET_KEY` |
| `MOCK_SMARTY_S3_BUCKET` | `claim-documents` | created on startup if missing |
| `MOCK_SMARTY_TEMPORAL_TARGET` | `localhost:7233` | Temporal (smarty-claims); also `MOCK_SMARTY_TEMPORAL_NAMESPACE` (`smarty`), `MOCK_SMARTY_TEMPORAL_TASK_QUEUE` (`claims`) |
| `SERVER_PORT` | from the profile | to run a second copy of a service on another port |

All services share the Kafka broker and the bucket. Each service is its own Kafka consumer group (its name).

## HTTP API

Each service has only its own endpoints (switched on by its profile: `mock-smarty.<feature>.enabled`). Errors
are problem JSON (`detail` says what went wrong; validation errors also list the fields in `errors`).

**smarty-claims** (8081)

| Endpoint | |
|----------|---|
| `GET /api/clients?page=0&size=20`, `GET /api/clients/{clientNumber}` | clients, newest first |
| `POST /api/clients`, `PUT /api/clients/{clientNumber}` | create (number assigned, e.g. `C-00013`), change |
| `GET /api/clients/{clientNumber}/policies` | a client's policies |
| `POST /api/policies`, `GET /api/policies/{policyNumber}` | create a policy for a client (claims are made on policies) |
| `GET /api/claims?status=OPEN&page=0&size=20`, `GET /api/claims/{claimNumber}` | claims, newest first |
| `POST /api/claims`, `PUT /api/claims/{claimNumber}` | create (OPEN, e.g. `CL-2026-112061`; starts its workflow, see Temporal), change; send `version` from the claim read to get 409 if it changed meanwhile |
| `POST /api/populate?clients=5&claims=20` | made-up clients (with one or two policies each) and claims (without workflows) |

```bash
curl -X POST localhost:8081/api/clients -H 'Content-Type: application/json' \
  -d '{"firstName":"Eva","lastName":"Neu","birthDate":"1990-02-02","street":"Gasse 2","zipCode":"1010","city":"Wien"}'
curl -X POST localhost:8081/api/policies -H 'Content-Type: application/json' \
  -d '{"clientNumber":"C-00013","mandant":110,"product":"HOUSEHOLD","startDate":"2026-01-01","annualPremium":312.50}'
curl -X POST localhost:8081/api/claims -H 'Content-Type: application/json' \
  -d '{"policyNumber":"POL-0000021","lossDate":"2026-11-01","description":"Burst pipe","estimatedAmount":1800}'
curl -X PUT localhost:8081/api/claims/CL-2026-112061 -H 'Content-Type: application/json' \
  -d '{"status":"IN_REVIEW","lossDate":"2026-11-01","description":"Burst pipe","estimatedAmount":2100,"version":0}'
```

**smarty-document-provider** (8082): files in the bucket, descriptions in its schema; asks smarty-claims
whether a claim exists (404 if not, 409 if it is REJECTED or PAID).

| Endpoint | |
|----------|---|
| `POST /api/claims/{claimNumber}/documents` | upload (multipart: `file`, `documentType` PHOTO / POLICE_REPORT / INVOICE / REPAIR_ESTIMATE / MEDICAL_REPORT, optional `uploadedBy`) |
| `GET /api/claims/{claimNumber}/documents` | a claim's documents, newest first |
| `GET /api/documents/{id}`, `GET /api/documents/{id}/content` | a document's description, its file |
| `POST /api/populate?documents=10` | made-up documents for recent open claims |

```bash
curl -X POST localhost:8082/api/claims/CL-2026-112061/documents -F file=@report.pdf -F documentType=POLICE_REPORT
```

**smarty-integration** (8083): the external systems are simulated (Nexa answers 503 now and then); claims and
documents come from the other two services.

| Endpoint | |
|----------|---|
| `POST /api/nexa/claims/{claimNumber}/report` | report a claim to Nexa: a CLAIM_REPORTED message, SENT or FAILED |
| `GET /api/nexa/messages?claimNumber=…` | messages exchanged with Nexa |
| `POST /api/dms/documents/{documentId}/archive` | archive a document in the DMS (409 if archived already) |
| `GET /api/dms?claimNumber=…` | DMS entries |

## Database

One PostgreSQL database, `smarty`, with one schema per service, standing in for the separate databases of the
real services. A service only uses its own schema: its connections, Flyway and Hibernate are set to it.

Each schema is managed by Flyway, with its own migrations in `src/main/resources/db/migration/<schema>`,
applied when the service starts; Flyway creates the schema the first time. Hibernate only validates the
schema against the entities.

| Schema | Tables | Migrations |
|--------|--------|------------|
| `claims` | `clients`, `policies` (of a client), `claims` (on a policy) | `V2__create_tables.sql`, `V3__sample_data.sql`: 12 clients, 20 policies, 60 claims |
| `document_provider` | `documents`: claim documents, the files being in the S3 bucket | 45 documents |
| `integration` | `nexa`: messages with the claims-handling partner Nexa; `dms`: documents handed to the document management system; `poss`: policies synchronised with the policy system POSS | 40 / 30 / 20 rows |

Every table has `created_at` and `last_modified_at`; a trigger sets `last_modified_at` on every update.
References across services (a claim number in `documents`, a policy number in `poss`) are plain columns, no
foreign keys, as between separate databases. The sample data is made up; it is applied once, like any
migration (`just reset` and a restart bring it back to the original state).

Connect with any client to `localhost:5432`, database `smarty`, user and password `smarty`, or:

```bash
docker compose exec postgres psql -U smarty smarty
smarty=# \dn                          -- the schemas
smarty=# \dt claims.*                 -- the tables of smarty-claims
```

## Kafka

The services tell each other about documents. Messages are JSON, keyed by the claim number, with an
`eventType` header (the message's name); topics and messages are in `common/Messages.kt`.

| Topic | From → to | Message | When |
|-------|-----------|---------|------|
| `document-added` | smarty-document-provider → smarty-claims | `DocumentAdded`: `documentId`, `claimNumber`, `documentType`, `fileName`, `contentType`, `sizeBytes`, `uploadedBy` | a document was uploaded (also by `POST /api/populate`), once stored |
| `document-modified` | smarty-claims → smarty-integration | `DocumentModified`: `claimNumber`, `claimStatus`, `documentId`, `documentType`, `fileName`, `change` (`ADDED`) | smarty-claims got a `document-added` for a claim it knows (unknown claims: a warning, nothing sent) |

smarty-integration only logs what it got (`Claim CL-2026-112079: processed document report.txt
(POLICE_REPORT, ADDED)`). The topics are created when the services start; each service reads with its own
consumer group, from the earliest message the first time.

```bash
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
  --topic <topic> --from-beginning
```

New topics get 3 partitions.

## Temporal

smarty-claims starts a workflow for each claim created through `POST /api/claims`, once the claim is committed,
and runs it with its own worker (`claims/ClaimWorkflow.kt`):

| | |
|---|---|
| Namespace, task queue | `smarty`, `claims` |
| Workflow | `ClaimWorkflow`, id `claim-<claim number>` (e.g. `claim-CL-2026-112061`), input the claim number |
| What it does | activity `RegisterClaim`, a 20 s timer, activity `NotifyHandler`; each activity logs a line (`Registered claim …`, `Notified the handler of claim …`) |

If Temporal can't be reached, the claim is still created and the error is logged. Claims made by
`POST /api/populate` start no workflow. The runs, their history and timers are in the Temporal UI
(http://localhost:8233, namespace `smarty`), or:

```bash
docker compose exec temporal temporal workflow list --namespace smarty
docker compose exec temporal temporal workflow show --namespace smarty --workflow-id claim-CL-2026-112061
```

## Vivarium studies

`studies/` holds project studies for Vivarium (`~/dev/vivarium`), read-only there and offered to everyone who
points `studies.project_directory` in their `vivarium.yaml` at it:

- `document-added.study`: an upload followed through `document-added` and `document-modified` to
  smarty-integration's log;
- `claim-workflow.study`: a claim created, and its `ClaimWorkflow` run followed from start to close (with a link
  into the Temporal UI); a second story lists all workflow runs;
- `TEMPLATES/`: request, Kafka and query files to open in any study (claims, creating one, which starts its
  workflow; documents, the two topics; `examples/HTTP messages.http`, a request of each kind: query parameters,
  stored values and named answers, JSON bodies, built-in values, a body from an attachment, multipart uploads with
  inline and attached files, errors on purpose; `examples/Kafka messages.kafka`, the same for Kafka: every field
  (key, partition, headers), values stored after sending, a message without a key, one that can't be read;
  `examples/SQL queries.sql` and `examples/Bucket queries.sql`, a query that runs and others to swap in: joins,
  grouping, time, JSON, window functions and consistency checks on the database; keys split into claim and
  file, counts, file types, duplicates and stray keys in the bucket).

Base URLs are `{{service.<source>}}`, the Mycelium listeners Vivarium knows about (`mycelium.mock-smarty.yaml`
in `~/dev/mycelium`).

## Stop and reset

```bash
docker compose down              # stop and remove the containers; data is kept
docker compose down -v           # also delete the database, the stored files and Temporal's history
```

## Build and test

```bash
./gradlew build                  # compile + tests
```

The tests cover the web layer only and need no containers; the whole application is tried with
`docker compose up`.

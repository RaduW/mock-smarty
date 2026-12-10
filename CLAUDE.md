# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project

mock-smarty is a real Spring Boot (Kotlin, Java 25) application standing in for the smarty services, with a
real environment in Docker. It is the system that Cocoon (`~/dev/cocoon`), Vivarium (`~/dev/vivarium`) and
Mycelium (`~/dev/mycelium`) observe and send requests to. It was part of the Cocoon repository (moved out with
its history).

- One codebase, several services: each instance runs with a service profile (`claims`, `document-provider`,
  `integration`; `src/main/resources/application-<profile>.yaml`) that sets its name, port (8081–8083) and its
  own schema in the shared PostgreSQL database (Flyway migrations in `db/migration/<schema>`).
- Package `com.github.raduw.mocksmarty`.
- `compose.yaml` runs PostgreSQL, Kafka (KRaft), RustFS (S3-compatible) and Temporal (the dev server with its
  UI, namespace `smarty`; smarty-claims starts a `ClaimWorkflow` per claim) plus the three services; the
  `Dockerfile` builds the application inside Docker, so no local JDK is needed to run the stack.
- **The other repositories depend on it:** the compose project name (`mock-smarty`, so the network
  `mock-smarty_default`), container names, ports, credentials, schemas, tables and endpoints are used by
  Cocoon's, Vivarium's and Mycelium's configuration and tests. PostgreSQL runs with `wal_level=logical`
  for Mycelium's PostgreSQL watcher. Changing
  them means changing those too; say so before doing it.

See `README.md` for the services, their endpoints, the database and Kafka.

## Commands

```bash
just up                  # build the image and start everything in Docker (just down / reset / ps / logs)
just env                 # only PostgreSQL, Kafka, RustFS and Temporal
just run claims          # one service with Gradle against the stack (stops its container first)
just build               # ./gradlew build: compile + tests (web layer only, no containers)
```

Or directly: `docker compose up -d --build`, `docker compose down [-v]`, `./gradlew build`.

## Working agreements

- Commit or push only when asked.

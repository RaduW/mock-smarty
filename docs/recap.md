# Recap: mock-smarty as its own repository

This file is the hand-over for work in this repository. It says where mock-smarty comes from, its state, and
which other repositories depend on what. `README.md` describes the application itself (services, endpoints,
database, Kafka); `CLAUDE.md` holds the commands and working agreements.

## Where it comes from

- mock-smarty was the `mock-smarty/` folder of the Cocoon repository (`~/dev/cocoon`). Cocoon is the prototype
  of a dev monitor; it simulates its own events and used mock-smarty as a real system to observe.
- It was moved out on 2026-11-30 **with its history**: `git subtree split --prefix=mock-smarty` in Cocoon, then
  pulled into this new repository. The first three commits are the ones from Cocoon:
  - `c147534` add mock services
  - `ce2c9c7` add some tables
  - `ee51a77` add some services on mock-smarty
- The folder is removed from Cocoon.
- The reason: everything needed to build and run the mock-smarty servers in Docker lives in one repository
  that Cocoon, Vivarium and Mycelium all use.

## What was added after the move

- `justfile`: `just up` / `env` / `down` / `reset` / `ps` / `logs` / `restart` / `run <profile>` / `build`
  (the mock-smarty recipes of Cocoon's justfile, now run from here).
- `CLAUDE.md`, and this recap.
- `.gitignore`: `.DS_Store`.
- `README.md`: no longer says it's part of Cocoon; mentions `just`; `cd mock-smarty` removed from the examples.

Nothing in the application, `compose.yaml` or `Dockerfile` changed.

## Verified after the move

- `./gradlew build` passes.
- `docker compose up -d --build --wait` from this repository: postgres, kafka, rustfs and the three services
  healthy; `GET :8081/api/instance` → `smarty-claims`, `:8082` → `smarty-document-provider`,
  `:8083/actuator/health` → `UP`. Stopped again with `docker compose down` (data volumes kept).
- The compose project name is still `mock-smarty`, so the containers, the network (`mock-smarty_default`) and
  the volumes (`mock-smarty_postgres-data`, `mock-smarty_rustfs-data`) are the same as before the move; the
  existing data is still used.

## Who depends on it, and on what

All three find this checkout at `~/dev/mock-smarty`, or at `MOCK_SMARTY_DIR` (in their justfiles; it replaced
`COCOON_DIR`). Their `just up` / `just stack …` recipes run `docker compose -f <this repo>/compose.yaml`.

| Repository | Uses |
|---|---|
| **Cocoon** (`~/dev/cocoon`) | `just dev` / `up` / `smarty <profile>` / `smarty-build` / `check`. `src/main/resources/resources.yaml`: database `jdbc:postgresql://localhost:5432/smarty`, user/password `smarty`, schemas `claims`, `document_provider`, `integration`; S3 store `http://localhost:9000`, `smarty` / `smarty-secret`, bucket `claim-documents`. Its example requests (`Claim flow.http`) call the endpoints on 8081–8083. |
| **Vivarium** (`~/dev/vivarium`, the real product growing out of Cocoon) | The same database and S3 settings in `vivarium.yaml`; Kafka on `localhost:9092`. In Docker it joins the external network `mock-smarty_default` (`docker/compose.mock-smarty.yaml`) and reaches the containers by name. Tests and examples use the schemas, tables and endpoints. |
| **Mycelium** (`~/dev/mycelium`, the processes that feed Vivarium events) | Layers its own `mock-smarty/compose.override.yaml` on this compose file: PostgreSQL with `wal_level=logical`. `mycelium.mock-smarty.yaml`: HTTP listeners in front of 8081–8083, the database (schemas as above), Kafka on 9092, and log files at `~/dev/mock-smarty/logs/<service>*.log`. |

So the following are a contract: the compose project name, container and network names, published ports
(8081–8083, 5432, 9092, 9000/9001, Temporal 7233/8233), credentials, database/schema/table names, the bucket, and the HTTP
endpoints. Changing any of them means changing the dependents too; say so first.

## Temporal (added 2026-12-08)

- `compose.yaml`: `temporal`, Temporal's dev server with its UI (7233, 8233), namespace `smarty`, data in the
  volume `temporal-data`. smarty-claims depends on it.
- smarty-claims starts a `ClaimWorkflow` (id `claim-<claim number>`) per claim created through the API, after
  commit, and runs it with its worker (`claims/ClaimWorkflow.kt`, the plain Temporal Java SDK).
- Why: Vivarium shows Temporal workflow runs (its step 22), from Mycelium's Temporal watcher; this gives them
  something real to watch.

## Open points and ideas (nothing decided)

- **Stale mentions in Vivarium:** `CLAUDE.md` (lines ~52–53, ~75), `docs/vivarium-plan.md` (line ~173,
  "stays in the Cocoon repository") and the comment on line 4 of `vivarium.yaml` still say mock-smarty is in
  Cocoon.
- **`wal_level=logical`:** Mycelium keeps it in an override only because Cocoon was not to be changed. Now that
  mock-smarty is its own repository, it could go into `compose.yaml` here and the override could be dropped
  (needs a recreated postgres container). Ask first.
- **Log files:** mock-smarty writes no log files (console only). Mycelium expects them in
  `~/dev/mock-smarty/logs/` when a service runs with e.g. `LOGGING_FILE_NAME=logs/claims.log
  LOGGING_STRUCTURED_FORMAT_FILE=ecs`. If wanted, `just run <profile>` could set that, and `logs/` would go
  into `.gitignore`.

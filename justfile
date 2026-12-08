# mock-smarty: the smarty services and their environment (PostgreSQL, Kafka, RustFS, Temporal) in Docker. `just` lists the recipes.
#
#   just up / down     the whole stack in Docker
#   just env           only PostgreSQL, Kafka, RustFS and Temporal (run services from the IDE or with `just run <profile>`)

set shell := ["bash", "-euo", "pipefail", "-c"]

stack := "docker compose"

# List the recipes
default:
    @just --list --unsorted

# ---- the stack in Docker ----

# Start everything: PostgreSQL, Kafka, RustFS, Temporal and the smarty services; the image is rebuilt if its code changed (Docker's cache makes it quick otherwise)
up: docker-running
    {{stack}} up -d --build --wait
    {{stack}} ps

# Start only PostgreSQL, Kafka, RustFS and Temporal
env: docker-running
    {{stack}} up -d --wait postgres kafka rustfs temporal

# Stop the stack (data is kept)
down: docker-running
    {{stack}} down

# Stop the stack and delete its data (database, Kafka topics, stored files, workflow history)
[confirm("Delete the database, Kafka topics, stored files and workflow history of the stack? (y/N)")]
reset: docker-running
    {{stack}} down -v

# Show the stack's containers and their state
ps: docker-running
    {{stack}} ps

# Follow the logs of the stack, or of some containers (e.g. `just logs smarty-claims kafka`)
logs *containers: docker-running
    {{stack}} logs -f {{containers}}

# Rebuild the image and restart the smarty services with it
restart: docker-running
    {{stack}} up -d --build --wait smarty-claims smarty-document-provider smarty-integration

# ---- outside Docker ----

# Run one smarty service locally with its profile (claims, document-provider, integration), against the stack's PostgreSQL, Kafka, RustFS and Temporal. Stops its container first, which uses the same port.
run profile: env
    {{stack}} stop smarty-{{profile}}
    ./gradlew bootRun --args='--spring.profiles.active={{profile}}'

# Build and test (no Docker needed)
build:
    ./gradlew build

# ---- helpers ----

# Fail early, with a hint, when Docker isn't running
[private]
docker-running:
    @docker info > /dev/null 2>&1 || { echo "Docker is not running: start Docker Desktop and try again." >&2; exit 1; }

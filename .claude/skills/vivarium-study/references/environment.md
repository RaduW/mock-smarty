# The environment: what the study talks to

A study only works with the names of the user's setup: where the services are reached, what Vivarium calls
the databases and buckets, which sources the events come with. Find them before writing; never guess them.

## The pieces

```
the application (e.g. smarty) ── services on their ports (from the IDE, bootRun, Docker)
        ▲                          PostgreSQL, Kafka, S3 (often in Docker)
        │ watched by
Mycelium ── an HTTP proxy in front of each service (its listener ports)
        │    and watchers of the database, the Kafka topics, the log files, the services' health
        ▼ events through a FIFO
Vivarium ── the UI: events, studies, queries on its configured databases and buckets
```

- **Requests in a study go to Mycelium's listener ports,** which forward to the services. A request sent
  straight to a service's own port works, but leaves no `http` event.
- **Queries name Vivarium's databases and buckets** (its configuration), not PostgreSQL's.
- **Events carry Mycelium's `source` names:** the listener's, the database's, the Kafka cluster's, the log
  file's. Filters in events blocks use them.

## Finding the names

Try these in order; stop when you have what the study needs.

1. **Vivarium, if it's running** (default `http://127.0.0.1:8090`; ask if it's elsewhere):

   ```bash
   curl -s http://127.0.0.1:8090/api/resources/databases   # [{name, schemas: [{name, tables: [{name, columns, primaryKey}]}], error}]
   curl -s http://127.0.0.1:8090/api/resources/buckets     # [{name, store, location, description}]
   ```

   `name` of a database is what `-- @database` takes; `store` and `name` of a bucket are what `-- @bucket`
   takes. The table and column lists are the real schema: use them for queries.

   ```bash
   curl -s http://127.0.0.1:8090/api/global                # {"service": {"smarty-claims": "http://127.0.0.1:18081", …}}
   ```

   The services Mycelium proxies, by `source`, with the URL to call: what `{{service.<source>}}` fills in
   (see [http-files.md](http-files.md)). Empty when no Mycelium with HTTP listeners has connected yet.
2. **Vivarium's configuration** (`vivarium.yaml` where the user runs Vivarium, often its checkout):
   `resources.databases[].name`, `resources.s3_stores[].name`, `resources.buckets[]` (`name`, `store`).
3. **Mycelium's configuration** (`mycelium.yaml`, or the file passed with `--config`, where the user runs
   Mycelium):

   ```yaml
   http:
     listeners:
       - { source: smarty-claims, port: 18081, target: http://localhost:8081 }   # call 18081, events say smarty-claims
   postgres:
     - { source: smarty-db, url: …, schemas: [claims, …] }                       # db events: source smarty-db
   kafka:
     source: kafka                                                                # kafka events: source kafka
   logs:
     files: [{ source: smarty-claims, path: … }]                                  # log events by service
     containers: [{ source: smarty-claims, container: smarty-claims }]
   status:
     services: [{ source: smarty-claims, url: …/actuator/health }]                # status events (UP, DOWN, …)
   ```
4. **The application's own configuration:** its ports (`server.port`, compose files), Kafka topics (producer
   and listener code, `application*.yaml`), schemas and tables (migrations, entities), bucket names.
5. **Ask the user** for what's still missing, in one question listing it all: "Which port does Mycelium's
   proxy for the claims service listen on? What is the database called in Vivarium?".

If something can't be found and the user isn't there to ask, use a clearly named variable
(`@claims = http://localhost:18081`) and say in the story's first paragraph what to check.

## What the study's text should say about the setup

At the top of the story, one short list: what must be running (the services, Mycelium with which
configuration, Vivarium with the FIFO), and which values to adjust if the setup differs (the `@variables` of
the first http block). Keep it to what this study needs.

## Values that must exist

Requests often need ids that exist in the database (a client, a policy). Prefer:
1. creating them in an earlier step of the story (and storing the id with `> @client = $.id`);
2. a query block that finds one (`select id from claims.clients limit 1`) with a note to copy it;
3. a variable with a value from the test data or the migrations, marked as such.

# Events and filters (```events blocks)

Vivarium shows a live list of events, sorted by `timestamp` (oldest at the top). An ```events block in
a story embeds that list, filtered by rules. Each rule is an expression evaluated against the event's
JSON. This file covers the JSON (what the Mycelium watchers actually write), the expression language,
and the block syntax.

## The event JSON

**Fields on every event:**

| Field | Notes |
|---|---|
| `type` | `http`, `kafka`, `db`, `bucket`, `status`, `log` or `workflow` |
| `id` | 8 random characters, set by Vivarium. Only an identity, so never filter on it |
| `timestamp` | ISO-8601 in UTC with `Z`, e.g. `"2026-11-22T10:15:03.123456Z"`: when it happened |
| `tmsp` | set by Vivarium: `timestamp` as a number, seconds since 1970 with the microseconds as decimals (`1795082400.360128`), to compare: `$.tmsp > 1795082400` |
| `commitTimestamp` | set by Vivarium: when it entered the list (same format) |
| `source` | what the event is about: a service (http, log, status), the Kafka cluster, the database, the Temporal server |
| `correlationId` | optional; taken from the system's own trace headers or log fields, never invented |
| `outOfOrder` | `true` if the event arrived late and was inserted afterwards; otherwise absent |

**Fields per type** (`?` = may be absent). Fields without a value are **left out**, not set to `null`.

| `type` | Fields |
|---|---|
| `http` | `direction` (`IN`/`OUT`), `method`, `url`, `status?` (number), `requestHeaders`, `requestBody?`, `responseHeaders?`, `responseBody?`, `durationMs?` |
| `kafka` | `topic`, `partition`, `offset`, `key?` (string), `headers` (object of strings), `payload?` |
| `db` | `schema`, `table`, `operation` (`INSERT`/`UPDATE`/`DELETE`), `before?`, `after?` (rows: column → value) |
| `bucket` | `bucket`, `key`, `size`, `contentType?`, `operation` (`CREATED`/`OVERWRITTEN`/`DELETED`) |
| `status` | `status` (`UP`/`DEGRADED`/`HUNG`/`STARTING`/`DOWN`, a string), `previousStatus?`, `port?`, `details?` |
| `log` | `level` (`TRACE`/`DEBUG`/`INFO`/`WARN`/`ERROR`), `levelNumber` (0–4, TRACE 0 … ERROR 4), `logger`, `message`, `thread?`, `exception?` |
| `workflow` | `phase` (`STARTED`/`CLOSED`), `namespace`, `workflowId`, `runId`, `workflowType`, `taskQueue?`, `status` (`RUNNING`/`COMPLETED`/`FAILED`/`CANCELED`/`TERMINATED`/`CONTINUED_AS_NEW`/`TIMED_OUT`), `startTime`, `closeTime?` |

Watchers may add extra fields. Vivarium keeps them, and filters can use them like any other field.

## What Mycelium writes

- **http** (a reverse proxy, one listener per service; `source` = the listener's name):
  - Only `direction: "IN"`. There are no `OUT` events.
  - **Two events per call**, both with the same `callId` and with `phase` set to `STARTED` or `COMPLETED`:
    - `STARTED`: written when the request headers arrive. It has `method`, `url`, `requestHeaders` and
      `correlationId?`. There is no body, `status`, response or `durationMs`.
    - `COMPLETED`: written when the response ends. It holds the whole call, request body included.
  - `url` is the path and query as the caller sent it (`/api/claims/112005?full=true`), not a full URL.
  - Bodies: JSON bodies come as JSON, text bodies as a string, binary bodies are left out. Each body copy
    is limited to 64 KiB. Large JSON is shortened but stays valid JSON.
  - Extra fields: `requestBodySize`, `responseBodySize`, `requestBodyTruncated`, `responseBodyTruncated`.
    If the service didn't answer, the event has `status: 502` and an `error` field
    (`"connection refused"`, `"timed out after 60 s"`).
  - `correlationId` comes from `traceparent` (its 32-hex trace id), `X-Correlation-Id` or `X-Request-Id`.
  - A response that never ends (SSE, a hung call) only has a `STARTED` event.
- **kafka**: one event per message.
  - No direction (no producer or consumer side).
  - `source` = the cluster's name (default `"kafka"`), not a service.
  - `key` and header values are strings.
  - `payload` is JSON if it parses as JSON, otherwise a string. Binary payloads are left out.
  - Extra fields: `payloadSize`, `payloadTruncated`.
- **db** (PostgreSQL logical replication; `source` = the configured database name): one event per changed
  row.
  - `timestamp` = the commit time, the same for every row of a transaction.
  - Extra field `transactionId`, also the same for every row of a transaction.
  - `after` is present for INSERT and UPDATE. `before` is present for UPDATE and DELETE, but by default
    holds **only the key columns**, and on an UPDATE only when the key changed (unless the table has
    `REPLICA IDENTITY FULL`).
  - Columns use the database's names (usually snake_case).
  - Values:
    - numbers are numbers; `numeric` values that aren't exact become strings;
    - timestamps are ISO strings, `json`/`jsonb` values are JSON, SQL `NULL` is `null`.
  - Extra fields:
    - `unchangedColumns`: large values an UPDATE didn't touch, left out of `after`;
    - `truncatedColumns`: values over 64 KiB that were shortened;
    - `truncate: true`: a TRUNCATE, written as one DELETE per table with no `before`.
  - **No `correlationId`.**
- **log** (log files or Docker containers; `source` = the service):
  - JSON log lines (ECS, Logstash, …) are mapped to `level`/`logger`/`message`/`thread`/`exception`. All
    other keys go under the extra field `fields`, **nested or dotted as they were** in the line:
    `$.fields.service.name`, `$.fields['ecs.version']`.
  - Text lines: continuation lines (stack traces) go into `exception`.
  - Levels are normalized (`WARNING` → `WARN`, `FATAL`/`SEVERE` → `ERROR`; unknown levels become `INFO`).
  - Extra fields: `file` (or `container`, plus `stream: "stderr"`), `messageTruncated`, `exceptionTruncated`.
  - `correlationId` comes from a field like `trace.id`, `traceId` or `correlationId`. Lines outside
    requests have none.
- **status** (health checks): the first status of a service, then one event per change.
  - Extra fields: `url`, and `container` when Docker was asked.
  - No `correlationId`.
- **workflow** (Temporal; `source` = the configured name, default `"temporal"`): **two events per run**,
  with the same `runId`:
  - `STARTED` (`status: "RUNNING"`), `timestamp` = the start time;
  - `CLOSED`, however it ended (`status` says how), `timestamp` = the close time, with `closeTime`.
  - Only runs that start or close while Mycelium runs are reported, a second or so after it happens (it
    polls Temporal), so they may be marked `outOfOrder`.
  - Extra fields: `link` (the run's page in the Temporal UI, shown as a link when the event is expanded),
    `parentWorkflowId`, `historyLength`.
  - Workflow ids follow the system's own scheme (e.g. `claim-CL-2026-112005`); build them from a story's
    variables rather than guessing.
  - No `correlationId`.
- **bucket** (objects in S3 buckets, by polling their listings every 2 s; `source` = the store's configured
  name, e.g. `"rustfs"`): one event per object change.
  - `CREATED` (a new key), `OVERWRITTEN` (its ETag or last-modified time changed, also for the same content
    uploaded again), `DELETED` (the key is gone).
  - `timestamp`: the object's last-modified time (often to the second); on `DELETED` when the look noticed.
  - `size`: on `DELETED` the last size seen. No `contentType` (a listing doesn't have it).
  - Extra field: `etag` (without quotes).
  - Only changes while Mycelium runs; what happens between two looks is lost (an object created and deleted
    within 2 s gives nothing, two overwrites give one).
  - No `correlationId`.

### Examples

http, COMPLETED:
```json
{"type": "http", "id": "k3f9qz2a", "timestamp": "2026-11-22T10:15:03.412000Z",
 "commitTimestamp": "2026-11-22T10:15:08.413511Z", "source": "smarty-claims",
 "correlationId": "4bf92f3577b34da6a3ce929d0e0e4736", "direction": "IN", "phase": "COMPLETED",
 "callId": "c-7f3a91", "method": "POST", "url": "/api/claims",
 "requestHeaders": {"Content-Type": "application/json", "traceparent": "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"},
 "requestBody": {"policyNumber": "P-123456", "estimatedAmount": 1200},
 "status": 201, "responseHeaders": {"Content-Type": "application/json", "Location": "/api/claims/112005"},
 "responseBody": {"claimId": 112005, "claimNumber": "CL-2026-112005", "status": "OPEN"},
 "durationMs": 87, "requestBodySize": 52, "responseBodySize": 71}
```

kafka:
```json
{"type": "kafka", "id": "a2m7xq4d", "timestamp": "2026-11-22T10:15:03.398000Z",
 "commitTimestamp": "2026-11-22T10:15:08.401220Z", "source": "kafka",
 "correlationId": "4bf92f3577b34da6a3ce929d0e0e4736", "topic": "claims.claim-events",
 "partition": 0, "offset": 1181, "key": "112005",
 "headers": {"eventType": "ClaimCreated", "traceparent": "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"},
 "payload": {"claimId": 112005, "claimNumber": "CL-2026-112005", "status": "OPEN"}, "payloadSize": 64}
```

db:
```json
{"type": "db", "id": "p5t2wr6b", "timestamp": "2026-11-22T10:15:03.371204Z",
 "commitTimestamp": "2026-11-22T10:15:08.380002Z", "source": "smarty-db",
 "schema": "claims", "table": "claim", "operation": "UPDATE", "transactionId": 48213,
 "before": {"id": 112005},
 "after": {"id": 112005, "claim_number": "CL-2026-112005", "status": "IN_REVIEW", "closed_at": null}}
```

log:
```json
{"type": "log", "id": "z7c3n2ke", "timestamp": "2026-11-22T10:15:03.402000Z",
 "commitTimestamp": "2026-11-22T10:15:08.405871Z", "source": "smarty-claims",
 "correlationId": "4bf92f3577b34da6a3ce929d0e0e4736", "level": "ERROR", "levelNumber": 4,
 "logger": "c.e.claims.service.ClaimService", "message": "Notification for CL-2026-112005 failed",
 "thread": "http-nio-8081-exec-3", "exception": "java.net.ConnectException: Connection refused\n\tat …",
 "file": "/home/dev/smarty/logs/claims.log", "fields": {"service": {"name": "claims"}}}
```

workflow, CLOSED:
```json
{"type": "workflow", "id": "w4k8ps3m", "timestamp": "2026-11-22T10:15:24.120000Z",
 "commitTimestamp": "2026-11-22T10:15:29.130448Z", "source": "temporal", "phase": "CLOSED",
 "namespace": "smarty", "workflowId": "claim-CL-2026-112005", "runId": "0193a5e2-7c1d-7b3e-9f41-2d6c8e0a1b55",
 "workflowType": "ClaimWorkflow", "taskQueue": "claims", "status": "COMPLETED",
 "startTime": "2026-11-22T10:15:03.430000Z", "closeTime": "2026-11-22T10:15:24.120000Z", "historyLength": 17,
 "link": "http://localhost:8233/namespaces/smarty/workflows/claim-CL-2026-112005/0193a5e2-7c1d-7b3e-9f41-2d6c8e0a1b55/history"}
```

## Expressions

An expression is made of conditions joined with `and`, `or`, `not` (also `&&`, `||`, `!`) and grouped
with parentheses. `not` binds tightest, then `and`, then `or`: `a or b and c` means `a or (b and c)`.
Keywords are case-insensitive. Field names are case-sensitive.

**A condition** is a JSONPath (always starting with `$`, the event), optionally followed by an operator
and a value:

| Write | True when |
|---|---|
| `$.after` | the path finds something (a `null` value counts as found) |
| `$.source == "smarty-claims"` | a found value equals the value (also `!=`) |
| `$.status >= 400` | ordering: `<`, `<=`, `>`, `>=` |
| `$.url =~ /claims\/\d+/i` | regex, partial match (also `matches "…"` with the pattern as a string) |
| `$.message contains "timeout"` | case-sensitive substring of a string, or equal to an element of an array |

- **Values:**
  - strings in `"…"` or `'…'`, where `\` escapes the next character;
  - numbers (`42`, `-1`, `3.5`, `1e6`), `true`, `false`, `null`;
  - `/regex/flags`, only after `=~` or `matches`.
  - A value is always a literal. Two paths can't be compared with each other.
- **Comparing:**
  - `==` is strict, except that a number equals its decimal string: `$.key == 112005` matches key
    `"112005"`. Case matters, so use `=~ /^open$/i` to ignore it. Objects and arrays never equal a value.
  - `<` `>`: numbers compare numerically (a numeric string compared with a number counts as a number),
    and two strings compare character by character, which works for ISO timestamps. Any other pair of
    types is false.
  - `=~`: strings are tested as they are; numbers, objects and arrays are tested as their JSON text. Use
    `^…$` to match the whole value.
- **Several values or none:** a path that finds several values (`$..claimId`) is true if **any** of them
  satisfies the condition. A path that finds nothing makes **every** condition false, `!=` included.
- **JSONPath** (the jsonpath-plus library):
  - `.name`, and `['Content-Type']` for names with `-`, `.` or spaces;
  - `[0]`, `[-1:]`, `[*]`, `.*`;
  - `..name` finds the name at any depth;
  - `.length`, and `~` for property names (`$.after.*~ == "closed_at"`);
  - filter scripts: `$.responseBody.items[?(@.status == "OPEN")]`.
- Spaces are optional around operators: `$.status>=400&&$.type=="http"` is valid. Inside a path, spaces
  are allowed only within brackets or quotes.
- `$` alone matches every event.

### Examples

```
$.type == "http" and $.source == "smarty-claims" and $.phase == "COMPLETED"   # finished calls to one service
$.type == "http" and $.method != "GET" and $.url =~ /^\/api\/claims/          # writes to the claims API
$.type == "http" and $.status >= 500                                          # server errors (COMPLETED only: STARTED has no status)
$.type == "http" and $.durationMs > 1000                                      # slow calls
$.error                                                                       # the proxy couldn't reach the service
$.correlationId == "4bf92f3577b34da6a3ce929d0e0e4736"                         # one flow, by its trace
$..claimNumber == "CL-2026-112005" or $..claim_number == "CL-2026-112005"     # a claim, in bodies, payloads and rows
$.key == "112005" or $.url contains "/112005"                                 # ... by Kafka key or URL
$.type == "workflow" and $.workflowId == "claim-CL-2026-112005"               # the runs of a claim's workflow
$.type == "workflow" and $.phase == "CLOSED" and $.status != "COMPLETED"      # workflow runs that failed, timed out or were stopped
$.message contains "CL-2026-112005"                                           # ... in log lines
$.type == "kafka" and $.topic == "claims.claim-events"                        # one topic
$.topic =~ /^payments\./                                                      # a group of topics
$.headers.eventType == "ClaimCreated"                                         # a Kafka header
$.type == "db" and $.schema == "claims" and $.table == "claim"                # changes of one table
$.table == "claim" and $.operation == "UPDATE" and $.after.status == "APPROVED"
$.table == "payment" and $.after.executed_at == null                          # a column that is SQL NULL
$.transactionId == 48213                                                      # all rows of one transaction
$.type == "log" and $.levelNumber >= 3                                        # warnings and errors
$.type == "log" and $.source == "smarty-claims" and $.exception               # logged exceptions of one service
$.exception contains "ConnectException"
$.fields.service.name == "claims"                                             # a field of a JSON log line
$.type == "status" and not $.status == "UP"                                   # a service not up
$.timestamp >= "2026-11-22T10:15" and $.timestamp < "2026-11-22T10:20"        # a time window (UTC)
```

(The `# …` comments above are explanations only. Don't put them after an expression in a block.)

## ```events blocks

One line per rule, in the order they apply. Blank lines are ignored.

```
show: <expression>      events it matches are shown
hide: <expression>      events it matches are hidden
# show: <expression>    a rule switched off (also # hide:); the reader can switch it on
else: show|hide         what happens to events no rule matches (default: show)
view: first|all|table   first: only the first shown event, an attribute per line; table: a table (default: all)
column: <name> = <path> a column of the table: its name, and a JSONPath into the event (in order)
# any other text        a comment
```

- **First match wins:** for each event, the rules are tried top to bottom, and the first enabled rule that
  matches decides. Later rules are not consulted. Unmatched events get `else`.
  - "Only X": `show: X` plus `else: hide`.
  - "All but X": `hide: X` plus `else: show`.
  - Put exceptions above the general rule they are exceptions to.
- **Empty or invalid expressions** are ignored. The reader sees the error under the rule in the filter
  editor. A line that is not a rule, `else`, `view` or a `#` line is reported as a problem.
- **`{{name}}`** in an expression is replaced as text before the expression is parsed. The values come from
  the story's context: the `@variables` and stored values (`> @claim = …`) of its http/kafka blocks, the
  chosen environment, built-ins, and `{{create.response.body.$.claimNumber}}`.
  - Put quotes around the placeholder when you want a string: `== "{{claim}}"`.
  - A name that can't be filled in stays as the literal text `{{claim}}`, so the rule matches nothing until
    the step that stores it has been run.
- **Only this run:** make `hide: $.tmsp < {{start}}` the first rule, with a ```` ```timemark ```` block
  setting `start` at the top of the story ([story.md](story.md)). The list keeps the events of earlier runs
  otherwise.
- The list holds the events loaded in the browser (from the panel's start point). `view: first` shows the
  earliest matching one, an attribute per line, with a warning sign (⚠ first of N events) when more match.
  Use it when the rules should let exactly one event through (the COMPLETED call of one request, the one row
  change of a step); keep the list for flows.
- While reading, the person can change the rules. A change is written back into the block's text.

### Tables: `view: table` and `column:` lines

A table shows the events the rules let through, one row each: the time first, then one column per `column:`
line, in order. Use it to compare the same fields across many events (statuses of a flow's calls, the claim
numbers on a topic, the rows a step changed).

````markdown
```events
show: $.type == "http" and $.phase == "COMPLETED" and $.source == "smarty-claims"
else: hide
view: table
column: Method = $.method
column: Path = $.url
column: Status = $.status
column: Claim = $.responseBody.claimNumber
column: Took (ms) = $.durationMs
```
````

- **A column** is `column: <name> = <JSONPath>`: the name is everything before the ` = $`, the path the same
  JSONPath the filters use (`$.status`, `$..claimNumber`, `$.after.status`). `{{name}}` works in it as in
  rules.
- **Cells,** by what the path finds: nothing → empty; a number → bold; a string → italic, coloured; `true`/`false` →
  bold; `null` → a dimmed `null`; an object or array → formatted JSON. Several matches (`$..claimNumber`)
  show as an array; pick a narrower path for one value.
- **Choose columns that apply to the rows:** filter to one kind of event (`$.type == "db"` and one table, the
  COMPLETED calls of one service) so every column means something in every row; a column that finds nothing
  in most rows is noise.
- Keep it to a few columns (3–6). Big objects (`$.responseBody`) make tall rows: prefer a field inside them.
- `column:` lines are kept when the view is `all` or `first`; switching back to `table` shows them again.

### Block examples

Everything that happened to the claim the story just created (`@claim` stored by an earlier http block), in
this run only (`start` from the story's ```` ```timemark ```` block):
```events
hide: $.tmsp < {{start}}
hide: $.phase == "STARTED"
show: $..claimNumber == "{{claim}}" or $..claim_number == "{{claim}}"
show: $.key == "{{claim}}"
show: $.type == "log" and $.message contains "{{claim}}"
else: hide
```

Follow one flow by its trace, without the log noise:
```events
hide: $.type == "log" and $.levelNumber <= 1
show: $.correlationId == "{{trace}}"
else: hide
```

The row a step should have written, shown as one record:
```events
show: $.type == "db" and $.table == "claim" and $.after.claim_number == "{{claim}}"
else: hide
view: first
```

Problems only, with an optional rule the reader can switch on:
```events
show: $.type == "http" and $.status >= 500
show: $.type == "log" and $.levelNumber >= 4
show: $.type == "status" and not $.status == "UP"
# show: $.type == "http" and $.status >= 400
else: hide
```

## Pitfalls

- **http rows come in pairs.** Each call is a `STARTED` and a `COMPLETED` row, and only `COMPLETED` has the
  body, status and response. To list each call once, add `$.phase == "COMPLETED"` to the condition, or
  put `hide: $.phase == "STARTED"` first.
  - Body conditions (`$..claimNumber`, `$.status`) match `COMPLETED` only anyway.
  - Conditions on `url`, `method`, `source` or `correlationId` match both rows.
- **`!=` is false when the field is absent:**
  - `$.method != "GET"` matches no Kafka event. Use `not $.method == "GET"` to include events without the
    field.
  - `$.status != 200` skips `STARTED` rows. `show: $.phase != "STARTED"` skips every non-http event.
  - For hiding started rows, `hide: $.phase == "STARTED"` is the safe form.
- **Absent is not `null`.** The event's own empty fields are left out, so `$.status == null` finds nothing:
  use `not $.status`. Inside rows, bodies and payloads, an empty value *is* `null` (`$.after.closed_at == null`).
- **`$.status`** is a number on http events and a string on status events. Add `$.type == …` when you use it.
- **`$..id`** also finds the event's own random `id`. Prefer specific names (`$..claimId`, `$.after.id`).
- **Watch the names.** HTTP bodies and Kafka payloads use the application's JSON names (often camelCase),
  while db rows use column names (often snake_case). Write both when a value should match everywhere.
- **`before` is usually only the key** of the row, so `$.before.status` is mostly absent unless the table has
  `REPLICA IDENTITY FULL`.
- **db events have no `correlationId`.** A trace filter drops them: add a rule on the row's own values.
- **Kafka `source` is the cluster** (`"kafka"`), not the producing service. Filter by `topic`.
- **`url` is a path** (`/api/claims/…`), so don't match on host names.
- **No `OUT` http events** come from Mycelium. Rules on them match nothing.
- **bucket events are polled:** a short-lived object may never show up, and `DELETED` times are approximate.
  Match objects by `key` (e.g. `$.key =~ /^CL-2026-112030\//`), not by time.
- **Escaping:** inside `/…/`, escape `/` as `\/`. Inside a string pattern, double the backslash
  (`matches "\\d+"`).
- `=` is not an operator, and every path needs `$` (`type == "http"` is an error).
- `{{…}}` values are pasted in raw. A value containing `"` breaks a `"{{x}}"` string.
- Comment lines starting with `# show:` or `# hide:` are switched-off rules, not comments.

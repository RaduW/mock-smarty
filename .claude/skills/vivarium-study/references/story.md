# Stories (`.story.md`)

A story is markdown text with steps, read top to bottom by a person. The text explains; fenced code blocks
make it runnable: requests and messages to send, and views on what happened. It's the heart of a study made
by this skill: it guides the user through the feature, MR or test.

Vivarium shows a story in **read mode** (blocks run: ▶ sends a request, views show events, rows, values) and
**edit mode** (the text and the blocks' source). Everything below is written in the file as plain markdown.

## Blocks

| Fence | What it does in read mode | Reference |
|---|---|---|
| ```` ```http ```` | requests, each with ▶ to send it; the answer shows below | [http-files.md](http-files.md) |
| ```` ```kafka ```` | Kafka messages, each with ▶ to send it | [kafka-files.md](kafka-files.md) |
| ```` ```events ```` | a live event list, filtered by its rules | [events-and-filters.md](events-and-filters.md) |
| ```` ```sql ```` | a query's result table (Edit shows its SQL) | [queries.md](queries.md) |
| ```` ```context ```` | values from the story's context (below), as a tree | |
| ```` ```timemark ```` | a moment to filter events from: per variable name (one per line, none: `start`), its value (seconds since 1970, like `$.tmsp`) and a **Mark now** button; set when the story is shown, if not yet set | below |
| ```` ```mermaid ```` | a [Mermaid](https://mermaid.js.org) diagram (flowchart, sequence, ER, state, …); edit mode shows its text with the diagram below | |

Other fences (```` ```json ````, ```` ```kotlin ````, …) stay plain code: use them to quote code from the
application, a payload, or an expected answer.

**Height:** `height=<pixels>` after the fence's name sets how tall a block is: an events list (default
320), or the limit of a query's result or a request's answer (default 360, shorter when there is less to
show). At least 100. Vivarium writes it when the user drags a block's bottom edge, and a double click there
removes it. Leave it out unless a view clearly needs more (or less) room:

````markdown
```events height=480
show: $..claimNumber == "{{claim}}"
else: hide
```
````

## The story's context

All http and kafka blocks of a story form **one request file**: they share variables, the environment,
stored values and the answers of named requests. That's what connects steps.

```http
@claims = http://localhost:18081

### Create a claim
# @name create
POST {{claims}}/api/claims
Content-Type: application/json

{ "clientId": 12, "lossDate": "2026-11-01" }

> @claim = $.claimNumber
```

Later blocks use `{{claim}}`: in a request's URL, a Kafka key, an events rule, an SQL `where`.

- **Variables** (`@name = value`) of any http or kafka block are the story's (a later definition wins).
- **Stored values** (`> @name = $.path`) are set when that request's answer arrives, so the user must run
  the steps in order. Say so in the text ("Run the request above first").
- **Named answers:** a request named with `# @name create` (the line before its request line; a `###` title
  doesn't name it) can be referenced after it was sent: `{{create.response.body.$.claimNumber}}`,
  `{{create.response.status}}`, `{{create.response.headers.Location}}`. See [http-files.md](http-files.md).
- **Values of queries:** a ```` ```sql ```` block can add its rows as a named answer (`-- @name docs`) and
  store values of them (`-- > @document = $[0].key`) whenever it runs. See [queries.md](queries.md).
- **The environment** (`http-client.env.json`) is chosen in the story panel; a study opens with none chosen.
  So define base URLs as `@variables` in the story's first http block, not only in the environment. Use the
  environment file for values the user should switch (another host, another client).
- **Base URLs from Mycelium:** when Vivarium reports the service (`curl -s <vivarium>/api/global`), take the
  URL from there instead of writing the port: `@claims = {{service.smarty-claims}}` (the listener's `source`
  exactly). The story then follows Mycelium's configuration, and the variable still reads as the base URL. If
  Vivarium isn't running or doesn't list the service, write the listener's URL (`http://localhost:18081`).
- Stored values belong to one file: a story and a `.http` file next to it don't share them.

### ```context blocks

One JSONPath per line into the context; read mode shows what each finds (or that it's not there yet).
`#` starts a comment.

````markdown
```context
# what the create request returned
$.stored.claim
$.answers.create.status
$.answers.create.body
```
````

The context, as these paths see it:

| Path | |
|---|---|
| `$.variables.<name>` | every variable as it would be filled in now |
| `$.stored.<name>` | values stored by `> @name = …` |
| `$.answers.<name>.status` / `.headers` / `.body` | the last answer of a request named `# @name <name>` (body as JSON if it is JSON) |
| `$.answers.<name>.body` | the rows of a query named `-- @name <name>`, an object per row |
| `$.environment` | the chosen environment's name |
| `$.environmentValues`, `$.fileVariables` | the environment's values, the `@variables` as written |
| `$.global.service` | the server context: the services Mycelium proxies, by `source` (`$.global.service['smarty-claims']`) |

Use them to show what a step returned, right after it, without making the user scroll through the HTTP
responses panel.

### ```timemark blocks

The event list keeps the events of earlier runs: the experiments of a few minutes ago, other claims, failed
attempts. A timemark keeps a moment in the story's context, in seconds since 1970 like the events' `tmsp`, and a
first rule in each events block hides everything before it:

````
```timemark
start
```

```events
hide: $.tmsp < {{start}}
show: $..claimNumber == "{{claim}}"
else: hide
```
````

- **When it's set:** when the story is shown and `start` has no value yet (on opening it, after a reload or Clear),
  and with its **Mark now** button. Nothing else changes it: running the steps doesn't.
- **First rule:** the first rule that matches decides, so `hide: $.tmsp < {{start}}` on top drops the old events
  whatever the rules below say, and those stay as they are.
- **Before it's set,** `{{start}}` stays unfilled, the rule can't be read and is ignored: nothing is hidden.
- **In queries:** `{{start}}` is seconds; PostgreSQL and DuckDB both turn it into a timestamp with
  `to_timestamp(…)`: `where indexed_at > to_timestamp({{start}})`. See [queries.md](queries.md).
- **Several marks:** a block before a section with its own name (`retry`) lets the reader start that section
  afresh, with `hide: $.tmsp < {{retry}}` in its events blocks.
- A block without names sets `start`. Names are variable names, one per line; `#` starts a comment.

## Writing a good story

- **Start with why:** a short paragraph saying what is explored (the feature, the MR, the ticket, the test)
  and what the user will see. Link the MR or ticket if there is a URL.
- **Draw the flow when it helps:** a ```` ```mermaid ```` sequence diagram or flowchart near the top (the
  services, topics and tables involved, in order) gives the picture before the steps. Keep it to what the
  story shows; `{{variables}}` aren't filled in there. A diagram that can't be drawn shows Mermaid's message.
- **One step per section:** a heading, a sentence on what this step does and why, the block that does it, and
  then the block that shows its effect (events, a query, context values). Then a sentence on what to look
  for: "the `claims.claims` row goes from OPEN to APPROVED", "a ClaimStatusChanged message on
  claims.claim-events".
- **Reference the code:** quote the relevant lines of the change in a ```` ```kotlin ```` (etc.) block, or
  name the class and method, so the user can connect what happens to the implementation.
- **Only this run:** a section `## 0. Mark the start time` right after the introduction: one sentence (the
  views show only what happened after the mark; **Mark now** before running the steps again) and a
  ```` ```timemark ```` block (`start`). Then `hide: $.tmsp < {{start}}` as the first rule of every events
  block, and `> to_timestamp({{start}})` on a time column in queries that can't filter on what the story
  created, so the reader sees this run, not earlier experiments.
- **Make views specific:** an events block that shows only this step's events (filter by `{{claim}}`, by the
  service, by the topic) says more than the whole event list. See
  [events-and-filters.md](events-and-filters.md).
- **Show state with queries:** a ```` ```sql ```` block filtered by the values the story created.
- **One thing expected, First view:** when a view should show a single item (the row a step created, the one
  call or message a step caused), make it start in First view: `-- @view first` in a ```` ```sql ```` block,
  `view: first` in an ```` ```events ```` block. It reads as a record, and a warning sign shows if there
  are more after all. Keep All for lists (all calls of a flow, all rows of a client).
- **Edge cases as their own sections:** "What if the client doesn't exist?" with the request and the expected
  error.
- **End with what to try next:** a variation to run, a related query, open questions from the MR.
- Requests must reach the application **through Mycelium's HTTP proxy** (its listener ports), not the
  service's own port, or their calls won't appear as events. See [environment.md](environment.md).
- Don't invent endpoints, topics, tables or fields: take them from the code, the tests or the MR. Where a
  value is a guess (an id that must exist), say so in the text.

## Skeleton

````markdown
# Claim status changes (MR !1234)

What this MR changes, in two sentences. What you'll do here and what you'll see.

Run the steps in order: later ones use values from earlier answers.

## 0. Mark the start time

The event views below show only what happened after this mark, not the runs of earlier experiments. It's set when
you open the story; click **Mark now** before you run the steps again.

```timemark
start
```

## 1. Create a claim

`ClaimController.create` stores the claim and publishes `ClaimCreated`.

```http
@claims = http://localhost:18081

### Create a claim
# @name create
POST {{claims}}/api/claims
Content-Type: application/json

{ "clientId": 12 }

> @claim = $.claimNumber
```

What happened: the call, the row, the message.

```events
hide: $.tmsp < {{start}}
show: $..claimNumber == "{{claim}}"
else: hide
```

```sql
-- @database smarty
-- @view first
select id, claim_number, status from claims.claims where claim_number = '{{claim}}'
```

## 2. Approve it

…

## Try next

- …
````

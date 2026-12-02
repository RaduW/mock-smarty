# Kafka files (`.kafka`) and ```kafka blocks

A Kafka file holds messages to send, written like the requests of an `.http` file. The same syntax goes
inside ```kafka blocks of stories. The person sends each message by hand (▶ next to its `topic:` line);
Vivarium's backend sends it to the one Kafka broker set in its configuration (`kafka.bootstrap_servers`).

## A message

```
@topic = claims.claim-events

### A claim was created
topic: {{topic}}
key: 112005
partition: 0
header eventType: ClaimCreated
header X-Request-Id: {{$uuid}}

{ "claimId": 112005, "reportedAt": "{{$isoTimestamp}}" }

> @offset = offset
```

- `###` starts a message; the rest of the line is its name (shown in the log). Without a name the log
  shows `→ <topic>`. Text before the first `###` counts as a message too if it has fields.
- **Fields** go from the first field line up to the first empty line:

  | Field | Meaning |
  |---|---|
  | `topic: <name>` | required; letters, digits, `.`, `_`, `-` only |
  | `key: <text>` | optional record key, sent as UTF-8 text |
  | `partition: <n>` | optional whole number ≥ 0; without it the producer picks one (from the key) |
  | `header <name>: <value>` | a record header, sent as text; any number, kept in order |
  | `> @name = …` | an assignment (see below); allowed among the fields too |

- Field names are lower case. A field written twice: the last counts (headers add up).
- **The value** is everything after the empty line up to the next `###`, trimmed, without the assignment
  lines at its end. It is sent as UTF-8 text exactly as written (JSON is not checked or reformatted).
- No empty line or nothing after it: the message has no value.

## Comments and variables

- Before and among the fields, lines starting with `#` or `//` are comments. In the value they are part
  of the value.
- `@name = value` declares a variable (name: `[A-Za-z_][\w.-]*`). It may only stand before a message's
  fields (at the top, or between `###` and `topic:`). All variables of the file are shared; the last
  declaration wins.
- `{{name}}` works in the topic, key, partition, header values and the value. Everything works as in
  `.http` files:
  - built-ins: `{{$uuid}}`, `{{$timestamp}}`, `{{$isoTimestamp}}`, `{{$randomInt}}` (0–999);
  - the environment chosen in the panel, from `http-client.env.json` in the study;
  - values stored by assignments (`> @x = …`) earlier in the same file or story;
  - variables may use other variables; `{{ids.$[0]}}` takes a JSONPath into a variable holding JSON;
  - answers of named HTTP requests, `{{create.response.body.$.id}}`: only in stories, since a `.kafka`
    file has no HTTP requests.
- Which value wins: built-in, then stored, then environment, then the file's `@variable`.
- A `{{…}}` that can't be filled in stops the message: it is not sent and the log says why.
- `# @name` (naming an answer, as in `.http`) means nothing for messages; use assignments instead.

## Storing where it went

`> @name = <what>` lines, right after the fields or at the end of the message, store a value once the
broker accepted the message. Later messages and requests in the same file (or story) use it as `{{name}}`.

| `<what>` | Stores |
|---|---|
| `offset` | the offset the broker assigned |
| `partition` | the partition it went to |
| `topic` | the topic |
| `timestamp` | when it was sent (ISO 8601) |
| `key` | its key (a problem if it has none) |

Anything else is a problem. Stored values live in memory (Context panel) while the app is open, one context
per file; they are not saved with the study and a `.kafka` file doesn't see an `.http` file's values.

## In stories

````markdown
```http
@claims = http://localhost:8081
### The newest claim
GET {{claims}}/api/claims?size=1
> @claim = $.items[0].claimNumber
```

```kafka
### Tell the others
topic: claims.claim-events
key: {{claim}}
header eventType: ClaimCreated

{ "claimNumber": "{{claim}}" }

> @offset = offset
```

```events
show: $.type == "kafka" and $.key == "{{claim}}"
else: hide
```
````

- A ```kafka block uses the syntax above and shares one context with all http and kafka blocks of the
  story: their `@variables` (a later block's win), stored values and named HTTP answers.
- A block may hold several `###` messages; each is sent on its own, by hand, top to bottom as the reader
  goes. Nothing runs automatically.
- To see the effect, follow with an ```events block (or a ```sql block) filtered on the same values.

## Pitfalls and limits

- **A message needs a key or a value.** Topic only, or an empty `key:` and no value, is refused (400).
  A key without a value is a tombstone.
- Forgetting the empty line before the value: the value's first line is read as a field and the message
  gets a problem (`line n: "…": use topic:, key:, partition:, header <name>: or > @name = …`).
- Any other line among the fields is that same problem; a message with problems is not sent. A missing
  `topic:` gives `which topic? topic: <name>`.
- A value line starting with `###` starts a new message. `> @x = …` lines at the value's end are taken as
  assignments, not value.
- `partition:` must be a whole number after filling in; a partition the topic doesn't have is refused.
- Nothing is added: no `traceparent` or other header unless written.
- The sent message appears in the Events panel only if a mycelium watches that topic; Vivarium adds no
  events itself.
- Not supported: brokers needing SASL or TLS, Avro/binary values or a schema registry, values from files,
  sending several messages in one go, reading messages from a topic.

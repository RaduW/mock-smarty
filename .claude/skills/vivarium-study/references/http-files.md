# HTTP request files, environments and ```http blocks

Vivarium's request files (`<name>.http` in a study) and the ```http blocks of stories use a subset of
IntelliJ's HTTP client syntax (also VS Code's REST Client). Vivarium's backend sends the requests, not the
browser. Only what is described here is supported.

## A request file

```http
# Requests against the claims service. Comments: lines starting with # or //.
@claims = http://localhost:8081

### The newest claims
GET {{claims}}/api/claims?size=5
Accept: application/json

### Create a client
# @name create
POST {{claims}}/api/clients
Content-Type: application/json

{
  "firstName": "Eva",
  "lastName": "Neu",
  "reference": "test-{{$timestamp}}"
}

> @client = $.clientNumber
> @location = headers.Location

### The client just created
GET {{claims}}/api/clients/{{client}}
```

## Structure of a request

- **`###` separator:** starts a request; it must be at the very start of the line. The rest of the line is
  the request's name. The first request of a file may leave out `###`. Without a name, the request is
  called `METHOD url`.
- **Before the request line:** empty lines, comments (`#` or `//`), `@variable` lines, and `# @name ref`.
- **Request line:** `METHOD URL`. The method is any word in capitals (`GET`, `POST`, `PUT`, `PATCH`,
  `DELETE`, …). A trailing `HTTP/1.1` is ignored. The URL is one line, query string included, with no
  spaces. A line with only a URL is a GET, but it must start with `http://`, `https://` or `{{`.
  A lowercase method (`get …`) is not a request line, so Vivarium ignores that request without an error.
- **Headers:** `Name: value` lines right after the request line, up to the first empty line. Comment lines
  between headers are allowed. Other lines in that part are ignored. Everything after the colon belongs to
  the value (no comments at the end of a header line).
- **Body:** everything after the empty line up to the next `###`, trimmed, sent as written with variables
  filled in. `#` lines in the body belong to the body. Vivarium does not add a `Content-Type`: write it
  yourself.
- **Assignments:** `> @name = expression` lines at the end of a request (after the body, or right after the
  headers for a request without a body). They are not part of the body. See below.

## Variables

```http
@claims = http://localhost:8081
@clients = {{claims}}/api/clients
@token = abc123
```

- Write `@name = value` on its own line before a request line: at the top of the file, or after a `###`
  and before that block's request line. A block that holds only variables and no request is fine.
- Names: a letter or `_`, then letters, digits, `_`, `-` or `.`.
- The value is the rest of the line, trimmed. Quotes are part of the value. It may use other variables
  (nested up to 10 levels).
- Variables belong to the whole file, so a request can use a variable declared further down. If a name is
  declared twice, the last declaration counts.
- `{{name}}` (spaces inside the braces are allowed) works in the URL, header values and the body.
  The method, header names and `@name` declarations are not filled in.
- If a `{{…}}` can't be filled in, Vivarium doesn't send the request and reports why
  (`Unknown variable {{x}}`).

### What `{{…}}` can refer to

| Reference | Value |
|---|---|
| `{{name}}` | a variable: stored value, environment value or `@name` (see "Which value wins") |
| `{{$uuid}}` | a new random UUID |
| `{{$timestamp}}` | the current time in seconds since 1970 |
| `{{$isoTimestamp}}` | the current time as ISO 8601, e.g. `2026-11-08T10:15:00.000Z` |
| `{{$randomInt}}` | a random whole number from 0 to 999 |
| `{{ref.response.status}}` | the status of the last answer to the request named `ref` |
| `{{ref.response.headers.Location}}` | a header of that answer (any case) |
| `{{ref.response.body}}` | its whole body |
| `{{ref.response.body.$.clientNumber}}` | a JSONPath into its JSON body |
| `{{ref.response.body.clientNumber}}` | the same: a path without `$` starts at `$.` |
| `{{name.$[0]}}`, `{{name.$.field}}` | a JSONPath into a variable whose value is JSON |
| `{{service.smarty-claims}}` | the URL of Mycelium's proxy for that service (its `http.listeners` `source`, exactly as written), from Vivarium's server context; see below |
| `{{global.service.smarty-claims}}` | the same, even when a local variable is called `service` or `service.smarty-claims` |

Every use of a `$` built-in gets a new value. No other built-ins exist.

### Which value wins

From strongest to weakest:
1. a built-in (`$uuid`, …);
2. a value stored by an assignment (the latest answer);
3. the chosen environment's value;
4. the file's `@name = …`;
5. the server context (`{{service.…}}`); `{{global.…}}` always means the server's value.

Because the environment wins over `@name`, a file can declare `@` defaults for local use and leave
other targets to the environments.

### The server context: `{{service.<source>}}`

Vivarium's backend gives every file an object `global` with what it knows about the system. For now that's
`service`: per HTTP listener of Mycelium, its `source` (exactly as in Mycelium's configuration, no
translation) and the proxy's URL, e.g. `{"service": {"smarty-claims": "http://127.0.0.1:18081"}}`. It
follows Mycelium live, and a Mycelium that stops keeps its services until it starts again. See what a
running Vivarium has with `curl -s http://127.0.0.1:8090/api/global`.

```http
@claims = {{service.smarty-claims}}

### The newest claims
GET {{claims}}/api/claims?size=5
```

- A key may contain dots or dashes: `{{service.smarty-claims}}` is the service `smarty-claims`.
- A missing service is reported like an unknown variable, with the services Vivarium has
  (`global.service has no smarty-claimz (it has smarty-claims, …)`): the request isn't sent.
- `global` is a reserved name. The Context panel shows the object as `global`.

## Named requests

```http
### Create a client
# @name create
POST {{claims}}/api/clients
Content-Type: application/json

{ "firstName": "Eva", "lastName": "Neu" }

### The client just created
GET {{claims}}/api/clients/{{create.response.body.$.clientNumber}}
```

- `# @name ref` (or `// @name ref`) goes before the request line. `ref` is letters, digits, `_` or `-`.
- References use the last answer of `ref`. Until `ref` has been sent, a request that refers to it is not
  sent ("send “create” first").

## Assignments: storing values of an answer

```http
### The newest claim
GET {{claims}}/api/claims?size=1
Accept: application/json
> @claim = $.items[0].claimNumber
> @status = status
```

| Expression | Stores |
|---|---|
| `$.path` | a JSONPath into the JSON body; it must start with `$` (`body.x` is an error) |
| `headers.Name` | a header of the answer (any case) |
| `status` | the status code |
| `textBody` | the whole body as text |

- Vivarium stores the values when the answer arrives. Later requests use them as `{{claim}}`, and they win
  over the environment and `@claim`.
- If one assignment fails (the path matches nothing, the answer isn't JSON, the header is missing), only
  that value is not stored. The other assignments of the request are still stored.
- An assignment is shorter than a named request and gives the value a name of its own. Prefer it when
  later requests need just one value.

### JSONPath

The first value found is taken. Strings are used as they are, numbers and booleans as text, objects and
arrays as JSON. For example: `$.total`, `$.items[0].claimNumber`, `$.items[-1:].claimNumber` (last element),
`$.items[?(@.status == 'CLOSED')].claimNumber`, `$.items[?(@.amount > 1000)].id`, `$..claimNumber`
(anywhere). Conditions use `==`, `!=`, `<`, `>`, `&&`, `||`, and strings in single or double quotes.

## The environments file: `http-client.env.json`

There is one such file per study, at the top level of the study directory
(`<study>.study/http-client.env.json`). It holds an object with one entry per environment, and each
environment holds its variables:

```json
{
  "local":  { "claims": "http://localhost:8081", "documents": "http://localhost:8082" },
  "docker": { "claims": "http://claims:8081",    "documents": "http://documents:8082" },
  "test": {
    "testClaims": ["1213-7", "abc"],
    "client": { "number": "C-00039", "name": "Eva Neu" }
  }
}
```

- Values may be any JSON. Non-strings are kept as JSON text: `{{testClaims}}` gives `["1213-7","abc"]`,
  `{{testClaims.$[0]}}` gives `1213-7`, `{{client.$.number}}` gives `C-00039`.
- Entries whose value is not an object are skipped. If the file is not valid JSON, it gives no
  environments.
- The same file serves `.http` files, `.kafka` files and stories.

**Choosing an environment:** a file or story does not name its environment in its text. Each request panel
and story panel chooses it, and the choice is saved as the panel's `environment` parameter in the study's
`layout.json` (`"environment": "local"`). Without it (`null`, the default), no environment is used and only
`@variables` apply. To make a study work without choosing anything, give every variable an `@` default.

## ```http blocks in stories

````markdown
```http
@claims = http://localhost:8081
### The newest claim
GET {{claims}}/api/claims?size=1
> @claim = $.items[0].claimNumber
```

Its documents:

```http
### Its documents
GET {{claims}}/api/claims/{{claim}}/documents
```
````

- All ```http blocks of a story, taken in order, form one request file. Each block starts a new request,
  even without `###`. A block that doesn't start with `###` gets an unnamed request (named `METHOD url`).
  More `###` lines inside a block start more requests.
- The story has one context. `@variables`, `# @name` answers and `> @` stored values from any block can be
  used in every other block, including blocks above. The `@variables` of ```kafka blocks belong to the same
  set. If a name is declared twice, the later block wins.
- `{{…}}` in the story's ```sql, ```events and ```kafka blocks is filled in from the same context.
- The environment is chosen per story panel, the same way as for a request file.
- An author runs the steps by hand, top to bottom. Write later blocks so that they depend only on values
  that earlier blocks store.

## Context lifetime

Stored values and answers of named requests are kept in memory for each file or story, while the app is
open. They are not saved with the study and are lost on reload. Separate `.http` files do not share their
contexts. A study can't ship stored values, so derive them from requests in the file, or put fixed values in
`@variables` or the environment.

## Files in a body: `< name` and multipart

A body line holding only `<` and a name is the content of that **attachment** of the study (its `files/`
directory, see [study-format.md](study-format.md)), sent as its bytes. The name may have directories.

```http
### Upload an invoice to a claim
POST {{docs}}/api/claims/{{claim}}/documents?documentType=INVOICE
Content-Type: multipart/form-data; boundary=vivarium

--vivarium
Content-Disposition: form-data; name="file"; filename="invoice.pdf"
Content-Type: application/pdf

< upload/invoice.pdf
--vivarium--
```

- **Multipart** is written out as in IntelliJ: the `Content-Type` with a boundary, each part as
  `--boundary`, its headers, an empty line, its content; the last boundary ends with `--`. Vivarium sends
  the text with the CRLF line endings multipart needs.
- **A whole body from a file:** a body of only `< large-claim.json`.
- `{{variables}}` are filled in first, so `< {{dir}}/invoice.pdf` works.
- An attachment that doesn't exist, or a request outside a saved study, is reported before anything is sent.
- The answer panel shows the request with `< upload/invoice.pdf (48 KiB)` in place of the content.
- Kafka messages don't support `< name`.

## How the backend sends a request

- Vivarium's backend sends the request, so `localhost` means the machine (or container) Vivarium runs on.
- Redirects are not followed: a 3xx is the answer.
- Timeouts: 5 s to connect, 30 s for the answer.
- Response bodies over 2 MiB are truncated.
- The headers `Host`, `Content-Length`, `Connection`, `Expect` and `Upgrade` are dropped.
- 4xx and 5xx answers are normal answers (assignments still run on them).

## Not supported (IntelliJ / REST Client features)

- Response handler scripts (`> {% … %}`) and pre-request scripts.
- Files from anywhere on disk (`< ./body.json`, `< /tmp/x`): only attachments of the study, by their name
  (below). Multipart helpers beyond writing the body out.
- Other built-ins: `$random.*`, `$dotenv`, `$processEnv`, `$datetime`, … They give "Unknown variable".
- Request settings such as `# @no-redirect` and `# @timeout`. Every `# @…` line other than `# @name` is a
  plain comment.
- A URL or query parameters spread over several lines, and spaces in the URL.
- `http-client.private.env.json`, and a default environment chosen from inside a file.
- Storing a value under the name of a `$` built-in: the built-in always wins.

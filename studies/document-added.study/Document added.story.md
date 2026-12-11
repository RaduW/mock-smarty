# A document is added to a claim

When a document is uploaded to a claim, three services take part, and the last two only through Kafka:

1. **smarty-document-provider** stores the file (bucket `claim-documents`) and its description (table
   `document_provider.documents`), then sends `DocumentAdded` on topic **`document-added`**;
2. **smarty-claims** reads it, checks it knows the claim, and sends `DocumentModified` on topic
   **`document-modified`**, with the claim's current status;
3. **smarty-integration** reads that and only logs it: `Claim …: processed document … (…, ADDED)`.

Both messages are JSON, keyed by the claim number, with an `eventType` header. The code: `common/Messages.kt`
(topics, messages, `MessageSender`), `DocumentsService.upload`, and a `DocumentsListener` in `claims` and in
`integration`.

**Running:**

* mock-smarty (`just up` in `~/dev/mock-smarty`; its PostgreSQL runs with `wal_level=logical`, which the
  database events need);
* Vivarium, then Mycelium with `mycelium.mock-smarty.yaml` (listeners 18081–18083, all Kafka topics, the
  containers' logs, the `claim-documents` bucket).

The base URLs come from Vivarium (`{{service.<source>}}`: Mycelium's listener for that service), so they
follow Mycelium's configuration. Run the steps in order: later ones use the claim number and document id the
answers return.

## 1. Pick an open claim

Documents can only be added to a claim smarty-claims knows and that isn't `REJECTED` or `PAID`. Take the
newest open one:

```http
@claims = {{service.smarty-claims}}
@documents = {{service.smarty-document-provider}}

### The newest open claim
GET {{claims}}/api/claims?status=OPEN&size=1
Accept: application/json

> @claim = $.items[0].claimNumber
```

```context
$.stored.claim
```

## 2. Upload a police report

A multipart upload to smarty-document-provider, with the study's attachment `police-report.txt`. Before
storing, the service asks smarty-claims about the claim (`GET /api/claims/{claimNumber}`, straight to 8081,
so not through Mycelium).

```http
### Upload a police report
# @name upload
POST {{documents}}/api/claims/{{claim}}/documents
Content-Type: multipart/form-data; boundary=vivarium

--vivarium
Content-Disposition: form-data; name="documentType"

POLICE_REPORT
--vivarium
Content-Disposition: form-data; name="uploadedBy"

vivarium-study
--vivarium
Content-Disposition: form-data; name="file"; filename="police-report.txt"
Content-Type: text/plain

< police-report.txt
--vivarium--

> @document = $.id
```

The answer (201): the document, status `UPLOADED`, stored under `<claim>/<document id>/police-report.txt`.

```context
$.answers.upload.status
$.answers.upload.body
```

What smarty-document-provider did: the call, the `documents` row, its log line `Stored police-report.txt …`,
and, **after** the row was committed, the `DocumentAdded` message (`MessageSender.sendAfterCommit`). The file
itself shows up as a `bucket` event, `CREATED`: Mycelium lists the bucket every 2 s, so it comes a moment
later, and its time is the object's last-modified time (to the second, so it may sort before the call):

```events
hide: $.phase == "STARTED"
show: $.type == "http" and $.source == "smarty-document-provider" and $.responseBody.id == "{{document}}"
show: $.type == "db" and $.table == "documents" and $.after.id == "{{document}}"
show: $.type == "log" and $.source == "smarty-document-provider" and $.message contains "{{claim}}"
show: $.type == "kafka" and $.topic == "document-added" and $.payload.documentId == "{{document}}"
show: $.type == "bucket" and $.key contains "{{claim}}/{{document}}/"
else: hide
```

The file in the bucket:

```sql
-- @bucket docs = mock-smarty/claim-documents/{{claim}}/{{document}}/
-- @view first
select key, size, last_modified
from docs
```

## 3. smarty-claims passes it on

The message on `document-added`: key = the claim number, header `eventType: DocumentAdded`.

```events
show: $.type == "kafka" and $.topic == "document-added" and $.payload.documentId == "{{document}}"
else: hide
view: first
```

`claims/DocumentsListener` looks the claim up, logs `Claim …: document police-report.txt (POLICE_REPORT)
added`, and sends `DocumentModified`, which adds the claim's status (`OPEN`) and `change: ADDED`:

```events
show: $.type == "log" and $.source == "smarty-claims" and $.message contains "{{claim}}"
show: $.type == "kafka" and $.topic == "document-modified" and $.payload.documentId == "{{document}}"
else: hide
```

smarty-claims stores nothing about the document: no `db` event comes from it.

## 4. smarty-integration logs it

`integration/DocumentsListener` reads `document-modified` and only logs:

```events
show: $.type == "log" and $.source == "smarty-integration" and $.message contains "{{claim}}"
else: hide
view: first
```

## The whole flow

Everything that happened for this document, in order: the call, the row, the file in the bucket, two
messages and five log lines across three services (each sender also logs `Sent … to <topic>`). From the call
to the last log line is the flow's latency (well under a second).

```events
hide: $.phase == "STARTED"
show: $.type == "http" and $.responseBody.id == "{{document}}"
show: $.type == "db" and $.after.id == "{{document}}"
show: $.type == "kafka" and $.payload.documentId == "{{document}}"
show: $.type == "log" and $.message contains "{{claim}}"
show: $.type == "bucket" and $.key contains "{{claim}}/{{document}}/"
else: hide
```

## What if the claim is unknown?

smarty-claims checks the claim before passing a document on. Send a `DocumentAdded` yourself, as
smarty-document-provider would, for a claim that doesn't exist:

```kafka
### DocumentAdded for an unknown claim
topic: document-added
key: CL-2026-999999
header eventType: DocumentAdded

{
  "documentId": "{{$uuid}}",
  "claimNumber": "CL-2026-999999",
  "documentType": "PHOTO",
  "fileName": "ghost.jpg",
  "contentType": "image/jpeg",
  "sizeBytes": 1024,
  "uploadedBy": "vivarium-study"
}
```

smarty-claims logs a warning (`Document ghost.jpg added to unknown claim CL-2026-999999: ignored`) and
sends nothing on `document-modified`:

```events
show: $.type == "kafka" and $.key == "CL-2026-999999"
show: $.type == "log" and $.message contains "CL-2026-999999"
else: hide
```

## Try next

* Send the same message with `"claimNumber"` and `key` set to `{{claim}}`: smarty-claims passes it on,
  although no such document exists. It trusts the message and doesn't ask smarty-document-provider.
* Upload to a `PAID` or `REJECTED` claim (`GET {{claims}}/api/claims?status=PAID&size=1`): 409, and no
  message is sent.
* `POST {{documents}}/api/populate?documents=5` uploads made-up documents: one `DocumentAdded` each, and the
  whole chain for every one of them.
* `Documents of a claim.sql` lists the claim's documents.
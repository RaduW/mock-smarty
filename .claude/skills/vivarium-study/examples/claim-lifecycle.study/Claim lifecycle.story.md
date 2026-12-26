# A claim's life: reported, then in review

This study follows one claim through the claims service: it is reported (`POST /api/claims`), then taken into
review (`PUT /api/claims/{claimNumber}`). For each step you see the call through Mycelium's proxy, the row in
`claims.claims`, and what the service logged.

**Running:** mock-smarty (`just up` in `~/dev/mock-smarty`), Mycelium with `mycelium.mock-smarty.yaml`, and
Vivarium with Mycelium's FIFO. The requests go to Mycelium's listener on port 18081, which forwards them to
the claims service on 8081. If your listener has another port, change `@claims` below.

Run the steps in order: later steps use the claim number and version the first answer returns.

## 0. Mark the start time

The event views below show only what happened after this mark, not the runs of earlier experiments. It's set when
you open the story; click **Mark now** before you run the steps again.

```timemark
start
```

## 1. Report a claim

`ClaimsController.create` checks the request (a policy that exists, a loss date not in the future), stores
the claim with status `OPEN` and returns it with its new claim number.

```http
@claims = http://localhost:18081
@policy = POL-0000001

### Report a claim
# @name report
POST {{claims}}/api/claims
Content-Type: application/json

{
  "policyNumber": "{{policy}}",
  "lossDate": "2026-11-20",
  "description": "Burst pipe in the kitchen",
  "estimatedAmount": 1800
}

> @claim = $.claimNumber
> @version = $.version
```

`POL-0000001` is one of mock-smarty's seeded policies; any existing policy number works.

What the claims service answered:

```context
$.stored.claim
$.answers.report.status
$.answers.report.body
```

The call as Mycelium recorded it (a `STARTED` event when it arrived, a `COMPLETED` one with the answer), and
the row it inserted:

```events
hide: $.tmsp < {{start}}
show: $.type == "http" and $.url =~ /^\/api\/claims/ and $..claimNumber == "{{claim}}"
show: $.type == "db" and $.table == "claims" and $..claim_number == "{{claim}}"
else: hide
```

```sql
-- @database smarty
-- @view first
select claim_number, status, loss_date, estimated_amount, version, created_at
from claims.claims
where claim_number = '{{claim}}'
```

## 2. Take it into review

A change replaces status, loss date, description and amount, and must carry the `version` it was read with:
the service uses it for optimistic locking.

```http
### Take the claim into review
# @name review
PUT {{claims}}/api/claims/{{claim}}
Content-Type: application/json

{
  "status": "IN_REVIEW",
  "lossDate": "2026-11-20",
  "description": "Burst pipe in the kitchen",
  "estimatedAmount": 1800,
  "version": {{version}}
}

> @version = $.version
```

The row now says `IN_REVIEW`, and its version went up by one. The database event shows the row before and
after the change:

```sql
-- @database smarty
-- @view first
select claim_number, status, version, last_modified_at
from claims.claims
where claim_number = '{{claim}}'
```

```events
hide: $.tmsp < {{start}}
show: $.type == "db" and $.operation == "UPDATE" and $..claim_number == "{{claim}}"
else: hide
view: first
```

## 3. A stale version is refused

Send the review again with the version from before step 2: the service refuses it, since someone (you) changed
the claim in between.

```http
### Review again with an old version
PUT {{claims}}/api/claims/{{claim}}
Content-Type: application/json

{
  "status": "APPROVED",
  "lossDate": "2026-11-20",
  "description": "Burst pipe in the kitchen",
  "version": 0
}
```

The answer is an error (a problem JSON saying why), and the row is unchanged:

```events
hide: $.tmsp < {{start}}
show: $.type == "http" and $.phase == "COMPLETED" and $.status >= 400
show: $.type == "log" and $.source == "smarty-claims" and $.levelNumber >= 3
else: hide
```

## Try next

- Report a claim with a loss date in the future, or an unknown policy number: what does the validation say?
- `Claims.http` has requests to look claims up; `Claims of a policy.sql` lists a policy's claims.

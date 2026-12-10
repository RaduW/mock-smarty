# A claim is created

A short tour of Vivarium, for a presentation: a story mixes text with steps that run. Here, creating a claim
in smarty-claims and what it causes: the call, its log lines, its workflow run and the new row.

## 1. Create a claim

A claim needs an active policy: take the one of the newest claim, then create a claim on it.

```http
@claims = {{service.smarty-claims}}
@workflow = claim-{{claim}}

### A policy to claim on
GET {{claims}}/api/claims?size=1
Accept: application/json

> @policy = $.items[0].policyNumber

### The new claim
# @name create
POST {{claims}}/api/claims
Content-Type: application/json

{"policyNumber": "{{policy}}", "lossDate": "2026-12-01", "description": "Water damage in the kitchen", "estimatedAmount": 1200}

> @claim = $.claimNumber
```

```context
$.stored.claim
$.answers.create.status
```

## 2. What happened

Run the two requests above first. Everything this claim caused, live: the call, the log lines, and its
`ClaimWorkflow` run in Temporal, starting now and closing about 20 s later.

```events
hide: $.type == "http" and $.phase == "STARTED"
show: $.type == "http" and $.responseBody.claimNumber == "{{claim}}"
show: $.type == "log" and $.message contains "{{claim}}"
show: $.type == "workflow" and $.workflowId == "{{workflow}}"
else: hide
```

## 3. The claim in the database

```sql
-- @database smarty
-- @view first
select claim_number, status, loss_date, estimated_amount, description, created_at
from claims.claims
where claim_number = '{{claim}}'
```

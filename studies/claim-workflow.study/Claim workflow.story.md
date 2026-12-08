# A claim's workflow in Temporal

Every claim created through smarty-claims' API starts a Temporal workflow, **`ClaimWorkflow`**, which takes
the claim through intake: it registers the claim, waits 20 s (a durable timer), then notifies the claim's
handler. Here you create a claim and follow its workflow run in Vivarium's event list, from the call that
created the claim to the run closing, with a link into the Temporal UI for the rest of the run's history.

The code is in smarty-claims, `claims/ClaimWorkflow.kt`. `ClaimsService.createClaim` starts the run once the
claim is committed, so no run is started for a claim that was rolled back:

```kotlin
override fun intake(claimNumber: String) {
    activities.registerClaim(claimNumber)
    Workflow.sleep(INTAKE_PAUSE)            // 20 s
    activities.notifyHandler(claimNumber)
}
```

| | |
|---|---|
| Namespace, task queue | `smarty`, `claims` |
| Workflow id | `claim-<claim number>`, e.g. `claim-CL-2026-112061` |
| Worker | inside smarty-claims; each activity logs a line |

**Running:**

* mock-smarty (`just up`): Temporal runs in it (the dev server, its UI on http://localhost:8233);
* Vivarium, then Mycelium with `mycelium.mock-smarty.yaml`: its `temporal` watcher writes a `workflow` event
  when a run starts and when it closes, about a second later (it asks Temporal every second), with a link to
  the run in the Temporal UI. The log lines come from the containers' logs.

Run the steps in order: later ones use the claim number the answers return.

## 1. Pick a policy

A claim is made on an active policy. Take the policy of the newest claim (if it isn't `ACTIVE` any more,
step 2 answers 409: pick another one with `GET {{claims}}/api/clients/<client>/policies`):

```http
@claims = {{service.smarty-claims}}
@workflow = claim-{{claim}}

### The newest claim, for its policy
GET {{claims}}/api/claims?size=1
Accept: application/json

> @policy = $.items[0].policyNumber
```

```context
$.stored.policy
```

## 2. Create a claim

```http
### A new claim
# @name create
POST {{claims}}/api/claims
Content-Type: application/json

{"policyNumber": "{{policy}}", "lossDate": "2026-12-01", "description": "Water damage in the kitchen", "estimatedAmount": 1200}

> @claim = $.claimNumber
```

The answer (201): the claim, `OPEN`. Its workflow's id follows from its number: the variable `workflow` is
`claim-{{claim}}`.

```context
$.stored.claim
$.variables.workflow
$.answers.create.status
```

What happened in smarty-claims: the call, the log line `Created claim …`, then, after the commit, the run
started (`Started workflow claim-… (run …)`) and its `workflow` event:

```events
hide: $.type == "http" and $.phase == "STARTED"
show: $.type == "http" and $.source == "smarty-claims" and $.responseBody.claimNumber == "{{claim}}"
show: $.type == "log" and $.source == "smarty-claims" and $.message contains "{{claim}}"
show: $.type == "workflow" and $.workflowId == "{{workflow}}"
else: hide
```

The run, started (its `link` is the run's page in the Temporal UI). Switch to **All** and expand the event:
**Open in Temporal UI ↗** shows the run there, with its input (the claim number), its timer and the activities
still to come.

```events
show: $.type == "workflow" and $.workflowId == "{{workflow}}" and $.phase == "STARTED"
else: hide
view: first
```

The workflow doesn't change the claim: its row stays `OPEN`.

```sql
-- @database smarty
-- @view first
select c.claim_number, c.status, p.policy_number, c.created_at
from claims.claims c join claims.policies p on p.id = c.policy_id
where claim_number = '{{claim}}'
```

## 3. The run's activities

The worker runs `RegisterClaim` right away, and `NotifyHandler` 20 s later, when the timer fires. Each logs a
line with the claim number (wait for the second one):

```events
show: $.type == "log" and $.logger contains "ClaimActivitiesImpl" and $.message contains "{{claim}}"
else: hide
```

## 4. The run closes

After `NotifyHandler`, the run completes: a `workflow` event with `phase` `CLOSED`, `status` `COMPLETED`, and
its close time. The time from the started event to this one is the run's duration (a bit over 20 s).

```events
show: $.type == "workflow" and $.workflowId == "{{workflow}}" and $.phase == "CLOSED"
else: hide
view: first
```

## The whole flow

Everything that happened for this claim, in order, across the HTTP call, the logs and Temporal:

```events
hide: $.type == "http" and $.phase == "STARTED"
show: $.type == "http" and $.responseBody.claimNumber == "{{claim}}"
show: $.type == "log" and $.message contains "{{claim}}"
show: $.type == "workflow" and $.workflowId == "{{workflow}}"
else: hide
```

## What if claims are made in bulk?

`POST /api/populate` makes claims through the same service, but starts no workflow for them (thousands of runs
would drown the ones you look at):

```http
### One made-up claim, without a client of its own
POST {{claims}}/api/populate?clients=0&claims=1
Accept: application/json

> @populated = $.claims[0]
```

Its `Created claim …` log line, and no `workflow` event:

```events
show: $.type == "log" and $.message contains "{{populated}}"
show: $.type == "workflow" and $.workflowId == "claim-{{populated}}"
else: hide
```

## Try next

* The claim's runs in the Temporal UI, by its workflow id: http://localhost:8233/namespaces/smarty/workflows
  (filter on the id), or `docker compose exec temporal temporal workflow show --namespace smarty
  --workflow-id claim-<claim number>` in mock-smarty.
* Stop Temporal (`docker compose stop temporal` in mock-smarty) and create a claim: the claim is created, and
  smarty-claims logs `Could not start workflow …`. Start it again with `docker compose start temporal`.
* Restart smarty-claims during the 20 s pause (`docker compose restart smarty-claims`): the timer is durable,
  so the run still completes once the worker is back.
* `Workflow runs.story.md` lists all runs as a table.

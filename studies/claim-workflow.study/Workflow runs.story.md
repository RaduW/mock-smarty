# Workflow runs

All the Temporal workflow runs Mycelium reported, as a table: one row per run started (`STARTED`) and per run
closed (`CLOSED`, with how it ended). Expand a row in the event list for its link to the Temporal UI.

Runs are reported from the moment Mycelium's `temporal` watcher started; earlier ones are only in the Temporal
UI (http://localhost:8233, namespace `smarty`).

```events
show: $.type == "workflow"
else: hide
view: table
column: Phase = $.phase
column: Workflow = $.workflowType
column: Id = $.workflowId
column: Status = $.status
column: Run = $.runId
```

## Runs that didn't complete

Failed, timed out, cancelled or terminated runs (`temporal workflow terminate` in the Temporal container makes
one):

```events
show: $.type == "workflow" and $.phase == "CLOSED" and $.status != "COMPLETED"
else: hide
```

# Sources: what a study is about

A study illustrates something the user names: a merge or pull request, a ticket, a feature, a system test.
Gather enough to know **what happens in the running system** (which calls, messages, rows, objects, log
lines), and **why it matters** (what the change or feature is for). Use whatever this session has; the tools
below are examples, not requirements.

## A merge request or pull request

- **Get it:** the user may give a URL or a number, or mean the current branch.
  - Hosting CLIs if available: `gh pr view <n>` / `gh pr diff <n>` (GitHub), `glab mr view <n>` /
    `glab mr diff <n>` (GitLab); or an MCP tool the session has.
  - Plain git always works for the current branch: `git log --oneline <base>..HEAD`,
    `git diff <base>...HEAD --stat`, then the diff of the relevant files. The base is usually `main` or
    `master`; `git merge-base` finds the fork point.
  - If nothing is reachable, ask the user to paste the description or point at the branch.
- **Read for behaviour, not for lines:** which endpoints, listeners, scheduled jobs, migrations, topics or
  storage calls are new or changed. Follow a changed method up to its entry point (a controller, a listener)
  so the story can trigger it.
- **The story:** the MR's description in a sentence or two; then each changed behaviour as a section that
  triggers it and shows its effect. Include the before/after where the MR changes existing behaviour ("before
  this MR, the status stayed OPEN"). Quote the key lines of the diff.
- **Name** it after the MR: folder `mr-1234/` or a study name like `MR 1234 claim status`.

## A ticket

- The user gives an id or text; read it if a tool can reach it (an issue tracker CLI or MCP tool), otherwise
  ask for the text.
- Find the implementation: commits or branches mentioning the id (`git log --all --grep <id>`), MRs linked
  to it, then proceed as for an MR. If it isn't implemented yet, the study shows the current behaviour the
  ticket wants to change.

## A feature

- Find its entry points in the code: controllers and routes, message listeners, scheduled jobs; and what they
  touch: repositories (tables), producers (topics), storage clients (buckets).
- The story walks the feature's main path, then its notable edge cases (validation errors, conflicts,
  retries).

## System tests

System tests (end-to-end, integration, API tests; e.g. under `system-tests/`, `e2e/`, `src/it/`, Karate or
Cucumber features, Postman collections, REST-assured or HTTP client tests) already describe flows: what is
sent, in which order, and what is checked.

- **Translate each test into a story** (or each scenario into a section), keeping its order:
  - an HTTP call → an ```http block (method, path, headers, body); take values the test generates or reads
    from answers into `@variables` and `> @name = $.path` assignments;
  - a Kafka message the test publishes → a ```kafka block;
  - an assertion on an answer → a sentence ("expect 201 and a claimNumber") plus a ```context block showing
    the value;
  - an assertion on the database → a ```sql block selecting what the test checks;
  - waiting for an asynchronous effect (polling, awaitility) → a sentence ("wait a moment, then refresh") and
    an events block that shows the effect when it arrives.
- **Fixtures and setup:** data the test creates before the flow becomes the first steps; data it assumes
  (seeded rows) is mentioned, with a query that shows it.
- **Hosts:** tests often use their own base URLs or random ports; replace them with the study's `@variables`
  pointing at Mycelium's listeners.
- **Name** it after the test: `system-tests/<test name>`.
- Several tests: one study per test (or per test class), in one folder, unless the user wants one study.

## What to collect before writing

- The flow: the ordered steps, with exact paths, payloads, topics, tables.
- The values: ids that must exist, values passed between steps.
- The environment: see [environment.md](environment.md).
- The explanation: why each step matters, and the code behind it (file and method names to quote).

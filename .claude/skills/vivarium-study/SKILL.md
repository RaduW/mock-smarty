---
name: vivarium-study
description: >-
  Creates Vivarium studies that let a person explore a running system: a story that triggers the behaviour (HTTP requests, Kafka messages) and shows its effects (events, database rows, bucket objects), plus request files, queries and notes. Use when the user asks for a study, a story or a walkthrough in Vivarium of a merge or pull request, a ticket, a feature, a flow, or system tests ("create a study for MR 1234", "a study to explore feature X", "turn the system tests into studies"). Also use when the user asks to change what Vivarium's window shows: the file they are looking at (a query, request, Kafka file, story or note: "make this query also return the status"), or the filters, view or columns of an Events panel or of a story's events block ("add a filter that shows DB events for table x", "hide the log lines").
---

# Creating Vivarium studies

**Vivarium** watches a running system and lets you act on it. Its UI shows a live, time-ordered list of
**events** (HTTP calls, Kafka messages, database changes, log lines, service status, Temporal workflow runs)
that **Mycelium** records: an HTTP proxy in front of each service, and watchers of the database, Kafka, the
log files and Temporal.
Vivarium also sends HTTP requests and Kafka messages, and runs SQL on the configured databases and buckets.

A **study** is a directory of files Vivarium opens together: a **story** (markdown with runnable steps),
request files, Kafka files, queries and notes. A good study lets someone *see* a change or a feature happen,
step by step, instead of reading about it.

This skill has everything needed to write studies; Vivarium's code isn't needed. Read the references as you
need them:

| Reference | For |
|---|---|
| [references/study-format.md](references/study-format.md) | where studies go, names, files, `layout.json`; templates |
| [references/story.md](references/story.md) | stories: blocks, the shared context, how to write a good one |
| [references/http-files.md](references/http-files.md) | `.http` files, ```` ```http ```` blocks, variables, `http-client.env.json` |
| [references/kafka-files.md](references/kafka-files.md) | `.kafka` files, ```` ```kafka ```` blocks |
| [references/events-and-filters.md](references/events-and-filters.md) | the event JSON, filter expressions, ```` ```events ```` blocks |
| [references/queries.md](references/queries.md) | `.sql` files, ```` ```sql ```` blocks (PostgreSQL, bucket listings) |
| [references/environment.md](references/environment.md) | finding ports, Mycelium's sources, Vivarium's databases and buckets |
| [references/sources.md](references/sources.md) | reading an MR/PR, a ticket, a feature, system tests |
| [references/assistant.md](references/assistant.md) | **changing the open window**: the file being looked at, an Events panel's or a story block's filters. Read it first for such requests |
| [examples/](examples/) | a complete study to model yours on |

## Workflow

1. **Understand what to illustrate.** Read the MR/PR, ticket, feature or tests
   ([sources.md](references/sources.md)). Write down the flow: the ordered steps (calls, messages), what each
   one changes (rows, messages, objects, log lines), and the code behind it. If the request is vague ("the
   current MR"), find the obvious candidate (the current branch) and say which one you took.
2. **Find the environment** ([environment.md](references/environment.md)): Mycelium's listener ports for the
   services, the `source` names events carry, Vivarium's database and bucket names, the Kafka topics. Check
   a running Vivarium (`curl -s http://127.0.0.1:8090/api/resources/databases`, `…/api/global` for the
   proxied services) and the configuration files.
   Ask the user for what you can't find, all in one question.
3. **Design the study** before writing files:
   - one story per flow (several flows: several stories in one study, or several studies in a folder);
   - per step: the block that triggers it, the blocks that show its effect, and the sentence that says what
     to look for;
   - `.http`/`.sql` files for free exploration beyond the story (requests not in the flow, broader queries);
   - a note (`.md`) only for background that doesn't fit the story (the MR's discussion, open questions);
   - attachments (`files/`) for requests that upload files: copy the fixtures the tests or the repository
     use, and send them with `< name` (multipart for form uploads).
4. **Write it** into `~/.vivarium/studies/<name>.study/` ([study-format.md](references/study-format.md)):
   the files, then `layout.json` with `{"version": 1, "open": [<the story>]}`. Don't overwrite an existing
   study.
5. **Check it:** `python3 <this skill>/scripts/check_study.py <study dir> --vivarium http://127.0.0.1:8090`
   (leave out `--vivarium` if Vivarium isn't running). Fix every error; read the warnings.
6. **Report:** the study's name and directory, what it shows, what must be running, and anything you guessed
   (ids, ports) that the user should check. In Vivarium: Studies panel → ↻ → click the study.

## Rules

- **Only what's real:** endpoints, payloads, topics, tables and columns come from the code, the tests, the MR
  or Vivarium's resource listing. Never invent them; mark guesses in the story's text.
- **Requests go through Mycelium** (its listener ports), so they appear as events. Put base URLs in
  `@variables` in the story's first ```` ```http ```` block: a study opens with no environment chosen. When
  Vivarium reports the service (`/api/global`), use it: `@claims = {{service.smarty-claims}}`.
- **Connected steps share one story:** values pass between blocks of a story (`> @claim = $.claimNumber`,
  then `{{claim}}`), not between separate files.
- **Read-only views:** queries are read-only; events blocks only look. Only the story's requests and
  messages change the system, and only when the user presses ▶.
- **Only this run:** begin every story, right after its introduction, with a section `## 0. Mark the start
  time`: a sentence saying the views show only what happened after the mark (**Mark now** before running the
  steps again), then a ```` ```timemark ```` block with `start`. Make `hide: $.tmsp < {{start}}` the first rule
  of every ```` ```events ```` block, and filter queries on a time column with `> to_timestamp({{start}})` when
  they can't filter on what the story created. Otherwise earlier runs and experiments (a few minutes ago, with
  other data) fill the views. See [references/story.md](references/story.md) and
  [references/queries.md](references/queries.md).
- **Small and focused:** a study answers one question. Show only the events, rows and values that matter for
  each step, filtered by what the step created.
- **One item expected, First view:** a query or events view meant to show a single row or event starts in
  First view (`-- @view first` in SQL, `view: first` in an events block); lists stay in All.
- Write for a developer who knows the domain but not this change: short sentences, the why before the how.

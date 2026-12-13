This page lists tools that assist the development process of this repository.

<!-- markdownlint-disable MD007 -->
<!-- @formatter:off -->
<!-- TOC -->
  * [Fetcher CLI](#fetcher-cli)
    * [Configuration](#configuration)
    * [Timeout and retries](#timeout-and-retries)
    * [Subcommands](#subcommands)
      * [list](#list)
      * [info](#info)
      * [search](#search)
      * [forwards](#forwards)
      * [backwards](#backwards)
      * [init-config](#init-config)
      * [capture](#capture)
<!-- TOC -->
<!-- @formatter:on -->
<!-- markdownlint-enable MD007 -->

## Fetcher CLI

The fetcher plugin system is a core part of the SnowballR application. Ensuring
correct functionality is a high priority. This is currently not easy because the
plugins are not easy to access. Especially searching for forward and backward
references are not called by any API methods, which make them hard to test
manually. This is where the Fetcher CLI should help out. It offers direct access
by providing the same implementation as the
[PythonPluginFetcherManager](https://github.com/SE-UUlm/snowballr-backend/blob/develop/src/main/kotlin/se/uulm/snowballr/backend/fetcher/PythonPluginFetcherManager.kt).
The CLI is located at
[`tools/fetcher-cli`](https://github.com/SE-UUlm/snowballr-backend/tree/develop/tools/fetcher-cli).
It enables faster development of new fetcher plugins and maintenance of existing
ones.

Make sure to call it from an active Python environment (>= 3.13, see
[Getting Started](https://github.com/SE-UUlm/snowballr-backend/wiki/Getting-Started)).

```bash
uv run tools/fetcher-cli/cli.py <subcommand> <args>

# when using just, prefer
just fetcher-cli <subcommand> <args>
```

### Configuration

Some fetcher plugins may require configuration to work correctly, e.g. an API
token. To provide this information, create a `config.json` at
[`tools/fetcher-cli`](https://github.com/SE-UUlm/snowballr-backend/tree/develop/tools/fetcher-cli).
It should contain a configuration object for each fetcher. This may look like
this:

```json
{
    "ExampleFetcher": {
        "API_TOKEN": "<your_api_token>"
    }
}
```

If not already existing, a `config.json` can be created using the following
command:

```bash
uv run tools/fetcher-cli/cli.py init-config
# or
just fetcher-cli init-config
```

This will create a configuration object for each existing fetcher.

### Timeout and retries

All subcommands that run a plugin (`info`, `search`, `forwards`, `backwards`,
`init-config` and `capture`) accept these options after the subcommand name:

| Option                         | Default | Meaning                                                    |
|--------------------------------|---------|------------------------------------------------------------|
| `--timeout <seconds>`          | 30      | Timeout of one plugin run.                                 |
| `--retries <n>`                | 0       | Retries after the first failed attempt.                    |
| `--retry-delay <milliseconds>` | 1000    | Delay before the first retry. It doubles after each retry. |

A run fails if it times out, exits with a non-zero code or returns no or invalid
JSON output.
A failed run is retried, and each failed attempt is reported on standard error.
If the last attempt fails, the CLI prints an error and exits with code 1. The
retry delay behaves like `FETCHER_RETRY_DELAY_IN_MILLIS` in the backend (see
[Configuration](https://github.com/SE-UUlm/snowballr-backend/wiki/Configuration)).

Example:

```bash
uv run tools/fetcher-cli/cli.py backwards ExampleFetcher tools/fetcher-cli/paper.json --timeout 120 --retries 3
# or
just fetcher-cli backwards ExampleFetcher tools/fetcher-cli/paper.json --timeout 120 --retries 3
```

### Subcommands

If call to a fetcher returns data, it will be stored in
[`tools/fetcher-cli/output`](https://github.com/SE-UUlm/snowballr-backend/tree/develop/tools/fetcher-cli/output).
The subcommands will also print a short summary of the received data.

#### list

Represents `getAvailableFetchers`.

This will list all existing fetchers. There are no additional arguments.

Example:

```bash
uv run tools/fetcher-cli/cli.py list
# or
just fetcher-cli list
```

#### info

Shows a fetcher's information: its name, description and links, followed by its
options schema. For each option the table lists whether it is required or secret,
whether it is configured in `config.json` and its (effective) value.

Example:

```bash
uv run tools/fetcher-cli/cli.py info ExampleFetcher
# or
just fetcher-cli info ExampleFetcher
```

#### search

Represents `searchPapers`.

This will use the specified fetcher to search papers using the specified query.

Example:

```bash
uv run tools/fetcher-cli/cli.py search ExampleFetcher Snowballing
# or
just fetcher-cli search ExampleFetcher Snowballing
```

#### forwards

Represents `fetchForwardReferences`.

This will use the specified fetcher to retrieve all forward references for the
specified paper.

The paper can be either provided as JSON string or as path to JSON file.

Example:

```bash
uv run tools/fetcher-cli/cli.py forwards ExampleFetcher tools/fetcher-cli/paper.json
# or
just fetcher-cli forwards ExampleFetcher tools/fetcher-cli/paper.json
```

#### backwards

Represents `fetchBackwardReferences`.

This will use the specified fetcher to retrieve all backward references for the
specified paper.

The paper can be either provided as JSON string or as path to JSON file.

Example:

```bash
uv run tools/fetcher-cli/cli.py backwards ExampleFetcher tools/fetcher-cli/paper.json
# or
just fetcher-cli backwards ExampleFetcher tools/fetcher-cli/paper.json
```

#### init-config

See [Configuration](#configuration) for usage examples. To overwrite an existing
`config.json`, use `--overwrite`. Note that this may delete existing tokens.

#### capture

Records a whole simulated snowballing run against the real APIs as one
directory, a _slice_. The slice is a fixed, reproducible data set of raw fetcher
output, e.g. for testing paper matching without calling the APIs again. Nothing
is normalized and nothing is written to a database.

```bash
uv run tools/fetcher-cli/cli.py capture <slice-id> [<query>] [--output-dir <dir>] [--fetcher <id>]...
    [--second-level-seeds <n> [--sample-seed <s>]]
# e.g.
just fetcher-cli capture 2026-11-20-mutation-testing "mutation testing" --timeout 300 --retries 3
# only with OpenAlex and Semantic Scholar
just fetcher-cli capture 2026-11-20-mutation-testing "mutation testing" --fetcher OpenAlex --fetcher SemanticScholar
# a deeper run with 20 second-level seeds
just fetcher-cli capture 2026-11-20-mutation-testing "mutation testing" --second-level-seeds 20 --sample-seed 7
```

`--fetcher` limits the capture to the given fetchers, by plugin file name
without `.py`; repeat it for several. Without it, a new slice uses every
available fetcher and a resume uses the slice's fetchers.

The slice id may only contain lowercase letters, digits and hyphens. By
convention it is `<date>-<query words>`. The slice is written to
`<dir>/<slice-id>`; `<dir>` defaults to `tools/fetcher-cli/output/slices`.

The run:

1. **Search**: the query is sent to every fetcher of the slice, one search call
   per fetcher, sorted by fetcher id.
2. **Seeds**: the first 5 records of each search call are the seed papers,
   ordered by search call and then by index. A failed or short search gives
   fewer seeds. The same paper found by two searches is two seeds. If no search
   gives a seed, no slice is written.
3. **References**: for every seed, the backward and then the forward references
   are fetched from every fetcher of the slice. The seed is sent to the plugin as the raw
   search record, unchanged.

A call that still fails after its retries is recorded in the manifest with its
error text and has no record file; the run carries on.

**Second level**: `--second-level-seeds <n>` (at least 1) makes a _deeper run_,
which draws second-level seeds from the first level's forward references and
fetches their references too. `--sample-seed <s>` (a non-negative integer) sets
the seed of the draw and needs `--second-level-seeds`; without it, a seed is
picked at random. Both values are recorded in `secondLevel`, so the draw can be
repeated.

* The _first-level calls_ are the search calls and the reference calls of the
  level-1 seeds. The draw happens only once every first-level call has
  succeeded. Until then the run carries on as usual, and the summary says how
  many failed first-level calls the draw is waiting for; running the command
  again retries them.
* The _pool_ is every record of every succeeded first-level `forwards` call, as
  `(call number, index)` pairs ordered by call number and then index, one pair
  per line, duplicates included. The draw is
  `random.Random(sample_seed).sample(pool, min(seed_count, len(pool)))`. The
  drawn pairs are sorted by call number and then index, and appended to `seeds`
  as level-2 seeds after all level-1 seeds.
* The draw happens once: a slice with level-2 seeds never draws again. An empty
  pool gives no level-2 seeds; a later run draws from it again, which changes
  nothing, as the pool can no longer change.
* The reference calls of the level-2 seeds get the next free call numbers, per
  seed in `seeds` order: `backwards` for every fetcher by id, then `forwards` for
  every fetcher by id. They run like any other reference call: the seed record
  is read from its call file and sent unchanged, and failures are recorded and
  retried on a resume. There is no third level.
* A second level may be asked for on the first run, or on a resume of a slice
  without one. On a resume of a slice that has one, the two options may be left
  out, and the recorded values are used, or must equal the recorded values.

**Resume**: running the command again for an existing slice retries only the
failed calls, and plans the reference calls of any seed a retried search now
gives. The query may be left out; if given, it must match the slice's. A resume
must run at the commit the slice was captured at, with the same fetchers and the
same options set in `config.json` (the values may differ, e.g. a renewed API
key), so all calls of a slice run under the same options. A slice captured
before second levels existed has no `secondLevel` field and cannot be resumed;
capture it again. A reference call whose
seed cannot be read from its call file fails with that error and the run carries
on. A resume first deletes what an interrupted run left in `calls/`: the
`*.tmp` files of unfinished writes and the record files of failed calls, so a
failed call has no record file even if the resume is interrupted in turn.

A new slice is first written to `<slice-id>.staging` next to it and moved into
place once the searches are written, so an interrupted run never leaves a slice
directory without a manifest. A later run removes a leftover staging directory.

**Clean checkout**: the command refuses to run if the checkout has uncommitted
changes (untracked files included), so the recorded commit describes the code
exactly. Files ignored by git, such as `config.json`, and the slice itself do
not count.

**Secrets**: no option value is written. Every configured option value found in
an error text, plain or URL-encoded, is replaced by `***`. Values shorter than 4
characters are left alone, as they are no secrets and would garble the text.

The slice layout:

```text
<slice-id>/
  manifest.json
  calls/0001.jsonl.gz
  calls/0002.jsonl.gz
  ...
```

Each succeeded call has the file `calls/<call number, four digits>.jsonl.gz`:
gzipped JSON Lines with one raw `FetcherPaper` per line as the plugin emitted it,
identical records included. A succeeded call without records has an empty file.
A call number is given once, when the call is planned, and never changes.

`manifest.json` uses camelCase field names. Every field is always present, with
`null` where it does not apply. Times are ISO 8601 UTC to the second.

| Field                       | Type                                      | Meaning                                                                                    |
|-----------------------------|-------------------------------------------|--------------------------------------------------------------------------------------------|
| `formatVersion`             | integer                                   | `1`                                                                                        |
| `sliceId`                   | string                                    | equal to the directory name                                                                |
| `backendCommit`             | string                                    | full commit hash of the checkout                                                           |
| `capturedAt`                | time                                      | start of the first run                                                                     |
| `query`                     | string                                    | the search query as given to the plugins                                                   |
| `fetchers[]`                | array                                     | the fetchers of the slice, sorted by id                                                    |
| `fetchers[].id`             | string                                    | plugin file name without `.py`                                                             |
| `fetchers[].name`           | string                                    | display name                                                                               |
| `fetchers[].options`        | array of strings                          | names of the options set, never values; the same for every run                             |
| `settings.timeoutSeconds`   | number                                    | timeout of one plugin run, of the latest run                                               |
| `settings.retries`          | integer                                   | retries after the first attempt, of the latest run                                         |
| `settings.retryDelayMillis` | integer                                   | delay before the first retry, of the latest run                                            |
| `secondLevel`               | `{ "seedCount", "sampleSeed" }` or `null` | `null` for a one-level run                                                                 |
| `secondLevel.seedCount`     | integer ≥ 1                               | second-level seeds asked for; fewer are drawn when the pool is smaller                     |
| `secondLevel.sampleSeed`    | integer                                   | the seed of the draw, recorded whether given or picked                                     |
| `seeds[]`                   | array                                     | the level-1 seeds by search call and then index, then the level-2 seeds                    |
| `seeds[].level`             | integer                                   | `1` for a seed from a search call, `2` for a seed drawn from a first-level `forwards` call |
| `seeds[].record`            | `{ "call", "index" }`                     | the record the seed was taken from; index from 0                                           |
| `calls[]`                   | array                                     | every plugin call, by call number                                                          |
| `calls[].number`            | integer                                   | from 1, without gaps                                                                       |
| `calls[].fetcher`           | string                                    | a `fetchers[].id`                                                                          |
| `calls[].action`            | string                                    | `query`, `forwards` or `backwards`                                                         |
| `calls[].seed`              | `{ "call", "index" }` or `null`           | the seed's record; `null` for a `query` call                                               |
| `calls[].startedAt`         | time or `null`                            | start of the last attempt                                                                  |
| `calls[].durationMillis`    | integer or `null`                         | duration of the last attempt                                                               |
| `calls[].status`            | string                                    | `succeeded` or `failed`, after all attempts                                                |
| `calls[].attempts`          | integer                                   | plugin runs for this call, added up across resumed runs                                    |
| `calls[].error`             | string or `null`                          | full error text of the last failed attempt, including stderr                               |
| `calls[].recordCount`       | integer or `null`                         | lines in the call's file; `null` when failed                                               |

A call that was planned but not run yet, e.g. because the capture was
interrupted, is `failed` with `0` attempts, the error `Not run.` and `null`
times. A resume runs it.

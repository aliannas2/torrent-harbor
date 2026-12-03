# nova3 search-result protocol fixtures

These offline fixtures cover the pinned upstream protocol and the patched Android runner. They describe the line protocol between the pinned qBittorrent 5.3.0 Python emitter and its C++ consumer, using only synthetic data. They do not show that any provider plugin works, and they have not been executed on Android.

Pinned source: qBittorrent `release-5.3.0` at `9213075dd5f7b352208361c6a84c1c115efc898e`. `upstream.source_sha256` in both JSON files records the SHA-256 of each upstream file the fixtures depend on.

## Path through the pinned source

1. **Emitter.** A plugin calls `novaprinter.prettyPrinter(dict)` (`src/searchengine/nova3/novaprinter.py:47-69`).
   - The output is one UTF-8 line terminated with LF, written to fd 1: `link|quote(name)|bytes|seeds|leech|engine_url|desc_link|pub_date`.
   - Only `name` is percent-encoded. The other fields are raw. A field that contains `|` raises `ValueError` and nothing is printed.
   - A missing `desc_link` prints as an empty field. A missing `pub_date` prints as `-1`. `anySizeToBytes` converts sizes, with `-1` for an unparsable size.
2. **Process.** `nova2.py` runs the selected engines, in a spawn pool when threading is enabled. If any engine raises, it prints a traceback to stderr and exits 1 (`nova2.py:190-262`). `SearchHandler` starts Python with `-I -Xutf8=1` (`foreignapps.h:40-41`) and a 3-minute timeout.
3. **Consumer.** `SearchHandler::readSearchOutput` buffers stdout and splits it on LF. `parseSearchResult` then splits each line on `|` (`searchhandler.cpp:182-245`). `expected-consumer.json` lists the rules, each with source references.

## Files

| File | Basis | Content |
| --- | --- | --- |
| `emitter-inputs.json` | hand-authored | Synthetic `SearchResults` records, one emitter process per case |
| `emitter-observed.json` + `streams/*.bin` | **observed** | Exact stdout bytes, exit code and error from the real `prettyPrinter` |
| `chunks/unicode-split.{1,2}.bin` | observed bytes, split by hand | `streams/unicode.bin` split inside the two-byte UTF-8 character `ф` |
| `chunks/malformed-rows.bin` | **hand-authored** | Rows the emitter cannot produce: an empty line, junk, too few fields, bad numbers, CRLF, and a final line without LF |
| `expected-consumer.json` | **source-derived** | `SearchResult` values after each chunk, read from the pinned C++ code. This code has not been executed. |
| `android-jobs.json` | **host replay** | Concurrent long rows and a provider deadline with completed rows retained |

Coverage:
- Unicode and escaped delimiters (`unicode`).
- Missing optional fields (`optional-missing`, `pub-date-without-desc-link`).
- A result delivered in two chunks (`unicode-split-two-chunks`).
- Malformed rows (`malformed-rows`), plus the emitter's refusal to print a row (`process_outcomes.rejected-delimiter`).
- Lenient size and count values (`lenient-values`).

## Upstream behaviour the adapter must match or deliberately change

These points are derived from the source. None has been observed in a running SearchHandler.

- **Missing optional fields shift columns.** `parseSearchResult` splits with the default `Qt::SkipEmptyParts`, so an empty `desc_link` is dropped:
  - With no optional fields, the output `...|engine||-1` becomes `descrLink = "-1"` and no date.
  - With only `pub_date`, the date value becomes `descrLink` and no date is set.
  - An adapter that splits fields faithfully would show different values from desktop qBittorrent. Decide whether to keep this behaviour or fix it, and record the decision.
- **Unparsable values.** An unparsable size becomes `0`, while the emitter's unknown size `-1` stays `-1`. Unparsable or negative seeders and leechers become `-1`. A date that is `<= 0` or unparsable is unset.
- **Truncated lines.** A line without a final LF is never parsed. The buffered partial line is trimmed with `trimmed()`, so whitespace at a chunk boundary is lost. This matters only for raw fields that contain spaces.
- **Bytes before text.** Lines are buffered as bytes and decoded per field, so a chunk boundary inside a UTF-8 character is safe. An adapter that decodes each chunk as text would break this, as the `unicode-split-two-chunks` case shows.
## Android Nova runner

Patch 0006 uses one thread per selected provider inside the existing search subprocess. Imports, provider setup and searches share a 15-second cutoff. The default socket timeout remains 12 seconds. The `novaprinter` lock covers each complete UTF-8 record and its flush. On cutoff the process logs the unfinished provider names to stderr and exits 1. The Web API job stops with any rows already read by the consumer. Provider exceptions use the upstream traceback and failure behavior.

The host replay selects the Android dispatch branch in a temporary copy of the pinned, patched Python sources. The fixture checks the actual CLI and emitted bytes, including concurrent lines larger than `PIPE_BUF` and a slow provider that would otherwise keep the interpreter alive.

## Reproducible host check

This check needs Python 3.13 or later and the pinned checkout. Use `scripts/fetch_upstream.py` to fetch it, or point `QBT_SOURCE` at an existing verified checkout.

```sh
QBT_SOURCE=/path/to/.deps/qbittorrent python3 scripts/search_protocol_fixtures.py check
QBT_SOURCE=/path/to/.deps/qbittorrent python3 -m unittest tests/test_search_protocol_fixtures.py
```

`check` fails, with a nonzero exit and a JSON `problems` list, in these cases:
- The pinned commit has changed, or a tracked upstream file differs from its recorded hash.
- The real emitter's output no longer matches the committed bytes.
- A fixture file's hash has changed.
- The split chunks no longer concatenate to their observed stream.
- A case is missing its basis label.

The check never parses with its own copy of the C++ rules. If an upstream hash changes, re-review `expected-consumer.json` by hand against the new source. After an intended emitter change, run `generate` and review the diff.

## Still untested

- The C++ `SearchHandler` has not been executed on these bytes. A host Qt harness or the packaged engine would turn the source-derived outcomes into observed ones.
- Android CPython, the worker process, IPC, cancellation, and the effect of `-I -Xutf8=1` on Android have not been tested.
- No provider plugin, network, TLS or proxy behaviour has been tested. Provider compatibility is not assessed here.

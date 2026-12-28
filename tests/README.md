# Tests

Unit tests live next to each module (`src/test/...`) and run in CI with
`./gradlew test`:

- `core/src/test` — geo, version, hashing
- `routing/src/test` — router, restrictions, alternatives, instructions
- `search/src/test` — offline index search
- `navigation/src/test` — navigation engine, GPX

See [../documentation/TESTING.md](../documentation/TESTING.md) for the full
list and the manual device QA checklist.

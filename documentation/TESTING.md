# Testing

## Automated tests (JVM unit tests)

Run with `./gradlew test` (also in CI). Current suites:

- `core`: Geo math (haversine, bearing), version parsing/comparison,
  SHA-256 vectors (empty string, NIST "abc", streaming == bytes).
- `routing`: shortest path on a grid, vehicle access (foot cannot use a
  motorway), turn restrictions forcing detours, left-turn instruction
  classification, alternative routes, nearest-node index.
- `search`: diacritic-folded offline search ("munchen" → "München"),
  category/radius filters, AND-token semantics, nearby chargers.
- `navigation`: route progress projection, arrival detection, off-route
  hysteresis (3 sustained fixes), speed limit from current edge, GPX
  export/import round-trip.

The pure-Kotlin core/routing/search/navigation logic was additionally
compiled and executed on a desktop JVM (kotlinc) during development —
34/34 tests green (core, routing, search, navigation, GPX) plus a map
style smoke check, including fixes for the grid-distance expectation and
several compile errors found only by actually running code.

## Manual QA checklist (device/emulator)

- [ ] Fresh install → app starts, map shows online base style
- [ ] Download a region pack (verify progress, pause/resume behavior on
      connectivity loss, airplane-mode restart keeps the installed region)
- [ ] Offline: search a place from the downloaded index (airplane mode)
- [ ] Offline: plan car/bike/foot routes; check alternatives and ETA
- [ ] Start navigation: instructions advance, voice speaks offline,
      screen-off navigation continues (foreground notification visible)
- [ ] Drive off-route (simulate): reroute after sustained deviation
- [ ] Corrupt a downloaded pack file → reinstall/repair path keeps old data
- [ ] Update check: release a test version, verify SHA-256 path and the
      system installer dialog (never bypassed)
- [ ] Rotate device / resize (tablet layout), Arabic UI (RTL)
- [ ] Delete personal data → favorites/history/stats empty

Instrumented (Android-specific) tests are not run by CI unit tests; the
device checklist above covers them. Anything not yet verifiable without a
device is listed here honestly instead of being claimed as tested.

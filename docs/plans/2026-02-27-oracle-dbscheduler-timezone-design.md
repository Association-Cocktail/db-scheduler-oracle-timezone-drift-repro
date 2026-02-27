# Oracle + db-scheduler Timezone Design

**Date:** 2026-02-27  
**Status:** Validated

## Objective

Build a Java 17 Gradle testbed (without Spring Boot) to validate two behaviors against Oracle:

1. `db-scheduler` executes at the correct instant when business time is expressed in `Europe/Paris`.
2. `TIMESTAMP WITH TIME ZONE` persistence/readback preserves the exact `Instant` with no drift.

Additionally, enable and verify the db-scheduler option that persists timestamps in UTC.

## Architecture

- Runtime: Java 17.
- Build: Gradle.
- Database: Oracle Free started via Testcontainers (first run pulls image).
- Scheduler: `db-scheduler` configured for UTC timestamp persistence.
- Data access: plain JDBC.
- Tests: JUnit 5 integration tests only.

## Components

- `Oracle` Testcontainer lifecycle helper.
- JDBC setup utility for schema/table initialization.
- Integration test for Oracle `TIMESTAMP WITH TIME ZONE` roundtrip strictness.
- Integration test for db-scheduler UTC persistence and execution instant alignment.

## Data Flow

1. Force application/test timezone context to `Europe/Paris` (explicitly).
2. Create reference `ZonedDateTime` in Paris and derive expected `Instant`.
3. Persist and read `TIMESTAMP WITH TIME ZONE` via JDBC.
4. Assert strict `Instant` equality (no tolerance window).
5. Configure db-scheduler with UTC storage option.
6. Schedule execution from Paris business time converted to `Instant`.
7. Verify persisted next execution time in Oracle equals expected `Instant`.
8. Run worker and verify effective execution matches expected `Instant`.

## Error Handling and Robustness

- Fail fast when Docker is unavailable.
- Explicit startup timeout for Oracle container.
- Deterministic test timestamps (avoid uncontrolled `now()` in assertions).
- Rich failure diagnostics:
  - JVM timezone,
  - expected ISO-8601 instant,
  - raw Oracle timestamp with zone,
  - re-read Java value.
- Proper resource cleanup:
  - scheduler stop,
  - JDBC close,
  - container lifecycle by JUnit/Testcontainers.

## Test Strategy

### Test 1
`shouldRoundtripTimestampWithTimeZoneWithoutInstantDrift()`

- Insert and read back `TIMESTAMP WITH TIME ZONE`.
- Assert exact `Instant` equality.

### Test 2
`shouldScheduleWithDbSchedulerUtcStorageAndKeepExactInstant()`

- Configure db-scheduler UTC storage.
- Schedule from Paris-derived instant.
- Validate persisted schedule instant in DB.
- Execute and validate observed run instant.

## Success Criteria

1. Both integration tests pass locally with Testcontainers Oracle.
2. All instant assertions are strict (no temporal tolerance).
3. db-scheduler UTC storage option is explicitly enabled and covered by test assertions.

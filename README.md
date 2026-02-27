# Oracle Java TIMESTAMP WITH TIME ZONE Test Bed

## Prerequisites
- Java 17 available in `PATH`
- Gradle available in `PATH` (no Gradle wrapper in this repository)
- Docker daemon running

First run can be slower because Docker may need to pull and start the Oracle test image.

## Test Command
```bash
gradle clean test -i
```

## Validated Scope
- Strict `Instant` roundtrip for Oracle `TIMESTAMP WITH TIME ZONE` without drift.
- `db-scheduler` `16.7.0` UTC persistence while preserving exact `Instant` from a `Europe/Paris` source time.
- Test selection includes both `*Test` and `*IT` classes.

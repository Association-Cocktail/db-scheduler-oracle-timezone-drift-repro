# Oracle db-scheduler Timezone Testbed Implementation Plan

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Build a Java 17 Gradle project that proves strict `Instant` preservation with Oracle `TIMESTAMP WITH TIME ZONE` and verifies `db-scheduler` UTC timestamp persistence behavior.

**Architecture:** Create a minimal non-Spring Java testbed using Testcontainers Oracle, plain JDBC, and db-scheduler. Keep implementation in test scope first, with deterministic integration tests that assert exact `Instant` equality. Use a tiny helper layer for container/bootstrap/schema creation to keep tests readable.

**Tech Stack:** Java 17, Gradle, JUnit 5, Testcontainers, Oracle JDBC (`ojdbc11`), db-scheduler.

---

### Task 1: Bootstrap Gradle + Oracle container test harness

**Files:**
- Create: `settings.gradle`
- Create: `build.gradle`
- Create: `src/test/java/com/example/oracle/OracleContainerSupport.java`
- Test: `src/test/java/com/example/oracle/OracleContainerSupportTest.java`

**Step 1: Write the failing test**

```java
package com.example.oracle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;

class OracleContainerSupportTest {
    @Test
    void shouldExposeJdbcCoordinates() {
        OracleContainerSupport support = OracleContainerSupport.shared();
        assertNotNull(support.jdbcUrl());
        assertNotNull(support.username());
        assertNotNull(support.password());
    }
}
```

**Step 2: Run test to verify it fails**

Run: `./gradlew test --tests com.example.oracle.OracleContainerSupportTest -i`  
Expected: FAIL with class/file not found.

**Step 3: Write minimal implementation**

```groovy
// settings.gradle
rootProject.name = 'OracleSpringBootTimestampWithTimeZoneTestBed'
```

```groovy
// build.gradle
plugins {
    id 'java'
}

group = 'com.example'
version = '0.0.1-SNAPSHOT'

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation platform('org.junit:junit-bom:5.11.4')
    testImplementation 'org.junit.jupiter:junit-jupiter'
    testImplementation 'org.testcontainers:junit-jupiter:1.20.4'
    testImplementation 'org.testcontainers:oracle-xe:1.20.4'
    testImplementation 'com.oracle.database.jdbc:ojdbc11:23.6.0.24.10'
    testImplementation 'com.github.kagkarlsson:db-scheduler:13.0'
}

test {
    useJUnitPlatform()
}
```

```java
package com.example.oracle;

import org.testcontainers.containers.OracleContainer;
import org.testcontainers.utility.DockerImageName;

public final class OracleContainerSupport {
    private static final DockerImageName IMAGE = DockerImageName.parse("gvenzl/oracle-free:23-slim");
    private static final OracleContainer CONTAINER = new OracleContainer(IMAGE);

    static {
        CONTAINER.start();
    }

    public static OracleContainerSupport shared() {
        return new OracleContainerSupport();
    }

    public String jdbcUrl() {
        return CONTAINER.getJdbcUrl();
    }

    public String username() {
        return CONTAINER.getUsername();
    }

    public String password() {
        return CONTAINER.getPassword();
    }
}
```

**Step 4: Run test to verify it passes**

Run: `./gradlew test --tests com.example.oracle.OracleContainerSupportTest -i`  
Expected: PASS.

**Step 5: Commit**

```bash
git add settings.gradle build.gradle src/test/java/com/example/oracle/OracleContainerSupport.java src/test/java/com/example/oracle/OracleContainerSupportTest.java
git commit -m "test: bootstrap gradle and oracle container harness"
```

### Task 2: Add strict Oracle TIMESTAMP WITH TIME ZONE roundtrip test

**Files:**
- Create: `src/test/java/com/example/oracle/OracleTimestampRoundtripIT.java`
- Modify: `src/test/java/com/example/oracle/OracleContainerSupport.java`

**Step 1: Write the failing test**

```java
package com.example.oracle;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OracleTimestampRoundtripIT {

    @Test
    void shouldRoundtripTimestampWithTimeZoneWithoutInstantDrift() throws Exception {
        ZonedDateTime parisTime = ZonedDateTime.of(2026, 3, 15, 10, 30, 0, 0, ZoneId.of("Europe/Paris"));
        Instant expected = parisTime.toInstant();

        Instant reloaded = OracleContainerSupport.shared().roundtripTimestampWithTimezone(expected, ZoneId.of("Europe/Paris"));

        assertEquals(expected, reloaded);
    }
}
```

**Step 2: Run test to verify it fails**

Run: `./gradlew test --tests com.example.oracle.OracleTimestampRoundtripIT -i`  
Expected: FAIL because `roundtripTimestampWithTimezone` does not exist.

**Step 3: Write minimal implementation**

```java
// In OracleContainerSupport.java
import java.sql.*;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public Instant roundtripTimestampWithTimezone(Instant instant, ZoneId zoneId) throws SQLException {
    try (Connection c = DriverManager.getConnection(jdbcUrl(), username(), password());
         Statement s = c.createStatement()) {
        s.execute("""
            BEGIN
              EXECUTE IMMEDIATE 'DROP TABLE tz_roundtrip_test PURGE';
            EXCEPTION
              WHEN OTHERS THEN
                IF SQLCODE != -942 THEN RAISE; END IF;
            END;
            """);
        s.execute("CREATE TABLE tz_roundtrip_test (id NUMBER PRIMARY KEY, ts TIMESTAMP WITH TIME ZONE)");
    }

    OffsetDateTime odt = instant.atZone(zoneId).toOffsetDateTime();

    try (Connection c = DriverManager.getConnection(jdbcUrl(), username(), password());
         PreparedStatement insert = c.prepareStatement("INSERT INTO tz_roundtrip_test(id, ts) VALUES (?, ?)");
         PreparedStatement read = c.prepareStatement("SELECT ts FROM tz_roundtrip_test WHERE id = ?")) {
        insert.setInt(1, 1);
        insert.setObject(2, odt);
        insert.executeUpdate();

        read.setInt(1, 1);
        try (ResultSet rs = read.executeQuery()) {
            rs.next();
            OffsetDateTime loaded = rs.getObject(1, OffsetDateTime.class);
            return loaded.toInstant();
        }
    }
}
```

**Step 4: Run test to verify it passes**

Run: `./gradlew test --tests com.example.oracle.OracleTimestampRoundtripIT -i`  
Expected: PASS.

**Step 5: Commit**

```bash
git add src/test/java/com/example/oracle/OracleContainerSupport.java src/test/java/com/example/oracle/OracleTimestampRoundtripIT.java
git commit -m "test: verify strict oracle timestamp with timezone instant roundtrip"
```

### Task 3: Add db-scheduler UTC persistence integration test

**Files:**
- Create: `src/test/java/com/example/oracle/DbSchedulerUtcStorageIT.java`
- Create: `src/test/java/com/example/oracle/DbSchedulerSchemaSupport.java`

**Step 1: Write the failing test**

```java
package com.example.oracle;

import com.github.kagkarlsson.scheduler.Scheduler;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DbSchedulerUtcStorageIT {

    @Test
    void shouldScheduleWithUtcPersistenceAndKeepExactInstant() throws Exception {
        ZonedDateTime parisTime = ZonedDateTime.of(2026, 3, 15, 11, 0, 0, 0, ZoneId.of("Europe/Paris"));
        Instant expected = parisTime.toInstant();

        DataSource dataSource = OracleContainerSupport.shared().newDataSource();
        DbSchedulerSchemaSupport.ensureSchema(dataSource);

        Instant persisted = OracleContainerSupport.shared().scheduleOnceAndReadPersistedInstant(dataSource, expected);

        assertEquals(expected, persisted);
    }
}
```

**Step 2: Run test to verify it fails**

Run: `./gradlew test --tests com.example.oracle.DbSchedulerUtcStorageIT -i`  
Expected: FAIL because schema/support/schedule helper is missing.

**Step 3: Write minimal implementation**

```java
// DbSchedulerSchemaSupport.java
package com.example.oracle;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;

public final class DbSchedulerSchemaSupport {
    private DbSchedulerSchemaSupport() {}

    public static void ensureSchema(DataSource dataSource) throws Exception {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.execute("""
                CREATE TABLE scheduled_tasks (
                    task_name VARCHAR2(100),
                    task_instance VARCHAR2(100),
                    task_data BLOB,
                    execution_time TIMESTAMP(6) WITH TIME ZONE,
                    picked BOOLEAN,
                    picked_by VARCHAR2(50),
                    last_success TIMESTAMP(6) WITH TIME ZONE,
                    last_failure TIMESTAMP(6) WITH TIME ZONE,
                    consecutive_failures NUMBER(10),
                    last_heartbeat TIMESTAMP(6) WITH TIME ZONE,
                    version NUMBER(19),
                    PRIMARY KEY(task_name, task_instance)
                )
                """);
        } catch (Exception ignored) {
            // table likely exists in reruns
        }
    }
}
```

```java
// Add in OracleContainerSupport.java
import com.github.kagkarlsson.scheduler.Scheduler;
import com.github.kagkarlsson.scheduler.SchedulerBuilder;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.sql.*;
import java.time.Instant;

public DataSource newDataSource() {
    HikariConfig cfg = new HikariConfig();
    cfg.setJdbcUrl(jdbcUrl());
    cfg.setUsername(username());
    cfg.setPassword(password());
    return new HikariDataSource(cfg);
}

public Instant scheduleOnceAndReadPersistedInstant(DataSource ds, Instant expected) throws Exception {
    var task = Tasks.oneTime("tz-check", Void.class)
        .execute((inst, ctx) -> {});

    Scheduler scheduler = SchedulerBuilder.create(ds, task)
        .alwaysPersistTimestampInUTC()
        .build();

    scheduler.start();
    try {
        scheduler.schedule(task.instance("id-1"), expected);

        try (Connection c = ds.getConnection();
             PreparedStatement ps = c.prepareStatement("SELECT execution_time FROM scheduled_tasks WHERE task_name = ? AND task_instance = ?")) {
            ps.setString(1, "tz-check");
            ps.setString(2, "id-1");
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getObject(1, OffsetDateTime.class).toInstant();
            }
        }
    } finally {
        scheduler.stop();
    }
}
```

**Step 4: Run test to verify it passes**

Run: `./gradlew test --tests com.example.oracle.DbSchedulerUtcStorageIT -i`  
Expected: PASS.

**Step 5: Commit**

```bash
git add src/test/java/com/example/oracle/DbSchedulerSchemaSupport.java src/test/java/com/example/oracle/DbSchedulerUtcStorageIT.java src/test/java/com/example/oracle/OracleContainerSupport.java
git commit -m "test: verify db-scheduler utc persistence keeps exact instant"
```

### Task 4: Verify full suite and document usage

**Files:**
- Create: `README.md`

**Step 1: Write the failing documentation expectation**

```text
Need a README with prerequisites and exact test command.
```

**Step 2: Run verification command before README update**

Run: `./gradlew test -i`  
Expected: PASS tests but project lacks operator guidance.

**Step 3: Write minimal implementation (README)**

```markdown
# Oracle db-scheduler Timezone Testbed

## Prerequisites
- Java 17
- Docker running

## Run tests
```bash
./gradlew test
```

## What is validated
- Strict `Instant` roundtrip with Oracle `TIMESTAMP WITH TIME ZONE`
- db-scheduler UTC persistence with Europe/Paris source time
```

**Step 4: Run full verification**

Run: `./gradlew clean test -i`  
Expected: PASS all tests.

**Step 5: Commit**

```bash
git add README.md
git commit -m "docs: add testbed usage and validation scope"
```

package com.example.oracle;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class DbSchedulerUtcStorageIT {

    @Test
    void shouldScheduleWithUtcPersistenceAndKeepExactInstant() {
        ZonedDateTime parisTime = ZonedDateTime.of(2045, 7, 14, 12, 30, 0, 0, ZoneId.of("Europe/Paris"));
        Instant expected = parisTime.toInstant();

        DataSource dataSource = OracleContainerSupport.shared().newDataSource();
        DbSchedulerSchemaSupport.ensureSchema(dataSource);

        Instant persisted = OracleContainerSupport.shared().scheduleOnceAndReadPersistedInstant(dataSource, expected);

        assertEquals(expected, persisted);
    }
}

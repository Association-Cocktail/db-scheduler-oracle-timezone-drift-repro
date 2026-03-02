package com.example.oracle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.TimeZone;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

@ResourceLock("jvm-default-timezone")
class DbSchedulerWithTimeZoneDriftInvestigationIT {

    @Test
    void shouldRevealDriftCauseWhenExecutionTimeUsesTimestampWithTimeZone() {
        TimeZone previous = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"));
        try {
            ZonedDateTime parisTime = ZonedDateTime.of(2045, 7, 14, 12, 30, 0, 0, ZoneId.of("Europe/Paris"));
            Instant expected = parisTime.toInstant();

            DataSource dataSource = OracleContainerSupport.shared().newDataSource();
            DbSchedulerSchemaSupport.ensureSchemaWithTimeZone(dataSource);

            OracleContainerSupport.WithTimeZoneProbe probe =
                OracleContainerSupport.shared().scheduleOnceAndProbeWithTimeZone(dataSource, expected);

            // Root cause: db-scheduler persists UTC local date-time, and WITH TIME ZONE adds session offset.
            assertEquals(probe.expectedUtcLocalDateTime(), probe.storedExecutionTime().toLocalDateTime());
            assertNotEquals(expected, probe.storedExecutionTime().toInstant());
            assertEquals(probe.storedExecutionTime().toInstant(), probe.extractedUtcInstant());
        } finally {
            TimeZone.setDefault(previous);
        }
    }
}

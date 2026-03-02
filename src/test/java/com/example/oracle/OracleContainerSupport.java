package com.example.oracle;

import com.github.kagkarlsson.scheduler.Scheduler;
import com.github.kagkarlsson.scheduler.task.helper.Tasks;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Calendar;
import java.util.TimeZone;
import java.util.UUID;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import javax.sql.DataSource;
import oracle.jdbc.pool.OracleDataSource;
import org.testcontainers.containers.OracleContainer;
import org.testcontainers.utility.DockerImageName;

public final class OracleContainerSupport {

    public record WithTimeZoneProbe(
        Instant expectedInstant,
        OffsetDateTime storedExecutionTime,
        Instant extractedUtcInstant,
        LocalDateTime expectedUtcLocalDateTime,
        String sessionTimeZone,
        String dbTimeZone
    ) {
    }

    private static final OracleContainer CONTAINER = new OracleContainer(
        DockerImageName.parse("gvenzl/oracle-free:23-slim")
            .asCompatibleSubstituteFor("gvenzl/oracle-xe")
    ).withDatabaseName("testdb");

    static {
        CONTAINER.start();
    }

    private OracleContainerSupport() {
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

    public DataSource newDataSource() {
        try {
            OracleDataSource dataSource = new OracleDataSource();
            dataSource.setURL(jdbcUrl());
            dataSource.setUser(username());
            dataSource.setPassword(password());
            return dataSource;
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to create Oracle DataSource", ex);
        }
    }

    public Instant scheduleOnceAndReadPersistedInstant(DataSource dataSource, Instant expected) {
        String uniqueSuffix = UUID.randomUUID().toString().replace("-", "");
        String taskName = "utc-storage-task-" + uniqueSuffix;
        String taskInstance = "utc-storage-instance-" + uniqueSuffix;
        String selectSql = "SELECT execution_time FROM scheduled_tasks WHERE task_name = ? AND task_instance = ?";

        var task = Tasks.oneTime(taskName, Void.class)
            .execute((taskExecutionContext, executionContext) -> {
            });

        Scheduler scheduler = Scheduler.create(dataSource, task)
            .alwaysPersistTimestampInUTC()
            .build();

        scheduler.start();
        try {
            scheduler.schedule(task.instance(taskInstance), expected);

            try (Connection connection = dataSource.getConnection();
                 PreparedStatement select = connection.prepareStatement(selectSql)) {
                select.setString(1, taskName);
                select.setString(2, taskInstance);
                try (ResultSet rs = select.executeQuery()) {
                    if (!rs.next()) {
                        throw new IllegalStateException("No row found in scheduled_tasks");
                    }
                    Timestamp persisted = rs.getTimestamp(1, Calendar.getInstance(TimeZone.getTimeZone("UTC")));
                    if (persisted == null) {
                        throw new IllegalStateException("No execution_time found in scheduled_tasks");
                    }
                    return persisted.toInstant();
                }
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed db-scheduler UTC persistence roundtrip", ex);
        } finally {
            scheduler.stop();
        }
    }

    public Instant roundtripTimestampWithTimezone(Instant expected, ZoneId zoneId) {
        String tableName = "TZ_RNDTRP_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        String createSql = "CREATE TABLE " + tableName + " (value_ts TIMESTAMP WITH TIME ZONE)";
        String insertSql = "INSERT INTO " + tableName + " (value_ts) VALUES (?)";
        String selectSql = "SELECT value_ts FROM " + tableName;
        String dropSql = "DROP TABLE " + tableName + " PURGE";

        OffsetDateTime valueToInsert = expected.atZone(zoneId).toOffsetDateTime();

        try (Connection connection = CONTAINER.createConnection("");
             Statement statement = connection.createStatement()) {
            statement.execute(createSql);

            try (PreparedStatement insert = connection.prepareStatement(insertSql)) {
                insert.setObject(1, valueToInsert);
                insert.executeUpdate();
            }

            try (PreparedStatement select = connection.prepareStatement(selectSql);
                 ResultSet rs = select.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalStateException("No row found in " + tableName);
                }
                return rs.getObject(1, OffsetDateTime.class).toInstant();
            } finally {
                statement.execute(dropSql);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed Oracle TIMESTAMP WITH TIME ZONE roundtrip", ex);
        }
    }

    public WithTimeZoneProbe scheduleOnceAndProbeWithTimeZone(DataSource dataSource, Instant expected) {
        String uniqueSuffix = UUID.randomUUID().toString().replace("-", "");
        String taskName = "utc-wtz-task-" + uniqueSuffix;
        String taskInstance = "utc-wtz-instance-" + uniqueSuffix;
        String selectSql = """
            SELECT execution_time, SYS_EXTRACT_UTC(execution_time)
            FROM scheduled_tasks
            WHERE task_name = ? AND task_instance = ?
            """;

        var task = Tasks.oneTime(taskName, Void.class)
            .execute((taskExecutionContext, executionContext) -> {
            });

        Scheduler scheduler = Scheduler.create(dataSource, task)
            .alwaysPersistTimestampInUTC()
            .build();

        scheduler.start();
        try {
            scheduler.schedule(task.instance(taskInstance), expected);

            try (Connection connection = dataSource.getConnection();
                 PreparedStatement select = connection.prepareStatement(selectSql);
                 PreparedStatement timezones = connection.prepareStatement("SELECT sessiontimezone, dbtimezone FROM dual")) {
                select.setString(1, taskName);
                select.setString(2, taskInstance);

                OffsetDateTime storedExecutionTime;
                Instant extractedUtcInstant;

                try (ResultSet rs = select.executeQuery()) {
                    if (!rs.next()) {
                        throw new IllegalStateException("No row found in scheduled_tasks");
                    }
                    storedExecutionTime = rs.getObject(1, OffsetDateTime.class);
                    if (storedExecutionTime == null) {
                        throw new IllegalStateException("No execution_time found in scheduled_tasks");
                    }
                    Timestamp extractedUtc = rs.getTimestamp(2, Calendar.getInstance(TimeZone.getTimeZone("UTC")));
                    if (extractedUtc == null) {
                        throw new IllegalStateException("No SYS_EXTRACT_UTC(execution_time) found in scheduled_tasks");
                    }
                    extractedUtcInstant = extractedUtc.toInstant();
                }

                String sessionTimeZone;
                String dbTimeZone;
                try (ResultSet tz = timezones.executeQuery()) {
                    if (!tz.next()) {
                        throw new IllegalStateException("Could not read session/db timezone");
                    }
                    sessionTimeZone = tz.getString(1);
                    dbTimeZone = tz.getString(2);
                }

                return new WithTimeZoneProbe(
                    expected,
                    storedExecutionTime,
                    extractedUtcInstant,
                    LocalDateTime.ofInstant(expected, java.time.ZoneOffset.UTC),
                    sessionTimeZone,
                    dbTimeZone
                );
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed db-scheduler WITH TIME ZONE probe", ex);
        } finally {
            scheduler.stop();
        }
    }
}

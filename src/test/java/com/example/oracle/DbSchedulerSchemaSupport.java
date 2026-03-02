package com.example.oracle;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;

public final class DbSchedulerSchemaSupport {

    public enum ExecutionTimeColumnMode {
        TIMESTAMP,
        TIMESTAMP_WITH_TIME_ZONE
    }

    private DbSchedulerSchemaSupport() {
    }

    public static void ensureSchema(DataSource dataSource) {
        ensureSchema(dataSource, ExecutionTimeColumnMode.TIMESTAMP);
    }

    public static void ensureSchemaWithTimeZone(DataSource dataSource) {
        ensureSchema(dataSource, ExecutionTimeColumnMode.TIMESTAMP_WITH_TIME_ZONE);
    }

    private static void ensureSchema(DataSource dataSource, ExecutionTimeColumnMode executionTimeColumnMode) {
        String timestampType = executionTimeColumnMode == ExecutionTimeColumnMode.TIMESTAMP_WITH_TIME_ZONE
            ? "TIMESTAMP(6) WITH TIME ZONE"
            : "TIMESTAMP(6)";

        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                BEGIN
                  EXECUTE IMMEDIATE 'DROP TABLE scheduled_tasks PURGE';
                EXCEPTION
                  WHEN OTHERS THEN
                    IF SQLCODE != -942 THEN
                      RAISE;
                    END IF;
                END;
                """);
            statement.execute("""
                CREATE TABLE scheduled_tasks (
                  task_name VARCHAR2(100) NOT NULL,
                  task_instance VARCHAR2(100) NOT NULL,
                  task_data BLOB,
                  execution_time %s NOT NULL,
                  picked NUMBER(1,0) DEFAULT 0 NOT NULL,
                  picked_by VARCHAR2(50),
                  last_success %s,
                  last_failure %s,
                  consecutive_failures NUMBER(19,0) DEFAULT 0 NOT NULL,
                  last_heartbeat %s,
                  version NUMBER(19,0) NOT NULL,
                  PRIMARY KEY(task_name, task_instance)
                )
                """.formatted(timestampType, timestampType, timestampType, timestampType));
            statement.execute("CREATE INDEX scheduled_tasks_execution_time_idx ON scheduled_tasks(execution_time)");
            statement.execute("CREATE INDEX scheduled_tasks_last_heartbeat_idx ON scheduled_tasks(last_heartbeat)");
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to ensure db-scheduler schema", ex);
        }
    }
}

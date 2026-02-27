package com.example.oracle;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;

public final class DbSchedulerSchemaSupport {

    private DbSchedulerSchemaSupport() {
    }

    public static void ensureSchema(DataSource dataSource) {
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
                  execution_time TIMESTAMP(6) NOT NULL,
                  picked NUMBER(1,0) DEFAULT 0 NOT NULL,
                  picked_by VARCHAR2(50),
                  last_success TIMESTAMP(6),
                  last_failure TIMESTAMP(6),
                  consecutive_failures NUMBER(10,0) DEFAULT 0 NOT NULL,
                  last_heartbeat TIMESTAMP(6),
                  version NUMBER(19,0) NOT NULL,
                  PRIMARY KEY(task_name, task_instance)
                )
                """);
        } catch (SQLException ex) {
            throw new IllegalStateException("Failed to ensure db-scheduler schema", ex);
        }
    }
}

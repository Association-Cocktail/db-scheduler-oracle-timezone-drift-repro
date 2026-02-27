package com.example.oracle;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.Test;

class OracleContainerSupportTest {

    @Test
    void shouldExposeJdbcCoordinates() {
        OracleContainerSupport support = OracleContainerSupport.shared();

        assertNotNull(support.jdbcUrl());
        assertNotNull(support.username());
        assertNotNull(support.password());
    }
}

package com.example.oracle;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class OracleTimestampRoundtripIT {

    static Stream<ZonedDateTime> parisDateTimes() {
        ZoneId paris = ZoneId.of("Europe/Paris");
        return Stream.of(
            ZonedDateTime.of(2026, 3, 29, 1, 30, 0, 0, paris),
            ZonedDateTime.of(2026, 3, 29, 3, 30, 0, 0, paris),
            ZonedDateTime.of(2026, 10, 25, 2, 30, 0, 0, paris).withEarlierOffsetAtOverlap(),
            ZonedDateTime.of(2026, 10, 25, 2, 30, 0, 0, paris).withLaterOffsetAtOverlap()
        );
    }

    @ParameterizedTest(name = "Paris roundtrip should preserve instant for {0}")
    @MethodSource("parisDateTimes")
    void shouldRoundtripTimestampWithTimeZoneWithoutInstantDrift(ZonedDateTime parisTime) {
        Instant expected = parisTime.toInstant();

        Instant reloaded = OracleContainerSupport.shared()
            .roundtripTimestampWithTimezone(expected, parisTime.getZone());

        assertEquals(expected, reloaded);
    }
}

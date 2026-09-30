package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** 实际执行日期契约回归：来源唯一、严格日期、历史缺口和跨年归属。 */
class SfWitnessExecutionDateTest
{
    @Test
    void usesOnlyExplicitExecutionDateAcrossYears()
    {
        var value = SfWitnessExecutionDate.read("""
                {"executionDate":"2027-01-02","witnessDate":"2026-12-31",
                 "plannedWitnessDate":"2026-12-30","customerAttendDate":"2026-12-29"}
                """);
        assertEquals(LocalDate.of(2027, 1, 2), value.date());
        assertNull(value.issue());
        assertEquals(LocalDate.of(2028, 2, 29),
                SfWitnessExecutionDate.read("{\"executionDate\":\"2028-02-29\"}").date());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "null", "{}", "{\"executionDate\":null}",
            "{\"executionDate\":\" \"}", "{\"witnessDate\":\"2026-09-29\"}"})
    void missingDateNeverFallsBackToOtherDates(String json)
    {
        var value = SfWitnessExecutionDate.read(json);
        assertNull(value.date());
        assertEquals("执行日期未登记", value.issue());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{broken", "[]", "{\"executionDate\":20260929}",
            "{\"executionDate\":{}}", "{\"executionDate\":\"2026-02-29\"}",
            "{\"executionDate\":\"2026-02-30\"}", "{\"executionDate\":\"2026-13-01\"}",
            "{\"executionDate\":\"2026-9-1\"}", "{\"executionDate\":\"2026-09-29T00:00:00Z\"}"})
    void invalidHistoricalValueIsReportedInsteadOfCoerced(String json)
    {
        var value = SfWitnessExecutionDate.read(json);
        assertNull(value.date());
        assertNotNull(value.issue());
    }
}

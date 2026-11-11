package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class NuclearQualityPlanRevisionTest
{
    @Test void bodyWinsOverImportedHeaderWithoutUsingDate()
    {
        assertEquals("C", NuclearQualityPlanRevision.resolve(0,
                "{\"data\":{\"coverRev\":\" C \",\"qualityPlanRev\":\"日期Date\",\"coverDate\":\"2026-11-10\"}}", "日期 Date"));
    }

    @Test void explicitEmptyOrInvalidBodyDoesNotReviveLegacyValues()
    {
        for (String value : new String[] {"\"\"", "null", "123", "\"日期 Date\"", "\"版本 Rev\""})
            assertEquals("", NuclearQualityPlanRevision.resolve(0,
                    "{\"data\":{\"coverRev\":" + value + ",\"qualityPlanRev\":\"B\"}}", "A"));
        assertEquals("", NuclearQualityPlanRevision.resolve(1, "{\"revisionRows\":[],\"data\":{\"rev\":\"C\"}}", "B"));
    }

    @Test void onlyAbsentFieldsUseLegacyAndMalformedFormsRemainReadable()
    {
        assertEquals("B", NuclearQualityPlanRevision.resolve(0, "{\"data\":{\"qualityPlanRev\":\"B\"}}", "A"));
        assertEquals("A", NuclearQualityPlanRevision.resolve(0, "not json", "A"));
        assertEquals("", NuclearQualityPlanRevision.resolve(0, "not json", "日期 Date"));
        assertEquals("C", NuclearQualityPlanRevision.resolve(1, "{\"data\":{\"rev\":\"C\"}}", "A"));
        assertEquals("", NuclearQualityPlanRevision.resolve(0, "{\"data\":null}", "Rev"));
    }

    @Test void cnncUsesLastNonemptyRevisionInBodyOrderNeverState()
    {
        assertEquals("A-10", NuclearQualityPlanRevision.resolve(1,
                "{\"revisionRows\":[{\"rev\":\"Z\"},{\"rev\":\"A-10\"},{\"rev\":\"\",\"state\":\"CFC\"},null]}", "old"));
    }
}

package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 核电序号数值比较及完整前序规则的可重复业务回归，不连接业务库。 */
class NuclearWitnessSequenceTest
{
    private SfInternalWitnessPlan point(long id, String key, String no, int status)
    {
        var row = new SfInternalWitnessPlan(); row.setPlanId(id); row.setSourceRowKey(key);
        row.setSerialNo(no); row.setPlanStatus(status); row.setJobNo("JOB-1"); row.setWitnessPointName(key);
        return row;
    }

    @Test void comparesNumericSegmentsRatherThanDecimalOrLexicalOrder()
    {
        var values = new ArrayList<>(List.of("1.10.2", "1.1.42", "1.2.3", "1.1.22", "1.1.1"));
        values.sort(NuclearWitnessSequence::compare);
        assertEquals(List.of("1.1.1", "1.1.22", "1.1.42", "1.2.3", "1.10.2"), values);
        assertEquals(0, NuclearWitnessSequence.compare("01.002", "1.2"));
        assertTrue(NuclearWitnessSequence.compare("1.2", "1.2.0") < 0);
        assertTrue(NuclearWitnessSequence.compare("1.999999999999999999999999", "1.10") > 0);
    }

    @Test void invalidNumbersBlockIssueButMayRemainInCreationPreview()
    {
        for (String value : new String[] {null, "", "1..2", "1.A", "-1", "1.", "1 2"})
        {
            assertThrows(ServiceException.class, () -> NuclearWitnessSequence.compare(value, "1"));
            assertTrue(NuclearWitnessSequence.compareForDisplay("1", value) < 0);
        }
        assertThrows(ServiceException.class, () -> NuclearWitnessSequence.text("1".repeat(101)));
    }

    @Test void resolvesBothTemplatesWithoutConfusingSourceIdentityAndSequence()
    {
        assertEquals("1.10.2", NuclearWitnessSequence.resolveInternal("{\"processRows\":[{\"id\":\"stable\",\"no\":\"1.10.2\"}]}", 5L, "5:processRows:stable:II:7:W"));
        assertEquals("1.2", NuclearWitnessSequence.resolveInternal("{\"qualityRows\":[{\"no\":\"1.2\"}]}", 5L, "5:qualityRows:1.2:B:unmatched:H"));
        assertThrows(ServiceException.class, () -> NuclearWitnessSequence.resolveInternal("{}", 5L, "missing"));
    }

    @Test void missingEarlierPointBlocksEvenIfNeverCreated()
    {
        var first = point(1, "first", "1.2", 0); var next = point(2, "next", "1.10", 0);
        var error = assertThrows(ServiceException.class, () -> NuclearWitnessSequence.requireOrder(List.of(next), List.of(first, next), List.of(next)));
        assertTrue(error.getMessage().contains("尚未创建")); assertTrue(error.getMessage().contains("1.2"));
    }

    @Test void currentStateAndAllExpandedPointsMustBeIssued()
    {
        var firstW = point(1, "W", "1", 2); var firstH = point(2, "H", "1", 0); var next = point(3, "next", "2", 0);
        var candidates = List.of(firstW, firstH, next);
        assertThrows(ServiceException.class, () -> NuclearWitnessSequence.requireOrder(List.of(next), candidates, candidates));
        assertDoesNotThrow(() -> NuclearWitnessSequence.requireOrder(List.of(firstH), candidates, candidates));
        for (int status : List.of(1, 2, 3, 4, 5, 7, 8))
        {
            firstH.setPlanStatus(status);
            assertDoesNotThrow(() -> NuclearWitnessSequence.requireOrder(List.of(next), candidates, candidates));
        }
        for (int status : List.of(0, 6))
        {
            firstH.setPlanStatus(status);
            assertThrows(ServiceException.class, () -> NuclearWitnessSequence.requireOrder(List.of(next), candidates, candidates));
        }
    }

    @Test void completePrefixMayBeIssuedTogetherButSkippedPrefixCannot()
    {
        var a = point(1,"a","1",0); var b = point(2,"b","2",0); var c = point(3,"c","3",0);
        assertDoesNotThrow(() -> NuclearWitnessSequence.requireOrder(List.of(c,b,a), List.of(a,b,c), List.of(a,b,c)));
        assertThrows(ServiceException.class, () -> NuclearWitnessSequence.requireOrder(List.of(a,c), List.of(a,b,c), List.of(a,b,c)));
    }

    @Test void oldSnapshotsAreNotModifiedAndDuplicateEarlierPlansAllCount()
    {
        var a=point(1,"a","1",2);var duplicate=point(2,"a","hand-entered",0);var b=point(3,"b",null,0);
        var candidates=List.of(point(1,"a","1",0),point(3,"b","2",0));
        assertThrows(ServiceException.class, () -> NuclearWitnessSequence.requireOrder(List.of(b), candidates, List.of(a,duplicate,b)));
        duplicate.setPlanStatus(2);
        assertDoesNotThrow(() -> NuclearWitnessSequence.requireOrder(List.of(b), candidates, List.of(a,duplicate,b)));
        assertNull(b.getSerialNo());assertEquals("hand-entered",duplicate.getSerialNo());
    }

    @Test void unresolvedLegacySourceIsABusinessErrorRatherThanSilentlyIgnored()
    {
        var selected=point(2,"b","2",0);var legacy=point(1,"missing","old",0);
        assertTrue(assertThrows(ServiceException.class,()->NuclearWitnessSequence.requireOrder(List.of(selected),List.of(selected),List.of(legacy,selected))).getMessage().contains("无法定位"));
    }
}

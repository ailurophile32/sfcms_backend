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
        row.setSourcePlanId(5L); row.setSourcePointName("B"); row.setSourcePointType("H".equals(key) ? "H" : "W");
        row.setSourceRowKey("5:qualityRows:" + key + ":B:unmatched:" + row.getSourcePointType());
        return row;
    }

    private java.util.Map<Long, String> check(List<SfInternalWitnessPlan> selected, List<SfInternalWitnessPlan> candidates,
            List<SfInternalWitnessPlan> existing)
    {
        var rows = new com.alibaba.fastjson2.JSONArray(); var seen = new java.util.HashSet<String>();
        for (var candidate : candidates)
            if (seen.add(candidate.getSerialNo()))
                rows.add(com.alibaba.fastjson2.JSONObject.of("id", candidate.getSourceRowKey().split(":")[2],
                        "no", candidate.getSerialNo(), "pointB", "WH"));
        return NuclearWitnessSequence.requireOrder(selected, candidates, existing,
                com.alibaba.fastjson2.JSONObject.of("qualityRows", rows).toJSONString());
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
        var error = assertThrows(ServiceException.class, () -> check(List.of(next), List.of(first, next), List.of(next)));
        assertTrue(error.getMessage().contains("尚未创建")); assertTrue(error.getMessage().contains("1.2"));
    }

    @Test void currentStateAndAllExpandedPointsMustBeIssued()
    {
        var firstW = point(1, "W", "1", 2); var firstH = point(2, "H", "1", 0); var next = point(3, "next", "2", 0);
        var candidates = List.of(firstW, firstH, next);
        assertThrows(ServiceException.class, () -> check(List.of(next), candidates, candidates));
        assertDoesNotThrow(() -> check(List.of(firstH), candidates, candidates));
        for (int status : List.of(1, 2, 3, 4, 5, 7, 8))
        {
            firstH.setPlanStatus(status);
            assertDoesNotThrow(() -> check(List.of(next), candidates, candidates));
        }
        for (int status : List.of(0, 6))
        {
            firstH.setPlanStatus(status);
            assertThrows(ServiceException.class, () -> check(List.of(next), candidates, candidates));
        }
    }

    @Test void completePrefixMayBeIssuedTogetherButSkippedPrefixCannot()
    {
        var a = point(1,"a","1",0); var b = point(2,"b","2",0); var c = point(3,"c","3",0);
        assertDoesNotThrow(() -> check(List.of(c,b,a), List.of(a,b,c), List.of(a,b,c)));
        assertThrows(ServiceException.class, () -> check(List.of(a,c), List.of(a,b,c), List.of(a,b,c)));
    }

    @Test void oldSnapshotsAreNotModifiedAndDuplicateEarlierPlansAllCount()
    {
        var a=point(1,"a","1",2);var duplicate=point(2,"a","hand-entered",0);var b=point(3,"b",null,0);
        var candidates=List.of(point(1,"a","1",0),point(3,"b","2",0));
        assertThrows(ServiceException.class, () -> check(List.of(b), candidates, List.of(a,duplicate,b)));
        duplicate.setPlanStatus(2);
        assertDoesNotThrow(() -> check(List.of(b), candidates, List.of(a,duplicate,b)));
        assertNull(b.getSerialNo());assertEquals("hand-entered",duplicate.getSerialNo());
    }

    @Test void unresolvedLegacySourceIsABusinessErrorRatherThanSilentlyIgnored()
    {
        var selected=point(2,"b","2",0);var legacy=point(1,"missing","old",0);
        assertTrue(assertThrows(ServiceException.class,()->check(List.of(selected),List.of(selected),List.of(legacy,selected))).getMessage().contains("无法定位"));
    }

    @Test void savedSequenceSurvivesReimportedIdsOrderAndTemplateChanges()
    {
        String form = "{\"qualityRows\":[{\"id\":\"new-2\",\"no\":\"2\"},{\"id\":\"new-1\",\"no\":\"1\"}]}";
        assertEquals("1", NuclearWitnessSequence.resolveInternal(form, 5L, "5:qualityRows:old:B:unmatched:W", "1"));
        assertThrows(ServiceException.class, () -> NuclearWitnessSequence.resolveInternal(form, 5L,
                "5:qualityRows:new-1:B:unmatched:W", "3"));
        var before = point(1, "old", "1", 2); var first = point(101, "new", "1", 0); first.setTemplateId(7L);
        var next = point(2, "next", "2", 0);
        assertDoesNotThrow(() -> check(List.of(next), List.of(first, next), List.of(before, next)));
        assertEquals("5:qualityRows:old:B:unmatched:W", before.getSourceRowKey());
    }

    @Test void ambiguousUnmatchedPlanCannotSatisfyMultipleTemplateTasks()
    {
        var old = point(1, "old", "1", 2); var a = point(101, "a", "1", 0); a.setTemplateId(7L);
        var b = point(102, "b", "1", 0); b.setTemplateId(8L); var next = point(2, "next", "2", 0);
        assertTrue(assertThrows(ServiceException.class, () -> check(List.of(next), List.of(a,b,next), List.of(old,next)))
                .getMessage().contains("多个模板候选"));
        old.setTemplateId(7L);
        assertTrue(assertThrows(ServiceException.class, () -> check(List.of(next), List.of(a,b,next), List.of(old,next)))
                .getMessage().contains("尚未创建"));
        var second = point(3, "second", "1", 0); second.setTemplateId(8L);
        assertTrue(assertThrows(ServiceException.class, () -> check(List.of(next), List.of(a,b,next), List.of(old,second,next)))
                .getMessage().contains("尚未下达"));
        second.setPlanStatus(2);
        assertDoesNotThrow(() -> check(List.of(next), List.of(a,b,next), List.of(old,second,next)));
    }

    @Test void onlySelectedAndNecessaryPredecessorsBlockIssue()
    {
        var first = point(1,"first","1",2); var selected = point(2,"selected","2",0);
        var later = point(5,"lost","5",0); later.setSourcePointType("H");
        assertDoesNotThrow(() -> check(List.of(selected),List.of(first,selected),List.of(first,selected,later)));
        var same = point(6,"also-lost","2",0); same.setSourcePointType("H");
        assertDoesNotThrow(() -> check(List.of(selected),List.of(first,selected),List.of(first,selected,same)));
        first.setSourcePointType("H");
        assertTrue(assertThrows(ServiceException.class, () -> check(List.of(selected),List.of(point(10,"first","1",0),selected),
                List.of(first,selected))).getMessage().contains("前序"));
        assertTrue(assertThrows(ServiceException.class, () -> check(List.of(later),List.of(first,selected),List.of(later)))
                .getMessage().contains("所选计划【5】"));
    }

    @Test void duplicateNumericEquivalentSequencesAndMissingSourceNumbersAreRejected()
    {
        assertTrue(assertThrows(ServiceException.class, () -> NuclearWitnessSequence.validateSource(
                "{\"qualityRows\":[{\"no\":\"01.02\"},{\"no\":\"1.2\"}]}",true)).getMessage().contains("重复"));
        assertThrows(ServiceException.class, () -> NuclearWitnessSequence.validateSource(
                "{\"qualityRows\":[{\"procedure\":\"工序\",\"pointB\":\"W\"}]}",true));
        assertDoesNotThrow(() -> NuclearWitnessSequence.validateSource("{\"qualityRows\":[{\"id\":\"empty\"}]}",true));
    }

    @Test void repeatedPresentationRowIdsCannotCollapseTwoOperationTasks()
    {
        var first = point(1,"same-row-id","1",2); var next = point(2,"same-row-id","2",0);
        var last = point(3,"last","3",0);
        assertTrue(assertThrows(ServiceException.class, () -> check(List.of(last),List.of(first,next,last),List.of(first,last)))
                .getMessage().contains("尚未创建"));
    }

    @Test void replacedTemplateCannotReuseAnotherComponentTaskButDeletedTemplateRetainsItsOperation()
    {
        var old = point(1,"old","1",2); old.setTemplateId(7L); old.setComponentName("部件甲");
        var current = point(101,"new","1",0); current.setTemplateId(8L); current.setComponentName("部件乙");
        var next = point(2,"next","2",0);
        assertTrue(assertThrows(ServiceException.class, () -> check(List.of(next),List.of(current,next),List.of(old,next)))
                .getMessage().contains("模板任务已变化"));
        current.setTemplateId(null);
        assertDoesNotThrow(() -> check(List.of(next),List.of(current,next),List.of(old,next)));
    }

    @Test void nullSourceDocumentIsABusinessErrorRatherThanAnInternalException()
    {
        assertTrue(assertThrows(ServiceException.class, () -> NuclearWitnessSequence.resolveInternal("null",5L,"old","1"))
                .getMessage().contains("正文格式不正确"));
    }
}

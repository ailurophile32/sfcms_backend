package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.BeanWrapperImpl;

/** 同次见证只约束六个公共字段，计划来源及管理信息允许各自不同。 */
class WitnessNoticeBatchRulesTest
{
    @ParameterizedTest
    @MethodSource("requiredDifferences")
    void rejectsEachRequiredDifferenceWithPlanAndField(String field, Object value, String label)
    {
        SfInternalWitnessPlan changed = plan(2L);
        new BeanWrapperImpl(changed).setPropertyValue(field, value);

        ServiceException error = assertThrows(ServiceException.class,
                () -> WitnessNoticeBatchRules.requireSamePlans(List.of(plan(1L), changed)));

        assertEquals("厂内计划【2】的“" + label + "”与同批其他计划不同，请选择该字段一致的计划", error.getMessage());
    }

    static Stream<Arguments> requiredDifferences()
    {
        return Stream.of(
                Arguments.of("jobNo", "J-OTHER", "项目工号"),
                Arguments.of("componentName", "另一部件", "部件名称"),
                Arguments.of("isNuclear", 1, "是否核电"),
                Arguments.of("workAreaValue", "B", "工区"),
                Arguments.of("plannedWitnessDate", date(21, 0), "计划见证日期"),
                Arguments.of("noticeDate", date(18, 0), "提前通知日期"));
    }

    @ParameterizedTest
    @MethodSource("independentDifferences")
    void permitsEachIndependentPlanField(String field, Object value)
    {
        SfInternalWitnessPlan changed = plan(2L);
        new BeanWrapperImpl(changed).setPropertyValue(field, value);
        assertDoesNotThrow(() -> WitnessNoticeBatchRules.requireSamePlans(List.of(plan(1L), changed)));
    }

    static Stream<Arguments> independentDifferences()
    {
        return independentFields().entrySet().stream().map(entry -> Arguments.of(entry.getKey(), entry.getValue()));
    }

    @Test
    void permitsAllIndependentDifferencesTogetherWithoutChangingMembers()
    {
        SfInternalWitnessPlan first = plan(1L);
        SfInternalWitnessPlan second = plan(2L);
        BeanWrapperImpl row = new BeanWrapperImpl(second);
        independentFields().forEach(row::setPropertyValue);

        WitnessNoticeBatchRules.requireSamePlans(List.of(first, second));

        independentFields().forEach((key, value) -> assertEquals(value, row.getPropertyValue(key)));
        assertNull(first.getAttachmentJson());
    }

    private static Map<String, Object> independentFields()
    {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("sourceType", SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode());
        fields.put("sourcePlanId", 123L);
        fields.put("sourceDetailId", 456L);
        fields.put("projectName", "不同项目展示名");
        fields.put("productType", "不同产品类型");
        fields.put("planBasis", 4);
        fields.put("capacityMw", 1000);
        fields.put("noticeDays", 9);
        fields.put("ownerUserId", 9L);
        fields.put("ownerName", "另一负责人");
        fields.put("isAb", 1);
        fields.put("matchOffset", -2);
        fields.put("onlineFlowFlag", 1);
        fields.put("responsibleAreaJson", "[\"B\"]");
        fields.put("reason", "另一原因");
        fields.put("serialNo", "02");
        fields.put("linkedWorkOrderNo", "WORK-02");
        fields.put("attachmentJson", "[{\"fileName\":\"second.pdf\"}]");
        fields.put("remark", "另一备注");
        fields.put("planProcessValue", "P02");
        fields.put("witnessPointValue", "W02");
        return fields;
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,0,0,1", "NULL,1,4,1", "NULL,1,0,0", "NULL,NULL,NULL,0",
            "0,0,4,0", "1,1,0,1"}, nullValues = "NULL")
    void historicalClassificationMatchesExplicitFlag(Integer flag, Integer source, Integer basis, int expected)
    {
        SfInternalWitnessPlan old = plan(1L);
        old.setIsNuclear(flag);
        old.setSourceType(source);
        old.setPlanBasis(basis);
        SfInternalWitnessPlan explicit = plan(2L);
        explicit.setIsNuclear(expected);

        assertEquals(expected == 1, WitnessNoticeBatchRules.isNuclearSource(old));
        assertDoesNotThrow(() -> WitnessNoticeBatchRules.requireSamePlans(List.of(old, explicit)));
        explicit.setIsNuclear(1 - expected);
        assertThrows(ServiceException.class, () -> WitnessNoticeBatchRules.requireSamePlans(List.of(old, explicit)));
    }

    @Test
    void comparesTrimmedTextAndCalendarDates()
    {
        SfInternalWitnessPlan second = plan(2L);
        second.setJobNo(" J-001 \t");
        second.setComponentName(" 部件甲 ");
        second.setWorkAreaValue(" A ");
        second.setPlannedWitnessDate(date(20, 23));
        second.setNoticeDate(date(19, 20));
        assertDoesNotThrow(() -> WitnessNoticeBatchRules.requireSamePlans(List.of(plan(1L), second)));
    }

    @Test
    void doesNotAddRequiredValueValidation()
    {
        SfInternalWitnessPlan first = new SfInternalWitnessPlan();
        SfInternalWitnessPlan second = new SfInternalWitnessPlan();
        second.setJobNo(" \t");
        second.setComponentName("");
        second.setWorkAreaValue(" ");
        assertDoesNotThrow(() -> WitnessNoticeBatchRules.requireSamePlans(List.of(first, second)));
        assertDoesNotThrow(() -> WitnessNoticeBatchRules.requireSamePlans(List.of(first)));
        assertThrows(ServiceException.class, () -> WitnessNoticeBatchRules.requireSamePlans(List.of()));
    }

    private static SfInternalWitnessPlan plan(Long id)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(id);
        plan.setJobNo("J-001");
        plan.setComponentName("部件甲");
        plan.setIsNuclear(0);
        plan.setWorkAreaValue("A");
        plan.setPlannedWitnessDate(date(20, 0));
        plan.setNoticeDate(date(19, 0));
        return plan;
    }

    private static Date date(int day, int hour)
    {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(2026, Calendar.NOVEMBER, day, hour, 0, 0);
        return calendar.getTime();
    }
}

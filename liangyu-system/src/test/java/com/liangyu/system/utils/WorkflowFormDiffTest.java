package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.vo.WorkflowFormFieldChange;
import com.liangyu.system.enums.WorkflowFormChangeKind;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 流程表单保存留痕比对回归测试。
 *
 * 功能职责：验证字段级改前改后、表格行按 rowId 对齐、忽略字段、编码格式化和日志摘要。
 * 输入：手工构造的表单 JSON 视图。
 * 输出：变化明细断言。
 * 约束：纯内存比对，不连接数据库。
 */
class WorkflowFormDiffTest
{
    private static final WorkflowFormDiff.Rules RULES = new WorkflowFormDiff.Rules()
            .label("problemDescription", "问题描述")
            .label("analysis", "组织原因分析").label("analysis.directCause", "直接原因")
            .label("analysis.participants", "分析人员")
            .label("analysis.participants[].analystUserName", "分析人员")
            .label("analysis.participants[].professionalOpinion", "专业意见")
            .label("analysis.participants[].lead", "主分析人员")
            .format("analysis.participants[].lead", WorkflowFormDiff.yesNo())
            .format("status", WorkflowFormDiff.codeLabel(code -> code == 1 ? "进行中" : "未开始"))
            .ignore("analysis.participants[].fillDate", "analysis.analysisInvited");

    @Test
    void recordsScalarChangeWithLabelAndTreatsBlankAsEmpty()
    {
        List<WorkflowFormFieldChange> changes = WorkflowFormDiff.diff(
                JSON.parseObject("{\"problemDescription\":\"旧描述\",\"remark\":\"\",\"analysis\":{\"directCause\":null}}"),
                JSON.parseObject("{\"problemDescription\":\"新描述\",\"remark\":null,\"analysis\":{\"directCause\":\"  \"}}"),
                RULES);

        assertEquals(1, changes.size());
        WorkflowFormFieldChange change = changes.get(0);
        assertEquals("problemDescription", change.getField());
        assertEquals("问题描述", change.getLabel());
        assertEquals(WorkflowFormChangeKind.MODIFY.getCode(), change.getChangeKind());
        assertEquals("旧描述", change.getOldValue());
        assertEquals("新描述", change.getNewValue());
    }

    @Test
    void alignsRowsByRowIdSoInsertedRowDoesNotShiftOthers()
    {
        JSONObject before = JSON.parseObject("{\"analysis\":{\"participants\":["
                + "{\"rowId\":\"a\",\"analystUserName\":\"张三\",\"professionalOpinion\":\"意见A\"},"
                + "{\"rowId\":\"b\",\"analystUserName\":\"李四\",\"professionalOpinion\":\"意见B\"}]}}");
        JSONObject after = JSON.parseObject("{\"analysis\":{\"participants\":["
                + "{\"rowId\":\"c\",\"analystUserName\":\"王五\",\"lead\":1},"
                + "{\"rowId\":\"a\",\"analystUserName\":\"张三\",\"professionalOpinion\":\"意见A2\",\"fillDate\":\"2026-10-19\"}]}}");

        List<WorkflowFormFieldChange> changes = WorkflowFormDiff.diff(before, after, RULES);

        assertEquals(3, changes.size());
        WorkflowFormFieldChange added = changes.get(0);
        assertEquals(WorkflowFormChangeKind.ADD_ROW.getCode(), added.getChangeKind());
        assertEquals("analysis.participants[c]", added.getField());
        assertEquals("组织原因分析 / 分析人员第1行", added.getLabel());
        assertEquals("分析人员：王五；主分析人员：是", added.getNewValue());

        WorkflowFormFieldChange modified = changes.get(1);
        assertEquals("analysis.participants[a].professionalOpinion", modified.getField());
        assertEquals("组织原因分析 / 分析人员第2行 / 专业意见", modified.getLabel());
        assertEquals("意见A", modified.getOldValue());
        assertEquals("意见A2", modified.getNewValue());

        WorkflowFormFieldChange removed = changes.get(2);
        assertEquals(WorkflowFormChangeKind.REMOVE_ROW.getCode(), removed.getChangeKind());
        assertEquals("组织原因分析 / 分析人员第2行", removed.getLabel());
        assertEquals("分析人员：李四；专业意见：意见B", removed.getOldValue());
        assertNull(removed.getNewValue());
    }

    @Test
    void ignoresSystemFieldsAndFormatsCodes()
    {
        List<WorkflowFormFieldChange> changes = WorkflowFormDiff.diff(
                JSON.parseObject("{\"status\":0,\"analysis\":{\"analysisInvited\":false}}"),
                JSON.parseObject("{\"status\":\"1\",\"analysis\":{\"analysisInvited\":true}}"),
                RULES);

        assertEquals(1, changes.size());
        assertEquals("status", changes.get(0).getLabel());
        assertEquals("未开始", changes.get(0).getOldValue());
        assertEquals("进行中", changes.get(0).getNewValue());
    }

    @Test
    void returnsNoChangesForEquivalentForms()
    {
        JSONObject form = JSON.parseObject("{\"problemDescription\":\"描述\",\"analysis\":{\"participants\":["
                + "{\"rowId\":\"a\",\"professionalOpinion\":\"意见\"}]},\"tags\":[\"x\",\"y\"]}");

        assertTrue(WorkflowFormDiff.diff(form, JSON.parseObject(form.toJSONString()), RULES).isEmpty());
    }

    @Test
    void comparesRowsWithoutIdByPositionAndScalarArraysAsText()
    {
        List<WorkflowFormFieldChange> changes = WorkflowFormDiff.diff(
                JSON.parseObject("{\"items\":[{\"item\":\"外观\"}],\"tags\":[\"x\"]}"),
                JSON.parseObject("{\"items\":[{\"item\":\"尺寸\"}],\"tags\":[\"x\",\"y\"]}"),
                RULES);

        assertEquals(2, changes.size());
        assertEquals("items[0].item", changes.get(0).getField());
        assertEquals("tags", changes.get(1).getField());
        assertEquals("x、y", changes.get(1).getNewValue());
    }

    @Test
    void summarizesFirstLabelsAndCount()
    {
        List<WorkflowFormFieldChange> changes = List.of(
                new WorkflowFormFieldChange("a", "问题描述", WorkflowFormChangeKind.MODIFY.getCode(), "1", "2"),
                new WorkflowFormFieldChange("b", "纠正措施第3行", WorkflowFormChangeKind.ADD_ROW.getCode(), null, "x"),
                new WorkflowFormFieldChange("c", "备注", WorkflowFormChangeKind.MODIFY.getCode(), null, "y"),
                new WorkflowFormFieldChange("d", "工序", WorkflowFormChangeKind.MODIFY.getCode(), null, "z"));

        assertEquals("暂存，变更 4 项：问题描述、新增纠正措施第3行、备注 等", WorkflowFormDiff.summarize("暂存", changes));
    }
}

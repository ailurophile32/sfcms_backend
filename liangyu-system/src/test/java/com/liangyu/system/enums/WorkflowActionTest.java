package com.liangyu.system.enums;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** 流程配置动作元数据测试，确保前端按钮选项来自后端统一枚举。 */
class WorkflowActionTest
{
    /** 驳回和回退应作为两个独立可配置动作返回给流程配置页。 */
    @Test
    void configurableOptionsExposeRejectAndRollbackLabels()
    {
        Map<String, String> labels = WorkflowAction.configurableOptions().stream()
                .collect(Collectors.toMap(WorkflowAction.Option::getValue, WorkflowAction.Option::getLabel));

        assertEquals("驳回", labels.get("reject"));
        assertEquals("回退", labels.get("rollback"));
        assertTrue(WorkflowAction.isAllowedInConfig("rollback"));
    }
}

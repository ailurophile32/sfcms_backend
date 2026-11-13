package com.liangyu.system.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.json.JsonMapper;

/** 验证待办响应同时传输稳定状态编码及权威展示文案，普通和附件协作任务保持一致。 */
class SysWorkflowTaskStatusLabelTest
{
    @ParameterizedTest
    @CsvSource({"0,待办理", "1,已完成", "2,已退回", "3,已取消"})
    void serializesStatusCodeAndLabelForBothTaskKinds(int status, String label)
    {
        var mapper = JsonMapper.builder().build();
        for (int recordType : new int[] {0, 2})
        {
            var task = new SysWorkflowTask();
            task.setRecordType(recordType);
            task.setTaskStatus(status);
            var json = mapper.readTree(mapper.writeValueAsString(task));
            assertEquals(status, json.get("taskStatus").asInt());
            assertEquals(label, json.get("taskStatusLabel").asText());
        }
    }
}

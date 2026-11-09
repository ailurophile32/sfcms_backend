package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 单条及批量执行见证共用的元数据只提供合格、不合格，沿用原编码。 */
class SfWitnessNoticeResultOptionsTest
{
    @Test
    void executionResultOptionsOnlyContainQualifiedAndUnqualified()
    {
        JSONObject meta = ReflectionTestUtils.invokeMethod(new SfWitnessNoticeServiceImpl(),
                "witnessNoticeOptions", new JSONArray());
        assertNotNull(meta);
        assertEquals(JSON.parseArray("[{\"label\":\"合格\",\"value\":1},{\"label\":\"不合格\",\"value\":2}]"),
                meta.getJSONArray("witnessResultOptions"));
    }
}

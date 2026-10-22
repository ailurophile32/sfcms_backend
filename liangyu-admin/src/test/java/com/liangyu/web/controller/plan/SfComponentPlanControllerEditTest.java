package com.liangyu.web.controller.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Proxy;
import java.text.SimpleDateFormat;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.liangyu.system.domain.SfComponentPlan;
import com.liangyu.system.domain.SfComponentPlanDetail;
import com.liangyu.system.service.ISfComponentPlanService;

/** 部套件计划备注与工序明细编辑 HTTP 契约测试。 */
class SfComponentPlanControllerEditTest
{
    private final AtomicReference<SfComponentPlan> updatedPlan = new AtomicReference<>();

    private final AtomicReference<SfComponentPlanDetail> updatedDetail = new AtomicReference<>();

    private final AtomicReference<String> detailUpdater = new AtomicReference<>();

    private MockMvc mockMvc;

    @BeforeEach
    void setUp()
    {
        ISfComponentPlanService service = (ISfComponentPlanService) Proxy.newProxyInstance(
            ISfComponentPlanService.class.getClassLoader(),
            new Class<?>[] { ISfComponentPlanService.class },
            (proxy, method, args) -> {
                if ("updateComponentPlan".equals(method.getName()))
                {
                    updatedPlan.set((SfComponentPlan) args[0]);
                    return 1;
                }
                if ("updateComponentPlanDetail".equals(method.getName()))
                {
                    updatedDetail.set((SfComponentPlanDetail) args[0]);
                    detailUpdater.set((String) args[1]);
                    return 1;
                }
                throw new UnsupportedOperationException(method.getName());
            });
        SfComponentPlanController controller = new SfComponentPlanController()
        {
            @Override
            public String getUsername()
            {
                return "tester";
            }
        };
        ReflectionTestUtils.setField(controller, "componentPlanService", service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void remarkUpdateDoesNotRequireReadOnlyPlanMonth() throws Exception
    {
        mockMvc.perform(put("/planManagement/componentPlan")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"planId\":12,\"remark\":\"更新后的备注\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        assertEquals(12L, updatedPlan.get().getPlanId());
        assertEquals("更新后的备注", updatedPlan.get().getRemark());
        assertEquals("tester", updatedPlan.get().getUpdateBy());
    }

    @Test
    void detailUpdateAcceptsIsoLocalDates() throws Exception
    {
        mockMvc.perform(put("/planManagement/componentPlan/detail")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "detailId":168,
                      "jobNo":"QA20261020IMP01",
                      "productType":"100万(临港)滑环轴",
                      "refDrawingNo":"TEST-WITNESS-MATCH-20261021",
                      "componentName":"转子装配",
                      "processName":"转子嵌线烘压敲中间槽锲",
                      "startDate":"2026-10-26",
                      "finishDate":"2026-11-08",
                      "workArea":"3",
                      "remark":"测试明细"
                    }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(200));

        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd");
        assertEquals("2026-10-26", format.format(updatedDetail.get().getStartDate()));
        assertEquals("2026-11-08", format.format(updatedDetail.get().getFinishDate()));
        assertEquals("TEST-WITNESS-MATCH-20261021", updatedDetail.get().getRefDrawingNo());
        assertEquals("tester", detailUpdater.get());
    }
}

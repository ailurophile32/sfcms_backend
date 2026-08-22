package com.liangyu.web.controller.plan;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.vo.SfComponentPlanCurrentViewExportRequest;
import com.liangyu.system.service.ISfComponentPlanService;
import com.liangyu.system.service.ISfDictDataService;

/** 部套件计划当前视图导出 HTTP 契约测试。 */
class SfComponentPlanControllerCurrentViewExportTest
{
    private ISfComponentPlanService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp()
    {
        service = mock(ISfComponentPlanService.class);
        SfComponentPlanController controller = new SfComponentPlanController();
        ReflectionTestUtils.setField(controller, "componentPlanService", service);
        ReflectionTestUtils.setField(controller, "dictDataService", mock(ISfDictDataService.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void unknownJsonFieldReturnsHttp400WithoutCallingService() throws Exception
    {
        mockMvc.perform(post("/planManagement/componentPlan/export/current-view")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "unexpectedField": "x",
                      "view": {
                        "tableName": "plan-component-plan",
                        "columns": [{"columnKey": "planMonth", "width": 150}]
                      }
                    }
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.msg").value(org.hamcrest.Matchers.containsString("unexpectedField")));

        verify(service, never()).exportCurrentView(any(HttpServletResponse.class),
            any(SfComponentPlanCurrentViewExportRequest.class));
    }

    @Test
    void nullJsonRequestReturnsHttp400() throws Exception
    {
        mockMvc.perform(post("/planManagement/componentPlan/export/current-view")
                .contentType(MediaType.APPLICATION_JSON)
                .content("null"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("导出参数不能为空"));
    }

    @Test
    void serviceFailureReturnsHttp500WithExplicitMessage() throws Exception
    {
        doThrow(new ServiceException("当前视图导出文件生成失败"))
            .when(service).exportCurrentView(any(HttpServletResponse.class),
                any(SfComponentPlanCurrentViewExportRequest.class));

        mockMvc.perform(post("/planManagement/componentPlan/export/current-view")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "view": {
                        "tableName": "plan-component-plan",
                        "columns": [{"columnKey": "planMonth", "width": 150}]
                      }
                    }
                    """))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("当前视图导出文件生成失败"));
    }
}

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
import com.liangyu.system.domain.vo.SfDispatchPlanCurrentViewExportRequest;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfDispatchPlanService;

/**
 * 生产调度当前视图导出 HTTP 契约测试。
 *
 * 功能职责：验证新接口复用原权限语义，并对未声明 JSON 字段返回真实 HTTP 400。
 * 输入：当前视图 JSON 请求。
 * 输出：Excel 响应或结构化参数错误。
 * 约束：不启动完整应用，不验证 Service 内部 Excel 生成。
 */
class SfDispatchPlanControllerCurrentViewExportTest
{
    private ISfDispatchPlanService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp()
    {
        service = mock(ISfDispatchPlanService.class);
        SfDispatchPlanController controller = new SfDispatchPlanController();
        ReflectionTestUtils.setField(controller, "dispatchPlanService", service);
        ReflectionTestUtils.setField(controller, "dictDataService", mock(ISfDictDataService.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void unknownJsonFieldReturnsHttp400WithoutCallingService() throws Exception
    {
        mockMvc.perform(post("/planManagement/productionSchedule/export/current-view")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "unexpectedField": "x",
                      "view": {
                        "tableName": "plan-production-schedule",
                        "columns": [{"columnKey": "planCycle", "width": 140}]
                      }
                    }
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.msg").value(org.hamcrest.Matchers.containsString("unexpectedField")));

        verify(service, never()).exportCurrentView(any(HttpServletResponse.class),
            any(SfDispatchPlanCurrentViewExportRequest.class));
    }

    @Test
    void nullJsonRequestReturnsHttp400() throws Exception
    {
        mockMvc.perform(post("/planManagement/productionSchedule/export/current-view")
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
                any(SfDispatchPlanCurrentViewExportRequest.class));

        mockMvc.perform(post("/planManagement/productionSchedule/export/current-view")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "view": {
                        "tableName": "plan-production-schedule",
                        "columns": [{"columnKey": "planCycle", "width": 140}]
                      }
                    }
                    """))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("当前视图导出文件生成失败"));
    }
}

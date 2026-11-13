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
import com.liangyu.system.domain.vo.SfInternalWitnessPlanCurrentViewExportRequest;
import com.liangyu.system.service.ISfInternalWitnessPlanService;

/**
 * 厂内见证计划当前视图导出HTTP契约测试。
 *
 * 功能职责：验证严格JSON参数错误在写入文件前返回明确HTTP 400。
 * 输入：包含未知字段的当前视图JSON请求。
 * 输出：统一AjaxResult错误，不调用导出Service。
 * 约束：复用原导出权限，不测试或变更原/export接口。
 */
class SfInternalWitnessPlanControllerCurrentViewExportTest
{
    @Test
    void listMetadataInitializationDoesNotCallBusinessService()
    {
        SfInternalWitnessPlanController controller = new SfInternalWitnessPlanController();
        ISfInternalWitnessPlanService isolated = mock(ISfInternalWitnessPlanService.class);
        ReflectionTestUtils.setField(controller, "internalWitnessPlanService", isolated);
        ReflectionTestUtils.setField(controller, "listObjectMapper", tools.jackson.databind.json.JsonMapper.builder().build());
        controller.initializeListMetadata();
        org.mockito.Mockito.verifyNoInteractions(isolated);
    }

    private ISfInternalWitnessPlanService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp()
    {
        service = mock(ISfInternalWitnessPlanService.class);
        SfInternalWitnessPlanController controller = new SfInternalWitnessPlanController();
        ReflectionTestUtils.setField(controller, "internalWitnessPlanService", service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void unknownJsonFieldReturnsHttp400WithoutCallingService() throws Exception
    {
        mockMvc.perform(post("/planManagement/internalWitnessPlan/export/current-view")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "unexpectedField": "x",
                      "view": {
                        "tableName": "plan-internal-witness-plan",
                        "columns": [{"columnKey": "jobNo", "width": 150}]
                      }
                    }
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.msg").value(org.hamcrest.Matchers.containsString("unexpectedField")));

        verify(service, never()).exportCurrentView(any(HttpServletResponse.class),
            any(SfInternalWitnessPlanCurrentViewExportRequest.class));
    }

    @Test
    void nullJsonRequestReturnsHttp400() throws Exception
    {
        mockMvc.perform(post("/planManagement/internalWitnessPlan/export/current-view")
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
                any(SfInternalWitnessPlanCurrentViewExportRequest.class));

        mockMvc.perform(post("/planManagement/internalWitnessPlan/export/current-view")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "view": {
                        "tableName": "plan-internal-witness-plan",
                        "columns": [{"columnKey": "jobNo", "width": 150}]
                      }
                    }
                    """))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("当前视图导出文件生成失败"));
    }
}

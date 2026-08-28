package com.liangyu.web.controller.basic;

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
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.vo.SfWitnessPointTemplateCurrentViewExportRequest;
import com.liangyu.system.service.ISfWitnessPointTemplateService;

/**
 * 见证点模板原导出路径当前视图 HTTP 契约测试。
 *
 * 功能职责：验证严格 JSON 参数错误在写入文件前返回明确 HTTP 错误。
 * 输入：未知字段、空请求或 Service 异常。
 * 输出：统一 AjaxResult 错误；非法请求不调用导出 Service。
 * 约束：继续复用 basicSettings:witnessTemplate:export，不修改导入与导入模板接口。
 */
class SfWitnessPointTemplateControllerCurrentViewExportTest
{
    private ISfWitnessPointTemplateService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp()
    {
        service = mock(ISfWitnessPointTemplateService.class);
        SfWitnessPointTemplateController controller = new SfWitnessPointTemplateController();
        ReflectionTestUtils.setField(controller, "templateService", service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void unknownJsonFieldReturnsHttp400WithoutCallingService() throws Exception
    {
        mockMvc.perform(post("/basicSettings/witnessTemplate/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "unexpectedField": "x",
                      "view": {
                        "tableName": "basic-witness-template",
                        "columns": [{"columnKey": "productType", "width": 130, "header": "产品"}]
                      }
                    }
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.msg").value(org.hamcrest.Matchers.containsString("unexpectedField")))
            .andExpect(jsonPath("$.msg").value(org.hamcrest.Matchers.containsString("view.columns[0].header")));

        verify(service, never()).exportCurrentView(any(SfWitnessPointTemplate.class), any(HttpServletResponse.class),
            any(SfWitnessPointTemplateCurrentViewExportRequest.class));
    }

    @Test
    void nullJsonRequestReturnsHttp400() throws Exception
    {
        mockMvc.perform(post("/basicSettings/witnessTemplate/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("null"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("导出参数不能为空"));
    }

    @Test
    void serviceFailureReturnsHttp500WithExplicitMessage() throws Exception
    {
        doThrow(new ServiceException("当前视图导出文件生成失败"))
            .when(service).exportCurrentView(any(SfWitnessPointTemplate.class), any(HttpServletResponse.class),
                any(SfWitnessPointTemplateCurrentViewExportRequest.class));

        mockMvc.perform(post("/basicSettings/witnessTemplate/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "view": {
                        "tableName": "basic-witness-template",
                        "columns": [{"columnKey": "productType", "width": 130}]
                      }
                    }
                    """))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("当前视图导出文件生成失败"));
    }
}

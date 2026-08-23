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
import com.liangyu.system.domain.vo.SfSupervisionAgreementCurrentViewExportRequest;
import com.liangyu.system.service.ISfSupervisionAgreementService;

/**
 * 监造协议台账当前视图导出HTTP契约测试。
 *
 * 功能职责：验证严格JSON参数错误在写入文件前返回明确HTTP错误。
 * 输入：包含未知字段、空请求或Service异常的当前视图JSON请求。
 * 输出：统一AjaxResult错误，非法请求不调用导出Service。
 * 约束：复用原导出权限，不测试或变更导入接口。
 */
class SfSupervisionAgreementControllerCurrentViewExportTest
{
    private ISfSupervisionAgreementService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp()
    {
        service = mock(ISfSupervisionAgreementService.class);
        SfSupervisionAgreementController controller = new SfSupervisionAgreementController();
        ReflectionTestUtils.setField(controller, "agreementService", service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void unknownJsonFieldReturnsHttp400WithoutCallingService() throws Exception
    {
        mockMvc.perform(post("/basicSettings/supervisionAgreement/export/current-view")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "unexpectedField": "x",
                      "view": {
                        "tableName": "basic-supervision-agreement",
                        "columns": [{"columnKey": "projectName", "width": 180}]
                      }
                    }
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.msg").value(org.hamcrest.Matchers.containsString("unexpectedField")));

        verify(service, never()).exportCurrentView(any(HttpServletResponse.class),
            any(SfSupervisionAgreementCurrentViewExportRequest.class));
    }

    @Test
    void nullJsonRequestReturnsHttp400() throws Exception
    {
        mockMvc.perform(post("/basicSettings/supervisionAgreement/export/current-view")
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
                any(SfSupervisionAgreementCurrentViewExportRequest.class));

        mockMvc.perform(post("/basicSettings/supervisionAgreement/export/current-view")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "view": {
                        "tableName": "basic-supervision-agreement",
                        "columns": [{"columnKey": "projectName", "width": 180}]
                      }
                    }
                    """))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("当前视图导出文件生成失败"));
    }
}

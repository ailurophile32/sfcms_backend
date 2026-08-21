package com.liangyu.web.controller.system;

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
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.vo.SfDictTypeCurrentViewExportRequest;
import com.liangyu.system.service.ISfDictTypeService;

/**
 * 业务数据字典类型原导出路径当前视图 HTTP 契约测试。
 *
 * 功能职责：验证严格 JSON 参数错误在写入文件前返回明确 HTTP 错误。
 * 输入：未知字段、空请求或 Service 异常。
 * 输出：统一 AjaxResult 错误；非法请求不调用导出 Service。
 * 约束：继续复用 system:businessDict:export，不测试或扩展字典项明细接口。
 */
class SfDictTypeControllerCurrentViewExportTest
{
    private ISfDictTypeService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp()
    {
        service = mock(ISfDictTypeService.class);
        SfDictTypeController controller = new SfDictTypeController();
        ReflectionTestUtils.setField(controller, "dictTypeService", service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void unknownJsonFieldReturnsHttp400WithoutCallingService() throws Exception
    {
        mockMvc.perform(post("/system/business-dict/type/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "unexpectedField": "x",
                      "view": {
                        "tableName": "system-business-dict",
                        "columns": [{"columnKey": "dictName", "width": 180, "header": "名称"}]
                      }
                    }
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value(400))
            .andExpect(jsonPath("$.msg").value(org.hamcrest.Matchers.containsString("unexpectedField")))
            .andExpect(jsonPath("$.msg").value(org.hamcrest.Matchers.containsString("view.columns[0].header")));

        verify(service, never()).exportCurrentView(any(SfDictType.class), any(HttpServletResponse.class),
            any(SfDictTypeCurrentViewExportRequest.class));
    }

    @Test
    void nullJsonRequestReturnsHttp400() throws Exception
    {
        mockMvc.perform(post("/system/business-dict/type/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("null"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("导出参数不能为空"));
    }

    @Test
    void serviceFailureReturnsHttp500WithExplicitMessage() throws Exception
    {
        doThrow(new ServiceException("当前视图导出文件生成失败"))
            .when(service).exportCurrentView(any(SfDictType.class), any(HttpServletResponse.class),
                any(SfDictTypeCurrentViewExportRequest.class));

        mockMvc.perform(post("/system/business-dict/type/export")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "scope": "ALL",
                      "view": {
                        "tableName": "system-business-dict",
                        "columns": [{"columnKey": "dictName", "width": 180}]
                      }
                    }
                    """))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.code").value(500))
            .andExpect(jsonPath("$.msg").value("当前视图导出文件生成失败"));
    }
}
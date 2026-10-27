package com.liangyu.web.controller.system;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.time.LocalDateTime;
import java.io.ByteArrayInputStream;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.liangyu.system.domain.SysAuthAudit;
import com.liangyu.system.mapper.SysAuthAuditMapper;
import com.liangyu.system.service.SysAuthAuditService;
import com.liangyu.system.service.impl.CurrentViewExportColumnTitleResolver;

/** 通过真实管理 HTTP 入口验证日期、只读详情和所选 Excel 契约，数据库以边界替身提供确定数据。 */
class SysAuthAuditControllerTest
{
    @org.springframework.context.annotation.Configuration
    @org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
    static class PermissionConfig {}

    @Test
    void permissionChecksRequireListAndIndependentExportGrant()
    {
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            var permissions = mock(com.liangyu.framework.web.service.PermissionService.class);
            var service = mock(SysAuthAuditService.class);
            context.register(PermissionConfig.class);
            context.registerBean("ss",com.liangyu.framework.web.service.PermissionService.class,() -> permissions);
            context.registerBean(SysAuthAuditService.class,() -> service);
            context.registerBean(SysAuthAuditController.class);
            context.refresh();
            var secured = context.getBean(SysAuthAuditController.class);
            var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("auditor","",List.of());
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(authentication);
            try {
                assertThrows(org.springframework.security.access.AccessDeniedException.class,secured::options);
                when(permissions.hasPermi("system:authAudit:list")).thenReturn(true);
                assertDoesNotThrow(secured::options);
                assertThrows(org.springframework.security.access.AccessDeniedException.class,() -> secured.export(null,null));
                when(permissions.hasPermi("system:authAudit:export")).thenReturn(true);
                assertDoesNotThrow(() -> secured.export(null,null));
                verify(service).export(null,null);
                when(permissions.hasPermi("system:authAudit:list")).thenReturn(false);
                assertThrows(org.springframework.security.access.AccessDeniedException.class,() -> secured.export(null,null));
            } finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
        }
    }

    private SysAuthAuditMapper mapper;
    private MockMvc mvc;

    @BeforeEach
    void setup()
    {
        mapper = mock(SysAuthAuditMapper.class);
        CurrentViewExportColumnTitleResolver titles = mock(CurrentViewExportColumnTitleResolver.class);
        when(titles.resolve(any(), any())).thenAnswer(i -> i.getArgument(1));
        mvc = MockMvcBuilders.standaloneSetup(
            new SysAuthAuditController(new SysAuthAuditService(mapper, titles))).build();
    }

    @Test
    void missingDetailAndInvalidRangeAreExplicit() throws Exception
    {
        mvc.perform(get("/system/auth-audit/77")).andExpect(jsonPath("$.code").value(404));
        mvc.perform(get("/system/auth-audit/list").param("beginDate", "2026-09-09").param("endDate", "2026-09-08"))
            .andExpect(status().isBadRequest());
        verify(mapper, never()).selectList(any());
        mvc.perform(get("/system/auth-audit/list").param("pageSize","1001")).andExpect(status().isBadRequest());
        verify(mapper, never()).selectList(any());
    }

    @Test
    void dateBoundariesAndInternalSortAreRebuilt() throws Exception
    {
        when(mapper.selectList(any())).thenReturn(List.of());
        mvc.perform(get("/system/auth-audit/list").param("beginDate","2026-09-08").param("endDate","2026-09-08")
            .param("filter"," secret ").param("status","0").param("orderClause","malicious"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        var query = org.mockito.ArgumentCaptor.forClass(com.liangyu.system.domain.vo.AuthAuditQuery.class);
        verify(mapper).selectList(query.capture());
        assertEquals(LocalDateTime.of(2026,9,8,0,0),query.getValue().getBeginInclusive());
        assertEquals(LocalDateTime.of(2026,9,9,0,0),query.getValue().getEndExclusive());
        assertEquals("occurred_at DESC NULLS LAST, audit_id DESC NULLS LAST",query.getValue().getOrderClause());
        assertEquals("secret",query.getValue().getFilter());
        assertEquals(0,query.getValue().getStatus());
    }

    @Test
    void visibleAccountAndFailureReasonColumnsAreSortable() throws Exception
    {
        // 页面全部列都开放表头排序，用户账号与失败原因必须映射到固定列而不是返回 400。
        when(mapper.selectList(any())).thenReturn(List.of());
        mvc.perform(get("/system/auth-audit/list").param("orderByColumn","userName").param("isAsc","ascending"))
            .andExpect(status().isOk());
        mvc.perform(get("/system/auth-audit/list").param("orderByColumn","failureReason").param("isAsc","descending"))
            .andExpect(status().isOk());
        var query = org.mockito.ArgumentCaptor.forClass(com.liangyu.system.domain.vo.AuthAuditQuery.class);
        verify(mapper, org.mockito.Mockito.times(2)).selectList(query.capture());
        assertEquals("user_name ASC NULLS FIRST, audit_id DESC NULLS LAST",query.getAllValues().get(0).getOrderClause());
        assertEquals("failure_reason DESC NULLS LAST, audit_id DESC NULLS LAST",query.getAllValues().get(1).getOrderClause());
    }

    @Test
    void exportsOnlyRequestedColumnsWithLabels() throws Exception
    {
        SysAuthAudit row = new SysAuthAudit();
        row.setAuditId(7L);
        row.setNickName("测试人员");
        row.setEventType(1);
        row.setOccurredAt(LocalDateTime.of(2026, 9, 8, 10, 30));
        when(mapper.selectExportList(any())).thenReturn(List.of(row));
        byte[] content = mvc.perform(post("/system/auth-audit/export").contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"auditIds":[7],"view":{"tableName":"system-auth-audit",
                "columns":[{"columnKey":"eventType","width":120},{"columnKey":"nickName","width":160}]}}
                """)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(content)))
        {
            var sheet = book.getSheetAt(0);
            assertEquals(2, sheet.getRow(0).getLastCellNum());
            assertEquals("事件类型", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("退出", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("测试人员", sheet.getRow(1).getCell(1).getStringCellValue());
        }
    }

    @Test
    void allExportUsesFullFilteredQueryWithoutIdsOrPagination() throws Exception
    {
        when(mapper.selectExportList(any())).thenAnswer(invocation -> {
            assertNull(com.github.pagehelper.PageHelper.getLocalPage());
            var row = new SysAuthAudit();
            row.setAuditId(1L);
            row.setStatus(0);
            return List.of(row);
        });
        byte[] content = mvc.perform(post("/system/auth-audit/export").contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"scope":"ALL","filter":"Chrome","operator":"tom","status":0,"eventType":1,"loginMethod":0,
                "beginDate":"2026-09-08","endDate":"2026-09-08","orderByColumn":"occurredAt","isAsc":"ascending",
                "view":{"tableName":"system-auth-audit","columns":[{"columnKey":"status"}]}}
                """)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        var captured = org.mockito.ArgumentCaptor.forClass(com.liangyu.system.domain.vo.AuthAuditQuery.class);
        verify(mapper).selectExportList(captured.capture());
        var query = captured.getValue();
        assertNull(query.getAuditIds());
        assertEquals("Chrome",query.getFilter());
        assertEquals("tom",query.getOperator());
        assertEquals(0,query.getStatus());
        assertEquals(1,query.getEventType());
        assertEquals(0,query.getLoginMethod());
        assertEquals(LocalDateTime.of(2026,9,9,0,0),query.getEndExclusive());
        assertEquals("occurred_at ASC NULLS FIRST, audit_id DESC NULLS LAST",query.getOrderClause());
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(content))) {
            assertEquals("状态",book.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
            assertEquals(1,book.getSheetAt(0).getLastRowNum());
            assertEquals("成功",book.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
        }
    }

    @Test
    void emptyAllExportReturnsMessageInsteadOfWorkbook() throws Exception
    {
        when(mapper.selectExportList(any())).thenReturn(List.of());
        mvc.perform(post("/system/auth-audit/export").contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"scope":"ALL","view":{"tableName":"system-auth-audit","columns":[{"columnKey":"status"}]}}
                """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.msg").value("当前筛选条件下没有可导出的日志"))
            .andExpect(header().doesNotExist("Content-Disposition"));
    }

    @Test
    void unknownFieldsAndMissingSelectedRowsRejectWholeExport() throws Exception
    {
        mvc.perform(post("/system/auth-audit/export").contentType(MediaType.APPLICATION_JSON)
            .content("{\"auditIds\":[7],\"scope\":\"ALL\"}")).andExpect(status().isBadRequest());
        when(mapper.selectExportList(any())).thenReturn(List.of());
        mvc.perform(post("/system/auth-audit/export").contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"auditIds":[7],"view":{"tableName":"system-auth-audit","columns":[{"columnKey":"nickName"}]}}
                """)).andExpect(status().isBadRequest());
    }
}

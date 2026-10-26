package com.liangyu.web.controller.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.enums.SfWitnessProductClass;
import com.liangyu.system.service.SfStatisticsBoardService;
import com.liangyu.system.service.SfWitnessStatisticsService;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 用真实方法安全代理验证越权阻断，并验证HTTP参数及无通知权限时的字段裁剪。 */
class SfWitnessStatisticsControllerTest
{
    private AnnotationConfigApplicationContext context;
    private SfWitnessStatisticsService service;
    private SfStatisticsBoardService board;
    private PermissionService permissions;
    private SfWitnessStatisticsController controller;
    private MockMvc mvc;

    @Configuration
    @EnableMethodSecurity
    static class Config
    {
        @Bean(name = "ss") PermissionService permissions() { return mock(PermissionService.class); }
        @Bean SfWitnessStatisticsService service() { return mock(SfWitnessStatisticsService.class); }
        @Bean SfStatisticsBoardService board() { return mock(SfStatisticsBoardService.class); }
        @Bean SfWitnessStatisticsController controller(SfWitnessStatisticsService service,
                SfStatisticsBoardService board, PermissionService permissions)
        { return new SfWitnessStatisticsController(service, board, permissions); }
    }

    @BeforeEach
    void setUp()
    {
        context = new AnnotationConfigApplicationContext(Config.class);
        service = context.getBean(SfWitnessStatisticsService.class);
        board = context.getBean(SfStatisticsBoardService.class);
        permissions = context.getBean(PermissionService.class);
        controller = context.getBean(SfWitnessStatisticsController.class);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(loginUser(), "unused", List.of()));
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    /** 控制器从登录用户取用户名/ID 做联系单可见性与月报署名。 */
    private static LoginUser loginUser()
    {
        var user = new SysUser();
        user.setUserId(7L);
        user.setUserName("tester");
        return new LoginUser(7L, null, user, Set.of());
    }

    @AfterEach
    void close() { SecurityContextHolder.clearContext(); context.close(); }

    @Test
    void summaryAndDetailsRequireTheirOwnPermissions()
    {
        assertThrows(AccessDeniedException.class, () -> controller.summary(2026, 9));
        assertThrows(AccessDeniedException.class, () -> controller.stock());
        assertThrows(AccessDeniedException.class, () -> controller.board(2026, 9, null));
        when(permissions.hasPermi("statistics:list")).thenReturn(true);
        assertThrows(AccessDeniedException.class, () -> controller.details(2026, 9, null, null, false, 1, 20, null, null));
        assertThrows(AccessDeniedException.class, () -> controller.supplierDetails(2026, 9, null, null, false, 1, 20, null, null));
        when(permissions.hasPermi("planManagement:internalWitnessPlan:query")).thenReturn(true);
        assertThrows(AccessDeniedException.class, () -> controller.supplierDetails(2026, 9, null, null, false, 1, 20, null, null));
        when(permissions.hasPermi("planManagement:internalWitnessPlan:query")).thenReturn(false);
        when(permissions.hasPermi("planManagement:supplierWitnessPlan:query")).thenReturn(true);
        assertThrows(AccessDeniedException.class, () -> controller.details(2026, 9, null, null, false, 1, 20, null, null));
        assertThrows(AccessDeniedException.class, () -> controller.boardUnitDetails(2026, 9, null, null, null, 1, 20));
        verifyNoInteractions(service, board);
    }

    @Test
    void stockHttpReturnsAggregatesOnlyForStatisticsPermission() throws Exception
    {
        when(permissions.hasPermi("statistics:list")).thenReturn(true);
        var plan = new SfWitnessStatisticsService.PlanStock(1, 0,
                List.of(new SfWitnessStatisticsService.ResultCount(null, "未登记结果", 1)));
        when(service.stock()).thenReturn(new SfWitnessStatisticsService.Stock(plan, plan, "2026-09-29T00:00:00Z"));
        mvc.perform(get("/statistics/witness/stock"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.internal.total").value(1))
                .andExpect(jsonPath("$.data.internal.registeredCount").value(0))
                .andExpect(jsonPath("$.data.internal.results[0].label").value("未登记结果"))
                .andExpect(jsonPath("$.data.supplier.total").value(1));
    }

    @Test
    void supplierHttpRequiresSupplierPermissionAndRedactsNoticeIds() throws Exception
    {
        when(permissions.hasPermi("statistics:list")).thenReturn(true);
        when(permissions.hasPermi("planManagement:supplierWitnessPlan:query")).thenReturn(true);
        var row = new SfWitnessStatisticsService.Detail(12L, "SUPPLIER", "项目", "部件", "见证点", 2, "非一次通过",
                1, "核电", "阀门", LocalDate.of(2026, 9, 29), null,
                List.of(new SfWitnessStatisticsService.Notice(23L, "NOTICE", null, null)));
        var subject = SfWitnessStatisticsService.Subject.SUPPLIER;
        when(service.details(subject, new SfWitnessStatisticsService.Filter(2026, 9, subject, SfWitnessProductClass.NUCLEAR),
                "阀门", false, 1, 20, null, null)).thenReturn(new SfWitnessStatisticsService.Details(List.of(row), 1));
        mvc.perform(get("/statistics/supplier-witness/details").param("year", "2026").param("month", "9")
                        .param("productClass", "1").param("productType", "阀门"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.rows[0].jobNo").value("SUPPLIER"))
                .andExpect(jsonPath("$.rows[0].productClassLabel").value("核电"))
                .andExpect(jsonPath("$.rows[0].notices").isEmpty());
    }

    @Test
    void httpDetailsDoNotExposeNoticeIdentifiersWithoutNoticePermission() throws Exception
    {
        when(permissions.hasPermi("statistics:list")).thenReturn(true);
        when(permissions.hasPermi("planManagement:internalWitnessPlan:query")).thenReturn(true);
        var row = new SfWitnessStatisticsService.Detail(12L, "JOB", "项目", "部件", "见证点", 1, "一次通过",
                0, "常规", "汽轮机", LocalDate.of(2026, 9, 29), null,
                List.of(new SfWitnessStatisticsService.Notice(23L, "NOTICE-23", LocalDate.of(2026, 9, 29), null)));
        var subject = SfWitnessStatisticsService.Subject.INTERNAL;
        when(service.details(subject, new SfWitnessStatisticsService.Filter(2026, 9, subject, null), null, false, 1, 20,
                null, null))
                .thenReturn(new SfWitnessStatisticsService.Details(List.of(row), 1));
        mvc.perform(get("/statistics/internal-witness/details").param("year", "2026").param("month", "9"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.total").value(1)).andExpect(jsonPath("$.rows[0].planId").value(12))
                .andExpect(jsonPath("$.rows[0].executionDate").value("2026-09-29"))
                .andExpect(jsonPath("$.rows[0].notices").isEmpty());
        when(permissions.hasPermi("planManagement:witnessNotice:query")).thenReturn(true);
        mvc.perform(get("/statistics/internal-witness/details").param("year", "2026").param("month", "9"))
                .andExpect(jsonPath("$.rows[0].notices[0].noticeId").value(23));
    }

    @Test
    void boardPassesSourcePermissionsAndUserForContactVisibility()
    {
        when(permissions.hasPermi("statistics:list")).thenReturn(true);
        when(permissions.hasPermi("planManagement:rca:list")).thenReturn(true);
        var access = new SfStatisticsBoardService.Access(false, false, false, true, false);
        controller.board(2026, 9, 1);
        verify(board).board(2026, 9, 1, access, "tester", 7L);
    }

    @Test
    void boardWitnessDetailsNeedOneSourcePermissionAndPassAccess() throws Exception
    {
        when(permissions.hasPermi("statistics:list")).thenReturn(true);
        assertThrows(AccessDeniedException.class, () -> controller.boardWitnessDetails(2026, 9, false, null, null,
                null, false, null, 1, 20, null, null));
        when(permissions.hasAnyPermi("planManagement:internalWitnessPlan:query,planManagement:supplierWitnessPlan:query"))
                .thenReturn(true);
        when(permissions.hasPermi("planManagement:internalWitnessPlan:query")).thenReturn(true);
        when(board.witnessDetails(any(), any())).thenReturn(new SfStatisticsBoardService.Page<>(List.of(), 0));
        mvc.perform(get("/statistics/board/witness-details").param("year", "2026").param("month", "9")
                        .param("result", "nonFirst").param("cumulative", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        verify(board).witnessDetails(new SfStatisticsBoardService.WitnessQuery(2026, 9, true, null, "nonFirst", null,
                false, null, 1, 20, null, null), new SfStatisticsBoardService.Access(true, false, false, false, false));
    }
}

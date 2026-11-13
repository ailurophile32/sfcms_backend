package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Arrays;
import java.util.Date;
import java.util.Map;
import java.util.LinkedHashMap;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter.Column;
import com.liangyu.system.registry.TableConfigurationRegistry;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfInternalWitnessPlanCurrentViewExportRequest;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysTableColumnPreferenceService;

/**
 * 厂内见证计划当前视图导出测试。
 *
 * 功能职责：验证持久化容量排序，以及审计列按昵称、标准时间进入动态 Excel。
 * 输入：容量、审计信息和全部/所选范围的当前视图请求。
 * 输出：按视图列顺序生成的工作簿或非法列校验错误。
 * 约束：不改变固定完整导出的既有列契约。
 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfInternalWitnessPlanCurrentViewExportServiceTest
{
    private SfInternalWitnessPlanServiceImpl service;

    private SfInternalWitnessPlanMapper mapper;

    private SysUserMapper users;

    @BeforeEach
    void setUp()
    {
        service = new SfInternalWitnessPlanServiceImpl();
        mapper = mock(SfInternalWitnessPlanMapper.class);
        ISfDictDataService dictDataService = mock(ISfDictDataService.class);
        SfWitnessNoticeMapper witnessNoticeMapper = mock(SfWitnessNoticeMapper.class);
        when(dictDataService.selectDictDataByDictType(anyString())).thenReturn(List.of());
        when(witnessNoticeMapper.selectInternalPlanNoticeSummaries(any())).thenReturn(List.of());
        ReflectionTestUtils.setField(service, "internalWitnessPlanMapper", mapper);
        ReflectionTestUtils.setField(service, "dictDataService", dictDataService);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", witnessNoticeMapper);
        users = mock(SysUserMapper.class);
        ReflectionTestUtils.setField(service, "sysUserMapper", users);
        ReflectionTestUtils.setField(service, "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(ISysTableColumnPreferenceService.class)));
    }

    @Test
    void exportsPersistedCapacityAndUnclassifiedValue() throws Exception
    {
        SfInternalWitnessPlan standard = plan(1L, "B1000W30C164", 1000);
        SfInternalWitnessPlan custom = plan(2L, "SPECIAL-2026-001", null);
        when(mapper.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class)))
            .thenReturn(List.of(standard, custom));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request());

        assertEquals(1000, standard.getCapacityMw());
        assertNull(custom.getCapacityMw());
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("容量值", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("1000MW", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("未分类", sheet.getRow(2).getCell(0).getStringCellValue());
        }
    }

    @Test
    void currentViewExportsOriginalNuclearRevisionAndDashForOtherSources() throws Exception
    {
        var nuclear = plan(1L, "J-001", null); nuclear.setSourceType(0); nuclear.setSourcePlanId(7L);
        var manual = plan(2L, "J-002", null); manual.setSourceType(2);
        var missing = plan(3L, "J-003", null); missing.setSourceType(0); missing.setSourcePlanId(8L);
        var source = new SfInternalWitnessPlan(); source.setSourcePlanId(7L); source.setNuclearPlanRevision("A");
        when(mapper.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class))).thenReturn(List.of(nuclear, manual, missing));
        when(mapper.selectNuclearPlanRevisions(List.of(7L, 8L))).thenReturn(List.of(source));
        for (CurrentViewExportScope scope : CurrentViewExportScope.values())
        {
            var request = request(); request.setScope(scope); request.setPlanIds(List.of(1L, 2L, 3L));
            request.getView().setColumns(columns("nuclearPlanRevision"));
            var response = new MockHttpServletResponse();
            service.exportCurrentView(response, request);
            try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
            {
                var sheet = workbook.getSheetAt(0);
                assertEquals("核电质量计划版本", sheet.getRow(0).getCell(0).getStringCellValue());
                assertEquals("A", sheet.getRow(1).getCell(0).getStringCellValue());
                assertEquals("-", sheet.getRow(2).getCell(0).getStringCellValue());
                assertEquals("-", sheet.getRow(3).getCell(0).getStringCellValue());
            }
        }
        verify(mapper, times(2)).selectNuclearPlanRevisions(List.of(7L, 8L));
    }

    @Test
    void sortsCurrentViewByPersistedCapacity() throws Exception
    {
        when(mapper.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class))).thenReturn(List.of(
            plan(1L, "B1000W30C164", 1000),
            plan(2L, "BN050A30J001", 50),
            plan(3L, "SPECIAL-2026-001", null)));
        SfInternalWitnessPlanCurrentViewExportRequest request = request();
        request.setOrderByColumn("capacityMw");
        request.setIsAsc("ascending");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("50MW", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("1000MW", sheet.getRow(2).getCell(0).getStringCellValue());
            assertEquals("未分类", sheet.getRow(3).getCell(0).getStringCellValue());
        }
    }

    /** 列设置中的审计列必须同时支持全部和所选导出，并输出昵称和标准时间。 */
    @Test
    void exportsAuditColumnsForAllAndSelectedScopes() throws Exception
    {
        SfInternalWitnessPlan plan = plan(1L, "ABTEST20261024B", 1000);
        plan.setCreateBy("creator");
        plan.setCreateUserId(11L);
        plan.setUpdateBy("updater");
        Date timestamp = DateUtils.parseDate("2026-10-30 09:08:07");
        plan.setCreateTime(timestamp);
        plan.setUpdateTime(timestamp);
        SysUser creator = new SysUser();
        creator.setUserName("creator");
        creator.setNickName("创建人员");
        SysUser updater = new SysUser();
        updater.setUserName("updater");
        updater.setNickName("更新人员");
        when(users.selectUserById(11L)).thenReturn(creator);
        when(users.selectUserByUserName("updater")).thenReturn(updater);
        when(mapper.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class)))
            .thenReturn(List.of(plan));

        for (CurrentViewExportScope scope : CurrentViewExportScope.values())
        {
            SfInternalWitnessPlanCurrentViewExportRequest request = request();
            request.setScope(scope);
            request.setPlanIds(List.of(1L));
            request.getView().setColumns(columns("updateBy", "createTime", "createBy", "updateTime"));
            MockHttpServletResponse response = new MockHttpServletResponse();

            service.exportCurrentView(response, request);

            try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
            {
                var sheet = workbook.getSheetAt(0);
                String[] titles = { "更新人", "创建时间", "创建人", "更新时间" };
                String[] values = { "更新人员", "2026-10-30 09:08:07", "创建人员", "2026-10-30 09:08:07" };
                for (int i = 0; i < titles.length; i++)
                {
                    assertEquals(titles[i], sheet.getRow(0).getCell(i).getStringCellValue());
                    assertEquals(values[i], sheet.getRow(1).getCell(i).getStringCellValue());
                }
            }
        }
        assertEquals("creator", plan.getCreateBy());
        assertEquals("updater", plan.getUpdateBy());
    }

    @Test
    void auditColumnsKeepMissingDatesBlankAndCacheAccountFallback() throws Exception
    {
        SfInternalWitnessPlan first = plan(1L, "A", null);
        SfInternalWitnessPlan second = plan(2L, "B", null);
        first.setCreateBy("legacy-account");
        second.setCreateBy("legacy-account");
        when(mapper.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class)))
            .thenReturn(List.of(first, second));
        SfInternalWitnessPlanCurrentViewExportRequest request = request();
        request.getView().setColumns(columns("createBy", "createTime", "updateBy", "updateTime"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("legacy-account", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("legacy-account", sheet.getRow(2).getCell(0).getStringCellValue());
            for (int i = 1; i < 4; i++)
            {
                assertEquals("", sheet.getRow(1).getCell(i).getStringCellValue());
            }
        }
        verify(users, times(1)).selectUserByUserName("legacy-account");
    }

    @Test
    void stillRejectsUnregisteredColumns()
    {
        SfInternalWitnessPlanCurrentViewExportRequest request = request();
        request.getView().setColumns(columns("createBy", "attachmentJson"));
        ServiceException error = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new MockHttpServletResponse(), request));
        assertEquals("当前视图包含未注册或不可导出的列：attachmentJson", error.getMessage());
    }

    /** 公共补齐不得扩展菜单白名单，也不得覆盖已有日期取值规则。 */
    @Test
    void auditRegistrationRespectsMenuWhitelistAndExistingColumns()
    {
        for (String table : List.of("plan-internal-witness-plan", "plan-supplier-witness-plan",
                "basic-supervision-agreement", "basic-witness-template", "plan-component-plan",
                "plan-production-schedule", "plan-cnnc-quality-plan-change", "plan-rca",
                "plan-quality-monitor-release", "knowledge-base-document-archive",
                "work-contact-internal-contact", "system-dict-data"))
        {
            Map<String, Column<BaseEntity>> registry = new LinkedHashMap<>();
            Column<BaseEntity> existing = new Column<>("createTime", "导入时间", 180, row -> "既有日期规则");
            registry.put("createTime", existing);

            CurrentViewAuditColumns.register(table, registry, users);

            assertSame(existing, registry.get("createTime"));
            for (String key : List.of("createBy", "updateBy", "updateTime"))
            {
                assertEquals(TableConfigurationRegistry.isRegisteredColumn(table, key), registry.containsKey(key),
                    table + ":" + key);
            }
        }
    }

    @Test
    void sharedSelectedExportSupportsRegisteredAuditColumns()
    {
        SelectedCurrentViewExportSupport support = new SelectedCurrentViewExportSupport(
            new CurrentViewExportColumnTitleResolver(mock(ISysTableColumnPreferenceService.class)));
        ReflectionTestUtils.setField(support, "auditUserMapper", users);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("plan-rca");
        view.setColumns(columns("createBy", "updateBy"));

        List<Column<BaseEntity>> resolved = support.columns(view, "plan-rca", List.of());

        assertEquals(2, resolved.size());
        assertNotNull(resolved.get(0).valueExtractor());
        view.setColumns(columns("createUserId"));
        assertThrows(ServiceException.class, () -> support.columns(view, "plan-rca", List.of()));
    }

    private List<ExportViewColumn> columns(String... keys)
    {
        return Arrays.stream(keys).map(key -> {
            ExportViewColumn column = new ExportViewColumn();
            column.setColumnKey(key);
            column.setWidth(180);
            return column;
        }).toList();
    }

    private SfInternalWitnessPlanCurrentViewExportRequest request()
    {
        ExportViewColumn capacity = new ExportViewColumn();
        capacity.setColumnKey("capacityMw");
        capacity.setWidth(110);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("plan-internal-witness-plan");
        view.setColumns(List.of(capacity));
        SfInternalWitnessPlanCurrentViewExportRequest request = new SfInternalWitnessPlanCurrentViewExportRequest();
        request.setScope(CurrentViewExportScope.ALL);
        request.setView(view);
        return request;
    }

    private SfInternalWitnessPlan plan(Long id, String jobNo, Integer capacityMw)
    {
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(id);
        plan.setJobNo(jobNo);
        plan.setCapacityMw(capacityMw);
        return plan;
    }
}

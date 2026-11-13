package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfSupervisionAgreementCurrentViewExportRequest;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfSupervisionAgreementService.ImportRowContext;

/**
 * 监造协议台账当前视图导出公开行为测试。
 *
 * 功能职责：验证当前显示列、人员/字典显示值、选择顺序和近似列宽。
 * 输入：强类型当前视图请求和模拟的监造协议台账快照。
 * 输出：按屏幕顺序生成的 Excel 表头、展示值和明确失败信息。
 * 约束：不连接数据库，不改变原15列业务完整导出契约。
 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfSupervisionAgreementCurrentViewExportServiceTest
{
    private SfSupervisionAgreementServiceImpl service;

    private SfSupervisionAgreementMapper mapper;

    private ISfDictDataService dictService;

    private SysUserMapper userMapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfSupervisionAgreementServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(
                com.liangyu.system.service.ISysTableColumnPreferenceService.class)));
        mapper = mock(SfSupervisionAgreementMapper.class);
        dictService = mock(ISfDictDataService.class);
        userMapper = mock(SysUserMapper.class);
        setField("agreementMapper", mapper);
        setField("dictDataService", dictService);
        setField("sysUserMapper", userMapper);
        when(dictService.selectDictDataByDictType(eq("agreement_status")))
            .thenReturn(List.of(dict("1", "监造协议待签订")));
        when(dictService.selectDictDataByDictType(eq("supervisor_party")))
            .thenReturn(List.of(dict("A", "监理方甲")));
    }

    @Test
    void exportsRequestedColumnsWithPageDisplayValues() throws Exception
    {
        SfSupervisionAgreement agreement = new SfSupervisionAgreement();
        agreement.setAgreementId(7L);
        // 按运行机器时区构造当天上午时刻，避免固定毫秒值在 UTC 与 UTC+8 下落到不同日期。
        agreement.setScheduleP1(Date.from(java.time.LocalDate.of(2023, 11, 15).atTime(10, 0)
                .atZone(java.time.ZoneId.systemDefault()).toInstant()));
        agreement.setAgreementStatus(1);
        agreement.setSupervisorParty("A");
        agreement.setSupervisors("11");
        agreement.setOwnerNames("12/11");
        agreement.setDecomposeStatus(null);
        agreement.setHasAbWitness(1);
        agreement.setInternalWitnessCount(3);
        agreement.setContractNo("HT-001");
        agreement.setPurchasePackageNo("CG-002");
        SysUser supervisor = user(11L, "张三");
        SysUser owner = user(12L, "李四");
        when(userMapper.selectWorkflowAssignees(any())).thenReturn(List.of(supervisor, owner));
        when(mapper.selectSupervisionAgreementList(any(SfSupervisionAgreement.class)))
            .thenReturn(List.of(agreement));

        SfSupervisionAgreementCurrentViewExportRequest request = request(CurrentViewExportScope.ALL, List.of(
            column("ownerNames", 240),
            column("supervisors", 180),
            column("decomposeStatus", 160),
            column("scheduleP1", 150),
            column("agreementStatus", 140),
            column("supervisorParty", 130),
            column("hasAbWitness", 120),
            column("internalWitnessCount", 110),
            column("contractNo", 150),
            column("purchasePackageNo", 150)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("监造协议台账当前列表");
            assertEquals("负责人", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("李四/张三", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("张三", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("未分解", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("2023-11-15", sheet.getRow(1).getCell(3).getStringCellValue());
            assertEquals("监造协议待签订", sheet.getRow(1).getCell(4).getStringCellValue());
            assertEquals("监理方甲", sheet.getRow(1).getCell(5).getStringCellValue());
            assertEquals("是", sheet.getRow(1).getCell(6).getStringCellValue());
            assertEquals(3D, sheet.getRow(1).getCell(7).getNumericCellValue());
            assertEquals("合同号", sheet.getRow(0).getCell(8).getStringCellValue());
            assertEquals("HT-001", sheet.getRow(1).getCell(8).getStringCellValue());
            assertEquals("采购包号", sheet.getRow(0).getCell(9).getStringCellValue());
            assertEquals("CG-002", sheet.getRow(1).getCell(9).getStringCellValue());
            assertTrue(sheet.getColumnWidth(0) > sheet.getColumnWidth(7));
        }
    }

    @Test
    void selectedIdsAreSortedAndMissingIdFailsTheWholeExport() throws Exception
    {
        SfSupervisionAgreement second = agreement(7L, "项目B");
        SfSupervisionAgreement first = agreement(8L, "项目A");
        when(mapper.selectSupervisionAgreementList(any(SfSupervisionAgreement.class))).thenReturn(List.of(second, first));

        SfSupervisionAgreementCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("projectName", 180)));
        request.setAgreementIds(List.of(7L, 8L));
        request.setOrderByColumn("projectName");
        request.setIsAsc("ascending");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("监造协议台账当前列表");
            assertEquals("项目A", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("项目B", sheet.getRow(2).getCell(0).getStringCellValue());
        }

        request.setAgreementIds(List.of(7L, 99L));
        when(mapper.selectSupervisionAgreementList(any(SfSupervisionAgreement.class))).thenReturn(List.of(second));
        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new MockHttpServletResponse(), request));
        assertEquals("监造协议台账ID 99 不存在或已失效", exception.getMessage());

        request.setAgreementIds(List.of(7L, 7L));
        assertEquals("监造协议台账ID存在重复值：7",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());
    }

    @Test
    void rejectsUnregisteredColumnInvalidWidthAndUnsupportedSort()
    {
        SfSupervisionAgreementCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("tableLineNo", 80)));
        assertEquals("当前视图包含未注册或不可导出的列：tableLineNo",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());

        request.getView().setColumns(List.of(column("projectName", 180), column("projectName", 180)));
        assertEquals("当前视图存在重复列：projectName",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());

        request.getView().setColumns(List.of(column("projectName", 79)));
        assertEquals("列宽必须在80到2000像素之间：projectName",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());

        request.getView().setColumns(List.of(column("projectName", 180)));
        request.setIsAsc("descending");
        assertEquals("排序方向必须与排序字段同时提交",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());

        request.setOrderByColumn("action");
        request.setIsAsc(null);
        when(mapper.selectSupervisionAgreementList(any(SfSupervisionAgreement.class)))
            .thenReturn(List.of(new SfSupervisionAgreement()));
        assertEquals("当前列表不支持排序字段：action",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());
    }

    @Test
    void historicalPersonNamesRemainVisibleWhenTheyAreNotNumericIds()
    {
        SfSupervisionAgreement agreement = agreement(7L, "项目A");
        agreement.setSupervisors("历史监理");
        agreement.setOwnerNames("历史负责人");
        when(mapper.selectSupervisionAgreementList(any(SfSupervisionAgreement.class)))
            .thenReturn(List.of(agreement));

        List<SfSupervisionAgreement> result = service.selectSupervisionAgreementList(new SfSupervisionAgreement());

        assertEquals("历史监理", result.get(0).getSupervisorNames());
        assertEquals("历史负责人", result.get(0).getOwnerDisplayNames());
    }

    @Test
    void excelImportKeepsOwnerOrderWhenResolvingNamesToIds()
    {
        when(userMapper.selectUserList(any(SysUser.class))).thenReturn(List.of(
                user(11L, "李四"), user(13L, "王五"), user(12L, "张三")));
        Object personLookup = org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                service, "buildPersonLookup");
        List<ErrorDetail> errors = new ArrayList<>();

        String ownerIds = org.springframework.test.util.ReflectionTestUtils.invokeMethod(
                service, "resolvePersonIdsForImport", "张三/李四/王五", personLookup,
                new ImportRowContext("监造协议", 2, Map.of("负责人", 5)), "负责人", errors);

        assertEquals("12/11/13", ownerIds);
        assertTrue(errors.isEmpty());
    }

    @Test
    void activeJobNumberIsGloballyUniqueAndEditExcludesOnlyItself()
    {
        SfSupervisionAgreement existing = agreement(7L, "项目A");
        existing.setFactoryJobNoCapacity("GJ-001");
        when(mapper.selectSupervisionAgreementsByJobNo("GJ-001"))
            .thenReturn(List.of(existing));

        SfSupervisionAgreement adding = agreement(null, "另一个项目");
        adding.setFactoryJobNoCapacity("GJ-001");
        assertFalse(service.checkBusinessKeyUnique(adding));

        SfSupervisionAgreement editingSelf = agreement(7L, "已改项目");
        editingSelf.setFactoryJobNoCapacity("GJ-001");
        assertTrue(service.checkBusinessKeyUnique(editingSelf));

        SfSupervisionAgreement editingOther = agreement(8L, "项目B");
        editingOther.setFactoryJobNoCapacity("GJ-001");
        assertFalse(service.checkBusinessKeyUnique(editingOther));

        when(mapper.selectSupervisionAgreementsByJobNo("GJ-002"))
            .thenReturn(List.of());
        SfSupervisionAgreement newJob = agreement(null, "项目C");
        newJob.setFactoryJobNoCapacity("GJ-002");
        assertTrue(service.checkBusinessKeyUnique(newJob));
    }

    private SfSupervisionAgreementCurrentViewExportRequest request(CurrentViewExportScope scope,
            List<ExportViewColumn> columns)
    {
        SfSupervisionAgreementCurrentViewExportRequest request =
            new SfSupervisionAgreementCurrentViewExportRequest();
        request.setScope(scope);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("basic-supervision-agreement");
        view.setColumns(columns);
        request.setView(view);
        return request;
    }

    private ExportViewColumn column(String key, int width)
    {
        ExportViewColumn column = new ExportViewColumn();
        column.setColumnKey(key);
        column.setWidth(width);
        return column;
    }

    private SfSupervisionAgreement agreement(Long id, String projectName)
    {
        SfSupervisionAgreement agreement = new SfSupervisionAgreement();
        agreement.setAgreementId(id);
        agreement.setProjectName(projectName);
        return agreement;
    }

    private SfDictData dict(String value, String label)
    {
        SfDictData data = new SfDictData();
        data.setDictValue(value);
        data.setDictLabel(label);
        data.setStatus("0");
        return data;
    }

    private SysUser user(Long id, String name)
    {
        SysUser user = new SysUser();
        user.setUserId(id);
        user.setNickName(name);
        return user;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfSupervisionAgreementServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}

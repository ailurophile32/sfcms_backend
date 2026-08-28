package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfWitnessNoticeCurrentViewExportRequest;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.List;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * 见证通知管理当前视图导出 Service 测试。
 *
 * 功能职责：验证十列快照、status筛选、页面显示值、数据库排序和所选原子失败。
 * 输入：见证通知查询结果和当前视图请求。
 * 输出：动态 Excel 或明确 ServiceException。
 * 约束：status 不注册为导出列，不连接数据库，不改变通知业务流程。
 */
class SfWitnessNoticeCurrentViewExportServiceTest
{
    private SfWitnessNoticeServiceImpl service;

    private SfWitnessNoticeMapper mapper;

    @BeforeEach
    void setUp()
    {
        service = new SfWitnessNoticeServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(
                com.liangyu.system.service.ISysTableColumnPreferenceService.class)));
        mapper = mock(SfWitnessNoticeMapper.class);
        service.setWitnessNoticeMapper(mapper);
    }

    @Test
    void allExportUsesFiltersAndTenPageColumns() throws Exception
    {
        SfWitnessNoticeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL, List.of(
            column("noticeNo", 190), column("categoryType", 120), column("productType", 120),
            column("componentName", 180), column("supplierName", 180), column("customerWitness", 110),
            column("isNuclear", 110), column("witnessDate", 130), column("progress", 160),
            column("stage", 190)));
        request.setNoticeNo(" WIT-001 ");
        request.setComponentName(" 主泵 ");
        request.setSupplierName(" 示范供方 ");
        request.setCustomerWitness(1);
        request.setIsNuclear(0);
        request.setStage(3);
        request.setStatus(1);
        request.setFilter(" 见证 ");

        SfWitnessNotice row = notice(7L, "WIT-001");
        row.setCategoryType(0);
        row.setProductType(1);
        row.setComponentName("主泵");
        row.setSupplierName("示范供方");
        row.setCustomerWitness(1);
        row.setIsNuclear(0);
        row.setWitnessDate(new SimpleDateFormat("yyyy-MM-dd").parse("2026-08-22"));
        row.setProgress(80);
        row.setStage(3);
        row.setStatus(1);
        when(mapper.selectWitnessNoticeList(any(SfWitnessNotice.class))).thenReturn(List.of(row));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        ArgumentCaptor<SfWitnessNotice> captor = ArgumentCaptor.forClass(SfWitnessNotice.class);
        org.mockito.Mockito.verify(mapper).selectWitnessNoticeList(captor.capture());
        SfWitnessNotice query = captor.getValue();
        assertEquals("WIT-001", query.getNoticeNo());
        assertEquals("主泵", query.getComponentName());
        assertEquals("示范供方", query.getSupplierName());
        assertEquals(1, query.getCustomerWitness());
        assertEquals(0, query.getIsNuclear());
        assertEquals(3, query.getStage());
        assertEquals(1, query.getStatus());
        assertEquals("见证", query.getFilter());

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals(10, sheet.getRow(0).getLastCellNum());
            assertEquals("通知单编号", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("当前阶段", sheet.getRow(0).getCell(9).getStringCellValue());
            assertEquals("WIT-001", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("厂内见证", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("核电", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("是", sheet.getRow(1).getCell(5).getStringCellValue());
            assertEquals("否", sheet.getRow(1).getCell(6).getStringCellValue());
            assertEquals("2026-08-22", sheet.getRow(1).getCell(7).getStringCellValue());
            assertEquals(80D, sheet.getRow(1).getCell(8).getNumericCellValue());
            assertEquals("见证执行", sheet.getRow(1).getCell(9).getStringCellValue());
        }
    }

    @Test
    void nullYesNoValuesUsePagePlaceholder() throws Exception
    {
        SfWitnessNoticeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("customerWitness", 110), column("isNuclear", 110)));
        SfWitnessNotice row = notice(7L, "WIT-001");
        row.setCustomerWitness(null);
        row.setIsNuclear(null);
        when(mapper.selectWitnessNoticeList(any(SfWitnessNotice.class))).thenReturn(List.of(row));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("-", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("-", sheet.getRow(1).getCell(1).getStringCellValue());
        }
    }

    @Test
    void selectedExportKeepsMapperOrderAndMissingIdFailsWholeExport() throws Exception
    {
        SfWitnessNoticeCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("noticeNo", 190)));
        request.setNoticeIds(List.of(9L, 7L));
        SfWitnessNotice first = notice(7L, "WIT-007");
        SfWitnessNotice second = notice(9L, "WIT-009");
        when(mapper.selectWitnessNoticeList(any(SfWitnessNotice.class))).thenReturn(List.of(first, second));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        ArgumentCaptor<SfWitnessNotice> captor = ArgumentCaptor.forClass(SfWitnessNotice.class);
        org.mockito.Mockito.verify(mapper).selectWitnessNoticeList(captor.capture());
        assertEquals("9,7", captor.getValue().getNoticeIds());
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("WIT-007", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("WIT-009", sheet.getRow(2).getCell(0).getStringCellValue());
        }

        when(mapper.selectWitnessNoticeList(any(SfWitnessNotice.class))).thenReturn(List.of(first));
        ServiceException missing = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new MockHttpServletResponse(), request));
        assertEquals("见证通知ID 9 不存在或不可导出", missing.getMessage());
    }

    @Test
    void currentOrderingAndInvalidOrderingAreStrict() throws Exception
    {
        SfWitnessNoticeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("noticeNo", 190)));
        request.setOrderByColumn("noticeNo");
        request.setIsAsc("descending");
        when(mapper.selectWitnessNoticeList(any(SfWitnessNotice.class)))
            .thenReturn(List.of(notice(9L, "WIT-009"), notice(7L, "WIT-007")));

        service.exportCurrentView(new MockHttpServletResponse(), request);

        ArgumentCaptor<SfWitnessNotice> captor = ArgumentCaptor.forClass(SfWitnessNotice.class);
        org.mockito.Mockito.verify(mapper).selectWitnessNoticeList(captor.capture());
        assertEquals("noticeNo", captor.getValue().getParams().get("exportOrderByColumn"));
        assertEquals(Boolean.TRUE, captor.getValue().getParams().get("exportDescending"));

        org.mockito.Mockito.clearInvocations(mapper);
        request.setOrderByColumn("status");
        ServiceException invalidField = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new MockHttpServletResponse(), request));
        assertEquals("当前列表不支持排序字段：status", invalidField.getMessage());
        org.mockito.Mockito.verifyNoInteractions(mapper);

        request.setOrderByColumn("noticeNo");
        request.setIsAsc("sideways");
        ServiceException invalidDirection = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new MockHttpServletResponse(), request));
        assertEquals("当前列表不支持排序方向：sideways", invalidDirection.getMessage());
        org.mockito.Mockito.verifyNoInteractions(mapper);
    }

    @Test
    void mapperOrderByUsesFixedWhitelistWithoutRawSubstitution() throws Exception
    {
        String resource = "mapper/system/SfWitnessNoticeMapper.xml";
        Configuration configuration = new Configuration();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        MappedStatement statement = configuration.getMappedStatement(
            "com.liangyu.system.mapper.SfWitnessNoticeMapper.selectWitnessNoticeList");

        SfWitnessNotice orderedQuery = new SfWitnessNotice();
        orderedQuery.getParams().put("exportOrderByColumn", "witnessDate");
        orderedQuery.getParams().put("exportDescending", Boolean.TRUE);
        String orderedSql = statement.getBoundSql(orderedQuery).getSql().replaceAll("\\s+", " ").trim();
        assertTrue(orderedSql.endsWith("order by n.witness_date desc"));
        assertFalse(orderedSql.contains("${"));

        SfWitnessNotice defaultQuery = new SfWitnessNotice();
        String defaultSql = statement.getBoundSql(defaultQuery).getSql().replaceAll("\\s+", " ").trim();
        assertTrue(defaultSql.endsWith("order by n.notice_id desc"));
    }

    @Test
    void invalidColumnsWidthsFiltersAndSelectedIdsFailWholeExport()
    {
        SfWitnessNoticeCurrentViewExportRequest statusColumnRequest = request(CurrentViewExportScope.ALL,
            List.of(column("status", 120)));
        assertEquals("当前视图包含未注册或不可导出的列：status",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), statusColumnRequest)).getMessage());

        SfWitnessNoticeCurrentViewExportRequest invalidWidthRequest = request(CurrentViewExportScope.ALL,
            List.of(column("noticeNo", 79)));
        assertEquals("列宽必须在80到2000像素之间：noticeNo",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), invalidWidthRequest)).getMessage());

        SfWitnessNoticeCurrentViewExportRequest duplicateColumnRequest = request(CurrentViewExportScope.ALL,
            List.of(column("noticeNo", 190), column("noticeNo", 200)));
        assertEquals("当前视图存在重复列：noticeNo",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), duplicateColumnRequest)).getMessage());

        SfWitnessNoticeCurrentViewExportRequest invalidStatusRequest = request(CurrentViewExportScope.ALL,
            List.of(column("noticeNo", 190)));
        invalidStatusRequest.setStatus(9);
        assertEquals("状态筛选值不正确",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), invalidStatusRequest)).getMessage());

        SfWitnessNoticeCurrentViewExportRequest duplicateIdRequest = request(CurrentViewExportScope.SELECTED,
            List.of(column("noticeNo", 190)));
        duplicateIdRequest.setNoticeIds(List.of(7L, 7L));
        assertEquals("见证通知ID存在重复值：7",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), duplicateIdRequest)).getMessage());
    }

    @Test
    void emptyResultFailsWholeExport()
    {
        when(mapper.selectWitnessNoticeList(any(SfWitnessNotice.class))).thenReturn(List.of());
        SfWitnessNoticeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("noticeNo", 190)));
        assertEquals("当前筛选条件下没有可导出的见证通知",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());
    }

    private SfWitnessNoticeCurrentViewExportRequest request(CurrentViewExportScope scope,
            List<ExportViewColumn> columns)
    {
        SfWitnessNoticeCurrentViewExportRequest request = new SfWitnessNoticeCurrentViewExportRequest();
        request.setScope(scope);
        request.setView(view(columns));
        return request;
    }

    private ExportViewSnapshot view(List<ExportViewColumn> columns)
    {
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("plan-witness-notice");
        view.setColumns(columns);
        return view;
    }

    private ExportViewColumn column(String key, int width)
    {
        ExportViewColumn column = new ExportViewColumn();
        column.setColumnKey(key);
        column.setWidth(width);
        return column;
    }

    private SfWitnessNotice notice(Long id, String noticeNo)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setNoticeId(id);
        notice.setNoticeNo(noticeNo);
        notice.setStage(0);
        notice.setStatus(0);
        return notice;
    }
}

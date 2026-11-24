package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.*;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.registry.TableConfigurationRegistry;
import com.liangyu.system.service.BusinessFormMenuService;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISysTableColumnPreferenceService;
import java.io.ByteArrayInputStream;
import java.util.List;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 拆分入口后的元数据、筛选兼容及真实工作簿导出回归。 */
class SfWitnessNoticeRedundancyTest
{
    private final SfWitnessNoticeServiceImpl service = spy(new SfWitnessNoticeServiceImpl());

    @AfterEach void cleanup() { RequestContextHolder.resetRequestAttributes(); }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void metadataUsesSharedDictionariesForBothScopes(boolean supplier)
    {
        entry(supplier);
        var dictionaries = mock(ISfDictDataService.class);
        ReflectionTestUtils.setField(service, "dictDataService", dictionaries);
        try (var menus = mockStatic(BusinessFormMenuService.class))
        {
            menus.when(() -> BusinessFormMenuService.resolve(any(BusinessFormKey.class))).thenReturn(1L);
            JSONObject meta = ReflectionTestUtils.invokeMethod(service, "witnessNoticeOptions", new JSONArray());
            assertNotNull(meta);
            for (String key : List.of("categoryTypeOptions", "defaultCategoryType", "supplierPlanProcessOptions", "supplierWitnessPointOptions"))
                assertFalse(meta.containsKey(key), key);
            String process = "plan_process";
            String point = "witness_point";
            assertEquals(process, meta.getJSONObject("dictTypes").getString("planProcess"));
            assertEquals(point, meta.getJSONObject("dictTypes").getString("witnessPoint"));
            verify(dictionaries).selectDictDataByDictType(process);
            verify(dictionaries).selectDictDataByDictType(point);
            verify(dictionaries).selectDictDataByDictType("work_area");
            verifyNoMoreInteractions(dictionaries);
        }
    }

    @Test void filtersAcceptLegacyAliasAndRejectConflicts()
    {
        for (int product : List.of(0, 1))
        {
            var query = new SfWitnessNotice(); query.setIsNuclear(product);
            ReflectionTestUtils.invokeMethod(service, "normalizeQuery", query);
            assertEquals(product, query.getProductType());
            assertNull(query.getIsNuclear());
            query.setIsNuclear(product);
            ReflectionTestUtils.invokeMethod(service, "normalizeQuery", query);
            query.setIsNuclear(1 - product);
            assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "normalizeQuery", query));
        }
        assertThrows(ServiceException.class, () -> ReflectionTestUtils.invokeMethod(service, "normalizeProductTypeFilter", 2, null));
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void exportsOnlyRegisteredColumnsAndPreservesSupplierInformation(boolean supplier) throws Exception
    {
        entry(supplier);
        String table = supplier ? "plan-supplier-witness-notice" : "plan-witness-notice";
        java.util.Map<String, ?> registered = ReflectionTestUtils.invokeMethod(service, "currentViewRegistry");
        assertNotNull(registered);
        assertEquals(TableConfigurationRegistry.getRegisteredColumnKeys(table), registered.keySet());
        var row = new SfWitnessNotice(); row.setNoticeId(42L); row.setNoticeNo("W-42");
        row.setProductTypeLabel("常规"); row.setSupplierName("供方A"); row.setSupplierContact("联系人A");
        row.setSupplierPhone("13800000000");
        doReturn(List.of(row)).when(service).selectWitnessNoticeList(any());
        ReflectionTestUtils.setField(service, "currentViewExportColumnTitleResolver",
                new CurrentViewExportColumnTitleResolver(mock(ISysTableColumnPreferenceService.class)));
        var request = request(table, supplier
                ? List.of("noticeNo", "productType", "supplierName", "supplierContact", "supplierPhone")
                : List.of("noticeNo", "productType"));
        var response = new MockHttpServletResponse();
        service.exportCurrentView(response, request);
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals(supplier ? 5 : 2, sheet.getRow(0).getLastCellNum());
            assertEquals("产品类型", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals("常规", sheet.getRow(1).getCell(1).getStringCellValue());
            if (supplier)
            {
                assertEquals("供方A", sheet.getRow(1).getCell(2).getStringCellValue());
                assertEquals("联系人A", sheet.getRow(1).getCell(3).getStringCellValue());
                assertEquals("13800000000", sheet.getRow(1).getCell(4).getStringCellValue());
            }
            assertEquals(1, sheet.getLastRowNum());
        }
        for (String key : List.of("categoryType", "supplierWitness", "isNuclear"))
        {
            assertFalse(TableConfigurationRegistry.isRegisteredColumn(table, key));
            assertThrows(ServiceException.class, () -> service.exportCurrentView(new MockHttpServletResponse(), request(table, List.of(key))));
        }
        assertFalse(TableConfigurationRegistry.isRegisteredColumn("overlay-witness-notice-candidates", "sourceTypeLabel"));
        for (String key : List.of("supplierName", "supplierContact", "supplierPhone"))
        {
            assertEquals(supplier, TableConfigurationRegistry.isRegisteredColumn(table, key));
            if (!supplier) assertThrows(ServiceException.class, () -> service.exportCurrentView(
                    new MockHttpServletResponse(), request(table, List.of(key))));
        }
        assertEquals(supplier ? "n.supplier_name asc NULLS FIRST" : "n.notice_id desc NULLS LAST",
                com.liangyu.system.utils.SfWitnessNoticeOrderBy.resolveListOrderBy("supplierName", "ascending"));
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void onlySupplierEntryAcceptsSupplierNameFilter(boolean supplier)
    {
        entry(supplier);
        var query = new SfWitnessNotice(); query.setSupplierName("供方A");
        ReflectionTestUtils.invokeMethod(service, "normalizeQuery", query);
        assertEquals(supplier ? "供方A" : null, query.getSupplierName());
    }

    @ParameterizedTest @ValueSource(ints = {0, 1})
    void factoryNodeOnePreservesStoredSupplierValuesAndLaterNodesRemainEditable(int stage)
    {
        entry(false);
        var old = new SfWitnessNotice(); old.setCategoryType(0); old.setStage(stage);
        old.setSupplierName("历史供方"); old.setSupplierContact("历史联系人"); old.setSupplierPhone("13800000000");
        var patch = new SfWitnessNotice(); patch.setSupplierName("后续节点供方");
        patch.setSupplierContact("后续节点联系人"); patch.setSupplierPhone("13900000000");
        patch.setCustomerAttendJson("{\"contactPhone\":\"13600000000\"}");
        patch.setInternalAttendJson("{\"attendees\":[{\"name\":\"甲\"}]}");
        ReflectionTestUtils.invokeMethod(service, "mergeStableFields", patch, old);
        ReflectionTestUtils.invokeMethod(service, "normalize", patch);
        assertEquals(stage == 0 ? "历史供方" : "后续节点供方", patch.getSupplierName());
        assertEquals(stage == 0 ? "历史联系人" : "后续节点联系人", patch.getSupplierContact());
        assertEquals(stage == 0 ? "13800000000" : "13900000000", patch.getSupplierPhone());
        assertEquals("13600000000", JSONObject.parseObject(patch.getCustomerAttendJson()).getString("contactPhone"));
        assertTrue(patch.getInternalAttendJson().contains("甲"));
    }

    @Test void allExportUsesProductTypeAndLegacyFilterWithoutExpandingScope()
    {
        entry(false);
        var row = new SfWitnessNotice(); row.setNoticeId(42L); row.setNoticeNo("W-42");
        doReturn(List.of(row)).when(service).selectWitnessNoticeList(any());
        ReflectionTestUtils.setField(service, "currentViewExportColumnTitleResolver",
                new CurrentViewExportColumnTitleResolver(mock(ISysTableColumnPreferenceService.class)));
        for (boolean legacy : List.of(false, true))
        {
            var request = request("plan-witness-notice", List.of("noticeNo"));
            request.setScope(CurrentViewExportScope.ALL);
            if (legacy) request.setIsNuclear(0); else request.setProductType(0);
            service.exportCurrentView(new MockHttpServletResponse(), request);
        }
        var queries = org.mockito.ArgumentCaptor.forClass(SfWitnessNotice.class);
        verify(service, times(2)).selectWitnessNoticeList(queries.capture());
        queries.getAllValues().forEach(query -> {
            assertEquals(0, query.getProductType()); assertNull(query.getNoticeIds());
        });
        var conflict = request("plan-witness-notice", List.of("noticeNo"));
        conflict.setProductType(0); conflict.setIsNuclear(1);
        assertThrows(ServiceException.class, () -> service.exportCurrentView(new MockHttpServletResponse(), conflict));
    }

    private SfWitnessNoticeCurrentViewExportRequest request(String table, List<String> keys)
    {
        var request = new SfWitnessNoticeCurrentViewExportRequest();
        request.setScope(CurrentViewExportScope.SELECTED); request.setNoticeIds(List.of(42L));
        var view = new ExportViewSnapshot(); view.setTableName(table);
        view.setColumns(keys.stream().map(key -> {
            var column = new ExportViewColumn(); column.setColumnKey(key); column.setWidth(190); return column;
        }).toList());
        request.setView(view); return request;
    }

    private void entry(boolean supplier)
    {
        var request = new MockHttpServletRequest();
        request.setServletPath("/planManagement/" + (supplier ? "supplierWitnessNotice" : "witnessNotice"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }
}

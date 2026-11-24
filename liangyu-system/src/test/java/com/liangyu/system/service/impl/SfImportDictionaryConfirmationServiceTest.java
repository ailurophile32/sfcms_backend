package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.mapper.SfDictDataMapper;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.service.ISfDictDataService;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** 验证四个业务菜单的字典预检、文件绑定和确认后新增。 */
class SfImportDictionaryConfirmationServiceTest
{
    private SfImportDictionaryConfirmationService service;
    private ISfDictDataService dictDataService;
    private SfDictDataMapper dataMapper;
    private final Map<String, List<SfDictData>> items = new HashMap<>();
    private final Map<Long, String> typesById = new HashMap<>();

    @BeforeEach
    void setUp()
    {
        service = new SfImportDictionaryConfirmationService();
        SfImportTemplateService templateService = mock(SfImportTemplateService.class);
        SfDictTypeMapper typeMapper = mock(SfDictTypeMapper.class);
        dataMapper = mock(SfDictDataMapper.class);
        SfDictDataServiceImpl actualDictService = new SfDictDataServiceImpl();
        ReflectionTestUtils.setField(actualDictService, "dictDataMapper", dataMapper);
        ReflectionTestUtils.setField(actualDictService, "dictTypeMapper", typeMapper);
        dictDataService = Mockito.spy(actualDictService);
        when(typeMapper.updateDictTypeAudit(any(), any())).thenReturn(1);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        ReflectionTestUtils.setField(service, "importTemplateService", templateService);
        ReflectionTestUtils.setField(service, "dispatchPlanService", new SfDispatchPlanServiceImpl());
        ReflectionTestUtils.setField(service, "dictTypeMapper", typeMapper);
        ReflectionTestUtils.setField(service, "dictDataService", dictDataService);
        ReflectionTestUtils.setField(service, "transactionManager", transactionManager);
        when(templateService.dictionaryMenuId(anyString())).thenReturn(144L);
        when(typeMapper.selectDictTypeByMenuIdAndType(any())).thenAnswer(invocation -> {
            SfDictType request = invocation.getArgument(0);
            SfDictType value = new SfDictType();
            value.setDictId(typesById.entrySet().stream().filter(entry -> entry.getValue().equals(request.getDictType()))
                .findFirst().orElseThrow().getKey());
            value.setStatus("0");
            return value;
        });
        when(transactionManager.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        for (String type : List.of("agreement_status", "supervisor_party", "plan_process", "work_area",
            "witness_point"))
        {
            long id = typesById.size() + 1L;
            typesById.put(id, type);
            items.put(type, new ArrayList<>(List.of(dict(id, "已有项", "0"))));
        }
        when(templateService.importDictionaryItems(anyString(), anyString()))
            .thenAnswer(invocation -> items.get(invocation.getArgument(1, String.class)));
        when(typeMapper.selectDictTypeByTypeForUpdate(anyString())).thenAnswer(invocation -> {
            String type = invocation.getArgument(0, String.class);
            SfDictType value = new SfDictType();
            value.setDictId(typesById.entrySet().stream().filter(entry -> entry.getValue().equals(type))
                .findFirst().orElseThrow().getKey());
            value.setStatus("0");
            return value;
        });
        when(dataMapper.selectDictDataList(any())).thenAnswer(invocation -> {
            SfDictData query = invocation.getArgument(0);
            return items.get(typesById.get(query.getDictId()));
        });
        when(dataMapper.insertDictData(any())).thenAnswer(invocation -> {
            SfDictData data = invocation.getArgument(0);
            items.get(typesById.get(data.getDictId())).add(data);
            return 1;
        });
    }

    /** 预检关闭借用句柄后仍可复用；请求结束关闭底层资源，下一请求必须重新解析。 */
    @Test
    void sharedImportWorkbookIsClosedAtRequestEndAndNeverReusedAcrossRequests() throws Exception
    {
        var first = mock(org.apache.poi.ss.usermodel.Workbook.class);
        var second = mock(org.apache.poi.ss.usermodel.Workbook.class);
        var attributes = new org.springframework.web.context.request.ServletRequestAttributes(new org.springframework.mock.web.MockHttpServletRequest());
        try (var factory = Mockito.mockStatic(org.apache.poi.ss.usermodel.WorkbookFactory.class))
        {
            factory.when(() -> org.apache.poi.ss.usermodel.WorkbookFactory.create(any(java.io.InputStream.class)))
                .thenReturn(first, second);
            org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(attributes);
            try (var one = SfImportTemplateService.openImportWorkbook(new byte[]{1, 2}))
            { org.junit.jupiter.api.Assertions.assertSame(first, one.workbook()); }
            try (var two = SfImportTemplateService.openImportWorkbook(new byte[]{1, 2}))
            { org.junit.jupiter.api.Assertions.assertSame(first, two.workbook()); }
            factory.verify(() -> org.apache.poi.ss.usermodel.WorkbookFactory.create(any(java.io.InputStream.class)), times(1));
            verify(first, never()).close();
            attributes.requestCompleted();
            verify(first, times(1)).close();
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
            try (var next = SfImportTemplateService.openImportWorkbook(new byte[]{1, 2}))
            { org.junit.jupiter.api.Assertions.assertSame(second, next.workbook()); }
            verify(second, times(1)).close();
        }
        finally
        {
            attributes.requestCompleted();
            org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes();
        }
    }

    /** 重复阶段只查一次字典；新增后及下一请求必须读取最新候选，不能跨请求沿用权限或字典。 */
    @Test
    void importDictionaryReuseIsLimitedToRequestAndInvalidatedAfterCreation()
    {
        SfImportTemplateService templates = new SfImportTemplateService();
        var menus = mock(com.liangyu.system.mapper.SysMenuMapper.class);
        var menu = new com.liangyu.common.core.domain.entity.SysMenu();
        menu.setMenuId(169L); menu.setMenuType("C"); menu.setPerms("planManagement:productionSchedule:list");
        when(menus.selectMenuList(any())).thenReturn(List.of(menu));
        ReflectionTestUtils.setField(templates, "menuMapper", menus);
        ReflectionTestUtils.setField(templates, "dictDataService", dictDataService);
        when(dictDataService.selectDictDataByType(169L, "work_area"))
            .thenReturn(List.of(dict(1L, "旧工区", "1")), List.of(dict(1L, "新工区", "2")), List.of());
        try
        {
            org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(new org.springframework.mock.web.MockHttpServletRequest()));
            assertEquals("旧工区", templates.importDictionaryItems("dispatch", "work_area").get(0).getDictLabel());
            assertEquals("旧工区", templates.importDictionaryItems("dispatch", "work_area").get(0).getDictLabel());
            verify(menus, times(1)).selectMenuList(any());
            verify(dictDataService, times(1)).selectDictDataByType(169L, "work_area");
            templates.clearImportDictionaryCache("dispatch");
            assertEquals("新工区", templates.importDictionaryItems("dispatch", "work_area").get(0).getDictLabel());
            org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                new org.springframework.web.context.request.ServletRequestAttributes(new org.springframework.mock.web.MockHttpServletRequest()));
            assertTrue(templates.importDictionaryItems("dispatch", "work_area").isEmpty());
            verify(menus, times(2)).selectMenuList(any());
            verify(dictDataService, times(3)).selectDictDataByType(169L, "work_area");
        }
        finally { org.springframework.web.context.request.RequestContextHolder.resetRequestAttributes(); }
    }

    /** 新模板名称继续进入原字典预检流程，旧名称覆盖保留在既有用例中。 */
    @Test
    void renamedDictionaryColumnsArePrecheckedBeforeImport() throws Exception
    {
        for (String menu : List.of("component", "dispatch", "supplier"))
        {
            Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
            String second = "supplier".equals(menu) ? "见证点" : "工区";
            MockMultipartFile workbook = "dispatch".equals(menu)
                ? dispatchFile(new String[] { "工序名称", second }, "新增值")
                : file(new String[] { "工序名称", second }, "新增值");
            AjaxResult result = service.execute(menu, workbook,
                null, "", "tester", 1L, importer);
            Map<?, ?> data = (Map<?, ?>) result.get("data");
            assertEquals("confirmation_required", data.get("status"));
            assertEquals(2, ((List<?>) data.get("pendingDictItems")).size());
            verify(importer, never()).get();
        }
    }

    /** 同一字典字段重复使用新旧表头时，确认阶段不得创建字典或导入业务。 */
    @Test
    void duplicateNewAndLegacyDictionaryHeadersFailBeforeAnyWrite() throws Exception
    {
        Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
        var duplicate = dispatchFile(new String[] { "工序名称", "工序" }, "新增值");
        assertThrows(ServiceException.class,
            () -> service.execute("dispatch", duplicate, null, "", "tester", 1L, importer));
        verify(dataMapper, never()).insertDictData(any());
        verify(importer, never()).get();
    }

    @Test
    void allDictionaryMenusReturnConcretePendingItemsWithoutImporting() throws Exception
    {
        Map<String, String[]> cases = Map.of(
            "agreement", new String[] { "监造协议/ITP/MQCP签订情况", "监理方" },
            "component", new String[] { "工序简述", "工区" },
            "dispatch", new String[] { "工序", "执行工区" },
            "supplier", new String[] { "工序", "见证点" });
        for (Map.Entry<String, String[]> entry : cases.entrySet())
        {
            Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
            MockMultipartFile workbook = "dispatch".equals(entry.getKey())
                ? dispatchFile(entry.getValue(), "新增值") : file(entry.getValue(), "新增值");
            AjaxResult result = service.execute(entry.getKey(), workbook, null, "",
                "tester", 1L, importer);
            Map<?, ?> data = (Map<?, ?>) result.get("data");
            assertEquals("confirmation_required", data.get("status"));
            List<?> pending = (List<?>) data.get("pendingDictItems");
            assertEquals(2, pending.size());
            assertTrue(pending.stream().allMatch(item -> ((Map<?, ?>) item).get("rowNumbers").equals(List.of(2))));
            verify(importer, never()).get();
        }
    }

    @Test
    void agreementConfirmationReservesFixedPlanBasisCodesAndReplaysOnlyOnce() throws Exception
    {
        MockMultipartFile workbook = file(new String[] { "监造协议/ITP/MQCP签订情况", "监理方" }, "新增值");
        Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
        when(importer.get()).thenReturn(AjaxResult.success(Map.of("status", "success", "total", 1)));
        AjaxResult precheck = service.execute("agreement", workbook, null, "false", "tester", 1L, importer);
        String token = (String) ((Map<?, ?>) precheck.get("data")).get("confirmationToken");
        AjaxResult imported = service.execute("agreement", workbook, token, "false", "tester", 1L, importer);
        assertEquals(2, ((Map<?, ?>) imported.get("data")).get("createdDicts"));
        assertEquals("7", items.get("agreement_status").get(1).getDictValue());
        assertEquals(imported, service.execute("agreement", workbook, token, "false", "tester", 1L, importer));
        verify(importer).get();
        assertThrows(ServiceException.class, () -> service.execute("agreement", workbook, token, "true",
            "tester", 1L, importer));
    }

    @Test
    void authorizedEmptyDictionaryCanReceiveFirstImportedItem() throws Exception
    {
        items.get("work_area").clear();
        Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
        when(importer.get()).thenReturn(AjaxResult.success(Map.of("status", "success", "total", 1)));
        MockMultipartFile workbook = file(new String[] { "工序简述", "工区" }, "新增值");
        AjaxResult precheck = service.execute("component", workbook, null, "2026-10", "tester", 1L, importer);
        String token = (String) ((Map<?, ?>) precheck.get("data")).get("confirmationToken");
        service.execute("component", workbook, token, "2026-10", "tester", 1L, importer);
        assertEquals("1", items.get("work_area").get(0).getDictValue());
    }

    @Test
    void changedFileUserMenuAndContextCannotReuseConfirmation() throws Exception
    {
        MockMultipartFile workbook = file(new String[] { "监造协议/ITP/MQCP签订情况", "监理方" }, "新增值");
        MockMultipartFile changed = file(new String[] { "监造协议/ITP/MQCP签订情况", "监理方" }, "其他值");
        Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
        AjaxResult precheck = service.execute("agreement", workbook, null, "false", "tester", 1L, importer);
        String token = (String) ((Map<?, ?>) precheck.get("data")).get("confirmationToken");

        assertThrows(ServiceException.class, () -> service.execute("agreement", changed, token, "false", "tester", 1L, importer));
        assertThrows(ServiceException.class, () -> service.execute("agreement", workbook, token, "false", "tester", 2L, importer));
        assertThrows(ServiceException.class, () -> service.execute("supplier", workbook, token, "false", "tester", 1L, importer));
        assertThrows(ServiceException.class, () -> service.execute("agreement", workbook, token, "true", "tester", 1L, importer));
        verify(importer, never()).get();
        verify(dataMapper, never()).insertDictData(any());
    }

    /** 供方确认新增写入厂内共用字典，不再维护独立供方项。 */
    @Test
    void supplierConfirmationCreatesItemsInSharedDictionaries() throws Exception
    {
        MockMultipartFile workbook = file(new String[] { "工序名称", "见证点" }, "共用新增项");
        Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
        when(importer.get()).thenReturn(AjaxResult.success(Map.of("status", "success")));
        AjaxResult precheck = service.execute("supplier", workbook, null, "false", "tester", 1L, importer);
        String token = (String) ((Map<?, ?>) precheck.get("data")).get("confirmationToken");
        AjaxResult imported = service.execute("supplier", workbook, token, "false", "tester", 1L, importer);
        assertEquals(2, ((Map<?, ?>) imported.get("data")).get("createdDicts"));
        assertTrue(items.get("plan_process").stream().anyMatch(item -> "共用新增项".equals(item.getDictLabel())));
        assertTrue(items.get("witness_point").stream().anyMatch(item -> "共用新增项".equals(item.getDictLabel())));
        verify(importer).get();
        verify(dataMapper, times(2)).insertDictData(any());
    }

    @Test
    void expiredConfirmationCannotCreateDictionaries() throws Exception
    {
        MockMultipartFile workbook = file(new String[] { "监造协议/ITP/MQCP签订情况", "监理方" }, "新增值");
        Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
        AjaxResult precheck = service.execute("agreement", workbook, null, "false", "tester", 1L, importer);
        String token = (String) ((Map<?, ?>) precheck.get("data")).get("confirmationToken");
        Map<?, ?> confirmations = (Map<?, ?>) ReflectionTestUtils.getField(service, "confirmations");
        ReflectionTestUtils.setField(confirmations.get(token), "expiresAt", 0L);

        assertThrows(ServiceException.class, () -> service.execute("agreement", workbook, token, "false", "tester", 1L, importer));
        verify(importer, never()).get();
        verify(dataMapper, never()).insertDictData(any());
    }

    @Test
    void dispatchPrecheckUsesVisibleMonthSheetInsteadOfHiddenAuxiliarySheet() throws Exception
    {
        Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            writeDispatchSheet(workbook.createSheet("DT纪要填写"), "隐藏表工序", "隐藏表工区");
            workbook.setSheetHidden(0, true);
            writeDispatchSheet(workbook.createSheet("11月 "), "11月工序", "11月工区");
            workbook.write(output);
            MockMultipartFile file = new MockMultipartFile("file", "dispatch.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());

            AjaxResult result = service.execute("dispatch", file, null, "2026-11", "tester", 1L, importer);
            Map<?, ?> data = (Map<?, ?>) result.get("data");
            assertEquals("confirmation_required", data.get("status"));
            List<?> pending = (List<?>) data.get("pendingDictItems");
            assertEquals(2, pending.size());
            assertTrue(pending.stream().allMatch(item -> ((Map<?, ?>) item).get("dictLabel").toString().startsWith("11月")));
            verify(importer, never()).get();
        }
    }

    @Test
    void punctuationVariantsCreateOneDictionaryItemForDispatchAndComponent() throws Exception
    {
        for (String menu : List.of("dispatch", "component"))
        {
            items.get("plan_process").removeIf(item -> item.getDictLabel().contains("转子动平衡"));
            Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
            when(importer.get()).thenReturn(AjaxResult.success(Map.of("status", "success", "total", 2)));
            MockMultipartFile workbook = variantFile(menu);
            AjaxResult precheck = service.execute(menu, workbook, null, "2026-11", "tester", 1L, importer);
            Map<?, ?> data = (Map<?, ?>) precheck.get("data");
            List<?> pending = (List<?>) data.get("pendingDictItems");
            assertEquals(1, pending.size());
            Map<?, ?> process = (Map<?, ?>) pending.get(0);
            assertEquals("转子动平衡,超速,油漆", process.get("dictLabel"));
            assertEquals(List.of(2, 3), process.get("rowNumbers"));

            AjaxResult imported = service.execute(menu, workbook, (String) data.get("confirmationToken"),
                "2026-11", "tester", 1L, importer);
            assertEquals(1, ((Map<?, ?>) imported.get("data")).get("createdDicts"));
            verify(importer).get();
        }
        verify(dataMapper, times(2)).insertDictData(any());
    }

    @Test
    void postCreationDuplicateRollsBackDictionaryTransaction() throws Exception
    {
        MockMultipartFile workbook = variantFile("dispatch");
        Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
        AjaxResult precheck = service.execute("dispatch", workbook, null, "2026-11", "tester", 1L, importer);
        String token = (String) ((Map<?, ?>) precheck.get("data")).get("confirmationToken");
        doAnswer(invocation -> {
            SfDictData inserted = invocation.getArgument(0);
            items.get("plan_process").add(inserted);
            items.get("plan_process").add(dict(inserted.getDictId(), inserted.getDictLabel(), "another"));
            return 1;
        }).when(dataMapper).insertDictData(any());

        assertThrows(ServiceException.class,
            () -> service.execute("dispatch", workbook, token, "2026-11", "tester", 1L, importer));
        PlatformTransactionManager manager = (PlatformTransactionManager) ReflectionTestUtils.getField(
            service, "transactionManager");
        verify(manager).rollback(any());
        verify(importer, never()).get();
    }

    private SfDictData dict(Long id, String label, String value)
    {
        SfDictData data = new SfDictData();
        data.setDictId(id);
        data.setDictLabel(label);
        data.setDictValue(value);
        data.setStatus("0");
        data.setDelFlag("0");
        data.setDictSort(1L);
        return data;
    }

    private MockMultipartFile file(String[] headers, String value) throws Exception
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("部套件计划");
            Row header = sheet.createRow(0);
            Row data = sheet.createRow(1);
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i).setCellValue(headers[i]);
                data.createCell(i).setCellValue(value);
            }
            Sheet instructions = workbook.createSheet("填写说明");
            instructions.createRow(0).createCell(0).setCellValue(headers[0]);
            instructions.createRow(1).createCell(0).setCellValue("说明文字，不是业务数据");
            workbook.write(output);
            return new MockMultipartFile("file", "import.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                output.toByteArray());
        }
    }

    private MockMultipartFile dispatchFile(String[] headers, String value) throws Exception
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("11月");
            Row header = sheet.createRow(0);
            Row data = sheet.createRow(1);
            String[] names = { "工号", "计划开始日期", "计划完工日期" };
            String[] values = { "B0300H30J006", "2026-11-10", "2026-11-10" };
            for (int i = 0; i < names.length; i++)
            {
                header.createCell(i).setCellValue(names[i]);
                data.createCell(i).setCellValue(values[i]);
            }
            for (int i = 0; i < headers.length; i++)
            {
                header.createCell(i + names.length).setCellValue(headers[i]);
                data.createCell(i + names.length).setCellValue(value);
            }
            workbook.write(output);
            return new MockMultipartFile("file", "dispatch.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile variantFile(String menu) throws Exception
    {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("dispatch".equals(menu) ? "11月" : "部套件计划");
            String[] headers = { "工号", "工序", "计划开始日期", "计划完工日期", "工区" };
            String[] variants = { "转子动平衡、超速、油漆", "转子动平衡、超速，油漆" };
            Row header = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            for (int i = 0; i < variants.length; i++)
            {
                Row row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue("B0300H30J006");
                row.createCell(1).setCellValue(variants[i]);
                row.createCell(2).setCellValue("2026-11-10");
                row.createCell(3).setCellValue("2026-11-11");
                row.createCell(4).setCellValue("已有项");
            }
            workbook.write(output);
            return new MockMultipartFile("file", "variant.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private void writeDispatchSheet(Sheet sheet, String process, String workArea)
    {
        Row header = sheet.createRow(0);
        Row data = sheet.createRow(1);
        String[] names = { "工号", "工序", "计划开始日期", "计划完工日期", "执行工区" };
        String[] values = { "B0300H30J006", process, "2026-11-10", "2026-11-10", workArea };
        for (int i = 0; i < names.length; i++)
        {
            header.createCell(i).setCellValue(names[i]);
            data.createCell(i).setCellValue(values[i]);
        }
    }
}

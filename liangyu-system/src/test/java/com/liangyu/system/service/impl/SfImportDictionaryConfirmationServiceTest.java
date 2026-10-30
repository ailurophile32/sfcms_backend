package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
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
    private final Map<String, List<SfDictData>> items = new HashMap<>();
    private final Map<Long, String> typesById = new HashMap<>();

    @BeforeEach
    void setUp()
    {
        service = new SfImportDictionaryConfirmationService();
        SfImportTemplateService templateService = mock(SfImportTemplateService.class);
        SfDictTypeMapper typeMapper = mock(SfDictTypeMapper.class);
        dictDataService = mock(ISfDictDataService.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        ReflectionTestUtils.setField(service, "importTemplateService", templateService);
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
            "customer_witness_process", "customer_witness_point"))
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
        when(dictDataService.selectDictDataList(any())).thenAnswer(invocation -> {
            SfDictData query = invocation.getArgument(0);
            return items.get(typesById.get(query.getDictId()));
        });
        when(dictDataService.insertDictData(any())).thenAnswer(invocation -> {
            SfDictData data = invocation.getArgument(0);
            items.get(typesById.get(data.getDictId())).add(data);
            return 1;
        });
    }

    /** 新模板名称继续进入原字典预检流程，旧名称覆盖保留在既有用例中。 */
    @Test
    void renamedDictionaryColumnsArePrecheckedBeforeImport() throws Exception
    {
        for (String menu : List.of("component", "dispatch", "supplier"))
        {
            Supplier<AjaxResult> importer = Mockito.mock(Supplier.class);
            String second = "supplier".equals(menu) ? "见证点" : "工区";
            AjaxResult result = service.execute(menu, file(new String[] { "工序名称", second }, "新增值"),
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
        var duplicate = file(new String[] { "工序名称", "工序" }, "新增值");
        assertThrows(ServiceException.class,
            () -> service.execute("dispatch", duplicate, null, "", "tester", 1L, importer));
        verify(dictDataService, never()).insertDictData(any());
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
            AjaxResult result = service.execute(entry.getKey(), file(entry.getValue(), "新增值"), null, "",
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
            Sheet sheet = workbook.createSheet("导入明细");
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
}

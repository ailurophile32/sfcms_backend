package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.mapper.SfQualityMonitorReleaseMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;

/** 验证放行导入的整批写入边界、真实行号与原文件可修正重导。 */
class SfQualityMonitorReleaseImportTest
{
    @TempDir Path directory;
    private String originalProfile;
    private SfQualityMonitorReleaseServiceImpl service;
    private SfQualityMonitorReleaseMapper mapper;
    private PlatformTransactionManager transactions;

    @BeforeEach void setup()
    {
        originalProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(directory.toString());
        service = new SfQualityMonitorReleaseServiceImpl();
        mapper = mock(SfQualityMonitorReleaseMapper.class);
        transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        ReflectionTestUtils.setField(service, "releaseMapper", mapper);
        ReflectionTestUtils.setField(service, "transactionManager", transactions);
        ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
        when(workflow.ensureEnabledWorkflowSnapshot(any(), any())).thenThrow(new ServiceException("流程未启用"));
        ReflectionTestUtils.setField(service, "workflowInstanceService", workflow);
    }

    @AfterEach void cleanup() { new LiangYuConfig().setProfile(originalProfile); }

    @Test void invalidSecondRowPreservesBothRowsAndMarksRealExcelRow() throws Exception
    {
        MockMultipartFile file = file(true);
        JSONObject result = service.importQualityMonitorReleaseDrafts(file, "tester", 1L);
        assertEquals(2, result.getIntValue("total"));
        assertEquals(0, result.getIntValue("success"));
        assertEquals(2, result.getIntValue("failedCount"));
        assertEquals(1, result.getIntValue("errorRowCount"));
        assertEquals(4, result.getJSONArray("errors").getJSONObject(0).getIntValue("rowNumber"));
        verify(mapper, never()).insertQualityMonitorRelease(any());
        try (Workbook marked = WorkbookFactory.create(Files.newInputStream(directory.resolve("download").resolve(result.getString("errorFileName")))))
        {
            Sheet sheet = marked.getSheetAt(0);
            assertEquals("Q-1", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("Q-2", sheet.getRow(3).getCell(0).getStringCellValue());
            assertNotEquals(FillPatternType.NO_FILL, sheet.getRow(3).getCell(0).getCellStyle().getFillPattern());
            sheet.getRow(3).getCell(1).setCellValue("项目乙");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            marked.write(bytes);
            when(mapper.insertQualityMonitorRelease(any())).thenAnswer(call -> {
                SfQualityMonitorRelease row = call.getArgument(0);
                row.setReleaseId(1L);
                when(mapper.selectQualityMonitorReleaseById(1L)).thenReturn(row);
                return 1;
            });
            JSONObject retried = service.importQualityMonitorReleaseDrafts(new MockMultipartFile("file", "corrected.xlsx",
                file.getContentType(), bytes.toByteArray()), "tester", 1L);
            assertEquals(2, retried.getIntValue("success"));
        }
    }

    @Test void secondWriteFailureRollsBackEntireBatch() throws Exception
    {
        when(mapper.insertQualityMonitorRelease(any())).thenAnswer(call -> {
            SfQualityMonitorRelease row = call.getArgument(0);
            if ("Q-2".equals(row.getReleaseNo())) return 0;
            row.setReleaseId(1L);
            when(mapper.selectQualityMonitorReleaseById(1L)).thenReturn(row);
            return 1;
        });
        JSONObject result = service.importQualityMonitorReleaseDrafts(file(false), "tester", 1L);
        assertEquals(0, result.getIntValue("success"));
        assertEquals(2, result.getIntValue("failedCount"));
        verify(transactions).rollback(any());
        verify(transactions, never()).commit(any());
        assertNotNull(result.getString("errorFileName"));
    }

    private MockMultipartFile file(boolean invalid) throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream bytes = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("质量监装放行");
            String[] headers = {"单据编号", "项目名称", "合同号", "采购包号", "箱号", "供应商", "制造商", "发起人", "放行结论", "监装放行", "状态", "更新时间"};
            Row header = sheet.createRow(0);
            for (int c = 0; c < headers.length; c++) header.createCell(c).setCellValue(headers[c]);
            for (int index : new int[]{1, 3})
            {
                Row row = sheet.createRow(index);
                for (int c = 0; c < 8; c++) row.createCell(c).setCellValue(headers[c] + "值");
                row.getCell(0).setCellValue(index == 1 ? "Q-1" : "Q-2");
                if (index == 3 && invalid) row.getCell(1).setCellValue("");
            }
            workbook.createSheet("填写说明").createRow(0).createCell(0).setCellValue("示例不参与业务导入");
            workbook.write(bytes);
            return new MockMultipartFile("file", "release.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes.toByteArray());
        }
    }
}

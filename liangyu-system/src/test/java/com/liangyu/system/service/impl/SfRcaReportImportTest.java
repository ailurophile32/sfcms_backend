package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.system.mapper.SfRcaReportMapper;

/** RCA 写入失败必须保留已解析总数，并回滚整批草稿。 */
class SfRcaReportImportTest
{
    @TempDir Path directory;

    @Test void secondInsertReturningZeroRollsBackAndKeepsTotal() throws Exception
    {
        String profile = LiangYuConfig.getProfile();
        try
        {
            new LiangYuConfig().setProfile(directory.toString());
            SfRcaReportServiceImpl service = new SfRcaReportServiceImpl();
            SfRcaReportMapper mapper = mock(SfRcaReportMapper.class);
            PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
            when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
            when(mapper.insertRcaReport(any())).thenReturn(1, 0);
            ReflectionTestUtils.setField(service, "reportMapper", mapper);
            ReflectionTestUtils.setField(service, "transactionManager", transactions);
            try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream bytes = new ByteArrayOutputStream())
            {
                Sheet sheet = workbook.createSheet("RCA报告导入模板");
                String[] headers = {"报告编号", "项目名称", "制造工号", "部组件名称", "产品类型", "问题归类", "问题等级", "是否有NCR", "NCR编号", "编制人", "编制日期", "问题描述"};
                Row header = sheet.createRow(0);
                for (int c = 0; c < headers.length; c++) header.createCell(c).setCellValue(headers[c]);
                for (int r : new int[]{1, 3})
                {
                    Row row = sheet.createRow(r);
                    row.createCell(0).setCellValue("RCA-" + r);
                    row.createCell(1).setCellValue("项目");
                    row.createCell(5).setCellValue("质量");
                    row.createCell(6).setCellValue("一般");
                    row.createCell(7).setCellValue("否");
                    row.createCell(11).setCellValue("待分析的问题");
                }
                workbook.write(bytes);
                JSONObject result = service.importRcaDrafts(new MockMultipartFile("file", "RCA.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes.toByteArray()), "tester", "测试", 1L);
                assertEquals(2, result.getIntValue("total"));
                assertEquals(2, result.getIntValue("failedCount"));
                assertEquals(0, result.getIntValue("success"));
                assertNotNull(result.getString("errorFileName"));
                verify(transactions).rollback(any());
                verify(transactions, never()).commit(any());
            }
        }
        finally { new LiangYuConfig().setProfile(profile); }
    }
}

package com.liangyu.web.controller.basic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.stream.IntStream;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.vo.SfSupervisionAgreementExportRequest;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfSupervisionAgreementService;

/**
 * 监造协议台账 Excel 导入模板和完整导出契约测试。
 *
 * 功能职责：锁定导入模板列范围及完整导出表头、顺序和显示值。
 * 输入：导入模板及原业务完整导出接口的一条台账快照。
 * 输出：模板排除系统维护列，完整导出保留合同号、采购包号及页面可读显示值。
 * 约束：当前视图列配置不得改变原业务完整导出契约。
 */
class SfSupervisionAgreementCompleteExportContractTest
{
    @Test
    void importTemplateOmitsSourceFileAndReminderStatus() throws Exception
    {
        MockHttpServletResponse response = new MockHttpServletResponse();
        new ExcelUtil<>(SfSupervisionAgreement.class)
            .importTemplateExcel(response, "监造协议台账", "监造协议台账", 1, workbook -> {});

        assertTrue(URLDecoder.decode(response.getHeader("Content-Disposition"), StandardCharsets.UTF_8)
            .contains("监造协议台账导入模板_v1.xlsx"));

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Row header = workbook.getSheetAt(0).getRow(0);
            List<String> actual = IntStream.range(0, header.getLastCellNum())
                .mapToObj(index -> header.getCell(index).getStringCellValue()).toList();
            assertFalse(actual.contains("来源文件名称"));
            assertTrue(actual.contains("是否核电"));
            assertTrue(actual.contains("合同号"));
            assertTrue(actual.contains("采购包号"));
            assertFalse(actual.contains("提醒状态"));
        }
    }

    @Test
    void completeExportKeepsConfirmedColumnsAndDisplayValues() throws Exception
    {
        ISfSupervisionAgreementService service = mock(ISfSupervisionAgreementService.class);
        ISfDictDataService dictService = mock(ISfDictDataService.class);
        SfSupervisionAgreement agreement = agreement(7L);
        when(service.selectSupervisionAgreementList(any(SfSupervisionAgreement.class)))
            .thenReturn(List.of(agreement));
        when(dictService.selectDictDataByDictType(eq("supervisor_party")))
            .thenReturn(List.of(dict("A", "监理方甲")));
        SfSupervisionAgreementController controller = controller(service, dictService);
        MockHttpServletResponse response = new MockHttpServletResponse();
        SfSupervisionAgreementExportRequest request = new SfSupervisionAgreementExportRequest();
        request.setAll(true);

        controller.export(response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Row header = workbook.getSheetAt(0).getRow(0);
            List<String> actual = IntStream.range(0, header.getLastCellNum())
                .mapToObj(index -> header.getCell(index).getStringCellValue()).toList();
            assertEquals(List.of(
                "台账ID", "厂内工号及容量", "排产情况（P1）", "产品类型", "是否核电", "项目名称",
                "合同号", "采购包号", "监造协议/ITP/MQCP签订情况", "监理方", "监理", "见证计划分解情况", "负责人",
                "含A、B类见证点", "厂内见证点数（不含R点）", "供方见证点数",
                "需重点关注内容", "来源文件名称", "提醒状态"), actual);
            Row data = workbook.getSheetAt(0).getRow(1);
            DataFormatter formatter = new DataFormatter();
            assertEquals("汽轮机", formatter.formatCellValue(data.getCell(3)));
            assertEquals("是", formatter.formatCellValue(data.getCell(4)));
            assertEquals("HT-001", formatter.formatCellValue(data.getCell(6)));
            assertEquals("CG-002", formatter.formatCellValue(data.getCell(7)));
            assertEquals("监理方甲", formatter.formatCellValue(data.getCell(9)));
            assertEquals("张三/李四", formatter.formatCellValue(data.getCell(10)));
            assertEquals("未分解", formatter.formatCellValue(data.getCell(11)));
            assertEquals("王五", formatter.formatCellValue(data.getCell(12)));
        }
    }

    @Test
    void selectedCompleteExportFailsWhenAnyIdIsMissing()
    {
        ISfSupervisionAgreementService service = mock(ISfSupervisionAgreementService.class);
        ISfDictDataService dictService = mock(ISfDictDataService.class);
        when(service.selectSupervisionAgreementByIds(any())).thenReturn(List.of(agreement(7L)));
        SfSupervisionAgreementController controller = controller(service, dictService);
        SfSupervisionAgreementExportRequest request = new SfSupervisionAgreementExportRequest();
        request.setAgreementIds(new Long[] {7L, 99L});

        ServiceException exception = assertThrows(ServiceException.class,
            () -> controller.export(new MockHttpServletResponse(), request));

        assertEquals("监造协议台账ID 99 不存在或已失效", exception.getMessage());

        request.setAgreementIds(new Long[] {7L, 7L});
        assertEquals("监造协议台账ID存在重复值：7",
            assertThrows(ServiceException.class,
                () -> controller.export(new MockHttpServletResponse(), request)).getMessage());
    }

    private SfSupervisionAgreementController controller(ISfSupervisionAgreementService service,
            ISfDictDataService dictService)
    {
        SfSupervisionAgreementController controller = new SfSupervisionAgreementController();
        ReflectionTestUtils.setField(controller, "agreementService", service);
        ReflectionTestUtils.setField(controller, "dictDataService", dictService);
        return controller;
    }

    private SfSupervisionAgreement agreement(Long id)
    {
        SfSupervisionAgreement agreement = new SfSupervisionAgreement();
        agreement.setAgreementId(id);
        agreement.setFactoryJobNoCapacity("GJ-001");
        agreement.setScheduleP1(new Date(1_700_000_000_000L));
        agreement.setProductType("汽轮机");
        agreement.setIsNuclear(1);
        agreement.setProjectName("项目A");
        agreement.setContractNo("HT-001");
        agreement.setPurchasePackageNo("CG-002");
        agreement.setAgreementStatus(0);
        agreement.setSupervisorParty("A");
        agreement.setSupervisors("11/12");
        agreement.setSupervisorNames("张三/李四");
        agreement.setDecomposeStatus(null);
        agreement.setOwnerNames("13");
        agreement.setOwnerDisplayNames("王五");
        agreement.setHasAbWitness(1);
        agreement.setInternalWitnessCount(3);
        agreement.setSupplierWitnessCount(2);
        agreement.setFocusContent("重点关注");
        agreement.setSourceFileName("来源.xlsx");
        agreement.setRemindStatus("0");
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
}

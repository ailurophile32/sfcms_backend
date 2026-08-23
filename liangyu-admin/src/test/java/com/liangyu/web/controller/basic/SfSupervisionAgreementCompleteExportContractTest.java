package com.liangyu.web.controller.basic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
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
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.vo.SfSupervisionAgreementExportRequest;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfSupervisionAgreementService;

/**
 * 监造协议台账业务完整导出契约测试。
 *
 * 功能职责：锁定用户已确认的原/export固定15列表头、顺序和人员/分解状态显示值。
 * 输入：原业务完整导出接口和一条台账快照。
 * 输出：固定15列且使用页面可读显示值的Excel。
 * 约束：当前视图列配置不得改变该固定契约。
 */
class SfSupervisionAgreementCompleteExportContractTest
{
    @Test
    void completeExportKeepsConfirmedFifteenColumnsAndDisplayValues() throws Exception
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
                "台账ID", "厂内工号及容量", "排产情况（P1）", "项目名称",
                "监造协议/ITP/MQCP签订情况", "监理方", "监理", "见证计划分解情况", "负责人",
                "含A、B类见证点", "厂内见证点数（不含R点）", "供方见证点数",
                "需重点关注内容", "来源文件名称", "提醒状态"), actual);
            Row data = workbook.getSheetAt(0).getRow(1);
            DataFormatter formatter = new DataFormatter();
            assertEquals("监理方甲", formatter.formatCellValue(data.getCell(5)));
            assertEquals("张三/李四", formatter.formatCellValue(data.getCell(6)));
            assertEquals("未分解", formatter.formatCellValue(data.getCell(7)));
            assertEquals("王五", formatter.formatCellValue(data.getCell(8)));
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
        agreement.setProjectName("项目A");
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

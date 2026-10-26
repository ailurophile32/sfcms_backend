package com.liangyu.web.controller.plan;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.service.ISfInternalWitnessPlanService;
import com.liangyu.system.service.impl.SfInternalWitnessPlanServiceImpl;

/**
 * 厂内见证计划业务完整台账导出契约测试。
 *
 * 功能职责：锁定用户已确认的完整导出固定28列表头及顺序。
 * 输入：原业务完整导出接口和一条计划快照。
 * 输出：包含标题行、固定表头和业务数据的Excel。
 * 约束：当前视图列配置不得改变该固定契约。
 */
class SfInternalWitnessPlanCompleteExportContractTest
{
    @Test
    void completeExportIncludesOverPointAndNuclearColumns() throws Exception
    {
        ISfInternalWitnessPlanService service = mock(ISfInternalWitnessPlanService.class);
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setJobNo("GJ-001");
        plan.setIsOverPointLabel("是");
        plan.setIsNuclearLabel("是");
        when(service.selectInternalWitnessPlanList(any(SfInternalWitnessPlan.class))).thenReturn(List.of(plan));
        SfInternalWitnessPlanController controller = new SfInternalWitnessPlanController();
        ReflectionTestUtils.setField(controller, "internalWitnessPlanService", service);
        MockHttpServletResponse response = new MockHttpServletResponse();

        controller.export(response, new SfInternalWitnessPlan());

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Row header = workbook.getSheetAt(0).getRow(1);
            List<String> actual = IntStream.range(0, header.getLastCellNum())
                .mapToObj(index -> header.getCell(index).getStringCellValue()).toList();
            assertEquals(List.of(
                "工号", "项目", "产品类型", "计划依据", "部件名称", "工序", "见证点", "计划见证日期",
                "提前通知天数", "提前通知日期", "负责人", "计划状态", "见证状态", "是否越点", "是否AB", "是否核电", "工区",
                "匹配修正", "启动网上见证流程", "责任工区/处室", "原因", "序号", "见证通知日期",
                "NCR/关联单号", "关联通知单", "关联工作联系单", "附件", "计划匹配状态"), actual);
            assertEquals("是", workbook.getSheetAt(0).getRow(2).getCell(13).getStringCellValue());
            assertEquals("是", workbook.getSheetAt(0).getRow(2).getCell(15).getStringCellValue());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void currentViewExportRegistersOverPointAsBusinessLabel()
    {
        SfInternalWitnessPlanServiceImpl service = new SfInternalWitnessPlanServiceImpl();
        Map<String, CurrentViewExcelExporter.Column<SfInternalWitnessPlan>> registry =
                (Map<String, CurrentViewExcelExporter.Column<SfInternalWitnessPlan>>) ReflectionTestUtils.invokeMethod(
                        service, "currentViewRegistry", Map.of(), Map.of(), Map.of());
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setIsOverPoint(1);

        assertEquals("是", registry.get("isOverPoint").valueExtractor().apply(plan));
    }
}

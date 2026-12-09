package com.liangyu.framework.aspectj;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.mock.web.MockMultipartFile;
import com.liangyu.system.domain.SfStandardProcessTemplate;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.mapper.SfStandardProcessTemplateMapper;
import com.liangyu.system.service.impl.SfStandardProcessTemplateService;

/** 验证 Service 写入边界会规范化领域对象而不修改独立技术字符串。 */
class BusinessTextNormalizationAspectTest
{
    @Test
    void serviceArgumentsNormalizeDomainObjectsOnly()
    {
        SfWitnessPointTemplate template = new SfWitnessPointTemplate();
        template.setProductType(" 汽 轮机（A） ");
        template.setComponentName(" 转 子、总装 ");
        new BusinessTextNormalizationAspect().normalizeArguments(
                new Object[] { template, "https://example.com/原始（地址）" });

        assertEquals("汽轮机(A)", template.getProductType());
        assertEquals("转子,总装", template.getComponentName());
    }

    @Test
    void standardTemplateCreateAndEditKeepOriginalTextThroughServiceAndMapperAspects()
    {
        var target = mock(SfStandardProcessTemplateMapper.class);
        when(target.selectDuplicateId(any())).thenReturn(null);
        var service = normalizedProxy(new SfStandardProcessTemplateService(normalizedProxy(target)));
        var record = new SfStandardProcessTemplate();
        record.setProductType(" 产 品（Ａ） ");
        record.setComponentName(" 定子 ");
        record.setProcessName(" 定线 落料、拼编换 ");
        record.setWorkArea(" 线 圈（甲） ");
        record.setStandardCycle(" ０.５（天） ");
        doAnswer(call -> {
            assertOriginalManualText(call.getArgument(0));
            return 1;
        }).when(target).insert(any());
        assertEquals(1, service.save(record, false, 1L, "admin"));

        record.setTemplateId(7L);
        record.setProcessName(" 定线 落料，拼编换 ");
        when(target.selectById(7L)).thenReturn(record);
        doAnswer(call -> {
            var saved = (SfStandardProcessTemplate) call.getArgument(0);
            assertEquals("定线 落料，拼编换", saved.getProcessName());
            assertEquals("产 品（Ａ）", saved.getProductType());
            assertEquals("线 圈（甲）", saved.getWorkArea());
            assertEquals("０.５（天）", saved.getStandardCycle());
            return 1;
        }).when(target).update(any());
        assertEquals(1, service.save(record, true, 1L, "admin"));
    }

    @Test
    void standardTemplateImportKeepsDistinctPunctuationThroughMapperAspect() throws Exception
    {
        var target = mock(SfStandardProcessTemplateMapper.class);
        var service = normalizedProxy(new SfStandardProcessTemplateService(normalizedProxy(target)));
        doAnswer(call -> {
            List<SfStandardProcessTemplate> rows = call.getArgument(0);
            assertEquals(List.of("励磁机去毛，清理", "励磁机去毛、清理"),
                rows.stream().map(SfStandardProcessTemplate::getProcessName).toList());
            assertEquals(List.of("1", "0.5"),
                rows.stream().map(SfStandardProcessTemplate::getStandardCycle).toList());
            for (var row : rows)
            {
                assertEquals("产 品（Ａ）", row.getProductType());
                assertEquals("线 圈（甲）", row.getWorkArea());
                // 审计字段仍被规范化，证明实际 Mapper 切面已运行。
                assertEquals("操作员(A)", row.getCreateBy());
            }
            return 2;
        }).when(target).insertIncremental(anyList());
        try (var workbook = new XSSFWorkbook())
        {
            var sheet = workbook.createSheet("标准周期");
            sheet.createRow(0).createCell(0).setCellValue("产品类型");
            for (int i = 0; i < 2; i++)
            {
                var row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue(" 产 品（Ａ） ");
                row.createCell(1).setCellValue(i == 0 ? " 励磁机去毛，清理 " : " 励磁机去毛、清理 ");
                row.createCell(5).setCellValue(" 线 圈（甲） ");
                row.createCell(10).setCellValue(i == 0 ? 1 : 0.5);
            }
            var bytes = new ByteArrayOutputStream();
            workbook.write(bytes);
            var result = service.importData(new MockMultipartFile("file", "符号回归.xlsx", null,
                bytes.toByteArray()), 1L, " 操作员（Ａ） ");
            assertEquals(2, result.get("created"));
            assertEquals(0, result.get("fileDuplicateCount"));
            assertEquals(0, result.get("databaseExistingCount"));
        }
    }

    private static void assertOriginalManualText(SfStandardProcessTemplate record)
    {
        assertEquals("产 品（Ａ）", record.getProductType());
        assertEquals("定子", record.getComponentName());
        assertEquals("定线 落料、拼编换", record.getProcessName());
        assertEquals("线 圈（甲）", record.getWorkArea());
        assertEquals("０.５（天）", record.getStandardCycle());
    }

    @SuppressWarnings("unchecked")
    private static <T> T normalizedProxy(T target)
    {
        var proxy = new AspectJProxyFactory(target);
        proxy.addAspect(new BusinessTextNormalizationAspect());
        return (T) proxy.getProxy();
    }
}

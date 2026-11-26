package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.enums.NuclearTemplateType;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.enums.SfWitnessProductClass;
import com.liangyu.system.enums.WitnessNoticeTemplateType;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Arrays;
import org.apache.poi.hssf.record.UnknownRecord;
import org.apache.poi.hssf.usermodel.HSSFFont;
import org.apache.poi.hssf.usermodel.HSSFPrintSetup;
import org.apache.poi.hssf.usermodel.HSSFRichTextString;
import org.apache.poi.hssf.usermodel.HSSFSheet;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.usermodel.CharacterProperties;
import org.apache.poi.hwpf.usermodel.CharacterRun;
import org.apache.poi.hwpf.usermodel.TableIterator;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.util.LittleEndian;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;

/** 三类通知模板的颜色、去高亮、字段和版式回归，不连接数据库或启动服务。 */
class SfWitnessNoticeGenerationServiceTest
{
    private final SfInternalWitnessPlanMapper internalPlans = mock(SfInternalWitnessPlanMapper.class);
    private final SfNuclearQualityPlanMapper nuclearPlans = mock(SfNuclearQualityPlanMapper.class);
    private final SfSupervisionAgreementMapper agreements = mock(SfSupervisionAgreementMapper.class);
    private final SfWitnessNoticeMapper notices = mock(SfWitnessNoticeMapper.class);
    private final SfWitnessNoticeGenerationService service = new SfWitnessNoticeGenerationService(
            internalPlans, nuclearPlans, agreements, notices, mock(ISfDictDataService.class));

    @Test
    void regularClassificationOverridesNuclearSourceForRecommendedTemplate()
    {
        SfWitnessNotice notice = noticeWithCgnSource();
        notice.setProductType(SfWitnessProductClass.REGULAR.getCode());
        notice.setIsNuclear(1);
        assertEquals(WitnessNoticeTemplateType.REGULAR.getCode(), service.prepare(notice).get("detectedTemplateType"));
    }

    @Test
    void nuclearClassificationDoesNotFallBackToRegularSupplierSource()
    {
        var source = new com.liangyu.system.domain.SfSupplierWitnessPlan();
        source.setIsNuclear(0);
        when(notices.selectSupplierWitnessPlanById(8L)).thenReturn(source);
        var notice = new SfWitnessNotice();
        notice.setSupplierPlanId(8L);
        notice.setProductType(SfWitnessProductClass.NUCLEAR.getCode());
        notice.setIsNuclear(0);
        assertNull(service.prepare(notice).get("detectedTemplateType"));
        notice.setProductType(SfWitnessProductClass.REGULAR.getCode());
        source.setIsNuclear(1);
        assertEquals(WitnessNoticeTemplateType.REGULAR.getCode(), service.prepare(notice).get("detectedTemplateType"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void supplierDocumentsNeverFillProcessFromSource(int templateType) throws Exception
    {
        var source = new com.liangyu.system.domain.SfSupplierWitnessPlan();
        source.setPlanProcess("SOURCE_PROCESS_MUST_STAY_OUT");
        source.setWitnessPoint("INSPECTION");
        when(notices.selectSupplierWitnessPlanById(8L)).thenReturn(source);
        var notice = new SfWitnessNotice(); notice.setSupplierPlanId(8L); notice.setCategoryType(1);
        notice.setProductType(SfWitnessProductClass.NUCLEAR.getCode());
        notice.setPlanProcess(""); notice.setWitnessPoint("INSPECTION"); notice.setComponentName("COMPONENT");
        var document = service.generateDocument(notice, templateType);
        if (templateType == WitnessNoticeTemplateType.CGN.getCode())
        {
            try (var workbook = new HSSFWorkbook(new ByteArrayInputStream(document.bytes())))
            {
                var formatter = new org.apache.poi.ss.usermodel.DataFormatter();
                for (var sheet : workbook) for (var row : sheet) for (var cell : row)
                    assertFalse(formatter.formatCellValue(cell).contains("SOURCE_PROCESS_MUST_STAY_OUT"));
            }
        }
        else try (var word = new HWPFDocument(new ByteArrayInputStream(document.bytes())))
        {
            assertFalse(word.getRange().text().contains("SOURCE_PROCESS_MUST_STAY_OUT"));
            assertTrue(word.getRange().text().contains("COMPONENT"));
        }
        assertEquals("", notice.getPlanProcess());
        assertEquals("SOURCE_PROCESS_MUST_STAY_OUT", source.getPlanProcess());
    }

    @ParameterizedTest(name = "广核字体统一黑色，手选模板={0}")
    @NullSource
    @ValueSource(ints = { 1 })
    void generatesBlackTextWithoutChangingContentOrLayout(Integer selectedTemplate) throws Exception
    {
        SfWitnessNotice notice = noticeWithCgnSource();
        var resource = new ClassPathResource("templates/witness-notice-cgn.xls");
        byte[] original;
        try (var input = resource.getInputStream()) { original = input.readAllBytes(); }

        var document = service.generateDocument(notice, selectedTemplate);
        assertEquals("广核", document.typeName());
        assertEquals(".xls", document.extension());
        assertEquals("application/vnd.ms-excel", document.mimeType());
        try (var template = new HSSFWorkbook(new ByteArrayInputStream(original));
                var exported = new HSSFWorkbook(new ByteArrayInputStream(document.bytes())))
        {
            assertEquals(1, exported.getNumberOfSheets());
            var sheet = exported.getSheet("NOTIFICATION");
            assertNotNull(sheet);
            assertEquals("转子加工", sheet.getRow(9).getCell(3).getStringCellValue());
            assertEquals("LFZ31890011S40C04GN / E", sheet.getRow(12).getCell(3).getStringCellValue());
            assertEquals("Q0.933.0461", sheet.getRow(13).getCell(3).getStringCellValue());
            assertEquals("1", sheet.getRow(14).getCell(3).getStringCellValue());
            assertEquals("开工先决条件检查", sheet.getRow(15).getCell(3).getStringCellValue());
            assertEquals("2026-11-27", sheet.getRow(16).getCell(3).getStringCellValue());
            assertEquals("金工工区", sheet.getRow(17).getCell(3).getStringCellValue());
            assertEquals("供应商：W；CNPEC：W", sheet.getRow(18).getCell(3).getStringCellValue());
            assertFixedCgnContacts(sheet);
            for (int r = 26; r <= 28; r++) for (int c : new int[] { 1, 3 })
                assertEquals(template.getSheet("NOTIFICATION").getRow(r).getCell(c).getStringCellValue(),
                        sheet.getRow(r).getCell(c).getStringCellValue(), "固定资料与原模板一致");

            assertEquals(template.getNumberOfFontsAsInt(), exported.getNumberOfFontsAsInt());
            boolean templateHasRed = false;
            for (int i = 0; i < template.getNumberOfFontsAsInt(); i++)
            {
                // XLS 的字体索引 4 保留，实际第五条字体记录从索引 5 开始。
                int index = i < 4 ? i : i + 1;
                HSSFFont before = template.getFontAt(index);
                HSSFFont after = exported.getFontAt(index);
                templateHasRed |= before.getColor() == IndexedColors.RED.getIndex();
                assertEquals(IndexedColors.BLACK.getIndex(), after.getColor(), "字体 " + index);
                assertEquals(fontAppearance(before), fontAppearance(after), "保留字体非颜色属性 " + index);
            }
            assertTrue(templateHasRed, "源模板保留红字，保证回归覆盖模板颜色覆盖");
            for (var row : sheet) for (var cell : row)
            {
                assertEquals(IndexedColors.BLACK.getIndex(),
                        exported.getFontAt(cell.getCellStyle().getFontIndexAsInt()).getColor(), cell.getAddress().toString());
                if (cell.getCellType() != CellType.STRING) continue;
                var richText = (HSSFRichTextString) cell.getRichStringCellValue();
                for (int run = 0; run < richText.numFormattingRuns(); run++)
                {
                    short fontIndex = richText.getFontOfFormattingRun(run);
                    if (fontIndex >= 0) assertEquals(IndexedColors.BLACK.getIndex(),
                            exported.getFontAt(fontIndex).getColor(), "富文本 " + cell.getAddress());
                }
            }
            assertArrayEquals(new short[] { 0, 0, 0 }, exported.getCustomPalette()
                    .getColor(IndexedColors.BLACK.getIndex()).getTriplet());
            assertLayout(template, exported);
            assertExtendedTextColorsAndPreservedOtherProperties(template, exported);
        }
        try (var input = resource.getInputStream()) { assertArrayEquals(original, input.readAllBytes()); }
    }

    @ParameterizedTest(name = "广核固定联系资料不随通知联系人变化，供方={0}、有联系人={1}")
    @CsvSource({ "false,false", "false,true", "true,false", "true,true" })
    void retainsFixedCgnContactsForBothSourcesAndIndependentNoticeContacts(boolean supplier, boolean hasContact) throws Exception
    {
        SfWitnessNotice notice;
        if (supplier)
        {
            notice = new SfWitnessNotice();
            notice.setSupplierPlanId(8L);
            notice.setProductType(SfWitnessProductClass.NUCLEAR.getCode());
            when(notices.selectSupplierWitnessPlanById(8L)).thenReturn(new SfSupplierWitnessPlan());
        }
        else notice = noticeWithCgnSource();
        notice.setFormJson(hasContact ? "{\"onsiteContacts\":\"现场联系人\",\"contactPhone\":\"12345\"}" : "{}");
        var result = service.generateDocument(notice, WitnessNoticeTemplateType.CGN.getCode());
        try (var exported = new HSSFWorkbook(new ByteArrayInputStream(result.bytes())))
        {
            var sheet = exported.getSheet("NOTIFICATION");
            assertFixedCgnContacts(sheet);
            assertEquals("如有疑问，请联系：" + (hasContact ? "现场联系人 12345" : ""),
                    sheet.getRow(21).getCell(1).getStringCellValue());
        }
    }

    private void assertFixedCgnContacts(HSSFSheet sheet)
    {
        assertEquals("CNPEC", sheet.getRow(24).getCell(1).getStringCellValue());
        assertEquals("CNPEC", sheet.getRow(24).getCell(3).getStringCellValue());
        assertEquals("TG专业组专业经理\n石儒学", sheet.getRow(26).getCell(1).getStringCellValue());
        assertEquals("监造人员\n顾庆同", sheet.getRow(26).getCell(3).getStringCellValue());
        assertEquals("电子邮件：\nshiruxue@cgnpc.com.cn", sheet.getRow(27).getCell(1).getStringCellValue());
        assertEquals("电子邮件：\nguqingtong@cgnpc.com.cn", sheet.getRow(27).getCell(3).getStringCellValue());
        assertEquals("联系电话：\n18566284583", sheet.getRow(28).getCell(1).getStringCellValue());
        assertEquals("联系电话：\n18566284198", sheet.getRow(28).getCell(3).getStringCellValue());
    }

    /** 同时核对 Excel/WPS 实际使用的扩展颜色及其余扩展属性，不能只检查 POI 字体表。 */
    private void assertExtendedTextColorsAndPreservedOtherProperties(HSSFWorkbook template, HSSFWorkbook exported)
    {
        var before = template.getInternalWorkbook().getRecords().stream()
                .filter(record -> record.getSid() == 0x087d || record.getSid() == 0x0892).toList();
        var after = exported.getInternalWorkbook().getRecords().stream()
                .filter(record -> record.getSid() == 0x087d || record.getSid() == 0x0892).toList();
        assertEquals(before.size(), after.size(), "保留所有扩展记录，不能靠删除扩展格式使文字变黑");
        int xfColors = 0;
        boolean originalHasExplicitRed = false;
        for (int index = 0; index < before.size(); index++)
        {
            byte[] expected = before.get(index).serialize();
            byte[] actual = after.get(index).serialize();
            boolean xf = before.get(index).getSid() == 0x087d;
            // serialize 含 4 字节 BIFF 记录头，测试按完整记录位置核对实际持久化字节。
            int countOffset = xf ? 22 : 24 + 2 * LittleEndian.getUShort(expected, 20);
            int offset = countOffset + 2;
            for (int property = 0; property < LittleEndian.getUShort(expected, countOffset); property++)
            {
                int size = LittleEndian.getUShort(expected, offset + 2);
                if (LittleEndian.getUShort(expected, offset) == (xf ? 0x000d : 0x0005))
                {
                    if (xf) xfColors++;
                    originalHasExplicitRed |= LittleEndian.getInt(expected, offset + 8) == 0xff0000ff;
                    assertEquals(xf ? 2 : 5, LittleEndian.getUShort(actual, offset + 4), "固定 RGB 类型");
                    assertEquals(0, LittleEndian.getShort(actual, offset + 6), "去除 tint");
                    assertEquals(0xff000000, LittleEndian.getInt(actual, offset + 8), "扩展文字颜色必须为黑色");
                    System.arraycopy(actual, offset + 4, expected, offset + 4, 8);
                }
                offset += size;
            }
            assertArrayEquals(expected, actual, "边框、背景、字体主题及其余扩展属性均保留，记录 " + index);
        }
        assertTrue(xfColors > 0, "真实模板含 XFEXT 文字颜色，避免回归退化为只查字体表");
        assertTrue(before.stream().anyMatch(record -> record.getSid() == 0x0892), "保留真实模板的命名样式扩展");
        assertTrue(originalHasExplicitRed, "源模板确实含覆盖字体表的显式红色");
    }

    @Test
    void clearsExplicitStyleExtensionFontColorAndTintWithoutDroppingStyleMetadata() throws Exception
    {
        byte[] coloredTemplate;
        byte[] styleHeader = null;
        try (var input = new ClassPathResource("templates/witness-notice-cgn.xls").getInputStream();
                var template = new HSSFWorkbook(input); var output = new ByteArrayOutputStream())
        {
            var records = template.getInternalWorkbook().getRecords();
            for (int index = 0; index < records.size(); index++)
            {
                if (records.get(index).getSid() != 0x0892) continue;
                byte[] original = records.get(index).serialize();
                byte[] data = Arrays.copyOfRange(original, 4, original.length + 12);
                int countOffset = 20 + 2 * LittleEndian.getUShort(data, 16);
                assertEquals(0, LittleEndian.getUShort(data, countOffset));
                LittleEndian.putShort(data, countOffset, (short) 1);
                int property = countOffset + 2;
                LittleEndian.putShort(data, property, (short) 5);
                LittleEndian.putShort(data, property + 2, (short) 12);
                LittleEndian.putShort(data, property + 4, (short) 5); // 有效的显式 RGB 类型。
                LittleEndian.putShort(data, property + 6, (short) 12000);
                LittleEndian.putInt(data, property + 8, 0xff0000ff);
                styleHeader = Arrays.copyOf(data, property);
                records.set(index, new UnknownRecord(0x0892, data));
                break;
            }
            template.write(output);
            coloredTemplate = output.toByteArray();
        }
        assertNotNull(styleHeader);
        try (var resources = mockConstruction(ClassPathResource.class, (resource, context) ->
                when(resource.getInputStream()).thenAnswer(call -> new ByteArrayInputStream(coloredTemplate))))
        {
            var result = service.generateDocument(noticeWithCgnSource());
            try (var exported = new HSSFWorkbook(new ByteArrayInputStream(result.bytes())))
            {
                var style = exported.getInternalWorkbook().getRecords().stream()
                        .filter(record -> record.getSid() == 0x0892).findFirst().orElseThrow();
                byte[] bytes = style.serialize();
                int property = 4 + styleHeader.length;
                assertArrayEquals(styleHeader, Arrays.copyOfRange(bytes, 4, property));
                assertEquals(5, LittleEndian.getUShort(bytes, property + 4));
                assertEquals(0, LittleEndian.getShort(bytes, property + 6));
                assertEquals(0xff000000, LittleEndian.getInt(bytes, property + 8));
            }
        }
    }

    @Test
    void rejectsMalformedExtendedFormattingInsteadOfReturningColoredOrCorruptWorkbook() throws Exception
    {
        byte[] malformedTemplate;
        try (var input = new ClassPathResource("templates/witness-notice-cgn.xls").getInputStream();
                var template = new HSSFWorkbook(input); var output = new ByteArrayOutputStream())
        {
            var records = template.getInternalWorkbook().getRecords();
            for (int index = 0; index < records.size(); index++)
            {
                if (records.get(index).getSid() != 0x087d) continue;
                byte[] data = Arrays.copyOfRange(records.get(index).serialize(), 4, 24);
                LittleEndian.putShort(data, 18, (short) 1); // 声称有属性但缺少属性内容。
                records.set(index, new UnknownRecord(0x087d, data));
                break;
            }
            template.write(output);
            malformedTemplate = output.toByteArray();
        }
        try (var resources = mockConstruction(ClassPathResource.class, (resource, context) ->
                when(resource.getInputStream()).thenAnswer(call -> new ByteArrayInputStream(malformedTemplate))))
        {
            var error = assertThrows(ServiceException.class, () -> service.generateDocument(noticeWithCgnSource()));
            assertEquals("广核通知模板扩展格式无效，请联系管理员", error.getMessage());
        }
    }

    @Test
    void forcesRedRichTextInTemplateToBlackWhilePreservingItsFormatting() throws Exception
    {
        byte[] templateBytes;
        int fontIndex;
        try (var input = new ClassPathResource("templates/witness-notice-cgn.xls").getInputStream();
                var template = new HSSFWorkbook(input); var output = new ByteArrayOutputStream())
        {
            var font = template.createFont();
            font.setColor(IndexedColors.RED.getIndex());
            font.setBold(true);
            font.setFontHeightInPoints((short) 16);
            fontIndex = font.getIndexAsInt();
            var text = new HSSFRichTextString("模板固定红字与默认文字");
            text.applyFont(0, 6, font);
            template.getSheet("NOTIFICATION").createRow(0).createCell(0).setCellValue(text);
            template.write(output);
            templateBytes = output.toByteArray();
        }
        // 仅在内存中替换模板输入，不改写真实模板；新增末尾字体同时覆盖 HSSF 索引跳号边界。
        try (var resources = mockConstruction(ClassPathResource.class, (resource, context) ->
                when(resource.getInputStream()).thenAnswer(call -> new ByteArrayInputStream(templateBytes))))
        {
            var document = service.generateDocument(noticeWithCgnSource());
            try (var exported = new HSSFWorkbook(new ByteArrayInputStream(document.bytes())))
            {
                var text = exported.getSheet("NOTIFICATION").getRow(0).getCell(0).getRichStringCellValue();
                assertEquals("模板固定红字与默认文字", text.getString());
                assertTrue(text.numFormattingRuns() > 0);
                assertEquals(fontIndex, text.getFontOfFormattingRun(0));
                assertEquals(IndexedColors.BLACK.getIndex(), exported.getFontAt(fontIndex).getColor());
                assertTrue(exported.getFontAt(fontIndex).getBold());
                assertEquals(16, exported.getFontAt(fontIndex).getFontHeightInPoints());
            }
        }
    }

    @ParameterizedTest(name = "Word 模板文字黑色且无黄色高亮，模板={0}")
    @ValueSource(ints = { 0, 2 })
    void generatesWordWithBlackTextAndNoHighlightsWithoutChangingLayout(int templateType) throws Exception
    {
        var resource = new ClassPathResource("templates/witness-notice-"
                + (templateType == 2 ? "cnnc.doc" : "regular.doc"));
        byte[] original;
        try (var input = resource.getInputStream()) { original = input.readAllBytes(); }
        var result = service.generateDocument(noticeWithCgnSource(), templateType);
        try (var template = new HWPFDocument(new ByteArrayInputStream(original));
                var exported = new HWPFDocument(new ByteArrayInputStream(result.bytes())))
        {
            assertEquals(".doc", result.extension());
            assertEquals("application/msword", result.mimeType());
            assertTrue(exported.getRange().text().contains("测试项目"));
            assertTrue(exported.getRange().text().contains("转子加工"));
            assertTrue(exported.getRange().text().contains("2026-11-27"));
            assertTrue(exported.getRange().text().contains("金工工区"));
            var originalRange = template.getOverallRange();
            boolean templateHasHighlight = false;
            for (int i = 0; i < originalRange.numCharacterRuns(); i++)
                templateHasHighlight |= originalRange.getCharacterRun(i).isHighlighted();
            assertTrue(templateHasHighlight, "源模板保留高亮，保证测试覆盖实际问题");
            assertBlackWordWithoutHighlights(exported);
            assertEquals(template.getRange().numSections(), exported.getRange().numSections());
            var before = template.getRange().getSection(0);
            var after = exported.getRange().getSection(0);
            assertEquals(List.of(before.getPageWidth(), before.getPageHeight(), before.getMarginTop(),
                            before.getMarginBottom(), before.getMarginLeft(), before.getMarginRight()),
                    List.of(after.getPageWidth(), after.getPageHeight(), after.getMarginTop(),
                            after.getMarginBottom(), after.getMarginLeft(), after.getMarginRight()));
            var originalTables = new TableIterator(template.getRange());
            var exportedTables = new TableIterator(exported.getRange());
            assertTrue(originalTables.hasNext());
            assertTrue(exportedTables.hasNext());
            var originalTable = originalTables.next();
            var exportedTable = exportedTables.next();
            assertEquals(originalTable.numRows(), exportedTable.numRows());
            for (int row = 0; row < originalTable.numRows(); row++)
            {
                assertEquals(originalTable.getRow(row).numCells(), exportedTable.getRow(row).numCells());
                for (int column = 0; column < originalTable.getRow(row).numCells(); column++)
                    assertEquals(originalTable.getRow(row).getCell(column).getWidth(),
                            exportedTable.getRow(row).getCell(column).getWidth());
            }
            var originalFont = originalRange.getCharacterRun(0);
            var exportedFont = exported.getOverallRange().getCharacterRun(0);
            assertEquals(originalFont.getFontSize(), exportedFont.getFontSize());
            assertEquals(originalFont.getFontName(), exportedFont.getFontName());
            assertEquals(originalFont.isBold(), exportedFont.isBold());
        }
        try (var input = resource.getInputStream()) { assertArrayEquals(original, input.readAllBytes()); }
    }

    @ParameterizedTest(name = "覆盖 Word 模板 RGB 红色及全范围高亮，模板={0}")
    @ValueSource(ints = { 0, 2 })
    void overridesExplicitRgbAndHighlightsIncludingHeadersAndFooters(int templateType) throws Exception
    {
        byte[] coloredTemplate;
        try (var input = new ClassPathResource("templates/witness-notice-"
                    + (templateType == 2 ? "cnnc.doc" : "regular.doc")).getInputStream();
                var template = new HWPFDocument(input); var output = new ByteArrayOutputStream())
        {
            // 在原模板所有文本范围注入显式红色及黄色高亮，覆盖正文之外的页眉页脚格式记录。
            for (var run : template.getCharacterTable().getTextRuns())
            {
                run.getSprmBuf().updateSprm(CharacterRun.SPRM_ICO, (byte) 6);
                run.getSprmBuf().updateSprm(CharacterProperties.SPRM_CCV, 0x0000ff);
                run.getSprmBuf().updateSprm(CharacterRun.SPRM_HIGHLIGHT, (byte) 7);
            }
            template.write(output);
            coloredTemplate = output.toByteArray();
        }
        try (var resources = mockConstruction(ClassPathResource.class, (resource, context) ->
                when(resource.getInputStream()).thenAnswer(call -> new ByteArrayInputStream(coloredTemplate))))
        {
            var result = service.generateDocument(noticeWithCgnSource(), templateType);
            try (var exported = new HWPFDocument(new ByteArrayInputStream(result.bytes())))
            {
                assertBlackWordWithoutHighlights(exported);
            }
        }
    }

    private void assertBlackWordWithoutHighlights(HWPFDocument document)
    {
        var range = document.getOverallRange();
        assertTrue(range.numCharacterRuns() > 0);
        for (int i = 0; i < range.numCharacterRuns(); i++)
        {
            var run = range.getCharacterRun(i);
            assertEquals(1, run.getColor(), "DOC 索引黑色，文本范围 " + i);
            assertEquals(0, run.getIco24(), "DOC RGB 黑色，文本范围 " + i);
            assertFalse(run.isHighlighted(), "清除高亮，文本范围 " + i);
            assertEquals(0, run.getHighlightedColor());
        }
    }

    @ParameterizedTest(name = "新增内部编号不改变中核通知原有取号逻辑，来源编号方式={0}")
    @ValueSource(ints = {0, 1, 2})
    void cnncNoticeKeepsExistingNumberSelectionAfterAddingInternalNumber(int sourceMode) throws Exception
    {
        var notice = noticeWithCgnSource();
        var plan = new SfNuclearQualityPlan();
        plan.setTemplateType(NuclearTemplateType.CNNC.getCode());
        plan.setRevision("A");
        plan.setPlanNo(sourceMode == 0 ? "PLAN-MAIN-001" : null);
        var data = new com.alibaba.fastjson2.JSONObject();
        if (sourceMode == 1) data.put("qualityPlanNo", "PLAN-FORM-002");
        data.put("coverInternalNo", "Q0.933.0526");
        data.put("tableInternalNo", "DETAIL-INTERNAL-003");
        data.put("fileNo", "LEGACY-ALIAS");
        data.put("internalNo", "LEGACY-INTERNAL");
        plan.setFormJson(com.alibaba.fastjson2.JSONObject.of("data", data).toJSONString());
        when(nuclearPlans.selectNuclearQualityPlanById(20L)).thenReturn(plan);
        var result = service.generateDocument(notice, WitnessNoticeTemplateType.CNNC.getCode());
        try (var exported = new HWPFDocument(new ByteArrayInputStream(result.bytes())))
        {
            var tables = new TableIterator(exported.getRange());
            assertTrue(tables.hasNext());
            var table = tables.next();
            String number = table.getRow(4).getCell(1).text().replace("\u0007", "").strip();
            assertEquals(sourceMode == 0 ? "PLAN-MAIN-001" : sourceMode == 1 ? "PLAN-FORM-002" : "LEGACY-ALIAS", number);
            assertFalse(exported.getRange().text().contains("Q0.933.0526"));
        }
    }

    private SfWitnessNotice noticeWithCgnSource()
    {
        var source = new SfInternalWitnessPlan();
        source.setPlanId(10L);
        source.setSourceType(SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode());
        source.setSourcePlanId(20L);
        source.setWitnessPointValue("point-1");
        source.setWitnessPointName("开工先决条件检查");
        source.setSourcePointName("notificationPoint1");
        source.setWitnessPointType("W");
        source.setSourceRowKey("20:processRows:row-1:notificationPoint1:unmatched:W");
        when(internalPlans.selectInternalWitnessPlanById(10L)).thenReturn(source);
        var plan = new SfNuclearQualityPlan();
        plan.setTemplateType(NuclearTemplateType.CGN.getCode());
        plan.setRevision("E");
        plan.setFormJson("""
                {"data":{"engineeringFileCode":"LFZ31890011S40C04GN","internalFileNo":"Q0.933.0461"},
                 "processRows":[{"id":"row-1","no":"1","desc":"开工先决条件检查",
                   "notificationPoint1":"W","notificationPoint2":"W"}]}
                """);
        when(nuclearPlans.selectNuclearQualityPlanById(20L)).thenReturn(plan);
        var agreement = new SfSupervisionAgreement();
        agreement.setProjectName("测试项目");
        agreement.setContractNo("007-LF-B-2021-C61-P.G.11-00003");
        when(agreements.selectSupervisionAgreementsByJobNo("JOB-001")).thenReturn(List.of(agreement));
        var notice = new SfWitnessNotice();
        notice.setNoticeNo("NOTICE-001");
        notice.setSerialNo("1");
        notice.setProductType(SfWitnessProductClass.NUCLEAR.getCode());
        notice.setJobNo("JOB-001");
        notice.setInternalPlanId(10L);
        notice.setWitnessPoint("point-1");
        notice.setComponentName("转子加工");
        notice.setWitnessDate(DateUtils.parseDate("2026-11-27"));
        notice.setFormJson("{\"witnessLocation\":\"金工工区\"}");
        return notice;
    }

    @ParameterizedTest(name = "模板 {0} 只替换文档展示，不改原单及来源")
    @ValueSource(ints = { 0, 1, 2 })
    void aliasesReplaceTypedDisplaySlotsWithoutChangingNoticeOrSource(int templateType) throws Exception
    {
        var notice = noticeWithCgnSource();
        notice.setSupplierName("原供方");
        notice.setFormJson("{\"witnessLocation\":\"金工工区\",\"onsiteContacts\":\"原联系人\",\"contactPhone\":\"12345\"}");
        var before = com.alibaba.fastjson2.JSON.toJSONString(notice);
        var aliases = java.util.Map.of(
                "notice_entry.componentName", "部件别名（转子）",
                "notice_entry.witnessPoint", "工序展示别名",
                "notice_entry.supplierName", "供方展示别名",
                "notice_entry.witnessLocation", "场地展示别名",
                "notice_entry.witnessDate", "日期待确认",
                "notice_entry.serialNo", "序号别名",
                "notice_entry.onsiteContacts", "联系人别名",
                "notice_entry.contactPhone", "电话别名",
                "cust_attend.remark", "仅导出备注");
        var result = service.generateDocument(notice, templateType, aliases);
        if (templateType == 1)
        {
            try (var workbook = new HSSFWorkbook(new ByteArrayInputStream(result.bytes())))
            {
                var sheet = workbook.getSheet("NOTIFICATION");
                assertEquals("部件别名（转子）", sheet.getRow(9).getCell(3).getStringCellValue());
                assertEquals("序号别名", sheet.getRow(14).getCell(3).getStringCellValue());
                assertEquals("工序展示别名", sheet.getRow(15).getCell(3).getStringCellValue());
                assertEquals("日期待确认", sheet.getRow(16).getCell(3).getStringCellValue());
                assertEquals("场地展示别名", sheet.getRow(17).getCell(3).getStringCellValue());
                assertEquals("供方展示别名", sheet.getRow(8).getCell(3).getStringCellValue());
                assertEquals("如有疑问，请联系：联系人别名 电话别名", sheet.getRow(21).getCell(1).getStringCellValue());
                assertFixedCgnContacts(sheet);
                assertEquals("备注：仅导出备注", sheet.getRow(22).getCell(1).getStringCellValue());
                assertEquals("测试项目", sheet.getRow(7).getCell(3).getStringCellValue(), "原工号仍解析到正确台账");
            }
        }
        else
        {
            try (var document = new HWPFDocument(new ByteArrayInputStream(result.bytes())))
            {
                var tables = new TableIterator(document.getRange());
                assertTrue(tables.hasNext());
                var table = tables.next();
                assertTrue(table.getRow(7).getCell(0).text().startsWith("部件别名（转子）"));
                assertTrue(table.getRow(7).getCell(1).text().startsWith("序号别名"));
                assertTrue(table.getRow(7).getCell(2).text().startsWith("日期待确认"));
                assertTrue(table.getRow(7).getCell(3).text().startsWith("工序展示别名"));
                assertTrue(table.getRow(2).getCell(1).text().startsWith("供方展示别名"));
                assertTrue(table.getRow(2).getCell(3).text().startsWith("场地展示别名"));
                assertTrue(table.getRow(9).getCell(0).text().startsWith("备注：仅导出备注"));
                assertTrue(table.getRow(10).getCell(0).text().startsWith("联系人：联系人别名 电话别名"));
                assertTrue(table.getRow(1).getCell(1).text().startsWith("测试项目"));
            }
        }
        assertEquals(before, com.alibaba.fastjson2.JSON.toJSONString(notice));
        assertEquals("开工先决条件检查", internalPlans.selectInternalWitnessPlanById(10L).getWitnessPointName());
        verify(agreements, never()).selectSupervisionAgreementsByJobNo("显示工号");
        // 下次下载不传别名，恢复原值，证明没有缓存或污染本单。
        var next = service.generateDocument(notice, templateType);
        if (templateType == 1)
        {
            try (var workbook = new HSSFWorkbook(new ByteArrayInputStream(next.bytes())))
            { assertEquals("转子加工", workbook.getSheetAt(0).getRow(9).getCell(3).getStringCellValue()); }
        }
        else
        {
            try (var document = new HWPFDocument(new ByteArrayInputStream(next.bytes())))
            {
                var tables = new TableIterator(document.getRange());
                assertTrue(tables.hasNext());
                assertTrue(tables.next().getRow(7).getCell(0).text().startsWith("转子加工"));
            }
        }
    }

    /** 单独修改每个别名，逐格比较真实文件，防止序号泄漏到见证点或其它字段。 */
    @ParameterizedTest(name = "模板 {0} 每个别名只改自己的展示槽位")
    @ValueSource(ints = { 0, 1, 2 })
    void eachAliasChangesOnlyItsTemplateSlot(int templateType) throws Exception
    {
        var notice = noticeWithCgnSource();
        notice.setNoticeNo("原通知编号");
        notice.setSupplierName("原供方");
        notice.setRemark("原备注");
        notice.setFormJson("{\"witnessLocation\":\"金工工区\",\"onsiteContacts\":\"原联系人\",\"contactPhone\":\"12345\"}");
        String before = com.alibaba.fastjson2.JSON.toJSONString(notice);
        var original = documentCells(service.generateDocument(notice, templateType));
        for (String field : List.of("noticeNo", "jobNo", "componentName", "witnessPoint", "supplierName",
                "witnessLocation", "witnessDate", "serialNo", "mqcpNo", "onsiteContacts", "contactPhone", "remark"))
        {
            String key = "remark".equals(field) ? "cust_attend.remark" : "notice_entry." + field;
            String value = "别名_" + field;
            if ("jobNo".equals(field) || "mqcpNo".equals(field) || ("noticeNo".equals(field) && templateType != 1))
            {
                assertThrows(com.liangyu.common.exception.ServiceException.class,
                        () -> service.generateDocument(notice, templateType, java.util.Map.of(key, value)));
                continue;
            }
            var expected = new java.util.LinkedHashMap<>(original);
            String slot = switch (field) {
                case "noticeNo" -> templateType == 1 ? "2:5" : null;
                case "jobNo" -> null; // 不支持的别名已在上方断言拒绝。
                case "componentName" -> templateType == 1 ? "9:3" : "7:0";
                case "witnessPoint" -> templateType == 1 ? "15:3" : "7:3";
                case "supplierName" -> templateType == 1 ? "8:3" : "2:1";
                case "witnessLocation" -> templateType == 1 ? "17:3" : "2:3";
                case "witnessDate" -> templateType == 1 ? "16:3" : "7:2";
                case "serialNo", "mqcpNo" -> templateType == 1 ? "14:3" : "7:1";
                case "onsiteContacts", "contactPhone" -> templateType == 1 ? "21:1" : "10:0";
                case "remark" -> templateType == 1 ? "22:1" : "9:0";
                default -> throw new AssertionError(field);
            };
            String rendered = switch (field) {
                case "onsiteContacts" -> (templateType == 1 ? "如有疑问，请联系：" : "联系人：") + value + " 12345";
                case "contactPhone" -> (templateType == 1 ? "如有疑问，请联系：" : "联系人：") + "原联系人 " + value;
                case "remark" -> "备注：" + value;
                default -> value;
            };
            if (slot != null) expected.put(slot, rendered);
            var generated = service.generateDocument(notice, templateType, java.util.Map.of(key, value));
            assertEquals(expected, documentCells(generated), "别名串入其它字段或未完整替换：" + key);
            assertEquals(before, com.alibaba.fastjson2.JSON.toJSONString(notice));
        }
    }

    private java.util.Map<String, String> documentCells(SfWitnessNoticeGenerationService.GeneratedDocument generated) throws Exception
    {
        var cells = new java.util.LinkedHashMap<String, String>();
        if (".xls".equals(generated.extension()))
        {
            try (var workbook = new HSSFWorkbook(new ByteArrayInputStream(generated.bytes())))
            {
                for (var row : workbook.getSheetAt(0)) for (var cell : row)
                    cells.put(row.getRowNum() + ":" + cell.getColumnIndex(), cell.toString());
            }
        }
        else
        {
            try (var document = new HWPFDocument(new ByteArrayInputStream(generated.bytes())))
            {
                var tables = new TableIterator(document.getRange());
                assertTrue(tables.hasNext());
                var table = tables.next();
                for (int r = 0; r < table.numRows(); r++) for (int c = 0; c < table.getRow(r).numCells(); c++)
                    cells.put(r + ":" + c, table.getRow(r).getCell(c).text().replaceAll("[\\r\\u0007]+$", ""));
            }
        }
        return cells;
    }

    @Test
    void blankAliasesPreserveOriginalAndUnrelatedFieldsWithSameTextStayUnchanged() throws Exception
    {
        var notice = noticeWithCgnSource();
        notice.setSupplierName(notice.getComponentName());
        assertThrows(ServiceException.class, () -> service.generateDocument(notice, 1,
                java.util.Map.of("exec_entry.executionDate", "不应覆盖通知日期")));
        var result = service.generateDocument(notice, 1, java.util.Map.of(
                "notice_entry.componentName", "只改部件", "notice_entry.witnessLocation", "   ",
                "exec_entry.executionDate", "   "));
        try (var workbook = new HSSFWorkbook(new ByteArrayInputStream(result.bytes())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("只改部件", sheet.getRow(9).getCell(3).getStringCellValue());
            assertEquals("转子加工", sheet.getRow(8).getCell(3).getStringCellValue());
            assertEquals("金工工区", sheet.getRow(17).getCell(3).getStringCellValue());
            assertEquals("2026-11-27", sheet.getRow(16).getCell(3).getStringCellValue());
        }
    }

    @Test
    void rejectsInvalidAliasRequestsBeforeSourceQueries()
    {
        var notice = new SfWitnessNotice();
        assertThrows(ServiceException.class, () -> service.generateDocument(notice, 0, java.util.Map.of("jobNo", "bad key")));
        assertThrows(ServiceException.class, () -> service.generateDocument(notice, 0, java.util.Map.of("notice_entry.componentName", "长".repeat(501))));
        assertThrows(ServiceException.class, () -> service.generateDocument(notice, 0, java.util.Map.of("notice_entry.componentName", "bad\u0007value")));
        verifyNoInteractions(internalPlans, nuclearPlans, agreements, notices);
    }

    @Test
    void documentRequestBindsAliasAndDateWithoutAddingAliasToBusinessEntity()
    {
        var mapper = tools.jackson.databind.json.JsonMapper.builder().build();
        var request = mapper.readValue("""
                {"noticeId":42,"witnessDate":"2026-11-23","documentAliases":{"notice_entry.witnessDate":"待确认","notice_entry.componentName":"新部件"}}
                """, com.liangyu.system.domain.vo.SfWitnessNoticeDocumentRequest.class);
        assertEquals(42L, request.getNoticeId());
        assertEquals("2026-11-23", DateUtils.parseDateToStr("yyyy-MM-dd", request.getWitnessDate()));
        assertEquals("待确认", request.getDocumentAliases().get("notice_entry.witnessDate"));
        assertThrows(NoSuchMethodException.class, () -> SfWitnessNotice.class.getMethod("getDocumentAliases"));
    }

    @Test
    void serialAndNoticeNumberAliasesUseExistingSlotsAndUnsupportedJobAliasIsRejected() throws Exception
    {
        var notice = noticeWithCgnSource();
        var aliases = java.util.Map.of("notice_entry.noticeNo", "DISPLAY-NO", "notice_entry.serialNo", "DISPLAY-SEQ",
                "notice_entry.componentName", "=1+1");
        var result = service.generateDocument(notice, 1, aliases);
        try (var workbook = new HSSFWorkbook(new ByteArrayInputStream(result.bytes())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("DISPLAY-NO", sheet.getRow(2).getCell(5).getStringCellValue());
            assertEquals("DISPLAY-SEQ", sheet.getRow(14).getCell(3).getStringCellValue());
            assertEquals(CellType.STRING, sheet.getRow(9).getCell(3).getCellType());
            assertEquals("=1+1", sheet.getRow(9).getCell(3).getStringCellValue(), "别名按普通文本写入，不解释为公式");
        }
        notice.setNoticeNo(null);
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        assertThrows(com.liangyu.common.exception.ServiceException.class,
                () -> service.generate(notice, 1, java.util.Map.of("notice_entry.jobNo", "DISPLAY-JOB"), response));
        assertEquals(0, response.getContentAsByteArray().length);
        service.generate(notice, 1, response);
        assertTrue(response.getHeader("Content-Disposition").contains("JOB-001.xls"));
        assertEquals("JOB-001", notice.getJobNo());
        verify(agreements, never()).selectSupervisionAgreementsByJobNo("DISPLAY-JOB");
    }

    @ParameterizedTest(name = "模板 {0} 使用序号55、见证点66，MQCP不参与")
    @ValueSource(ints = { 0, 1, 2 })
    void numericAliasesUseSerialOnlyAndNeverJoinOperationDescription(int templateType) throws Exception
    {
        var notice = noticeWithCgnSource();
        notice.setSerialNo("原序号");
        notice.setFormJson("{\"mqcpNo\":\"00\",\"witnessLocation\":\"原地点\"}");
        String before = com.alibaba.fastjson2.JSON.toJSONString(notice);
        var aliases = java.util.Map.of("notice_entry.componentName", "22", "notice_entry.serialNo", "55",
                "notice_entry.witnessPoint", "66", "notice_entry.witnessLocation", "88",
                "notice_entry.onsiteContacts", "99", "notice_entry.contactPhone", "111", "notice_entry.witnessDate", "222");
        var cells = documentCells(service.generateDocument(notice, templateType, aliases));
        assertEquals("55", cells.get(templateType == 1 ? "14:3" : "7:1"));
        assertEquals("66", cells.get(templateType == 1 ? "15:3" : "7:3"));
        assertEquals("22", cells.get(templateType == 1 ? "9:3" : "7:0"));
        assertEquals("222", cells.get(templateType == 1 ? "16:3" : "7:2"));
        assertEquals("88", cells.get(templateType == 1 ? "17:3" : "2:3"));
        assertEquals((templateType == 1 ? "如有疑问，请联系：" : "联系人：") + "99 111", cells.get(templateType == 1 ? "21:1" : "10:0"));
        var restored = documentCells(service.generateDocument(notice, templateType));
        assertEquals("原序号", restored.get(templateType == 1 ? "14:3" : "7:1"));
        notice.setSerialNo(null);
        assertEquals("", documentCells(service.generateDocument(notice, templateType)).get(templateType == 1 ? "14:3" : "7:1"));
        notice.setSerialNo("原序号");
        for (String unsupported : List.of("productType", "jobNo", "projectManager", "planProcess", "mqcpNo"))
            assertThrows(com.liangyu.common.exception.ServiceException.class,
                    () -> service.generateDocument(notice, templateType, java.util.Map.of("notice_entry." + unsupported, "不应输出")));
        assertEquals(before, com.alibaba.fastjson2.JSON.toJSONString(notice));
    }

    private List<Object> fontAppearance(HSSFFont font)
    {
        return List.of(font.getFontName(), font.getFontHeight(), font.getBold(), font.getItalic(),
                font.getStrikeout(), font.getTypeOffset(), font.getUnderline(), font.getCharSet());
    }

    private List<Object> printSettings(HSSFPrintSetup print)
    {
        return List.of(print.getPaperSize(), print.getScale(), print.getPageStart(), print.getFitWidth(),
                print.getFitHeight(), print.getOptions(), print.getHResolution(), print.getVResolution(),
                print.getHeaderMargin(), print.getFooterMargin(), print.getCopies());
    }

    private void assertLayout(HSSFWorkbook template, HSSFWorkbook exported)
    {
        HSSFSheet before = template.getSheet("NOTIFICATION");
        HSSFSheet after = exported.getSheet("NOTIFICATION");
        assertEquals(before.getMergedRegions().stream().map(region -> region.formatAsString()).toList(),
                after.getMergedRegions().stream().map(region -> region.formatAsString()).toList());
        assertEquals(template.getNumCellStyles(), exported.getNumCellStyles());
        for (int i = 0; i < template.getNumCellStyles(); i++)
            assertArrayEquals(template.getInternalWorkbook().getExFormatAt(i).serialize(),
                    exported.getInternalWorkbook().getExFormatAt(i).serialize(), "保留边框、对齐和单元格样式 " + i);
        assertEquals(before.getDefaultRowHeight(), after.getDefaultRowHeight());
        assertEquals(before.getDefaultColumnWidth(), after.getDefaultColumnWidth());
        for (int column = 0; column < 256; column++)
        {
            assertEquals(before.getColumnWidth(column), after.getColumnWidth(column));
            assertEquals(before.isColumnHidden(column), after.isColumnHidden(column));
        }
        for (var row : before)
        {
            var target = after.getRow(row.getRowNum());
            assertNotNull(target);
            assertEquals(row.getHeight(), target.getHeight());
            for (var cell : row)
                assertEquals(cell.getCellStyle().getIndex(), target.getCell(cell.getColumnIndex()).getCellStyle().getIndex());
        }
        assertEquals(printSettings(before.getPrintSetup()), printSettings(after.getPrintSetup()));
        for (short margin = 0; margin < 6; margin++) assertEquals(before.getMargin(margin), after.getMargin(margin));
        assertEquals(template.getPrintArea(template.getSheetIndex(before)), exported.getPrintArea(0));
        assertEquals(before.getFitToPage(), after.getFitToPage());
        assertEquals(before.getAutobreaks(), after.getAutobreaks());
    }
}

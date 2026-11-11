package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SysUserMapper;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.UnderlinePatterns;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletResponse;

/** 固定模板、真实办理人、轮次有效性和缺签阻断回归；不连接数据库或启动服务。 */
class SfQualityMonitorReleaseDocumentServiceTest
{
    @TempDir Path directory;
    private final ISfQualityMonitorReleaseService releases = mock(ISfQualityMonitorReleaseService.class);
    private final ISysWorkflowInstanceService workflows = mock(ISysWorkflowInstanceService.class);
    private final SysUserMapper users = mock(SysUserMapper.class);
    private final SysUserSignatureService signatures = mock(SysUserSignatureService.class);
    private final SfQualityMonitorReleaseDocumentService service =
            new SfQualityMonitorReleaseDocumentService(releases, workflows, users, signatures);
    private SfQualityMonitorRelease release;
    private SysWorkflowInstance instance;
    private List<SysWorkflowTask> tasks;
    private List<SysWorkflowLog> logs;

    @BeforeEach
    void setup() throws Exception
    {
        release = new SfQualityMonitorRelease();
        release.setReleaseId(10L);
        release.setWorkflowInstanceId(20L);
        release.setReleaseNo("QMJZ-20261109-001");
        release.setContractNo("合同-001");
        release.setBoxNo("BOX-007");
        release.setFormJson("""
                {"data":{"productName":"测试发电机", "monitorPreparationDate":"2026-11-08",
                  "monitorConclusion":"符合要求，准予放行", "packingListRows":[
                    {"unit":"套", "quantity":"001.00", "description":"不得填入", "remark":"不得填入"},
                    {"unit":"件", "quantity":"2"}, {"unit":"组", "quantity":"3"}]}}
                """);
        instance = new SysWorkflowInstance();
        instance.setInstanceId(20L);
        instance.setBusinessId(10L);
        instance.setFormKey(BusinessFormKey.QUALITY_RELEASE.code());
        instance.setInstanceStatus(0);
        instance.setCurrentNodeIndex(5);
        instance.setCurrentNodeRound(6);
        tasks = new ArrayList<>(List.of(task(30L, 101L, 5, 1)));
        logs = new ArrayList<>(List.of(log(30L, 101L, 5, 1)));
        when(releases.selectQualityMonitorReleaseById(10L, 999L)).thenReturn(release);
        when(workflows.selectWorkflowInstanceById(20L)).thenReturn(instance);
        when(workflows.selectWorkflowTaskHistory(20L)).thenAnswer(call -> tasks);
        when(workflows.selectWorkflowLogsByInstanceId(20L)).thenAnswer(call -> logs);
        addSignature(101L);
    }

    private SysWorkflowTask task(Long taskId, Long userId, int round, int status)
    {
        SysWorkflowTask task = new SysWorkflowTask();
        task.setTaskId(taskId); task.setInstanceId(20L); task.setRecordType(0);
        task.setNodeCode("APPROVAL_CONFIRM"); task.setNodeIndex(4); task.setNodeRound(round);
        task.setTaskStatus(status); task.setAssigneeUserId(userId); task.setSignMode(0);
        return task;
    }

    private SysWorkflowLog log(Long taskId, Long userId, int round, int result)
    {
        SysWorkflowLog log = new SysWorkflowLog();
        log.setLogId(taskId); log.setTaskId(taskId); log.setInstanceId(20L);
        log.setNodeCode("APPROVAL_CONFIRM"); log.setNodeIndex(4); log.setNodeRound(round);
        log.setRecordType(0); log.setOperatorType(0); log.setEventType(2); log.setResultType(result);
        log.setOperatorUserId(userId); log.setOperatorUserName("办理人" + userId);
        // UTC日与北京时间日不同，必须显示北京时间日期。
        log.setOperateTime(Date.from(Instant.parse("2026-11-08T18:30:00Z")));
        return log;
    }

    private Path addSignature(Long userId) throws Exception
    {
        Path path = directory.resolve(userId + ".png");
        BufferedImage image = new BufferedImage(160, 45, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        graphics.setColor(Color.BLACK); graphics.drawString("Signer " + userId, 5, 28); graphics.dispose();
        ImageIO.write(image, "png", path.toFile());
        SysUser user = new SysUser(); user.setUserId(userId); user.setSignatureFileName(userId + ".png");
        when(users.selectUserById(userId)).thenReturn(user);
        when(signatures.resolveStoredSignature(userId + ".png")).thenReturn(path);
        return path;
    }

    @Test
    void fillsConfirmedFieldsPreservesChecksAndRemovesExamples() throws Exception
    {
        byte[] bytes = service.generateDocument(release);
        try (XWPFDocument result = new XWPFDocument(new ByteArrayInputStream(bytes));
                InputStream input = new ClassPathResource("templates/quality-monitor-release.docx").getInputStream();
                XWPFDocument template = new XWPFDocument(input))
        {
            XWPFTable main = result.getTables().get(0);
            assertEquals("合同-001", main.getRow(0).getCell(1).getText());
            assertEquals("", main.getRow(0).getCell(3).getText());
            assertEquals("测试发电机", main.getRow(3).getCell(1).getText());
            assertTrue(result.getParagraphs().stream().anyMatch(p -> p.getText().contains("2026年11月8日")));
            for (int row : new int[] {7,8,9,10,11,12,14,15,16,17,18,19,20,24})
                assertEquals(template.getTables().get(0).getRow(row).getCtRow().xmlText(), main.getRow(row).getCtRow().xmlText());
            assertEquals(template.getDocument().getBody().getSectPr().xmlText(), result.getDocument().getBody().getSectPr().xmlText());
            for (int row : new int[] {13, 21})
            {
                String content = main.getRow(row).getCell(0).getText();
                assertEquals(row == 13, content.contains("2026-11-09"));
                assertFalse(content.contains("/            "));
                var cell = main.getRow(row).getCell(0);
                var reference = template.getTables().get(0).getRow(row).getCell(0);
                assertEquals(3, cell.getParagraphs().size(), "签字区必须保留结论、左右签字、左右日期三段");
                assertEquals(template.getTables().get(0).getRow(row).getCtRow().getTrPr().xmlText(),
                        main.getRow(row).getCtRow().getTrPr().xmlText(), "保留模板原行高");
                for (int paragraph = 0; paragraph < 3; paragraph++)
                    assertEquals(reference.getParagraphs().get(paragraph).getCTP().getPPr().xmlText(),
                            cell.getParagraphs().get(paragraph).getCTP().getPPr().xmlText(), "保留段落字体、缩进、行距");
                assertEquals(template.getTables().get(0).getRow(13).getCell(0).getParagraphs().get(1).getText().split("监装人")[0].replaceFirst("：  ", "："),
                        cell.getParagraphs().get(1).getText().split("监装人")[0]);
                assertEquals(template.getTables().get(0).getRow(13).getCell(0).getParagraphs().get(2).getText().split("日期")[0],
                        cell.getParagraphs().get(2).getText().split("日期")[0]);
                assertTrue(cell.getParagraphs().get(1).getText().contains("分/供应商人员（签字）"));
                assertTrue(cell.getParagraphs().get(1).getText().contains("监装人2（签字）"));
                assertFalse(cell.getParagraphs().get(1).getText().contains("日期"));
                assertTrue(cell.getParagraphs().get(2).getText().contains("日期"));
                assertEquals(row == 13, cell.getParagraphs().get(2).getText().contains("2026-11-09"));
                assertEquals(row == 13 ? 1 : 0, main.getRow(row).getCell(0).getParagraphs().stream()
                        .flatMap(p -> p.getRuns().stream()).mapToInt(r -> r.getEmbeddedPictures().size()).sum());
            }
            String loadingSignature = main.getRow(21).getCell(0).getParagraphs().get(1).getText();
            assertTrue(loadingSignature.substring(loadingSignature.lastIndexOf("：") + 1).replace('\u00a0', ' ').isBlank(), "装车区监装人签名槽位留空");
            String loadingDate = main.getRow(21).getCell(0).getParagraphs().get(2).getText();
            assertTrue(loadingDate.substring(loadingDate.lastIndexOf("：") + 1).replace('\u00a0', ' ').isBlank(), "装车区监装人日期槽位留空");
            assertTrue(main.getRow(13).getCell(0).getText().contains("符合要求，准予放行"));
            assertEquals("", main.getRow(22).getCell(1).getText());
            assertEquals(2, result.getTables().get(1).getNumberOfRows());
            assertEquals("BOX-007", result.getTables().get(1).getRow(1).getCell(1).getText());
            assertEquals("", result.getTables().get(1).getRow(1).getCell(2).getText());
            XWPFTable items = result.getTables().get(2);
            assertEquals(4, items.getNumberOfRows());
            assertEquals("套", items.getRow(1).getCell(7).getText());
            assertEquals("001.00", items.getRow(1).getCell(8).getText());
            assertEquals("3", items.getRow(3).getCell(8).getText());
            assertEquals("", items.getRow(1).getCell(5).getText());
            String all = result.getParagraphs().stream().map(p -> p.getText()).reduce("", String::concat)
                    + result.getTables().stream().map(XWPFTable::getText).reduce("", String::concat);
            for (String sample : List.of("2032", "2033", "李璇", "马毅", "福建漳州", "1570", "19163TG000007", "不得填入"))
                assertFalse(all.contains(sample), sample);
        }
        Path evidence = Path.of("target/quality-monitor-release-evidence/filled.docx");
        Files.createDirectories(evidence.getParent()); Files.write(evidence, bytes);
    }

    @Test
    void emptyLoadingSignatureAndDateUnderlinesMatchSupplierSlots() throws Exception
    {
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(service.generateDocument(release))))
        {
            var loading = document.getTables().get(0).getRow(21).getCell(0);
            for (int index : new int[] {1, 2})
            {
                XWPFParagraph paragraph = loading.getParagraphs().get(index);
                String text = paragraph.getText();
                int leftStart = text.indexOf("：") + 1;
                int leftEnd = index == 1 ? text.indexOf("监装人") : text.lastIndexOf("日期");
                String left = underlinedText(paragraph, leftStart, leftEnd);
                String right = underlinedText(paragraph, text.lastIndexOf("：") + 1, text.length());
                assertFalse(left.isEmpty());
                assertEquals(left.length(), right.length(), "装车区右侧空白下划线应与左侧等长");
                assertTrue(right.replace('\u00a0', ' ').isBlank(), "空白槽位不能包含示例值");
                assertTrue(right.chars().allMatch(character -> character == '\u00a0'), "段尾空位必须保持可见下划线");
            }
        }
    }

    private String underlinedText(XWPFParagraph paragraph, int start, int end)
    {
        StringBuilder text = new StringBuilder();
        int offset = 0;
        for (var run : paragraph.getRuns())
        {
            String value = run.text();
            int next = offset + value.length();
            if (next > start && offset < end && run.getUnderline() == UnderlinePatterns.SINGLE)
                text.append(value, Math.max(0, start - offset), Math.min(value.length(), end - offset));
            offset = next;
        }
        return text.toString();
    }

    @Test
    void emptyItemsKeepOneBlankRow() throws Exception
    {
        JSONObject root = JSON.parseObject(release.getFormJson());
        root.getJSONObject("data").remove("packingListRows"); release.setFormJson(root.toJSONString());
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(service.generateDocument(release))))
        {
            assertEquals(3, document.getTables().get(0).getRow(13).getCell(0).getParagraphs().size());
            assertEquals(2, document.getTables().get(2).getNumberOfRows());
            assertTrue(document.getTables().get(2).getRow(1).getTableCells().stream().allMatch(c -> c.getText().isEmpty()));
        }
    }

    @Test
    void countersignIncludesEveryActualOperatorInSameRound() throws Exception
    {
        addSignature(102L);
        tasks.add(task(31L, 102L, 5, 1)); tasks.forEach(t -> t.setSignMode(1));
        logs.get(0).setResultType(0); logs.add(log(31L, 102L, 5, 1));
        logs.get(1).setOperateTime(Date.from(Instant.parse("2026-11-09T18:30:00Z")));
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(service.generateDocument(release))))
        {
            assertEquals(3, document.getTables().get(0).getRow(13).getCell(0).getParagraphs().size());
            assertEquals(2, document.getTables().get(0).getRow(13).getCell(0).getParagraphs().stream()
                    .flatMap(p -> p.getRuns().stream()).mapToInt(r -> r.getEmbeddedPictures().size()).sum());
            var loadingCell = document.getTables().get(0).getRow(21).getCell(0);
            assertTrue(loadingCell.getParagraphs().stream().flatMap(p -> p.getRuns().stream())
                    .allMatch(run -> run.getEmbeddedPictures().isEmpty()));
            String loadingDate = loadingCell.getParagraphs().get(2).getText();
            assertTrue(loadingDate.substring(loadingDate.lastIndexOf("：") + 1).replace('\u00a0', ' ').isBlank());
            assertTrue(document.getTables().get(0).getRow(13).getCell(0).getParagraphs().get(2)
                    .getText().contains("2026-11-09 / 2026-11-10"));
        }
    }

    @Test
    void ignoresOtherNodeAndOldRoundAndUsesActualOperatorRatherThanAssignee() throws Exception
    {
        // 转办后的真实日志为101，不能使用任务分配名单999或后续监装审批的人员。
        tasks.get(0).setAssigneeUserId(999L);
        tasks.add(task(5L, 888L, 2, 1)); logs.add(log(5L, 888L, 2, 1));
        SysWorkflowLog later = log(99L, 777L, 9, 1); later.setNodeCode("MONITOR_APPROVAL_CONFIRM"); logs.add(later);
        service.generateDocument(release);
        verify(users).selectUserById(101L);
        verify(users, never()).selectUserById(999L); verify(users, never()).selectUserById(888L);
        verify(users, never()).selectUserById(777L);
    }

    @Test
    void pendingReapprovalAndReturnBeforeApprovalCannotReuseOldSignature()
    {
        tasks.add(task(40L, 101L, 7, 0));
        assertTrue(assertThrows(ServiceException.class, () -> service.generateDocument(release)).getMessage().contains("尚未完成"));
        tasks.remove(1); instance.setCurrentNodeIndex(0); instance.setCurrentNodeRound(7);
        assertTrue(assertThrows(ServiceException.class, () -> service.generateDocument(release)).getMessage().contains("已退回"));
    }

    @Test
    void partialCountersignRejectedAndCancelledRoundsAreBlocked()
    {
        tasks.add(task(31L, 102L, 5, 0));
        assertThrows(ServiceException.class, () -> service.generateDocument(release));
        tasks.get(1).setTaskStatus(2); assertThrows(ServiceException.class, () -> service.generateDocument(release));
        tasks.forEach(t -> t.setTaskStatus(3)); assertThrows(ServiceException.class, () -> service.generateDocument(release));
    }

    @Test
    void noInstanceOrLogsCannotExport()
    {
        release.setWorkflowInstanceId(null); assertThrows(ServiceException.class, () -> service.generateDocument(release));
        release.setWorkflowInstanceId(20L); logs.clear(); assertThrows(ServiceException.class, () -> service.generateDocument(release));
    }

    @Test
    void completedReapprovalUsesOnlyNewRoundSignatures() throws Exception
    {
        addSignature(102L);
        tasks.add(task(40L, 102L, 7, 1)); logs.add(log(40L, 102L, 7, 4));
        logs.get(1).setOperateTime(Date.from(Instant.parse("2026-11-11T18:30:00Z")));
        instance.setInstanceStatus(1); instance.setCurrentNodeIndex(4);
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(service.generateDocument(release))))
        {
            var loadingCell = document.getTables().get(0).getRow(21).getCell(0);
            assertTrue(loadingCell.getParagraphs().stream().flatMap(p -> p.getRuns().stream())
                    .allMatch(run -> run.getEmbeddedPictures().isEmpty()));
            String loadingDate = loadingCell.getParagraphs().get(2).getText();
            assertTrue(loadingDate.substring(loadingDate.lastIndexOf("：") + 1).replace('\u00a0', ' ').isBlank());
            String packingDate = document.getTables().get(0).getRow(13).getCell(0).getParagraphs().get(2).getText();
            assertTrue(packingDate.contains("2026-11-12"));
            assertFalse(packingDate.contains("2026-11-09"));
        }
        verify(users).selectUserById(102L); verify(users, never()).selectUserById(101L);
    }

    @Test
    void cancelledInstanceAndSystemOrBaselineLogsCannotSign()
    {
        instance.setInstanceStatus(4); assertThrows(ServiceException.class, () -> service.generateDocument(release));
        instance.setInstanceStatus(0); logs.get(0).setOperatorType(1);
        assertThrows(ServiceException.class, () -> service.generateDocument(release));
        logs.get(0).setOperatorType(0); logs.get(0).setRecordType(1);
        assertThrows(ServiceException.class, () -> service.generateDocument(release));
    }

    @Test
    void missingSignatureStopsBeforeAnyFileResponse()
    {
        SysUser user = new SysUser(); when(users.selectUserById(101L)).thenReturn(user);
        MockHttpServletResponse response = new MockHttpServletResponse();
        ServiceException error = assertThrows(ServiceException.class, () -> service.exportDocument(10L, 999L, response));
        assertTrue(error.getMessage().contains("办理人101")); assertTrue(error.getMessage().contains("未上传电子签名"));
        assertEquals(0, response.getContentAsByteArray().length); assertNull(response.getContentType());
        verify(users, never()).selectUserById(999L);
    }

    @Test
    void missingUserMissingFileAndCorruptImageAreBlocked() throws Exception
    {
        when(users.selectUserById(101L)).thenReturn(null);
        assertTrue(assertThrows(ServiceException.class, () -> service.generateDocument(release)).getMessage().contains("用户记录不存在"));
        Path path = addSignature(101L); Files.delete(path);
        assertTrue(assertThrows(ServiceException.class, () -> service.generateDocument(release)).getMessage().contains("缺失或损坏"));
        Files.writeString(path, "not a png");
        assertTrue(assertThrows(ServiceException.class, () -> service.generateDocument(release)).getMessage().contains("缺失或损坏"));
    }

    @Test
    void writesDocxOnlyAfterSuccessfulValidation() throws Exception
    {
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.exportDocument(10L, 999L, response);
        assertTrue(response.getHeader("Content-Disposition").contains("QMJZ-20261109-001.docx"));
        assertTrue(response.getContentType().contains("wordprocessingml"));
        assertEquals('P', response.getContentAsByteArray()[0]); assertEquals('K', response.getContentAsByteArray()[1]);
        verify(releases).selectQualityMonitorReleaseById(10L, 999L);
    }

    @Test
    void longContentProducesCompleteRowsAndUnclippedSignatureCells() throws Exception
    {
        JSONObject root = JSON.parseObject(release.getFormJson());
        root.getJSONObject("data").put("productName", "长设备名称".repeat(80));
        root.getJSONObject("data").put("monitorConclusion", "结论文字".repeat(100));
        release.setFormJson(root.toJSONString());
        byte[] bytes = service.generateDocument(release);
        Path evidence = Path.of("target/quality-monitor-release-evidence/long.docx");
        Files.createDirectories(evidence.getParent()); Files.write(evidence, bytes);
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes)))
        {
            assertEquals("长设备名称".repeat(80), document.getTables().get(0).getRow(3).getCell(1).getText());
            assertEquals(1134, document.getTables().get(0).getRow(13).getCtRow().getTrPr().getTrHeightArray(0).getVal().intValue());
        }
    }

    @Test
    void wideTallAndSquareSignaturesKeepAspectRatioAndFitOriginalSlot() throws Exception
    {
        for (int[] size : List.of(new int[] {1600, 80}, new int[] {80, 1600}, new int[] {160, 160}, new int[] {20, 10}))
        {
            Path path = directory.resolve("101.png");
            BufferedImage image = new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_ARGB);
            ImageIO.write(image, "png", path.toFile());
            try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(service.generateDocument(release))))
            {
                for (int row : new int[] {13, 21})
                {
                    var paragraph = document.getTables().get(0).getRow(row).getCell(0).getParagraphs().get(1);
                    if (row == 21)
                    {
                        assertTrue(paragraph.getRuns().stream().allMatch(run -> run.getEmbeddedPictures().isEmpty()));
                        String loadingDate = document.getTables().get(0).getRow(row).getCell(0).getParagraphs().get(2).getText();
                        assertTrue(loadingDate.substring(loadingDate.lastIndexOf("：") + 1).replace('\u00a0', ' ').isBlank());
                        continue;
                    }
                    var picture = paragraph.getRuns().stream().flatMap(run -> run.getEmbeddedPictures().stream()).findFirst().orElseThrow();
                    var extent = picture.getCTPicture().getSpPr().getXfrm().getExt();
                    assertEquals((double) size[0] / size[1], (double) extent.getCx() / extent.getCy(), 0.0001);
                    assertTrue(extent.getCx() <= org.apache.poi.util.Units.toEMU(78));
                    assertTrue(extent.getCy() <= org.apache.poi.util.Units.toEMU(38));
                    assertTrue(extent.getCx() == org.apache.poi.util.Units.toEMU(78)
                            || extent.getCy() == org.apache.poi.util.Units.toEMU(38), "小图也应等比放大至参考显示框");
                    assertTrue(picture.getCTPicture().getNvPicPr().getCNvPicPr().getPicLocks().getNoChangeAspect());
                }
            }
        }
    }

    @Test
    void twoToOneSignatureMatchesReferenceDisplaySize() throws Exception
    {
        BufferedImage image = new BufferedImage(200, 100, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        graphics.setColor(Color.BLACK);
        graphics.drawRect(0, 0, 199, 99);
        graphics.setFont(new java.awt.Font("Serif", java.awt.Font.ITALIC, 30));
        graphics.drawString("Signature", 12, 65);
        graphics.dispose();
        ImageIO.write(image, "png", directory.resolve("101.png").toFile());
        byte[] bytes = service.generateDocument(release);
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes)))
        {
            for (int row : new int[] {13, 21})
            {
                var cell = document.getTables().get(0).getRow(row).getCell(0);
                assertEquals(3, cell.getParagraphs().size());
                assertEquals(row == 13, cell.getParagraphs().get(2).getText().contains("2026-11-09"));
                if (row == 21)
                {
                    assertTrue(cell.getParagraphs().stream().flatMap(p -> p.getRuns().stream())
                            .allMatch(run -> run.getEmbeddedPictures().isEmpty()));
                    continue;
                }
                var picture = cell.getParagraphs().get(1).getRuns().stream()
                        .flatMap(run -> run.getEmbeddedPictures().stream()).findFirst().orElseThrow();
                var extent = picture.getCTPicture().getSpPr().getXfrm().getExt();
                assertEquals(org.apache.poi.util.Units.toEMU(76), extent.getCx());
                assertEquals(org.apache.poi.util.Units.toEMU(38), extent.getCy());
            }
        }
        Path evidence = Path.of("target/quality-monitor-release-evidence/reference-size.docx");
        Files.createDirectories(evidence.getParent()); Files.write(evidence, bytes);
    }
}

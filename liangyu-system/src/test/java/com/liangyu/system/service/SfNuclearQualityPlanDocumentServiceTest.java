package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignatures;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignaturesTest;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.poi.util.Units;
import org.apache.poi.xwpf.usermodel.Document;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

class SfNuclearQualityPlanDocumentServiceTest
{
    @TempDir Path temporary;
    private final ISfNuclearQualityPlanService plans = mock(ISfNuclearQualityPlanService.class);
    private final SfNuclearQualityPlanMapper mapper = mock(SfNuclearQualityPlanMapper.class);
    private final ISysWorkflowInstanceService workflow = mock(ISysWorkflowInstanceService.class);
    private final SysUserMapper users = mock(SysUserMapper.class);
    private final SysUserSignatureService signatures = mock(SysUserSignatureService.class);
    private SfNuclearQualityPlanDocumentService service;
    private SfNuclearQualityPlan current;
    private Path source;
    private String originalProfile;

    @BeforeEach void setup() throws Exception
    {
        originalProfile = LiangYuConfig.getProfile(); new LiangYuConfig().setProfile(temporary.toString());
        Files.createDirectories(temporary.resolve("upload"));
        source = temporary.resolve("upload/source.doc"); Files.write(source, template(false));
        service = new SfNuclearQualityPlanDocumentService(plans, mapper, workflow, users, signatures);
        current = plan(12L, "B", 0, 112L);
        current.setFormJson("{\"data\":{\"planTitle\":\"已编辑的质量计划\",\"internalFileNo\":\"Q0.933.9999\",\"modificationObservation\":\"本版说明\"},\"modRows\":[{\"rev\":\"A\",\"scope\":\"历史说明\"},{\"rev\":\"B\"}]}");
        current.setAttachmentJson("[{\"kind\":\"import\",\"templateType\":0,\"fileName\":\"/profile/upload/source.doc\"}]");
        when(mapper.selectNuclearQualityPlanById(12L)).thenReturn(current);
        SysWorkflowInstance instance = instance(112L, 12L); when(workflow.selectWorkflowInstanceById(112L)).thenReturn(instance);
        when(workflow.selectWorkflowTaskHistory(anyLong())).thenReturn(List.of());
        when(workflow.selectWorkflowLogsByInstanceId(112L)).thenReturn(List.of(
                NuclearQualityPlanWorkflowSignaturesTest.log(1, NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 1),
                NuclearQualityPlanWorkflowSignaturesTest.log(2, NuclearQualityPlanWorkflowSignatures.REVIEW, 2, 2),
                NuclearQualityPlanWorkflowSignaturesTest.log(3, NuclearQualityPlanWorkflowSignatures.APPROVAL, 3, 3),
                NuclearQualityPlanWorkflowSignaturesTest.log(4, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 4),
                NuclearQualityPlanWorkflowSignaturesTest.log(5, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 4)));
        completeHistory(0);
        for (long id = 1; id <= 5; id++)
        {
            SysUser user = new SysUser(); user.setUserId(id); user.setUserName("account" + id); user.setNickName("签名人员" + id);
            SysDept dept = new SysDept(); dept.setDeptName("质控部"); user.setDept(dept); user.setSignatureFileName(id + ".png");
            when(users.selectUserById(id)).thenReturn(user);
            Path image = temporary.resolve(id + ".png"); Files.write(image, image((int) id));
            when(signatures.resolveStoredSignature(id + ".png")).thenReturn(image);
        }
        saveSignatures(current, 112L);
        clearInvocations(workflow);
    }

    private void saveSignatures(SfNuclearQualityPlan plan, long instanceId)
    {
        plan.setFormJson(NuclearQualityPlanWorkflowSignatures.persistForm(plan.getFormJson(),
                NuclearQualityPlanWorkflowSignatures.resolve(instance(instanceId, plan.getPlanId()), List.of(),
                        workflow.selectWorkflowLogsByInstanceId(instanceId)), id -> {
                    SysUser user = new SysUser(); user.setDeptId(7L);
                    SysDept department = new SysDept(); department.setDeptName("办理时部门"); user.setDept(department); return user;
                }));
        JSONObject form = JSON.parseObject(plan.getFormJson());
        JSONObject records = form.getJSONObject("data").getJSONObject(NuclearQualityPlanWorkflowSignatures.RECORDS);
        records.values().forEach(value -> ((com.alibaba.fastjson2.JSONArray)value).forEach(item -> {
            JSONObject row = (JSONObject)item; row.put("userName", "签名人员" + row.getLong("userId"));
        }));
        plan.setFormJson(form.toJSONString());
    }

    @AfterEach void restoreProfile() { new LiangYuConfig().setProfile(originalProfile); }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void cnncCurrentExportsSignatureNamesAndBlankWithoutDatesAndReturnsNonBlockingNotices(boolean manual) throws Exception
    {
        current.setTemplateType(1); current.setPlanScope(0); current.setPreviousPlanId(null);
        if (manual) { current.setCompletionMode(1); current.setWorkflowInstanceId(null); }
        var form = com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest.form(true);
        var records = JSON.parseObject("""
                {"PROCESS_PREPARATION":[{"userName":"编制甲","userId":1,"source":"IMPORT"}],
                 "PROCESS_INTERNAL_REVIEW":[{"userName":"张三","source":"IMPORT","matchIssue":"AMBIGUOUS"}],
                 "PROCESS_INTERNAL_APPROVAL":[{"userName":"李四","source":"IMPORT","matchIssue":"NOT_FOUND"}],
                 "QUALITY_COUNTERSIGN":[{"userName":"会签甲","userId":4,"source":"IMPORT"},
                 {"userName":"缺签名","userId":99,"source":"IMPORT"},{"userName":"","source":"IMPORT"}]}
                """);
        form.getJSONObject("data").put(NuclearQualityPlanWorkflowSignatures.RECORDS, records);
        var noSignature = new SysUser(); noSignature.setUserId(99L); noSignature.setDelFlag("0");
        when(users.selectUserById(99L)).thenReturn(noSignature);
        current.setFormJson(form.toJSONString());
        Files.write(source, com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest.template(true));
        current.setAttachmentJson("[{\"kind\":\"import\",\"templateType\":1,\"fileName\":\"/profile/upload/source.doc\"}]");
        var check = service.checkComplete(12L, 8L, "user", "word");
        assertTrue(check.allowed(), check.reason() + check.warnings()); assertTrue(check.warnings().isEmpty());
        assertTrue(check.notices().stream().anyMatch(notice -> notice.contains("张三因重名")));
        assertTrue(check.notices().stream().anyMatch(notice -> notice.contains("李四因用户不存在")));
        assertTrue(check.notices().stream().anyMatch(notice -> notice.contains("缺签名的电子签名缺失")));
        assertTrue(check.notices().stream().anyMatch(notice -> notice.contains("签字位置留空")));
        Path evidence = Files.createDirectories(Path.of("target/cnnc-import-signatures"));
        var wordResponse = new MockHttpServletResponse(); service.exportComplete(12L, 8L, "user", "word", wordResponse);
        Files.write(evidence.resolve(manual ? "manual.docx" : "workflow.docx"), wordResponse.getContentAsByteArray());
        try (var document = new XWPFDocument(new ByteArrayInputStream(wordResponse.getContentAsByteArray())))
        {
            var cover = document.getTables().get(0);
            var currentRow = cover.getRows().stream().filter(row -> row.getTableCells().size() == 8 && "B".equals(row.getCell(0).getText())).findFirst().orElseThrow();
            assertEquals("张三", currentRow.getCell(4).getText()); assertEquals("李四", currentRow.getCell(6).getText());
            assertEquals("", currentRow.getCell(3).getText());
            assertTrue(currentRow.getCell(2).getParagraphs().stream().flatMap(p -> p.getRuns().stream()).anyMatch(run -> !run.getEmbeddedPictures().isEmpty()));
            assertTrue(cover.getText().contains("缺签名")); assertFalse(cover.getText().contains("旧签名"));
        }
        var pdfResponse = new MockHttpServletResponse(); service.exportComplete(12L, 8L, "user", "pdf", pdfResponse);
        Files.write(evidence.resolve(manual ? "manual.pdf" : "workflow.pdf"), pdfResponse.getContentAsByteArray());
        try (var pdf = org.apache.pdfbox.pdmodel.PDDocument.load(pdfResponse.getContentAsByteArray()))
        {
            String text = new org.apache.pdfbox.text.PDFTextStripper().getText(pdf);
            assertTrue(text.contains("张三")); assertTrue(text.contains("李四")); assertTrue(pdf.getNumberOfPages() > 0);
        }
        assertTrue(service.check(12L, 8L, "user").allowed());
        assertFalse(service.check(12L, 8L, "user").notices().isEmpty());
    }

    @Test void exportUsesSavedNamesDatesAndDepartmentsWithoutReadingWorkflowHistory() throws Exception
    {
        clearInvocations(workflow);
        var response = new MockHttpServletResponse(); service.exportDocument(12L, 8L, "user", response);
        verify(workflow, never()).selectWorkflowLogsByInstanceId(anyLong());
        verify(workflow, never()).selectWorkflowTaskHistory(anyLong());
        try (var document = new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
        { assertTrue(document.getDocument().xmlText().contains("签名人员5")); }
    }

    @ParameterizedTest @ValueSource(ints={0,1})
    void manualCoverHasBlankCurrentSignaturesAndKeepsNormalHistoricalValidation(int template) throws Exception
    {
        current.setCompletionMode(1); current.setWorkflowInstanceId(null); current.setTemplateType(template);
        if (template==1) Files.write(source,template(true));
        current.setAttachmentJson("[{\"kind\":\"import\",\"fileName\":\"/profile/upload/source.doc\"}]");
        completeHistory(template);
        JSONObject form=JSON.parseObject(current.getFormJson());
        form.getJSONObject("data").remove(NuclearQualityPlanWorkflowSignatures.RECORDS);
        if (template==1) form.put("revisionRows",JSON.parseArray("[{\"rev\":\"A\"},{\"rev\":\"B\"}]"));
        current.setFormJson(form.toJSONString());
        var check=service.check(12L,8L,"user"); assertTrue(check.allowed(),check.reason()+check.warnings());
        var output=new MockHttpServletResponse(); service.exportDocument(12L,8L,"user",output);
        assertTrue(output.getContentAsByteArray().length>0);
        var history=mapper.selectNuclearQualityPlanById(11L);
        var old=JSON.parseObject(history.getFormJson()); old.getJSONObject("data").remove(NuclearQualityPlanWorkflowSignatures.RECORDS);
        history.setFormJson(old.toJSONString());
        assertFalse(service.check(12L,8L,"user").allowed());
        assertThrows(ServiceException.class,()->service.exportDocument(12L,8L,"user",new MockHttpServletResponse()));
    }

    @Test void oversizedEngineeringCodeIsBlockedByCheckAndDirectDownload()
    {
        JSONObject form = JSON.parseObject(current.getFormJson());
        form.getJSONObject("data").put("engineeringFileCode", "X".repeat(100)); current.setFormJson(form.toJSONString());
        assertTrue(service.check(12L, 8L, "user").reason().contains("不能截断"));
        assertThrows(ServiceException.class, () -> service.exportDocument(12L, 8L, "user", new MockHttpServletResponse()));
    }

    @ParameterizedTest @ValueSource(ints = {0, 1})
    void supplierUsesSameCanonicalJsonAndKeepsThreeCountersignersWithoutWorkflow(int template) throws Exception
    {
        current.setPlanScope(1); current.setTemplateType(template); current.setPreviousPlanId(null);
        if (template == 1) Files.write(source, template(true));
        current.setAttachmentJson("[{\"kind\":\"import\",\"fileName\":\"/profile/upload/source.doc\"}]");
        JSONObject data = new JSONObject(); data.put("planTitle", "供方签批测试"); data.put("internalFileNo", "SUP-001");
        data.put("workflowSignatures", JSON.parseObject("{\"PROCESS_INTERNAL_REVIEW\":[{\"userName\":\"供方审核\",\"handledDate\":\"2026-11-17\"}],"
                + "\"PROCESS_INTERNAL_APPROVAL\":[{\"userName\":\"供方批准\",\"handledDate\":\"2026-11-18\"}],"
                + "\"QUALITY_COUNTERSIGN\":[{\"userName\":\"会签甲\",\"deptName\":\"一部\",\"handledDate\":\"2026-11-19\"},"
                + "{\"userName\":\"会签乙\",\"deptName\":\"二部\",\"handledDate\":\"2026-11-20\"},{\"userName\":\"会签丙\",\"deptName\":\"三部\"}]}"));
        JSONObject root = new JSONObject(); root.put("data", data); current.setFormJson(root.toJSONString());
        clearInvocations(workflow);
        var response = new MockHttpServletResponse(); service.exportDocument(12L, 8L, "user", response);
        verifyNoInteractions(workflow);
        try (var document = new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            String xml = document.getDocument().xmlText();
            assertTrue(xml.contains("会签甲")); assertTrue(xml.contains("会签乙")); assertTrue(xml.contains("会签丙"));
            assertTrue(xml.contains("供方审核")); assertTrue(xml.contains("2026-11-18"));
            if (template == 1)
            {
                assertTrue(xml.contains("三部")); assertTrue(xml.contains("2026-11-19"));
                var approvalRow = document.getTables().get(0).getRows().stream().filter(row -> row.getTableCells().size() == 8
                        && row.getCell(0).getText().equals("B")).findFirst().orElseThrow();
                assertEquals("供方审核", approvalRow.getCell(4).getText());
            }
            else assertTrue(document.getTables().get(0).getRow(1).getCell(5).getText().contains("会签丙"));
        }
    }

    @ParameterizedTest @ValueSource(ints = {0, 1, 2, 4, 5})
    void onlyNormallyCompletedBusinessAndInstanceCanPrint(int status)
    {
        current.setStatus(status);
        assertFalse(service.check(12L, 8L, "user").allowed());
        assertThrows(ServiceException.class, () -> service.exportDocument(12L, 8L, "user", new MockHttpServletResponse()));
        verify(plans, times(2)).checkNuclearQualityPlanReadAccess(12L, 8L, "user");
    }

    @Test void rechecksInstanceCompletionAndReadAccess()
    {
        when(workflow.selectWorkflowInstanceById(112L)).thenReturn(instance(112L, 99L));
        assertFalse(service.check(12L, 8L, "user").allowed());
        doThrow(new ServiceException("没有查看权限")).when(plans).checkNuclearQualityPlanReadAccess(12L, 8L, "user");
        assertThrows(ServiceException.class, () -> service.check(12L, 8L, "user"));
    }

    @Test void missingSourceTraversalAndBinaryDocAreExplicitlyRejected() throws Exception
    {
        current.setTemplateType(1);
        current.setAttachmentJson("[]");
        assertTrue(service.check(12L, 8L, "user").reason().contains("未保存导入源文件"));
        current.setAttachmentJson("[{\"kind\":\"import\",\"fileName\":\"/profile/upload/../outside.docx\"}]");
        assertFalse(service.check(12L, 8L, "user").allowed());
        current.setAttachmentJson("[{\"kind\":\"import\",\"fileName\":\"/profile/upload/source.doc\"}]");
        Files.write(source, new byte[] {(byte)0xd0,(byte)0xcf,0x11,(byte)0xe0,(byte)0xa1,(byte)0xb1,0x1a,(byte)0xe1,0,0,0,0,0,0,0,0});
        assertTrue(service.check(12L, 8L, "user").reason().contains("旧版二进制 DOC"));
    }

    @Test void cgnExportsCompleteDynamicVersionsOwnDatesWithoutChangingSource() throws Exception
    {
        byte[] original = Files.readAllBytes(source);
        var check = service.check(12L, 8L, "user");
        assertTrue(check.allowed()); assertTrue(check.warnings().isEmpty());
        MockHttpServletResponse response = new MockHttpServletResponse(); service.exportDocument(12L, 8L, "user", response);
        assertTrue(response.getHeader("Content-Disposition").contains(".docx"));
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            XWPFTable table = document.getTables().get(0);
            assertEquals("B", table.getRow(0).getCell(0).getText()); assertEquals("2026-11-12", table.getRow(0).getCell(1).getText());
            assertEquals("A", table.getRow(2).getCell(0).getText()); assertEquals("2024-01-02", table.getRow(2).getCell(1).getText());
            assertEquals("旧版说明", table.getRow(2).getCell(7).getText());
            assertEquals(2, table.getRow(0).getCell(5).getParagraphs().stream().mapToInt(p -> p.getRuns().stream().mapToInt(r -> r.getEmbeddedPictures().size()).sum()).sum());
            String xml = document.getDocument().xmlText();
            assertTrue(xml.contains("已编辑的质量计划")); assertTrue(xml.contains("Q0.933.9999"));
            assertFalse(xml.contains("文件修改记录")); assertFalse(xml.contains("后续正文机密")); assertFalse(xml.contains("旧签名"));
            assertFalse(document.getAllPictures().isEmpty());
        }
        assertArrayEquals(original, Files.readAllBytes(source));
        verify(mapper, never()).updateNuclearQualityPlan(any());
    }

    @ParameterizedTest @ValueSource(strings = {"missing", "invalid", "oversized", "unreadable"})
    void missingOrInvalidSignatureBlocksCheckAndDirectDownload(String problem) throws Exception
    {
        switch (problem)
        {
            case "missing" -> when(signatures.resolveStoredSignature("2.png")).thenReturn(null);
            case "invalid" -> Files.write(temporary.resolve("2.png"), new byte[] {1, 2, 3});
            case "oversized" -> Files.write(temporary.resolve("2.png"), new byte[500 * 1024 + 1]);
            case "unreadable" -> Files.delete(temporary.resolve("2.png"));
            default -> fail("未知签名场景");
        }
        var check = assertCoverBlocked();
        assertTrue(check.warnings().stream().anyMatch(w -> w.contains("版本 B") && w.contains("签名人员2") && w.contains("电子签名缺失")));
    }

    @ParameterizedTest @ValueSource(strings = {"missingVersion", "missingRecord", "missingRows", "duplicateRevision", "mismatchedHistory"})
    void everyCoverWarningBlocksCheckAndDirectDownload(String problem) throws Exception
    {
        switch (problem)
        {
            case "missingVersion" -> when(mapper.selectNuclearQualityPlanById(11L)).thenReturn(null);
            case "missingRecord" -> { var root = JSON.parseObject(current.getFormJson()); root.getJSONObject("data").remove("workflowSignatures"); current.setFormJson(root.toJSONString()); }
            case "missingRows" -> current.setFormJson("{\"data\":{}}");
            case "duplicateRevision" -> when(mapper.selectNuclearQualityPlanById(11L)).thenReturn(plan(11L, "B", 0, 111L));
            case "mismatchedHistory" -> { var old = mapper.selectNuclearQualityPlanById(11L); old.setFormJson("{\"data\":{}}"); }
            default -> fail("未知封面场景");
        }
        assertCoverBlocked();
    }

    @Test void allIssuesAreReturnedTogetherWithoutWritingDownloadResponse() throws Exception
    {
        when(mapper.selectNuclearQualityPlanById(11L)).thenReturn(null);
        when(signatures.resolveStoredSignature("2.png")).thenReturn(null);
        when(signatures.resolveStoredSignature("3.png")).thenReturn(null);
        var check = assertCoverBlocked();
        assertTrue(check.warnings().stream().anyMatch(w -> w.contains("未找到对应历史版本")));
        assertTrue(check.warnings().stream().anyMatch(w -> w.contains("签名人员2")));
        assertTrue(check.warnings().stream().anyMatch(w -> w.contains("签名人员3")));
    }

    @ParameterizedTest @ValueSource(ints = {0, 1})
    void supplierCoverKeepsImportedHistoryWithoutUsingSystemWorkflowSignatures(int template) throws Exception
    {
        Files.write(source, template(template == 1));
        current.setTemplateType(template); current.setPlanScope(1); current.setPreviousPlanId(null);
        current.setAttachmentJson("[{\"kind\":\"import\",\"templateType\":1,\"fileName\":\"/profile/upload/source.doc\"}]");
        current.setFormJson("{\"data\":{\"rev\":\"B\",\"draftedBy\":\"供方本版编写\",\"draftedDate\":\"2026-11-15\",\"externalSignatureRows\":[{\"rev\":\"B\",\"draftedBy\":\"不应覆盖本版\"},{\"rev\":\"A\",\"draftedBy\":\"供方历史编写\",\"draftedDate\":\"2025-01-02\",\"approvedBy\":\"供方历史批准\",\"approvedDate\":\"2025-01-03\",\"modificationObservation\":\"旧版外部说明\"}]}}");
        var response = new MockHttpServletResponse();
        service.exportDocument(12L, 8L, "user", response);
        try (var document = new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            String xml = document.getDocument().xmlText();
            assertTrue(xml.contains("供方本版编写")); assertTrue(xml.contains("供方历史编写"));
            assertTrue(xml.contains(template == 1 ? "2025-01-02" : "2025-01-03")); assertFalse(xml.contains("不应覆盖本版"));
            if (template == 1) assertTrue(document.getAllPictures().isEmpty());
            else assertTrue(xml.contains("旧版外部说明"));
        }
        verify(workflow, never()).selectWorkflowInstanceById(anyLong());
    }

    @Test void downloadRechecksSignatureFileAfterSuccessfulPreflight() throws Exception
    {
        assertTrue(service.check(12L, 8L, "user").allowed());
        Files.delete(temporary.resolve("2.png"));
        var response = new MockHttpServletResponse();
        var error = assertThrows(ServiceException.class, () -> service.exportDocument(12L, 8L, "user", response));
        assertTrue(error.getMessage().contains("签名人员2"));
        assertEquals(0, response.getContentAsByteArray().length);
        assertNull(response.getHeader("Content-Disposition"));
        assertNull(response.getContentType());
    }

    @Test void cnncFillsHeaderBodyAndCountersignersAndExcludesOriginalBody() throws Exception
    {
        Files.write(source, template(true)); current.setTemplateType(1);
        completeHistory(1);
        current.setAttachmentJson("[{\"kind\":\"import\",\"templateType\":1,\"fileName\":\"/profile/upload/source.doc\"}]");
        current.setFormJson("{\"data\":{\"planTitle\":\"新中核标题\",\"fileNo\":\"FILE-99\",\"coverInternalNo\":\"INTERNAL-99\",\"qualityPlanNo\":\"PLAN-99\",\"tableInternalNo\":\"INTERNAL-88\"},\"revisionRows\":[{\"rev\":\"B\"}]}");
        saveSignatures(current, 112L);
        var response = new MockHttpServletResponse(); service.exportDocument(12L, 8L, "user", response);
        try (var document = new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertTrue(document.getHeaderList().get(0).getText().contains("FILE-99"));
            String xml = document.getDocument().xmlText();
            assertTrue(xml.contains("新中核标题")); assertTrue(xml.contains("PLAN-99")); assertTrue(xml.contains("INTERNAL-99"));
            assertFalse(xml.contains("后续正文机密")); assertFalse(xml.contains("旧签名"));
            assertTrue(document.getTables().get(0).getRows().stream().anyMatch(r -> r.getTableCells().stream().anyMatch(c -> c.getText().equals("办理时部门"))));
            var currentRow = document.getTables().get(0).getRows().stream().filter(r -> r.getTableCells().size() == 8 && r.getCell(0).getText().equals("B")).findFirst().orElseThrow();
            assertEquals(8, currentRow.getCell(3).getParagraphs().get(0).getRuns().get(0).getFontSize());
        }
    }

    @Test void oldCgnHeaderPollutionDoesNotLoseActualBodyRevisionHistory() throws Exception
    {
        current.setPreviousPlanId(11L);
        current.setFormJson("{\"data\":{\"coverRev\":\"B\"},\"modRows\":[{\"rev\":\"A\"},{\"rev\":\"B\"}]}");
        SfNuclearQualityPlan old = plan(11L, "日期Date", 0, 111L); old.setVersionRootId(12L);
        old.setFormJson("{\"data\":{\"coverRev\":\"A\",\"qualityPlanRev\":\"日期Date\"}}");
        when(mapper.selectNuclearQualityPlanById(11L)).thenReturn(old);
        when(workflow.selectWorkflowInstanceById(111L)).thenReturn(instance(111L, 11L));
        saveSignatures(current, 112L); saveSignatures(old, 111L);
        var check = service.check(12L, 8L, "user");
        assertTrue(check.allowed());
        assertFalse(check.warnings().stream().anyMatch(warning -> warning.contains("未找到对应历史版本")));
    }

    @Test void versionRowCountIsNotLimitedByTemplatePlaceholders() throws Exception
    {
        var revisions = new java.util.ArrayList<NuclearQualityPlanCoverWord.Revision>();
        for (int i = 16; i >= 1; i--) revisions.add(new NuclearQualityPlanCoverWord.Revision("V" + i, "", "说明" + i, Map.of()));
        byte[] generated = NuclearQualityPlanCoverWord.generate(template(false), false, JSON.parseObject("{\"planTitle\":\"动态行\",\"internalFileNo\":\"Q001\"}"), revisions, List.of());
        try (var document = new XWPFDocument(new ByteArrayInputStream(generated)))
        {
            var rows = document.getTables().get(0).getRows();
            assertEquals("V16", rows.get(0).getCell(0).getText());
            assertEquals("V1", rows.get(15).getCell(0).getText());
            assertEquals(21, rows.size());
            assertFalse(document.getDocument().xmlText().contains("文件修改记录"));
        }
    }

    @Test void numberedPlaceholdersAndRepeatedMetadataAreSkippedAndIncompleteImportCanBeCompletedLater() throws Exception
    {
        var importer = new SfNuclearQualityPlanServiceImpl();
        try (var document = new XWPFDocument())
        {
            var table = document.createTable(); table.removeRow(0);
            row(table, "制造工序Process", "转子加工");
            row(table, "序号SL.No", "工序描述Procedure Description", "适用文件Applicable Document", "", "", "通知点", "", "", "", "", "");
            row(table, "1", "正常工序", "", "", "", "W", "", "", "", "", "");
            row(table, "2", "", "", "", "", "", "", "", "", "", "");
            row(table, "", "", "工号Job No.", "");
            var bytes = new ByteArrayOutputStream(); document.write(bytes);
            var file = new MockMultipartFile("file", "模板.doc", "application/octet-stream", bytes.toByteArray());
            assertEquals(1, importer.importCgnProcessRows(file).getIntValue("total"));
            row(table, "", "", "待补充工序的文件号", "", "", "", "", "", "", "", "");
            bytes.reset(); document.write(bytes);
            var invalid = new MockMultipartFile("file", "模板.docx", "application/octet-stream", bytes.toByteArray());
            var imported = importer.importCgnProcessRows(invalid);
            assertEquals(2, imported.getIntValue("total"));
            var partial = imported.getJSONArray("processRows").getJSONObject(1);
            assertEquals("", partial.getString("no")); assertEquals("", partial.getString("desc"));
            assertEquals("待补充工序的文件号", partial.getString("appDocNo"));
        }
    }

    @Test void csvProcessImportSupportsMixedNewlinesAndRejectsMissingHeader() throws Exception
    {
        var importer = new SfNuclearQualityPlanServiceImpl();
        String csv = "序号SL.No,工序描述Procedure Description,适用文件Applicable Document,,,,通知点\r\n"
                + "1,转子检查,SPEC-1,,,,H\n"
                + "\n"
                + "2,尺寸复测,SPEC-2,,,,W\r";
        var valid = new MockMultipartFile("file", "工序.csv", "text/csv", csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(2, importer.importCgnProcessRows(valid).getIntValue("total"));
        var noHeader = new MockMultipartFile("file", "无表头.csv", "text/csv", "a,b,c\n1,2,3".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertTrue(assertThrows(ServiceException.class, () -> importer.importCgnProcessRows(noHeader)).getMessage().contains("表头"));
    }

    @Test void externalRelationshipsAreNotPassedThroughToDownloadedWord() throws Exception
    {
        var output = new ByteArrayOutputStream();
        try (var input = new java.util.zip.ZipInputStream(new ByteArrayInputStream(template(false)));
             var zip = new java.util.zip.ZipOutputStream(output))
        {
            java.util.zip.ZipEntry entry;
            while ((entry = input.getNextEntry()) != null)
            { zip.putNextEntry(new java.util.zip.ZipEntry(entry.getName())); input.transferTo(zip); zip.closeEntry(); }
            zip.putNextEntry(new java.util.zip.ZipEntry("word/_rels/unsafe.xml.rels"));
            zip.write(("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"image\" TargetMode=\"External\" Target=\"https://example.invalid/image.png\"/></Relationships>").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        assertTrue(assertThrows(ServiceException.class, () -> NuclearQualityPlanCoverWord.validateSource(output.toByteArray())).getMessage().contains("外部链接"));
    }

    @Test @EnabledIfSystemProperty(named = "nuclear.cover.templateDir", matches = ".+")
    void providedTemplatesProduceInspectableCoversAndImportCoverFields() throws Exception
    {
        Path directory = Path.of(System.getProperty("nuclear.cover.templateDir"));
        Path output = Path.of("target/nuclear-cover-evidence"); Files.createDirectories(output);
        for (boolean cnnc : List.of(false, true))
        {
            Path input = directory.resolve(cnnc ? "中核导入模板.docx" : "广核导入模板.doc");
            byte[] bytes = Files.readAllBytes(input); Files.write(source, bytes); current.setTemplateType(cnnc ? 1 : 0);
            completeHistory(cnnc ? 1 : 0);
            var multipart = new MockMultipartFile("file", input.getFileName().toString(), "application/octet-stream", bytes);
            var importer = new SfNuclearQualityPlanServiceImpl();
            var imported = cnnc ? importer.importCnncProcessRows(multipart) : importer.importCgnProcessRows(multipart);
            current.setAttachmentJson("[{\"kind\":\"import\",\"fileName\":\"/profile/upload/source.doc\"}]");
            JSONObject root = JSON.parseObject(current.getFormJson());
            JSONObject data = root.getJSONObject("data");
            data.putAll(imported.getJSONObject("data"));
            data.put("planTitle", cnnc ? "中核封面字段验证" : "广核封面字段验证");
            data.put("fileNo", "FILE-VERIFIED"); data.put("coverInternalNo", "INTERNAL-VERIFIED"); data.put("qualityPlanNo", "PLAN-VERIFIED"); data.put("tableInternalNo", "Q0.933.8888");
            if (cnnc) root.put("revisionRows", JSON.parseArray("[{\"rev\":\"A\"},{\"rev\":\"B\"}]"));
            current.setFormJson(root.toJSONString());
            var response = new MockHttpServletResponse(); service.exportDocument(12L, 8L, "user", response);
            Files.write(output.resolve(cnnc ? "cnnc-cover.docx" : "cgn-cover.docx"), response.getContentAsByteArray());
            try (var document = new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
            { assertFalse(document.getDocument().xmlText().contains(cnnc ? "质量计划目录" : "文件修改记录")); }
            // 实际扩展名为 .doc 的 OOXML 同样走 DOCX 解析；普通封面参数不能依赖页面默认值。
            if (cnnc)
            {
                try (var exported = new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
                {
                    var footer = exported.getParagraphs().stream().filter(p -> p.getText().startsWith("内部编号")).findFirst().orElseThrow();
                    assertEquals(org.apache.poi.xwpf.usermodel.ParagraphAlignment.RIGHT, footer.getAlignment());
                    assertFalse(footer.getCTP().getPPr().isSetInd());
                }
                assertEquals("FYY31891Z07C01A04GN", imported.getJSONObject("data").getString("qualityPlanNo"));
                assertEquals("Q0.933.0526", imported.getJSONObject("data").getString("coverInternalNo"));
                assertEquals("Q0.933.0526", imported.getJSONObject("data").getString("tableInternalNo"));
            }
            else
            {
                assertEquals("1300MW等级发电机转子加工质量计划", imported.getJSONObject("data").getString("planTitle"));
            }
        }
    }

    /** 正常导出夹具提供完整历史事实，避免成功用例依赖缺失信息时的降级。 */
    private void completeHistory(int template)
    {
        current.setPreviousPlanId(11L);
        SfNuclearQualityPlan old = plan(11L, "A", template, 111L);
        old.setFormJson("{\"data\":{\"modificationObservation\":\"旧版说明\"}}");
        when(mapper.selectNuclearQualityPlanById(11L)).thenReturn(old);
        when(workflow.selectWorkflowInstanceById(111L)).thenReturn(instance(111L, 11L));
        var approval = NuclearQualityPlanWorkflowSignaturesTest.log(3, NuclearQualityPlanWorkflowSignatures.APPROVAL, 3, 1);
        approval.setOperateTime(java.util.Date.from(java.time.Instant.parse("2024-01-02T00:00:00Z")));
        when(workflow.selectWorkflowLogsByInstanceId(111L)).thenReturn(List.of(
                NuclearQualityPlanWorkflowSignaturesTest.log(1, NuclearQualityPlanWorkflowSignatures.PREPARATION, 1, 1),
                NuclearQualityPlanWorkflowSignaturesTest.log(2, NuclearQualityPlanWorkflowSignatures.REVIEW, 2, 2),
                approval,
                NuclearQualityPlanWorkflowSignaturesTest.log(4, NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, 4, 4)));
        saveSignatures(old, 111L);
    }

    /** 同时验证完整问题列表、直接下载阻断和原件不变，防止仅在页面拦截。 */
    private SfNuclearQualityPlanDocumentService.CoverCheck assertCoverBlocked() throws Exception
    {
        byte[] original = Files.readAllBytes(source);
        var check = service.check(12L, 8L, "user");
        assertFalse(check.allowed());
        assertEquals("封面信息不完整，无法导出，请处理以下问题后重试", check.reason());
        assertFalse(check.warnings().isEmpty());
        var response = new MockHttpServletResponse();
        var error = assertThrows(ServiceException.class, () -> service.exportDocument(12L, 8L, "user", response));
        for (String warning : check.warnings()) assertTrue(error.getMessage().contains(warning));
        assertEquals(0, response.getContentAsByteArray().length);
        assertNull(response.getHeader("Content-Disposition"));
        assertNull(response.getContentType());
        assertArrayEquals(original, Files.readAllBytes(source));
        verify(mapper, never()).updateNuclearQualityPlan(any());
        return check;
    }

    private static SfNuclearQualityPlan plan(long id, String revision, int template, long instance)
    {
        SfNuclearQualityPlan plan = new SfNuclearQualityPlan(); plan.setPlanId(id); plan.setVersionRootId(12L);
        plan.setRevision(revision); plan.setTemplateType(template); plan.setStatus(3); plan.setWorkflowInstanceId(instance); plan.setPlanNo("PLAN-1");
        return plan;
    }

    private static SysWorkflowInstance instance(long id, long plan)
    {
        var instance = NuclearQualityPlanWorkflowSignaturesTest.instance(); instance.setInstanceId(id); instance.setInstanceStatus(1);
        instance.setBusinessId(plan); instance.setFormKey(BusinessFormKey.NUCLEAR_QUALITY_PLAN.code()); return instance;
    }

    private static byte[] image(int color) throws Exception
    {
        BufferedImage image = new BufferedImage(120, 40, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics(); graphics.setColor(Color.WHITE); graphics.fillRect(0, 0, 120, 40);
        graphics.setColor(new Color(color * 30, 30, 30)); graphics.drawString("Signer " + color, 3, 25); graphics.dispose();
        var output = new ByteArrayOutputStream(); ImageIO.write(image, "png", output); return output.toByteArray();
    }

    private static byte[] template(boolean cnnc) throws Exception
    {
        try (var document = new XWPFDocument())
        {
            XWPFTable table = document.createTable(); table.removeRow(0);
            if (cnnc)
            {
                row(table, "质量计划编号：", "旧编号", "流水号*：", "旧流水"); row(table, "制造单号：", "OLD", "图号：", "OLD");
                row(table, "适用机组：", "3号", "质保等级", "QR1"); row(table, "设备名称：", "OLD"); row(table, "零件名称：", "OLD");
                row(table, "供应商：", "OLD"); row(table, "旧标题"); row(table, "编制单位：OLD");
                row(table, "A1", "PRE", "旧签名", "旧日期", "旧签名", "旧日期", "旧签名", "旧日期");
                row(table, "版次Rev.", "状态State", "编制Drafted", "日期Date", "审核Review", "日期Date", "批准Approved", "日期Date");
                row(table, "会签单位：旧部门"); row(table, "部门Department", "签字Sign", "日期Date", "部门Department", "签字Sign", "日期Date");
                row(table, "旧部门", "旧签名", "旧日期", "旧部门", "旧签名", "旧日期"); row(table, "*流水号：说明必须保留");
                var paragraph = document.createParagraph(); paragraph.createRun().setText("内部编号OLD");
                paragraph.getCTP().addNewPPr().addNewSectPr();
                var header = document.createHeader(org.apache.poi.wp.usermodel.HeaderFooterType.DEFAULT);
                header.createParagraph().createRun().setText("文件编号：OLD");
            }
            else
            {
                row(table, "A", "旧日期", "旧签名", "旧签名", "旧签名", "旧签名", "旧说明");
                row(table, "版本Rev", "日期Date", "编写Drafted by", "校核Checked by", "审核Reviewed by", "批准Approved by", "修改-说明");
                row(table, "旧标题"); row(table, "质量计划内部文件编号：OLD");
                var logo = row(table, ""); logo.getCell(0).getParagraphs().get(0).createRun().addPicture(
                        new ByteArrayInputStream(image(1)), Document.PICTURE_TYPE_PNG, "logo.png", Units.toEMU(100), Units.toEMU(30));
                row(table, "产权声明必须保留"); row(table, "文件修改记录"); row(table, "后续正文机密");
                document.createParagraph().getCTP().addNewPPr().addNewSectPr();
            }
            document.createParagraph().createRun().setText("后续正文机密");
            var output = new ByteArrayOutputStream(); document.write(output); return output.toByteArray();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest @org.junit.jupiter.params.provider.CsvSource({"true,0,false","false,0,false","true,1,false","false,1,false","true,0,true","false,0,true"})
    void completeDocumentSupportsOriginalAndManualRoutesAndKeepsSourceUnchanged(boolean cnnc, int scope, boolean manualCompletion) throws Exception
    {
        if (manualCompletion) { current.setCompletionMode(1); current.setWorkflowInstanceId(null); }
        var oldData=JSON.parseObject(current.getFormJson()).getJSONObject("data");
        var form=com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest.form(cnnc);
        var explanation = new JSONObject();
        for (String key : List.of("purpose", "basis", "scope", "management", "implementation", "witness"))
            explanation.put(key, "已保存说明_" + key);
        form.put("ddpExplanation", explanation);
        form.getJSONObject("data").put(NuclearQualityPlanWorkflowSignatures.RECORDS,oldData.get(NuclearQualityPlanWorkflowSignatures.RECORDS));
        current.setTemplateType(cnnc ? 1 : 0); current.setPlanScope(scope); current.setPreviousPlanId(null); current.setFormJson(form.toJSONString());
        byte[] flow = image(3);
        Files.write(temporary.resolve("upload/flow.png"), flow);
        form.put("ddpProcessFlowImage", JSONObject.of("fileName", "/profile/upload/flow.png", "name", "流程图.png"));
        current.setFormJson(form.toJSONString());
        byte[] original=com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest.template(cnnc);
        Files.write(source,original);
        for(boolean imported : new boolean[] {false,true})
        {
            current.setAttachmentJson(imported ? "[{\"kind\":\"import\",\"fileName\":\"/profile/upload/source.doc\"}]" : "[]");
            var converter=mock(NuclearQualityPlanDocumentConverter.class);
            when(converter.convert(any(byte[].class),eq("word"))).thenAnswer(call->call.getArgument(0));
            var complete=new SfNuclearQualityPlanDocumentService(plans,mapper,workflow,users,signatures,converter);
            var check=complete.checkComplete(12L,8L,"user","word");
            assertTrue(check.allowed(),check.reason()+check.warnings());
            var response=new org.springframework.mock.web.MockHttpServletResponse();
            complete.exportComplete(12L,8L,"user","word",response);
            try(var document=new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
            {
                String text=document.getDocument().xmlText();
                assertTrue(text.contains(cnnc ? "质量计划编制实施说明" : "Report Point"));
                for (String key : explanation.keySet()) assertEquals(cnnc, text.contains("已保存说明_" + key));
                assertTrue(text.contains(cnnc ? "测试升版内容" : "测试修改范围"));
                assertTrue(document.getTables().size()>=(cnnc ? 3 : 4));
                var last = document.getParagraphs().get(document.getParagraphs().size()-1);
                assertArrayEquals(flow, last.getRuns().get(0).getEmbeddedPictures().get(0).getPictureData().getData());
            }
            assertArrayEquals(original,Files.readAllBytes(source));
            verify(converter).convert(any(byte[].class),eq("word"));
            when(converter.convert(any(byte[].class),eq("pdf"))).thenAnswer(call -> {
                try (var doc = new XWPFDocument(new ByteArrayInputStream(call.getArgument(0)))) {
                    for (String key : explanation.keySet()) assertEquals(cnnc, doc.getDocument().xmlText().contains("已保存说明_" + key));
                    var last = doc.getParagraphs().get(doc.getParagraphs().size()-1);
                    assertArrayEquals(flow, last.getRuns().get(0).getEmbeddedPictures().get(0).getPictureData().getData());
                }
                return "%PDF-test".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
            });
            complete.exportComplete(12L,8L,"user","pdf",new MockHttpServletResponse());
            verify(converter).convert(any(byte[].class),eq("pdf"));
        }
    }

    @Test void completeDocumentRechecksMissingFieldsAndRejectsUnsupportedFormatBeforeConversion() throws Exception
    {
        var form=com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest.form(false);
        form.getJSONObject("data").put(NuclearQualityPlanWorkflowSignatures.RECORDS,
                JSON.parseObject(current.getFormJson()).getJSONObject("data").get(NuclearQualityPlanWorkflowSignatures.RECORDS));
        current.setPreviousPlanId(null);current.setAttachmentJson("[]");current.setFormJson(form.toJSONString());
        var converter=mock(NuclearQualityPlanDocumentConverter.class);
        var complete=new SfNuclearQualityPlanDocumentService(plans,mapper,workflow,users,signatures,converter);
        assertTrue(complete.checkComplete(12L,8L,"user","pdf").allowed());
        form.getJSONObject("data").put("engineeringFileCode","");current.setFormJson(form.toJSONString());
        assertThrows(com.liangyu.common.exception.ServiceException.class,()->complete.exportComplete(12L,8L,"user","pdf",new org.springframework.mock.web.MockHttpServletResponse()));
        assertFalse(complete.checkComplete(12L,8L,"user","excel").allowed());
        verifyNoInteractions(converter);
    }

    @Test void invalidFlowImageBlocksPrecheckAndDownloadRechecksFileAfterSuccessfulPrecheck() throws Exception
    {
        var form=com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest.form(false);
        form.getJSONObject("data").put(NuclearQualityPlanWorkflowSignatures.RECORDS,
                JSON.parseObject(current.getFormJson()).getJSONObject("data").get(NuclearQualityPlanWorkflowSignatures.RECORDS));
        current.setPreviousPlanId(null); current.setAttachmentJson("[]");
        form.put("ddpProcessFlowImage",JSONObject.of("fileName","/profile/upload/flow.png"));
        current.setFormJson(form.toJSONString());
        var converter=mock(NuclearQualityPlanDocumentConverter.class);
        var complete=new SfNuclearQualityPlanDocumentService(plans,mapper,workflow,users,signatures,converter);
        assertFalse(complete.checkComplete(12L,8L,"user","word").allowed());
        Files.write(temporary.resolve("upload/flow.png"),image(3));
        assertTrue(complete.checkComplete(12L,8L,"user","word").allowed());
        Files.delete(temporary.resolve("upload/flow.png"));
        var response=new MockHttpServletResponse();
        assertThrows(ServiceException.class,()->complete.exportComplete(12L,8L,"user","word",response));
        assertEquals(0,response.getContentAsByteArray().length);
        verifyNoInteractions(converter);
    }

    @Test void fullExportSeparatesImportedHistoricalSignaturesFromCurrentSystemApproval() throws Exception
    {
        var form=com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest.form(false);
        var data=form.getJSONObject("data");
        data.put(NuclearQualityPlanWorkflowSignatures.RECORDS,JSON.parseObject(current.getFormJson()).getJSONObject("data").get(NuclearQualityPlanWorkflowSignatures.RECORDS));
        JSONObject history=new JSONObject();history.put("rev","A");history.put("state","PRE");
        JSONObject facts=new JSONObject();
        for(String node:List.of(NuclearQualityPlanWorkflowSignatures.PREPARATION,NuclearQualityPlanWorkflowSignatures.REVIEW,
                NuclearQualityPlanWorkflowSignatures.APPROVAL,NuclearQualityPlanWorkflowSignatures.COUNTERSIGN))
            facts.put(node,com.alibaba.fastjson2.JSONArray.of(JSONObject.of("userName","外部历史人员","handledDate","2025-10-01")));
        history.put(NuclearQualityPlanWorkflowSignatures.RECORDS,facts);
        data.put("externalSignatureRows",com.alibaba.fastjson2.JSONArray.of(history));
        form.getJSONArray("modRows").add(0,JSONObject.of("rev","A","scope","导入历史记录"));
        form.getJSONArray("modRows").remove(1); // 当前版缺少修改记录行时，封面仍必须输出当前系统签批。
        current.setPreviousPlanId(null);current.setAttachmentJson("[]");current.setFormJson(form.toJSONString());
        var converter=mock(NuclearQualityPlanDocumentConverter.class);
        when(converter.convert(any(byte[].class),eq("word"))).thenAnswer(call->call.getArgument(0));
        var complete=new SfNuclearQualityPlanDocumentService(plans,mapper,workflow,users,signatures,converter);
        assertTrue(complete.checkComplete(12L,8L,"user","word").allowed());
        var response=new MockHttpServletResponse();complete.exportComplete(12L,8L,"user","word",response);
        try(var document=new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertTrue(document.getTables().get(0).getText().contains("外部历史人员"));
            assertTrue(document.getTables().get(0).getText().contains("签名人员5"));
        }
        current.setPlanScope(1);data.remove(NuclearQualityPlanWorkflowSignatures.RECORDS);data.put("externalSignatureRows",new com.alibaba.fastjson2.JSONArray());
        current.setFormJson(form.toJSONString());
        var check=complete.checkComplete(12L,8L,"user","word");
        assertFalse(check.allowed());assertTrue(check.warnings().stream().anyMatch(w->w.contains("办理人")));
    }

    @Test void cnncHistoricalRevisionDoesNotInventItsOwnCountersignTable() throws Exception
    {
        var form=com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest.form(true);
        var data=form.getJSONObject("data");
        data.put(NuclearQualityPlanWorkflowSignatures.RECORDS,JSON.parseObject(current.getFormJson()).getJSONObject("data").get(NuclearQualityPlanWorkflowSignatures.RECORDS));
        JSONObject history=JSONObject.of("rev","A1","state","PRE");
        JSONObject facts=new JSONObject();
        for(String node:List.of(NuclearQualityPlanWorkflowSignatures.PREPARATION,NuclearQualityPlanWorkflowSignatures.REVIEW,NuclearQualityPlanWorkflowSignatures.APPROVAL))
            facts.put(node,com.alibaba.fastjson2.JSONArray.of(JSONObject.of("userName","历史签批","handledDate","2025-10-01")));
        history.put(NuclearQualityPlanWorkflowSignatures.RECORDS,facts);data.put("externalSignatureRows",com.alibaba.fastjson2.JSONArray.of(history));
        form.getJSONArray("revisionRows").add(0,JSONObject.of("rev","A1"));
        current.setTemplateType(1);current.setPreviousPlanId(null);current.setAttachmentJson("[]");current.setFormJson(form.toJSONString());
        assertTrue(service.checkComplete(12L,8L,"user","word").allowed());
        facts.getJSONArray(NuclearQualityPlanWorkflowSignatures.REVIEW).getJSONObject(0).put("handledDate","");
        current.setFormJson(form.toJSONString());
        assertFalse(service.checkComplete(12L,8L,"user","word").allowed());
    }

    @Test void completeDocumentUsesLegacySupplierSourceMarkerButNeverFallsBackForMissingSource() throws Exception
    {
        current.setPlanScope(1);current.setPreviousPlanId(null);
        var form=com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest.form(false);
        form.getJSONObject("data").put(NuclearQualityPlanWorkflowSignatures.RECORDS,
                JSON.parseObject(current.getFormJson()).getJSONObject("data").get(NuclearQualityPlanWorkflowSignatures.RECORDS));
        current.setFormJson(form.toJSONString());
        Files.write(source,com.liangyu.system.utils.NuclearQualityPlanDocumentWordTest.template(false));
        current.setAttachmentJson("[{\"kind\":\"attachment\",\"originalFilename\":\"导入原件.docx\",\"fileName\":\"/profile/upload/source.doc\"}]");
        var converter=mock(NuclearQualityPlanDocumentConverter.class);
        var complete=new SfNuclearQualityPlanDocumentService(plans,mapper,workflow,users,signatures,converter);
        assertTrue(complete.checkComplete(12L,8L,"user","word").allowed());
        Files.delete(source);
        assertFalse(complete.checkComplete(12L,8L,"user","word").allowed());
        assertThrows(com.liangyu.common.exception.ServiceException.class,()->complete.exportComplete(12L,8L,"user","word",new org.springframework.mock.web.MockHttpServletResponse()));
        verifyNoInteractions(converter);
    }

    private static org.apache.poi.xwpf.usermodel.XWPFTableRow row(XWPFTable table, String... values)
    {
        var row = table.insertNewTableRow(table.getNumberOfRows());
        for (String value : values) row.createCell().setText(value);
        return row;
    }
}

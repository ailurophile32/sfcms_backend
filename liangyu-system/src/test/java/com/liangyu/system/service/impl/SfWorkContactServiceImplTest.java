package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

import org.mockito.MockedStatic;
import com.liangyu.common.utils.SecurityUtils;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.liangyu.system.mapper.SfDqtUploadRecordMapper;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.poi.ExcelImportErrorFileUtils;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.dto.SfWorkContactProcessRequest;
import com.liangyu.system.domain.dto.SfWorkContactTerminateRequest;
import com.liangyu.system.domain.vo.SfWorkContactExportVo;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWorkContactAttachmentReceiptMapper;
import com.liangyu.system.domain.SfWorkContactAttachmentReceipt;
import com.liangyu.system.mapper.SfDqtUploadRecordMapper;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowInstanceService;

/**
 * 工作联系单草稿服务测试。
 *
 * 功能职责：验证厂内联系单草稿保存的公共服务行为。
 * 输入：合法的厂内项目、信息录入字段及当前创建人。
 * 输出：生成的联系单编号和新增持久化调用。
 * 约束：不连接数据库；项目有效性与编号生成通过服务依赖模拟。
 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class SfWorkContactServiceImplTest
{
    @TempDir
    Path tempDirectory;

    private SfWorkContactServiceImpl service;

    private SfWorkContactMapper mapper;

    private SfInternalWitnessPlanMapper internalWitnessPlanMapper;

    private SfWorkContactAttachmentReceiptMapper attachmentReceiptMapper;

    private SfDqtUploadRecordMapper dqtUploadRecordMapper;

    private ISysFormCodeService formCodeService;

    private SysDeptMapper deptMapper;

    private ISysWorkflowInstanceService workflowInstanceService;

    private SfWorkContactDraftWriter draftWriter;

    @BeforeEach
    void setUp() throws Exception
    {
        new LiangYuConfig().setProfile(tempDirectory.toString());
        service = new SfWorkContactServiceImpl();
        mapper = org.mockito.Mockito.mock(SfWorkContactMapper.class);
        internalWitnessPlanMapper = org.mockito.Mockito.mock(SfInternalWitnessPlanMapper.class);
        attachmentReceiptMapper = org.mockito.Mockito.mock(SfWorkContactAttachmentReceiptMapper.class);
        dqtUploadRecordMapper = org.mockito.Mockito.mock(SfDqtUploadRecordMapper.class);
        formCodeService = org.mockito.Mockito.mock(ISysFormCodeService.class);
        deptMapper = org.mockito.Mockito.mock(SysDeptMapper.class);
        workflowInstanceService = org.mockito.Mockito.mock(ISysWorkflowInstanceService.class);
        draftWriter = new SfWorkContactDraftWriter(mapper, formCodeService);
        setField("workContactMapper", mapper);
        setField("internalWitnessPlanMapper", internalWitnessPlanMapper);
        setField("attachmentReceiptMapper", attachmentReceiptMapper);
        setField("dqtUploadRecordMapper", dqtUploadRecordMapper);
        setField("deptMapper", deptMapper);
        setField("workflowInstanceService", workflowInstanceService);
        setField("draftWriter", draftWriter);
    }

    @Test
    void personalReplyCannotReuseAnotherHandlersAggregatedAttachment()
    {
        SfWorkContact contact = runningContact(3);
        contact.setBusinessReplyAttachmentJson("[{\"fileName\":\"/other.pdf\",\"name\":\"他人附件.pdf\"}]");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(contact);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(BusinessFormKey.WORK_CONTACT.code(), 8L))
            .thenReturn(workflowInstance(2, "业务部门处理"));
        when(workflowInstanceService.isCurrentAssignee(BusinessFormKey.WORK_CONTACT.code(), 88L, 31L)).thenReturn(true);
        SfWorkContactProcessRequest request = processRequest(3, 2, "个人意见");
        request.setBusinessReplyAttachmentJson("[{\"receiptId\":22,\"fileName\":\"/other.pdf\"}]");
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.processCurrentNode(8L, request, "second", 31L));
        assertEquals("业务回复附件不属于当前用户或已失效", error.getMessage());
        verify(mapper, never()).updateWorkContactProcessing(any());
        verify(workflowInstanceService, never()).advanceWorkflowInstanceWithAttachments(
                any(), anyInt(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void workflowFailureRollsBackTheBusinessProcessingTransaction()
    {
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(runningContact(3));
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(BusinessFormKey.WORK_CONTACT.code(), 8L))
            .thenReturn(workflowInstance(2, "业务部门处理"));
        when(workflowInstanceService.isCurrentAssignee(BusinessFormKey.WORK_CONTACT.code(), 88L, 31L)).thenReturn(true);
        when(mapper.updateWorkContactProcessing(any())).thenReturn(1);
        when(workflowInstanceService.advanceWorkflowInstanceWithAttachments(
                any(), anyInt(), any(), any(), any(), any(), any(), any(), any()))
            .thenThrow(new ServiceException("任务写入失败"));
        var manager = org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class);
        var status = new org.springframework.transaction.support.SimpleTransactionStatus();
        when(manager.getTransaction(any())).thenReturn(status);
        var interceptor = new org.springframework.transaction.interceptor.TransactionInterceptor();
        interceptor.setTransactionManager(manager);
        interceptor.setTransactionAttributeSource(new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource());
        var factory = new org.springframework.aop.framework.ProxyFactory(service);
        factory.setProxyTargetClass(true);
        factory.addAdvice(interceptor);
        var proxy = (SfWorkContactServiceImpl) factory.getProxy();
        assertThrows(ServiceException.class,
                () -> proxy.processCurrentNode(8L, processRequest(3, 2, "个人意见"), "second", 31L));
        verify(mapper).updateWorkContactProcessing(any());
        verify(manager).rollback(status);
        verify(manager, never()).commit(any());
    }

    @Test
    void savesFactoryDraftWithGeneratedWorkContactCode() throws Exception
    {
        SfWorkContact contact = validFactoryDraft();
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(formCodeService.nextCode(BusinessFormKey.WORK_CONTACT.code(), "tester"))
            .thenReturn("GZLX-2026-0724-001");
        when(mapper.insertWorkContact(any(SfWorkContact.class))).thenReturn(1);

        assertEquals(1, service.addDraft(contact, "tester"));
        assertEquals("GZLX-2026-0724-001", contact.getContactNo());
        verify(mapper).insertWorkContact(contact);
    }

    @Test
    void savesIncompleteDraftWithoutBusinessRequiredFields() throws Exception
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setJobNo("");
        contact.setProjectName("");
        contact.setSubject("");
        contact.setSupervisionOpinion("");
        when(formCodeService.nextCode(BusinessFormKey.WORK_CONTACT.code(), "tester"))
            .thenReturn("GZLX-2026-0724-002");
        when(mapper.insertWorkContact(any(SfWorkContact.class))).thenReturn(1);

        assertEquals(1, service.addDraft(contact, "tester"));

        assertEquals("", contact.getJobNo());
        assertEquals("", contact.getProjectName());
        assertEquals("", contact.getSubject());
        assertEquals("", contact.getSupervisionOpinion());
        verify(mapper, never()).countActiveInternalProject(anyString(), anyString());
        verify(mapper).insertWorkContact(contact);
    }

    @Test
    void rejectsDraftOutsideActiveInternalWitnessPlans()
    {
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(validFactoryDraft(), "tester"));

        assertEquals("所选项目工号不在有效厂内见证计划中", error.getMessage());
    }

    @Test
    void savesFactoryDraftWithMatchingInternalPlanId() throws Exception
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setInternalPlanId(16L);
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(16L);
        plan.setJobNo("J-001");
        when(internalWitnessPlanMapper.selectInternalWitnessPlanById(16L)).thenReturn(plan);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(formCodeService.nextCode(BusinessFormKey.WORK_CONTACT.code(), "tester"))
            .thenReturn("GZLX-2026-0724-003");
        when(mapper.insertWorkContact(any(SfWorkContact.class))).thenReturn(1);

        assertEquals(1, service.addDraft(contact, "tester"));
        assertEquals(16L, contact.getInternalPlanId());
    }

    @Test
    void rejectsFactoryDraftWhenInternalPlanJobDoesNotMatch()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setInternalPlanId(16L);
        SfInternalWitnessPlan plan = new SfInternalWitnessPlan();
        plan.setPlanId(16L);
        plan.setJobNo("J-002");
        when(internalWitnessPlanMapper.selectInternalWitnessPlanById(16L)).thenReturn(plan);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester"));

        assertEquals("所选厂内见证计划工号与项目工号不一致，请重新选择", error.getMessage());
        verify(mapper, never()).insertWorkContact(any());
    }

    @Test
    void rejectsFactoryDraftWhenInternalPlanDoesNotExist()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setInternalPlanId(16L);
        when(internalWitnessPlanMapper.selectInternalWitnessPlanById(16L)).thenReturn(null);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester"));

        assertEquals("所选厂内见证计划不存在或已删除，请重新选择", error.getMessage());
        verify(mapper, never()).insertWorkContact(any());
    }

    @Test
    void pagesInternalPlanOptionsAndKeepsSelectedValue()
    {
        SfInternalWitnessPlan option = new SfInternalWitnessPlan();
        option.setPlanId(16L);
        when(mapper.selectInternalPlanOptionPage("J-001", "部件A", 16L, 20, 20)).thenReturn(List.of(option));

        List<SfInternalWitnessPlan> result = service.selectInternalPlanOptions("  J-001  ", "  部件A  ", 16L, 2, 20);

        assertEquals(List.of(option), result);
        verify(mapper).selectInternalPlanOptionPage("J-001", "部件A", 16L, 20, 20);
    }

    /** 未选择工号时不查全量计划，即便带有搜索词或已选ID也返回空候选。 */
    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void skipsInternalPlanOptionsWithoutJobNo(String jobNo)
    {
        assertTrue(service.selectInternalPlanOptions(jobNo, "部件A", 16L, 1, 20).isEmpty());
        assertTrue(service.selectInternalPlanOptions(null, null, null, null, null).isEmpty());
        verify(mapper, never()).selectInternalPlanOptionPage(any(), any(), any(), any(Long.class), anyInt());
    }

    @Test
    void clearsInternalPlanIdFromSupplierDraft()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactScope(0);
        contact.setInternalPlanId(16L);
        when(mapper.countActiveSupplierProject("J-001", "项目A")).thenReturn(1);
        when(mapper.insertWorkContact(any())).thenReturn(1);

        assertEquals(1, service.addDraft(contact, "tester", 10L));

        assertNull(contact.getInternalPlanId());
        verify(internalWitnessPlanMapper, never()).selectInternalWitnessPlanById(any());
    }

    @Test
    void rejectsOverlongSupervisionOpinionWhenSavingDraft()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setSupervisionOpinion("a".repeat(4001));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester"));

        assertEquals("监造意见长度不能超过4000个字符", error.getMessage());
        verify(mapper, never()).insertWorkContact(any(SfWorkContact.class));
    }

    @Test
    void rejectsIncompleteDraftBeforeStartingWorkflow()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactId(8L);
        contact.setContactNo("GZLX-2026-0725-001");
        contact.setCreateBy("tester");
        contact.setCreateUserId(10L);
        contact.setSubject("");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(contact);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("主题不能为空", error.getMessage());
        verify(workflowInstanceService, never()).startWorkflowInstance(
                eq(BusinessFormKey.WORK_CONTACT.code()), eq(8L), eq("GZLX-2026-0725-001"), eq("tester"));
    }


    @Test
    void rejectsInvalidScopeEvenWhenItIsSubmittedDirectly()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactScope(2);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester"));

        assertEquals("联系单范围只能为厂内或供方", error.getMessage());
    }

    @Test
    void savesSupplierDraftUsingSupplierProjectSource()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactScope(0);
        when(mapper.countActiveSupplierProject("J-001", "项目A")).thenReturn(1);
        when(mapper.insertWorkContact(any())).thenReturn(1);

        assertEquals(1, service.addDraft(contact, "tester", 10L));

        verify(mapper).countActiveSupplierProject("J-001", "项目A");
        verify(mapper, never()).countActiveInternalProject(anyString(), anyString());
    }

    @Test
    void rejectsSupplierDraftWithoutMatchingSupplierProject()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactScope(0);
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester", 10L));

        assertEquals("所选项目工号不在有效供方见证计划中", error.getMessage());
        verify(mapper, never()).countActiveInternalProject(anyString(), anyString());
        verify(mapper, never()).insertWorkContact(any());
    }

    @Test
    void revalidatesSupplierProjectBeforeWorkflowStart()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactScope(0);
        contact.setContactId(8L);
        contact.setCreateBy("tester");
        contact.setCreateUserId(10L);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(contact);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("所选项目工号不在有效供方见证计划中", error.getMessage());
        verify(mapper).countActiveSupplierProject("J-001", "项目A");
        verify(mapper, never()).countActiveInternalProject(anyString(), anyString());
    }

    @Test
    void routesProjectCandidatesByScopeAndKeepsFactoryDefault()
    {
        service.selectProjectOptions(0, null, " J-001 ", "J-001::项目A", 2, 20);
        service.selectProjectOptions(null, null, "J-002", null, 1, 20);

        verify(mapper).selectSupplierProjectOptionPage("J-001", "J-001::项目A", 20L, 20);
        verify(mapper).selectInternalProjectOptionPage("J-002", null, 0L, 20);
        assertThrows(ServiceException.class,
                () -> service.selectProjectOptions(2, null, null, null, 1, 20));
    }

    @Test
    void snapshotsOnlyActiveSelectedDepartments()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setInvolvedDeptIds(List.of(12L));
        SysDept department = new SysDept();
        department.setDeptId(12L);
        department.setDeptName("发电机事业部");
        department.setStatus("0");
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of(department));
        when(formCodeService.nextCode(eq(BusinessFormKey.WORK_CONTACT.code()), eq("tester")))
            .thenReturn("GZLX-2026-0724-002");
        when(mapper.insertWorkContact(any(SfWorkContact.class))).thenReturn(1);

        service.addDraft(contact, "tester");

        assertEquals("[{\"deptId\":12,\"deptName\":\"发电机事业部\"}]", contact.getInvolvedDeptJson());
    }

    @Test
    void rejectsDraftEditByNonCreator()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("creator");
        SfWorkContact input = validFactoryDraft();
        input.setContactId(8L);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updateDraft(input, "tester"));

        assertEquals("仅创建人可以编辑草稿", error.getMessage());
    }

    @Test
    void rejectsEditWithoutContactId()
    {
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updateDraft(validFactoryDraft(), "tester"));

        assertEquals("修改草稿必须提供联系单ID", error.getMessage());
    }

    @Test
    void rejectsAddWithExistingContactId()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactId(8L);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester"));

        assertEquals("新增草稿不能携带联系单ID", error.getMessage());
    }

    @Test
    void rejectsStaleDraftEdit()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("tester");
        existing.setRevision(2);
        SfWorkContact input = validFactoryDraft();
        input.setContactId(8L);
        input.setRevision(1);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updateDraft(input, "tester"));

        assertEquals("工作联系单已被更新，请刷新后重试", error.getMessage());
    }

    @Test
    void updatesCurrentDraftVersion()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        existing.setRevision(2);
        SfWorkContact input = validFactoryDraft();
        input.setContactId(8L);
        input.setRevision(2);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(mapper.updateWorkContact(any(SfWorkContact.class))).thenReturn(1);

        assertEquals(1, service.updateDraft(input, "tester"));
        assertEquals("GZLX-2026-0725-001", input.getContactNo());
        assertEquals(3, input.getRevision());
        verify(mapper).updateWorkContact(input);
    }

    @Test
    void updatesIncompleteDraftWithoutBusinessRequiredFields()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-002");
        existing.setCreateBy("tester");
        existing.setRevision(2);
        SfWorkContact input = validFactoryDraft();
        input.setContactId(8L);
        input.setRevision(2);
        input.setJobNo("");
        input.setProjectName("");
        input.setSubject("");
        input.setSupervisionOpinion("");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.updateWorkContact(any(SfWorkContact.class))).thenReturn(1);

        assertEquals(1, service.updateDraft(input, "tester"));

        assertEquals("GZLX-2026-0725-002", input.getContactNo());
        verify(mapper, never()).countActiveInternalProject(anyString(), anyString());
        verify(mapper).updateWorkContact(input);
    }

    @Test
    void storesServerVerifiedAttachmentSnapshot() throws Exception
    {
        Path attachment = tempDirectory.resolve("upload/2026/07/25/a.pdf");
        Files.createDirectories(attachment.getParent());
        Files.write(attachment, new byte[] {1, 2, 3});
        SfWorkContact contact = validFactoryDraft();
        contact.setFeedbackAttachmentJson("[{\"name\":\"说明.pdf\",\"fileName\":\"/profile/upload/2026/07/25/a.pdf\",\"url\":\"javascript:alert(1)\",\"extra\":\"x\"}]");
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(formCodeService.nextCode(BusinessFormKey.WORK_CONTACT.code(), "tester"))
            .thenReturn("GZLX-2026-0725-001");
        when(mapper.insertWorkContact(any(SfWorkContact.class))).thenReturn(1);

        service.addDraft(contact, "tester");

        JSONObject stored = JSON.parseArray(contact.getFeedbackAttachmentJson()).getJSONObject(0);
        assertEquals("说明.pdf", stored.getString("name"));
        assertEquals("/profile/upload/2026/07/25/a.pdf", stored.getString("fileName"));
        assertEquals(3L, stored.getLongValue("size"));
        assertEquals("", stored.getString("uploadBy"));
        assertFalse(stored.getString("uploadTime").isBlank());
        assertFalse(stored.containsKey("url"));
        assertFalse(stored.containsKey("extra"));
    }

    /** 普通和可直接打开的加密 PDF 均可上传；只修改预览副本，原件字节和保护状态不变。 */
    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void uploadsPdfWithPreviewWithoutChangingOriginal(boolean encrypted) throws Exception
    {
        byte[] originalBytes;
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            PDPage page = new PDPage();
            document.addPage(page);
            document.getDocumentInformation().setTitle("原始标题");
            try (PDPageContentStream content = new PDPageContentStream(document, page))
            {
                content.moveTo(10, 10);
                content.lineTo(100, 100);
                content.stroke();
            }
            if (encrypted)
            {
                AccessPermission permission = new AccessPermission();
                permission.setCanModify(false);
                StandardProtectionPolicy policy = new StandardProtectionPolicy("owner-password", "", permission);
                policy.setEncryptionKeyLength(128);
                document.protect(policy);
            }
            document.save(output);
            originalBytes = output.toByteArray();
        }
        when(attachmentReceiptMapper.insertReceipt(any())).thenAnswer(invocation -> {
            SfWorkContactAttachmentReceipt receipt = invocation.getArgument(0);
            receipt.setReceiptId(12L);
            return 1;
        });

        Map<String, Object> uploaded = service.uploadAttachment(new MockMultipartFile(
                "file", "反馈附件.pdf", "application/pdf", originalBytes), "tester", 10L);

        Path original = tempDirectory.resolve(uploaded.get("fileName").toString().substring("/profile/".length()));
        Path preview = tempDirectory.resolve(uploaded.get("previewFileName").toString().substring("/profile/".length()));
        assertFalse(original.equals(preview));
        assertArrayEquals(originalBytes, Files.readAllBytes(original));
        assertEquals(12L, uploaded.get("receiptId"));
        try (PDDocument source = PDDocument.load(original.toFile());
                PDDocument copy = PDDocument.load(preview.toFile()))
        {
            assertEquals(encrypted, source.isEncrypted());
            assertEquals("原始标题", source.getDocumentInformation().getTitle());
            assertFalse(copy.isEncrypted());
            assertEquals("反馈附件.pdf", copy.getDocumentInformation().getTitle());
            assertEquals(source.getNumberOfPages(), copy.getNumberOfPages());
            try (var sourceContent = source.getPage(0).getContents(); var previewContent = copy.getPage(0).getContents())
            {
                assertArrayEquals(sourceContent.readAllBytes(), previewContent.readAllBytes());
            }
        }
    }

    @Test
    void acceptsFeedbackUploadedByAnotherUserAndUsesReceiptAudit() throws Exception
    {
        Path attachment = tempDirectory.resolve("upload/feedback.txt");
        Files.createDirectories(attachment.getParent());
        Files.writeString(attachment, "abc");
        SfWorkContactAttachmentReceipt receipt = new SfWorkContactAttachmentReceipt();
        receipt.setReceiptId(12L);
        receipt.setFileName("/profile/upload/feedback.txt");
        receipt.setOriginalName("真实附件.txt");
        receipt.setUploaderUserId(99L);
        receipt.setUploaderName("other-user");
        receipt.setCreateTime(java.util.Date.from(Instant.parse("2026-07-25T01:00:00Z")));
        receipt.setDelFlag("0");
        when(attachmentReceiptMapper.selectReceiptByFileName(receipt.getFileName())).thenReturn(receipt);
        SfWorkContact contact = validFactoryDraft();
        contact.setFeedbackAttachmentJson("""
                [{"fileName":"/profile/upload/feedback.txt","name":"伪造名称.txt",
                  "receiptId":999,"size":999,"uploadBy":"forged","uploadTime":"forged"}]
                """);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);

        service.addDraft(contact, "tester", 10L);

        JSONObject stored = JSON.parseArray(contact.getFeedbackAttachmentJson()).getJSONObject(0);
        assertEquals(12L, stored.getLongValue("receiptId"));
        assertEquals("真实附件.txt", stored.getString("name"));
        assertEquals("other-user", stored.getString("uploadBy"));
        assertEquals(3L, stored.getLongValue("size"));
        assertFalse("forged".equals(stored.getString("uploadTime")));
        verify(attachmentReceiptMapper, never()).selectOwnedReceipt(any(), any());
    }

    @Test
    void preservesLegacyFeedbackAuditAndAllowsRemovingAttachment() throws Exception
    {
        Path attachment = tempDirectory.resolve("upload/legacy.txt");
        Files.createDirectories(attachment.getParent());
        Files.writeString(attachment, "abc");
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        existing.setFeedbackAttachmentJson("""
                [{"fileName":"/profile/upload/legacy.txt","name":"旧附件.txt",
                  "uploadBy":"original-user","uploadTime":"2026-07-25 09:00:00"},
                 {"fileName":"/profile/upload/removed.txt","name":"要移除.txt"}]
                """);
        SfWorkContact input = validFactoryDraft();
        input.setContactId(8L);
        input.setRevision(0);
        input.setFeedbackAttachmentJson("""
                [{"fileName":"/profile/upload/legacy.txt","name":"篡改.txt","uploadBy":"forged"}]
                """);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.selectWorkContactById(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);

        service.updateDraft(input, "tester", 10L);

        JSONArray attachments = JSON.parseArray(input.getFeedbackAttachmentJson());
        assertEquals(1, attachments.size());
        assertEquals("旧附件.txt", attachments.getJSONObject(0).getString("name"));
        assertEquals("original-user", attachments.getJSONObject(0).getString("uploadBy"));
        assertEquals("2026-07-25 09:00:00", attachments.getJSONObject(0).getString("uploadTime"));
    }

    @Test
    void rejectsDeletedFeedbackReceiptEvenWhenPhysicalFileExists() throws Exception
    {
        Path attachment = tempDirectory.resolve("upload/deleted.txt");
        Files.createDirectories(attachment.getParent());
        Files.writeString(attachment, "abc");
        SfWorkContactAttachmentReceipt receipt = new SfWorkContactAttachmentReceipt();
        receipt.setDelFlag("12");
        when(attachmentReceiptMapper.selectReceiptByFileName("/profile/upload/deleted.txt")).thenReturn(receipt);
        SfWorkContact contact = validFactoryDraft();
        contact.setFeedbackAttachmentJson("[{\"fileName\":\"/profile/upload/deleted.txt\"}]");
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester", 10L));

        assertEquals("反馈附件已失效，请重新上传", error.getMessage());
        verify(mapper, never()).insertWorkContact(any());
    }

    @Test
    void rejectsFeedbackOutsideUploadDirectory() throws Exception
    {
        Files.writeString(tempDirectory.resolve("private.txt"), "private");
        SfWorkContact contact = validFactoryDraft();
        contact.setFeedbackAttachmentJson("[{\"fileName\":\"/profile/upload/../private.txt\"}]");
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester", 10L));

        assertEquals("反馈附件服务器文件不存在或路径非法", error.getMessage());
        verify(mapper, never()).insertWorkContact(any());
    }

    @Test
    void revalidatesInternalProjectBeforeStartingWorkflow()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("所选项目工号不在有效厂内见证计划中", error.getMessage());
        verify(workflowInstanceService, never()).startWorkflowInstance(
                eq(BusinessFormKey.WORK_CONTACT.code()), eq(8L), eq("GZLX-2026-0725-001"), eq("tester"));
    }

    @Test
    void revalidatesDepartmentsBeforeStartingWorkflow()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        existing.setInvolvedDeptIds(List.of(12L));
        existing.setInvolvedDeptJson("[{\"deptId\":12,\"deptName\":\"已停用事业部\"}]");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("涉及事业部包含不存在或已停用的部门", error.getMessage());
        verify(workflowInstanceService, never()).startWorkflowInstance(
                eq(BusinessFormKey.WORK_CONTACT.code()), eq(8L), eq("GZLX-2026-0725-001"), eq("tester"));
    }

    @Test
    void startsPublishedWorkflowAndMovesToProjectManagerNode()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        selectBusinessDepartment(existing);
        SysWorkflowInstance started = workflowInstance(0, "信息录入");
        SysWorkflowInstance coordinated = workflowInstance(1, "项目经理协调");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(workflowInstanceService.hasFirstNodeAssignees(
                BusinessFormKey.WORK_CONTACT.code())).thenReturn(true);
        when(workflowInstanceService.isFirstNodeAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 10L)).thenReturn(true);
        when(workflowInstanceService.startWorkflowInstance(
                BusinessFormKey.WORK_CONTACT.code(), 8L, "GZLX-2026-0725-001", "tester"))
            .thenReturn(started);
        when(workflowInstanceService.advanceWorkflowInstance(
                88L, 0, "submit", 10L, "tester", null, "tester", null))
            .thenReturn(coordinated);

        SysWorkflowInstance result = service.startWorkflow(8L, 0, "tester", 10L, true, false, null);

        assertEquals(1, result.getCurrentNodeIndex());
        assertEquals("项目经理协调", result.getCurrentNodeName());
        verify(workflowInstanceService).advanceWorkflowInstance(
                88L, 0, "submit", 10L, "tester", null, "tester", null);
        verify(workflowInstanceService, never()).isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 88L, 10L);
    }

    @Test
    void startsDqtCreatedDraftWithDqtHandlePermissionWhenFirstNodeHasNoAssignee()
    {
        SysWorkflowInstance started = workflowInstance(0, "信息录入");
        started.setConfigSnapshot(started.getConfigSnapshot().replace(
                "\"assignees\":[{\"userId\":10}],", ""));
        prepareSuccessfulStart(started);
        when(dqtUploadRecordMapper.countCreatedContactSource(8L)).thenReturn(1);
        when(workflowInstanceService.hasFirstNodeAssignees(
                BusinessFormKey.WORK_CONTACT.code())).thenReturn(false);

        service.startWorkflow(8L, 0, "tester", 10L, false, true, null);

        verify(workflowInstanceService).advanceWorkflowInstance(
                88L, 0, "submit", 10L, "tester", null, "tester", null);
    }

    @Test
    void startsOrdinaryDraftWithRegularPermissionWhenFirstNodeHasNoAssignee()
    {
        SysWorkflowInstance started = workflowInstance(0, "信息录入");
        started.setConfigSnapshot(started.getConfigSnapshot().replace(
                "\"assignees\":[{\"userId\":10}],", ""));
        prepareSuccessfulStart(started);
        when(workflowInstanceService.hasFirstNodeAssignees(
                BusinessFormKey.WORK_CONTACT.code())).thenReturn(false);

        service.startWorkflow(8L, 0, "tester", 10L, true, false, null);

        verify(workflowInstanceService).advanceWorkflowInstance(
                88L, 0, "submit", 10L, "tester", null, "tester", null);
    }

    @Test
    void rejectsDqtHandlePermissionForOrdinaryDraft()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(dqtUploadRecordMapper.countCreatedContactSource(8L)).thenReturn(0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, false, true, null));

        assertEquals("当前用户没有发起工作联系单流程权限", error.getMessage());
        verify(workflowInstanceService, never()).startWorkflowInstance(
                eq(BusinessFormKey.WORK_CONTACT.code()), eq(8L), any(), eq("tester"));
    }

    @Test
    void rejectsDqtCreatedDraftWhenOnlyRegularDraftPermissionIsPresent()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(dqtUploadRecordMapper.countCreatedContactSource(8L)).thenReturn(1);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("当前用户没有发起工作联系单流程权限", error.getMessage());
        verify(workflowInstanceService, never()).startWorkflowInstance(
                eq(BusinessFormKey.WORK_CONTACT.code()), eq(8L), any(), eq("tester"));
    }

    @Test
    void projectManagerSubmitsCoordinationUsingFrozenSnapshot()
    {
        SfWorkContact existing = runningContact(2);
        SysWorkflowInstance current = workflowInstance(1, "项目经理协调");
        SysWorkflowInstance advanced = workflowInstance(2, "业务部门处理");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(current);
        when(workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 88L, 20L)).thenReturn(true);
        when(mapper.updateWorkContactProcessing(any(SfWorkContact.class))).thenReturn(1);
        when(workflowInstanceService.advanceWorkflowInstance(
                88L, 1, "submit", 20L, "pm", "同意协调方案", "pm", List.of(30L))).thenReturn(advanced);

        SfWorkContactProcessRequest request = processRequest(2, 1, "同意协调方案");
        request.setAdditionalTargetAssigneeIds(List.of(30L));
        SysWorkflowInstance result = service.processCurrentNode(8L, request, "pm", 20L);

        assertEquals(2, result.getCurrentNodeIndex());
        ArgumentCaptor<SfWorkContact> saved = ArgumentCaptor.forClass(SfWorkContact.class);
        verify(mapper).updateWorkContactProcessing(saved.capture());
        assertEquals(3, saved.getValue().getRevision());
        assertEquals(null, saved.getValue().getBusinessReplyAttachmentJson());
        verify(workflowInstanceService).advanceWorkflowInstance(
                88L, 1, "submit", 20L, "pm", "同意协调方案", "pm", List.of(30L));
    }

    @Test
    void businessHandlerSubmitsOpinionAndVerifiedReplyAttachment() throws Exception
    {
        Path attachment = tempDirectory.resolve("upload/2026/07/25/reply.pdf");
        Files.createDirectories(attachment.getParent());
        Files.write(attachment, new byte[] { 1, 2, 3, 4 });
        SfWorkContact existing = runningContact(3);
        SysWorkflowInstance current = workflowInstance(2, "业务部门处理");
        SysWorkflowInstance advanced = workflowInstance(3, "审核");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(current);
        when(workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 88L, 30L)).thenReturn(true);
        when(mapper.updateWorkContactProcessing(any(SfWorkContact.class))).thenReturn(1);
        when(workflowInstanceService.advanceWorkflowInstanceWithAttachments(
                eq(88L), eq(2), eq("submit"), eq(30L), eq("biz"), eq("已完成处理"), eq("biz"), eq(null), anyString())).thenReturn(advanced);
        // 业务回复附件只认当前用户的上传回执，名称、大小、上传人和地址均以回执为准。
        when(attachmentReceiptMapper.selectOwnedReceipt(21L, 30L))
            .thenReturn(replyReceipt(21L, "/profile/upload/2026/07/25/reply.pdf", "回复.pdf", 4L, 30L, "biz"));
        SfWorkContactProcessRequest request = processRequest(3, 2, "已完成处理");
        request.setBusinessReplyAttachmentJson(
                "[{\"receiptId\":21,\"name\":\"伪造.pdf\",\"fileName\":\"/profile/upload/2026/07/25/reply.pdf\",\"url\":\"javascript:alert(1)\"}]");

        SysWorkflowInstance result = service.processCurrentNode(8L, request, "biz", 30L);

        assertEquals(3, result.getCurrentNodeIndex());
        ArgumentCaptor<SfWorkContact> saved = ArgumentCaptor.forClass(SfWorkContact.class);
        verify(mapper).updateWorkContactProcessing(saved.capture());
        JSONObject stored = JSON.parseArray(
                saved.getValue().getBusinessReplyAttachmentJson()).getJSONObject(0);
        assertEquals("回复.pdf", stored.getString("name"));
        assertEquals("/profile/upload/2026/07/25/reply.pdf", stored.getString("fileName"));
        assertEquals(4L, stored.getLongValue("size"));
        assertEquals("biz", stored.getString("uploadBy"));
        assertEquals(21L, stored.getLongValue("receiptId"));
        assertEquals("/profile/upload/2026/07/25/reply.pdf", stored.getString("url"));
        verify(workflowInstanceService).advanceWorkflowInstanceWithAttachments(
                eq(88L), eq(2), eq("submit"), eq(30L), eq("biz"), eq("已完成处理"), eq("biz"), eq(null), anyString());
    }

    @Test
    void auditHandlerClosesWorkflowUsingFrozenSnapshot()
    {
        SfWorkContact existing = runningContact(4);
        SysWorkflowInstance current = workflowInstance(3, "审核");
        SysWorkflowInstance completed = workflowInstance(3, "审核");
        completed.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(current);
        when(workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 88L, 40L)).thenReturn(true);
        when(mapper.updateWorkContactProcessing(any(SfWorkContact.class))).thenReturn(1);
        when(workflowInstanceService.advanceWorkflowInstance(
                88L, 3, "submit", 40L, "auditor", "审核通过", "auditor", null))
            .thenReturn(completed);

        SysWorkflowInstance result = service.processCurrentNode(
                8L, processRequest(4, 3, "审核通过"), "auditor", 40L);

        assertEquals(WorkflowInstanceStatus.COMPLETED.getCode(), result.getInstanceStatus());
        verify(workflowInstanceService).advanceWorkflowInstance(
                88L, 3, "submit", 40L, "auditor", "审核通过", "auditor", null);
    }

    @Test
    void returnsCurrentNodeToPreviousFrozenSnapshotNode()
    {
        SfWorkContact existing = runningContact(4);
        SysWorkflowInstance current = workflowInstance(3, "审核");
        SysWorkflowInstance returned = workflowInstance(2, "业务部门处理");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(current);
        when(workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 88L, 40L)).thenReturn(true);
        when(mapper.updateWorkContactProcessing(any(SfWorkContact.class))).thenReturn(1);
        when(workflowInstanceService.rollbackWorkflowInstance(
                88L, 3, 2, "reject", 40L, "auditor", "请补充回复附件", "auditor"))
            .thenReturn(returned);

        SysWorkflowInstance result = service.rejectCurrentNode(
                8L, processRequest(4, 3, "请补充回复附件"), "auditor", 40L);

        assertEquals(2, result.getCurrentNodeIndex());
        verify(workflowInstanceService).rollbackWorkflowInstance(
                88L, 3, 2, "reject", 40L, "auditor", "请补充回复附件", "auditor");
    }

    @Test
    void rejectsBlankSubjectWhenReturnedInformationEntryResubmits()
    {
        SfWorkContact existing = runningContact(4);
        SysWorkflowInstance current = workflowInstance(0, "信息录入");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(current);
        when(workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 88L, 10L)).thenReturn(true);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(mapper.updateWorkContact(any(SfWorkContact.class))).thenReturn(1);

        SfWorkContactProcessRequest request = processRequest(4, 0, "忽略");
        SfWorkContact information = validFactoryDraft();
        information.setSubject("   ");
        request.setInformation(information);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.processCurrentNode(8L, request, "creator", 10L));

        assertEquals("主题不能为空", error.getMessage());
        verify(mapper, never()).updateWorkContact(any(SfWorkContact.class));
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                any(), any(Integer.class), any(), any(), any(), any(), any(), any());
    }

    @Test
    void rejectsBlankSupervisionOpinionWhenReturnedInformationEntryResubmits()
    {
        SfWorkContact existing = runningContact(4);
        SysWorkflowInstance current = workflowInstance(0, "信息录入");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(current);
        when(workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 88L, 10L)).thenReturn(true);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(mapper.updateWorkContact(any(SfWorkContact.class))).thenReturn(1);

        SfWorkContactProcessRequest request = processRequest(4, 0, "忽略");
        SfWorkContact information = validFactoryDraft();
        information.setSupervisionOpinion("\t\n");
        request.setInformation(information);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.processCurrentNode(8L, request, "creator", 10L));

        assertEquals("监造意见不能为空", error.getMessage());
        verify(mapper, never()).updateWorkContact(any(SfWorkContact.class));
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                any(), any(Integer.class), any(), any(), any(), any(), any(), any());
    }

    @Test
    void terminatesRunningWorkflowWithReasonAndRevisionLock()
    {
        SfWorkContact existing = runningContact(4);
        SysWorkflowInstance current = workflowInstance(2, "业务部门处理");
        SysWorkflowInstance terminated = workflowInstance(2, "业务部门处理");
        terminated.setInstanceStatus(WorkflowInstanceStatus.TERMINATED.getCode());
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(current);
        when(mapper.updateWorkContactProcessing(any(SfWorkContact.class))).thenReturn(1);
        when(workflowInstanceService.terminateWorkflowInstance(
                88L, 99L, "manager", "项目取消", "manager")).thenReturn(terminated);

        SfWorkContactTerminateRequest request = new SfWorkContactTerminateRequest();
        request.setExpectedRevision(4);
        request.setReason("项目取消");
        SysWorkflowInstance result = service.terminateWorkflow(8L, request, "manager", 99L);

        assertEquals(WorkflowInstanceStatus.TERMINATED.getCode(), result.getInstanceStatus());
        verify(workflowInstanceService).terminateWorkflowInstance(
                88L, 99L, "manager", "项目取消", "manager");
    }

    @Test
    void coSignerPreservesExistingReplyAttachmentSnapshotAndAddsNewAttachment() throws Exception
    {
        Path original = tempDirectory.resolve("upload/2026/07/25/original.pdf");
        Path additional = tempDirectory.resolve("upload/2026/07/25/additional.pdf");
        Files.createDirectories(original.getParent());
        Files.write(original, new byte[] { 1, 2, 3, 4 });
        Files.write(additional, new byte[] { 5, 6, 7 });
        SfWorkContact existing = runningContact(3);
        existing.setBusinessReplyAttachmentJson("""
                [{"name":"首次回复.pdf","fileName":"/profile/upload/2026/07/25/original.pdf",
                  "size":4,"uploadBy":"first-biz","uploadTime":"2026-07-25 09:00:00"}]
                """);
        SysWorkflowInstance current = workflowInstance(2, "业务部门处理");
        SysWorkflowInstance stillProcessing = workflowInstance(2, "业务部门处理");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(current);
        when(workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 88L, 31L)).thenReturn(true);
        when(mapper.updateWorkContactProcessing(any(SfWorkContact.class))).thenReturn(1);
        when(workflowInstanceService.advanceWorkflowInstanceWithAttachments(
                eq(88L), eq(2), eq("submit"), eq(31L), eq("second-biz"), eq("完成会签"), eq("second-biz"), eq(null), anyString()))
            .thenReturn(stillProcessing);
        when(attachmentReceiptMapper.selectOwnedReceipt(22L, 31L)).thenReturn(replyReceipt(
                22L, "/profile/upload/2026/07/25/additional.pdf", "新增回复.pdf", 3L, 31L, "second-biz"));
        SfWorkContactProcessRequest request = processRequest(3, 2, "完成会签");
        request.setBusinessReplyAttachmentJson("""
                [{"receiptId":22,"name":"新增回复.pdf","fileName":"/profile/upload/2026/07/25/additional.pdf"}]
                """);

        SysWorkflowInstance result = service.processCurrentNode(8L, request, "second-biz", 31L);

        assertEquals(2, result.getCurrentNodeIndex());
        ArgumentCaptor<SfWorkContact> saved = ArgumentCaptor.forClass(SfWorkContact.class);
        verify(mapper).updateWorkContactProcessing(saved.capture());
        JSONArray attachments = JSON.parseArray(saved.getValue().getBusinessReplyAttachmentJson());
        JSONObject savedOriginal = attachments.getJSONObject(0);
        JSONObject savedAdditional = attachments.getJSONObject(1);
        assertEquals("首次回复.pdf", savedOriginal.getString("name"));
        assertEquals("first-biz", savedOriginal.getString("uploadBy"));
        assertEquals("2026-07-25 09:00:00", savedOriginal.getString("uploadTime"));
        assertEquals(4L, savedOriginal.getLongValue("size"));
        assertEquals("second-biz", savedAdditional.getString("uploadBy"));
        assertEquals(3L, savedAdditional.getLongValue("size"));
        ArgumentCaptor<String> personal = ArgumentCaptor.forClass(String.class);
        verify(workflowInstanceService).advanceWorkflowInstanceWithAttachments(
                eq(88L), eq(2), eq("submit"), eq(31L), eq("second-biz"), eq("完成会签"), eq("second-biz"), eq(null), personal.capture());
        assertEquals(1, JSON.parseArray(personal.getValue()).size());
        assertEquals(savedAdditional, JSON.parseArray(personal.getValue()).getJSONObject(0));
    }

    @Test
    void coSignerRetainsExistingReplyAttachmentWhenRequestOmitsIt()
    {
        SfWorkContact existing = runningContact(3);
        existing.setBusinessReplyAttachmentJson("""
                [{"name":"首次回复.pdf","fileName":"/profile/upload/2026/07/25/original.pdf",
                  "size":4,"uploadBy":"first-biz","uploadTime":"2026-07-25 09:00:00"}]
                """);
        SysWorkflowInstance current = workflowInstance(2, "业务部门处理");
        SysWorkflowInstance stillProcessing = workflowInstance(2, "业务部门处理");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(current);
        when(workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 88L, 31L)).thenReturn(true);
        when(mapper.updateWorkContactProcessing(any(SfWorkContact.class))).thenReturn(1);
        when(workflowInstanceService.advanceWorkflowInstanceWithAttachments(
                eq(88L), eq(2), eq("submit"), eq(31L), eq("second-biz"), eq("完成会签"), eq("second-biz"), eq(null), anyString()))
            .thenReturn(stillProcessing);

        SysWorkflowInstance result = service.processCurrentNode(
                8L, processRequest(3, 2, "完成会签"), "second-biz", 31L);

        assertEquals(2, result.getCurrentNodeIndex());
        ArgumentCaptor<SfWorkContact> saved = ArgumentCaptor.forClass(SfWorkContact.class);
        verify(mapper).updateWorkContactProcessing(saved.capture());
        JSONArray attachments = JSON.parseArray(saved.getValue().getBusinessReplyAttachmentJson());
        assertEquals(1, attachments.size());
        JSONObject retained = attachments.getJSONObject(0);
        assertEquals("首次回复.pdf", retained.getString("name"));
        assertEquals("first-biz", retained.getString("uploadBy"));
        assertEquals("2026-07-25 09:00:00", retained.getString("uploadTime"));
    }

    @Test
    void rejectsCurrentNodeProcessingWithStaleContactRevision()
    {
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(runningContact(4));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.processCurrentNode(8L, processRequest(3, 1, "协调意见"), "pm", 20L));

        assertEquals("工作联系单已被更新，请刷新后重试", error.getMessage());
        verify(workflowInstanceService, never()).selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L);
    }

    @Test
    void rejectsProcessingByNonCurrentAssignee()
    {
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(runningContact(2));
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L))
            .thenReturn(workflowInstance(1, "项目经理协调"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.processCurrentNode(8L, processRequest(2, 1, "协调意见"), "other", 99L));

        assertEquals("当前用户不是项目经理协调节点办理人", error.getMessage());
        verify(mapper, never()).updateWorkContactProcessing(any(SfWorkContact.class));
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                any(), any(Integer.class), any(), any(), any(), any(), any(), any());
    }

    @Test
    void rejectsProcessingWhenExpectedNodeHasAlreadyChanged()
    {
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(runningContact(2));
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L))
            .thenReturn(workflowInstance(2, "业务部门处理"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.processCurrentNode(8L, processRequest(2, 1, "协调意见"), "pm", 20L));

        assertEquals("当前任务已办理或节点已流转，请刷新后重试", error.getMessage());
        verify(mapper, never()).updateWorkContactProcessing(any(SfWorkContact.class));
    }

    @Test
    void detailIncludesWorkflowTaskHistory()
    {
        SfWorkContact existing = runningContact(2);
        SysWorkflowInstance instance = workflowInstance(2, "业务部门处理");
        SysWorkflowTask task = new SysWorkflowTask();
        task.setNodeIndex(1);
        task.setAssigneeUserName("项目经理");
        task.setOpinion("协调完成");
        when(mapper.selectWorkContactById(8L)).thenReturn(existing);
        when(mapper.countVisibleWorkContact(8L, "viewer", 90L, false,
                Map.of("visibleWorkflowRecordTypes", List.of(0, 2)))).thenReturn(1);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(instance);
        when(workflowInstanceService.selectWorkflowTaskHistory(88L)).thenReturn(List.of(task));

        SfWorkContact result = service.selectWorkContactById(8L, "viewer", 90L);

        assertEquals(List.of(task), result.getWorkflowTaskHistory());
        assertEquals("submit", result.getWorkflowNodes().getJSONObject(2)
                .getJSONArray("actions").getString(0));
    }

    @Test
    void rejectsStartWhenCreatorIsNotFirstSnapshotAssignee()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(workflowInstanceService.hasFirstNodeAssignees(
                BusinessFormKey.WORK_CONTACT.code())).thenReturn(true);
        when(workflowInstanceService.isFirstNodeAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 10L)).thenReturn(false);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("当前用户不是流程快照中的信息录入节点办理人", error.getMessage());
        verify(workflowInstanceService, never()).startWorkflowInstance(
                eq(BusinessFormKey.WORK_CONTACT.code()), eq(8L), any(), eq("tester"));
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"), any());
    }

    @Test
    void draftCanStartOnlyWhenCreatorIsFirstConfiguredAssignee()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
        snapshot.setConfigSnapshot(workflowInstance(0, "信息录入").getConfigSnapshot());
        when(mapper.selectWorkContactById(8L)).thenReturn(existing);
        when(mapper.countVisibleWorkContact(8L, "tester", 10L, false,
                Map.of("visibleWorkflowRecordTypes", List.of(0, 2)))).thenReturn(1);
        when(workflowInstanceService.ensureEnabledWorkflowSnapshot(
                BusinessFormKey.WORK_CONTACT.code(), null)).thenReturn(snapshot);
        when(workflowInstanceService.isFirstNodeAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 10L)).thenReturn(true);

        SfWorkContact result = service.selectWorkContactById(8L, "tester", 10L);

        assertTrue(result.getCanStart());
        assertEquals(4, result.getWorkflowNodes().size());
    }

    @Test
    void rejectsStartWhenExpectedRevisionIsStale()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        existing.setRevision(3);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 2, "tester", 10L, true, false, null));

        assertEquals("工作联系单已被更新，请刷新后重试", error.getMessage());
        verify(workflowInstanceService, never()).selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L);
        verify(workflowInstanceService, never()).startWorkflowInstance(
                eq(BusinessFormKey.WORK_CONTACT.code()), eq(8L), any(), eq("tester"));
    }

    @Test
    void rejectsStartWithoutExpectedRevision()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        existing.setRevision(0);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, null, "tester", 10L, true, false, null));

        assertEquals("工作联系单已被更新，请刷新后重试", error.getMessage());
        verify(workflowInstanceService, never()).selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L);
    }

    @Test
    void rejectsDuplicateWorkflowStart()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        existing.setRevision(0);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(new SysWorkflowInstance());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("工作联系单已发起流程，信息录入内容不可修改", error.getMessage());
        verify(workflowInstanceService, never()).startWorkflowInstance(
                eq(BusinessFormKey.WORK_CONTACT.code()), eq(8L), any(), eq("tester"));
    }

    @Test
    void rejectsSnapshotWithExtraOrMisplacedSection()
    {
        SysWorkflowInstance started = startableWorkflowInstance();
        started.setConfigSnapshot(started.getConfigSnapshot().replace(
                "\"sectionKeys\":[\"stage1_info\"]",
                "\"sectionKeys\":[\"stage1_info\",\"stage2_pm\"]"));
        prepareSuccessfulStart(started);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("工作联系单流程第1节点只能映射「stage1_info」业务分块", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"), any());
    }

    @Test
    void rejectsSnapshotWithoutExactlyFourNodes()
    {
        SysWorkflowInstance started = startableWorkflowInstance();
        JSONObject snapshot = JSON.parseObject(started.getConfigSnapshot());
        snapshot.getJSONArray("nodes").remove(3);
        started.setConfigSnapshot(snapshot.toJSONString());
        prepareSuccessfulStart(started);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("工作联系单流程配置必须恰好包含四个业务节点", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"), any());
    }

    @Test
    void acceptsSnapshotWithFourBusinessNodesAndEndNode()
    {
        SysWorkflowInstance started = startableWorkflowInstance();
        JSONObject snapshot = JSON.parseObject(started.getConfigSnapshot());
        snapshot.getJSONArray("nodes").add(workflowEndNode());
        started.setConfigSnapshot(snapshot.toJSONString());
        prepareSuccessfulStart(started);

        service.startWorkflow(8L, 0, "tester", 10L, true, false, null);

        verify(workflowInstanceService).advanceWorkflowInstance(
                88L, 0, "submit", 10L, "tester", null, "tester", null);
    }

    @Test
    void rejectsSnapshotWithEndNodeBeforeBusinessNodes()
    {
        SysWorkflowInstance started = startableWorkflowInstance();
        JSONObject snapshot = JSON.parseObject(started.getConfigSnapshot());
        snapshot.getJSONArray("nodes").add(2, workflowEndNode());
        started.setConfigSnapshot(snapshot.toJSONString());
        prepareSuccessfulStart(started);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("工作联系单流程结束节点只能配置一个且必须位于最后", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"), any());
    }

    @Test
    void rejectsSnapshotWithMultipleEndNodes()
    {
        SysWorkflowInstance started = startableWorkflowInstance();
        JSONObject snapshot = JSON.parseObject(started.getConfigSnapshot());
        snapshot.getJSONArray("nodes").add(workflowEndNode());
        snapshot.getJSONArray("nodes").add(workflowEndNode());
        started.setConfigSnapshot(snapshot.toJSONString());
        prepareSuccessfulStart(started);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("工作联系单流程结束节点只能配置一个且必须位于最后", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"), any());
    }

    @Test
    void rejectsSnapshotWithEndNodeAndMisplacedSection()
    {
        SysWorkflowInstance started = startableWorkflowInstance();
        JSONObject snapshot = JSON.parseObject(started.getConfigSnapshot());
        snapshot.getJSONArray("nodes").getJSONObject(1)
                .put("sectionKeys", JSON.parseArray("[\"stage3_biz\"]"));
        snapshot.getJSONArray("nodes").add(workflowEndNode());
        started.setConfigSnapshot(snapshot.toJSONString());
        prepareSuccessfulStart(started);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("工作联系单流程第2节点只能映射「stage2_pm」业务分块", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"), any());
    }

    @Test
    void rejectsSnapshotWhoseFirstNodeUsesAllSign()
    {
        SysWorkflowInstance started = startableWorkflowInstance();
        started.setConfigSnapshot(started.getConfigSnapshot().replace(
                "\"signMode\":0", "\"signMode\":1"));
        prepareSuccessfulStart(started);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("工作联系单流程首节点必须使用系统默认、或签或单人办理", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"), any());
    }

    @Test
    void rejectsSnapshotWhoseFirstNodeHasNoSubmitAction()
    {
        SysWorkflowInstance started = startableWorkflowInstance();
        started.setConfigSnapshot(started.getConfigSnapshot().replace(
                "\"actions\":[\"submit\"]", "\"actions\":[\"save\"]"));
        prepareSuccessfulStart(started);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        assertEquals("工作联系单流程首节点必须配置提交动作", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"), any());
    }

    /**
     * 构造流程快照中的标准结束节点。
     * 输入：无。
     * 输出：type=END 且无业务分块的节点 JSON。
     * 约束：仅用于测试，不参与生产配置生成。
     */
    private JSONObject workflowEndNode()
    {
        return JSON.parseObject("""
                {"nodeCode":"COMPLETED","name":"完成","type":3,"role":"系统","actions":[],"sectionKeys":[]}
                """);
    }

    private SysWorkflowInstance workflowInstance(int nodeIndex, String nodeName)
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(88L);
        instance.setCurrentNodeIndex(nodeIndex);
        instance.setCurrentNodeName(nodeName);
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setConfigSnapshot("""
                {"nodes":[
                  {"name":"信息录入","type":0,"signMode":0,"assignees":[{"userId":10}],"actions":["submit"],"sectionKeys":["stage1_info"]},
                  {"name":"项目经理协调","type":1,"assignees":[{"userId":20}],"actions":["submit"],"sectionKeys":["stage2_pm"]},
                  {"name":"业务部门处理","type":0,"assignees":[{"userId":30}],"actions":["submit","reject"],"sectionKeys":["stage3_biz"]},
                  {"name":"审核","type":1,"assignees":[{"userId":40}],"actions":["submit","reject"],"sectionKeys":["stage4_audit"]}
                ]}
                """);
        return instance;
    }

    private SfWorkContact runningContact(int revision)
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactId(8L);
        contact.setContactNo("GZLX-2026-0725-001");
        contact.setCreateBy("creator");
        contact.setRevision(revision);
        return contact;
    }

    /** 当前用户的业务回复附件上传回执。 */
    private static SfWorkContactAttachmentReceipt replyReceipt(Long receiptId, String fileName, String originalName,
            Long fileSize, Long uploaderUserId, String uploaderName)
    {
        SfWorkContactAttachmentReceipt receipt = new SfWorkContactAttachmentReceipt();
        receipt.setReceiptId(receiptId);
        receipt.setFileName(fileName);
        receipt.setOriginalName(originalName);
        receipt.setFileSize(fileSize);
        receipt.setUploaderUserId(uploaderUserId);
        receipt.setUploaderName(uploaderName);
        receipt.setCreateTime(java.util.Date.from(Instant.parse("2026-07-25T02:00:00Z")));
        receipt.setDelFlag("0");
        return receipt;
    }

    private SfWorkContactProcessRequest processRequest(int revision, int nodeIndex, String opinion)
    {
        SfWorkContactProcessRequest request = new SfWorkContactProcessRequest();
        request.setExpectedRevision(revision);
        request.setExpectedNodeIndex(nodeIndex);
        request.setOpinion(opinion);
        return request;
    }

    private SysWorkflowInstance startableWorkflowInstance()
    {
        return workflowInstance(0, "信息录入");
    }

    /** 构造已选事业部的业务表单，不参与流程分派。 */
    private void selectBusinessDepartment(SfWorkContact contact)
    {
        contact.setInvolvedDeptJson("[{\"deptId\":12,\"deptName\":\"事业部乙\"}]");
        contact.setInvolvedDeptIds(List.of(12L));
        SysDept department = new SysDept();
        department.setDeptId(12L);
        department.setDeptName("事业部乙");
        department.setStatus("0");
        when(deptMapper.selectDeptList(any())).thenReturn(List.of(department));
    }

    /** 通用选人失败发生在实例创建之后，真实 Spring 代理必须回滚整个发起事务。 */
    @Test
    void manualSelectionFailureRollsBackOuterStartTransaction()
    {
        prepareSuccessfulStart(startableWorkflowInstance());
        when(workflowInstanceService.advanceWorkflowInstance(88L, 0, "submit", 10L,
                "tester", null, "tester", null)).thenThrow(new ServiceException("请选择指定办理人后再提交"));
        boolean[] result = new boolean[2];
        var proxy = transactionalService(result);

        assertThrows(ServiceException.class, () -> proxy.startWorkflow(8L, 0, "tester", 10L, true, false, null));

        verify(workflowInstanceService).startWorkflowInstance(1, 8L, "GZLX-2026-0725-001", "tester");
        assertTrue(result[1]);
        assertFalse(result[0]);
    }

    /** 使用真实 Spring 事务拦截器核对失败回滚，持久化依赖仍隔离为测试夹具。 */
    private com.liangyu.system.service.ISfWorkContactService transactionalService(boolean[] result)
    {
        var manager = new org.springframework.transaction.support.AbstractPlatformTransactionManager()
        {
            @Override
            protected Object doGetTransaction() { return new Object(); }
            @Override
            protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) { }
            @Override
            protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) { result[0] = true; }
            @Override
            protected void doRollback(org.springframework.transaction.support.DefaultTransactionStatus status) { result[1] = true; }
        };
        var interceptor = new org.springframework.transaction.interceptor.TransactionInterceptor();
        interceptor.setTransactionManager(manager);
        interceptor.setTransactionAttributeSource(new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource());
        var factory = new org.springframework.aop.framework.ProxyFactory(service);
        factory.addAdvice(interceptor);
        return (com.liangyu.system.service.ISfWorkContactService) factory.getProxy();
    }

    @Test
    void returnedSelectionFailureRollsBackFormAndWorkflowTransaction()
    {
        prepareReturnedEntry();
        when(mapper.updateWorkContact(any())).thenReturn(1);
        when(workflowInstanceService.advanceWorkflowInstance(88L, 0, "submit", 10L,
                "creator", "信息录入重新提交", "creator", List.of(999L)))
                .thenThrow(new ServiceException("指定办理人无效或不可用"));
        SfWorkContactProcessRequest request = processRequest(4, 0, null);
        SfWorkContact information = validFactoryDraft();
        information.setInvolvedDeptIds(List.of(34L));
        request.setInformation(information);
        request.setAdditionalTargetAssigneeIds(List.of(999L));
        boolean[] result = new boolean[2];

        assertThrows(ServiceException.class,
                () -> transactionalService(result).processCurrentNode(8L, request, "creator", 10L));

        verify(mapper).updateWorkContact(any());
        verify(workflowInstanceService).recordFormSave(any(), any(), any(), any(), any());
        assertTrue(result[1]);
        assertFalse(result[0]);
    }

    @Test
    void businessDepartmentRemainsRequiredWithoutDispatchRules()
    {
        prepareSuccessfulStart(startableWorkflowInstance());
        SfWorkContact draft = validFactoryDraft();
        draft.setContactId(8L);
        draft.setCreateBy("tester");
        draft.setCreateUserId(10L);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(draft);
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L, true, false, List.of(30L)));
        assertEquals("请选择涉及事业部后再提交", error.getMessage());
        verify(workflowInstanceService, never()).startWorkflowInstance(anyInt(), any(), any(), any());
    }

    @Test
    void startPassesSelectedUsersToGenericWorkflow()
    {
        prepareSuccessfulStart(startableWorkflowInstance());
        service.startWorkflow(8L, 0, "tester", 10L, true, false, List.of(30L, 40L));
        verify(workflowInstanceService).startWorkflowInstance(1, 8L, "GZLX-2026-0725-001", "tester");
        verify(workflowInstanceService).advanceWorkflowInstance(
                88L, 0, "submit", 10L, "tester", null, "tester", List.of(30L, 40L));
    }

    @Test
    void returnedEntryPreviewUsesFrozenGenericStrategy()
    {
        when(mapper.selectWorkContactById(8L)).thenReturn(runningContact(4));
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(1, 8L))
                .thenReturn(workflowInstance(0, "信息录入"));
        when(workflowInstanceService.isCurrentAssignee(1, 88L, 10L)).thenReturn(true);
        JSONObject expected = new JSONObject().fluentPut("requireManualAssignee", true)
                .fluentPut("assignees", new JSONArray());
        when(workflowInstanceService.previewSubmit(1, 8L, 10L)).thenReturn(expected);

        assertEquals(expected, service.previewWorkContactSubmit(8L, "creator", 10L, false, false));
        verify(mapper, never()).updateWorkContact(any());
        verify(workflowInstanceService, never()).startWorkflowInstance(anyInt(), any(), any(), any());
    }

    @Test
    void returnedEntryChangingDivisionStillPassesExplicitSelection()
    {
        SfWorkContact contact = prepareReturnedEntry();
        when(mapper.updateWorkContact(any())).thenReturn(1);
        SfWorkContactProcessRequest request = processRequest(4, 0, null);
        SfWorkContact information = validFactoryDraft();
        information.setInvolvedDeptIds(List.of(34L));
        request.setInformation(information);
        request.setAdditionalTargetAssigneeIds(List.of(40L));

        service.processCurrentNode(8L, request, "creator", 10L);

        assertEquals(34L, JSON.parseArray(contact.getInvolvedDeptJson()).getJSONObject(0).getLong("deptId"));
        verify(workflowInstanceService).advanceWorkflowInstance(88L, 0, "submit", 10L,
                "creator", "信息录入重新提交", "creator", List.of(40L));
    }

    @Test
    void draftPreviewChecksCreatorWithoutStartingWorkflow()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactId(8L);
        contact.setCreateBy("tester");
        contact.setCreateUserId(10L);
        when(mapper.selectWorkContactById(8L)).thenReturn(contact);
        JSONObject expected = new JSONObject().fluentPut("requireManualAssignee", true);
        when(workflowInstanceService.previewSubmit(1, 8L, 10L)).thenReturn(expected);

        assertEquals(expected, service.previewWorkContactSubmit(8L, "tester", 10L, true, false));
        assertThrows(ServiceException.class,
                () -> service.previewWorkContactSubmit(8L, "other", 20L, true, true));
        verify(mapper, never()).updateWorkContact(any());
        verify(workflowInstanceService, never()).startWorkflowInstance(anyInt(), any(), any(), any());
    }

    @Test
    void draftPreviewChecksSourcePermissionAndFirstNodeEligibility()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactId(8L);
        contact.setCreateBy("tester");
        contact.setCreateUserId(10L);
        when(mapper.selectWorkContactById(8L)).thenReturn(contact);
        assertThrows(ServiceException.class,
                () -> service.previewWorkContactSubmit(8L, "tester", 10L, false, true));
        when(dqtUploadRecordMapper.countCreatedContactSource(8L)).thenReturn(1);
        assertThrows(ServiceException.class,
                () -> service.previewWorkContactSubmit(8L, "tester", 10L, true, false));
        when(workflowInstanceService.hasFirstNodeAssignees(1)).thenReturn(true);
        assertThrows(ServiceException.class,
                () -> service.previewWorkContactSubmit(8L, "tester", 10L, false, true));
        verify(workflowInstanceService, never()).previewSubmit(anyInt(), any(), any());
        when(workflowInstanceService.isFirstNodeAssignee(1, 10L)).thenReturn(true);
        service.previewWorkContactSubmit(8L, "tester", 10L, false, true);
        verify(workflowInstanceService).previewSubmit(1, 8L, 10L);
    }

    /** 首节点重提夹具保留业务事业部，分派仍由通用流程决定。 */
    private SfWorkContact prepareReturnedEntry()
    {
        SfWorkContact contact = runningContact(4);
        contact.setInvolvedDeptJson("[{\"deptId\":12,\"deptName\":\"原事业部\"}]");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(contact);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(1, 8L))
                .thenReturn(workflowInstance(0, "信息录入"));
        when(workflowInstanceService.isCurrentAssignee(1, 88L, 10L)).thenReturn(true);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        SysDept department = new SysDept();
        department.setDeptId(34L);
        department.setDeptName("新事业部");
        department.setStatus("0");
        when(deptMapper.selectDeptList(any())).thenReturn(List.of(department));
        return contact;
    }

    private void prepareSuccessfulStart(SysWorkflowInstance started)
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        existing.setCreateUserId(10L);
        selectBusinessDepartment(existing);
        existing.setRevision(0);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(workflowInstanceService.startWorkflowInstance(
                BusinessFormKey.WORK_CONTACT.code(), 8L, "GZLX-2026-0725-001", "tester"))
            .thenReturn(started);
    }

    @Test
    void rejectsAttachmentThatDoesNotExistOnServer()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setFeedbackAttachmentJson(
            "[{\"name\":\"说明.pdf\",\"fileName\":\"/profile/upload/2026/07/25/missing.pdf\"}]");
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.addDraft(contact, "tester"));

        assertEquals("反馈附件服务器文件不存在或路径非法", error.getMessage());
        verify(mapper, never()).insertWorkContact(any(SfWorkContact.class));
    }

    @Test
    void importRejectsEntireBatchAndMarksInvalidCell() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(
            project("J-001", "项目A"), project("J-002", "项目B")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());

        Map<String, Object> result = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "", "质量", "", "", "有效监造意见"},
            {"厂内", "J-002", "", "进度", "", "", "另一条有效说明"}
        }), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals(2, result.get("total"));
        assertEquals(0, result.get("success"));
        assertEquals(2, result.get("failedCount"));
        assertEquals(0, result.get("skipped"));
        verify(mapper, never()).insertWorkContacts(any());

        Path errorFile = tempDirectory.resolve("download").resolve(String.valueOf(result.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(errorFile.toFile()))
        {
            Row errorRow = workbook.getSheet("工作联系单草稿").getRow(2);
            XSSFCellStyle rowStyle = (XSSFCellStyle) errorRow.getCell(0).getCellStyle();
            XSSFCellStyle cellStyle = (XSSFCellStyle) errorRow.getCell(3).getCellStyle();
            assertEquals("FFFFF566", rowStyle.getFillForegroundXSSFColor().getARGBHex());
            assertEquals("FFFFF566", cellStyle.getFillForegroundXSSFColor().getARGBHex());
            assertEquals(FillPatternType.SOLID_FOREGROUND, rowStyle.getFillPattern());
            assertTrue(workbook.getFontAt(cellStyle.getFontIndexAsInt()).getBold());
            assertEquals("错误说明", workbook.getSheet("工作联系单草稿").getRow(0).getCell(7).getStringCellValue());
        }
    }

    @Test
    void importPersistsValidBatchAsOwnedDrafts() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(
            project("J-001", "项目A"), project("J-002", "项目B")));
        SysDept department = new SysDept();
        department.setDeptId(12L);
        department.setDeptName("发电机事业部");
        department.setStatus("0");
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of(department));
        stubImportedDrafts("GZLX-001", "GZLX-002");

        Map<String, Object> result = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "", "质量", "", "发电机事业部", "监造意见A"},
            {"厂内", "J-002", "", "技术", "自定义主题", "", "监造意见B"}
        }), "tester");

        assertEquals(Boolean.FALSE, result.get("failed"));
        assertEquals(2, result.get("success"));
        assertEquals(2, result.get("created"));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SfWorkContact>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).insertWorkContacts(captor.capture());
        List<SfWorkContact> contacts = captor.getValue();
        assertEquals("项目A", contacts.get(0).getProjectName());
        assertEquals("关于【J-001】的工作联系单", contacts.get(0).getSubject());
        assertEquals("[{\"deptId\":12,\"deptName\":\"发电机事业部\"}]",
            contacts.get(0).getInvolvedDeptJson());
        assertEquals("tester", contacts.get(0).getCreateBy());
        assertEquals("草稿", result.get("draftStatusLabel"));
    }

    @Test
    void importRequiresProjectNameWhenJobNoHasMultipleCandidates() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(
            project("J-001", "项目A"), project("J-001", "项目B")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());

        Map<String, Object> result = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "", "质量", "", "", "监造意见"}
        }), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        verify(mapper, never()).insertWorkContacts(any());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> errors = (List<Map<String, Object>>) result.get("errors");
        assertEquals("项目名称", errors.get(0).get("columnName"));
        assertEquals("同一项目工号存在多个项目名称，请填写项目名称进行精确匹配",
            errors.get(0).get("message"));
    }

    @Test
    void importRejectsProjectNameOutsideAmbiguousCandidates() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(
            project("J-001", "项目A"), project("J-001", "项目B")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());

        Map<String, Object> result = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "项目C", "质量", "", "", "监造意见"}
        }), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        verify(mapper, never()).insertWorkContacts(any());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> errors = (List<Map<String, Object>>) result.get("errors");
        assertEquals("项目名称必须精确匹配该工号的有效厂内见证计划候选",
            errors.get(0).get("message"));
    }

    @Test
    void importUsesExactProjectNameToResolveAmbiguousJobNo() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(
            project("J-001", "项目A"), project("J-001", "项目B")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        stubImportedDrafts("GZLX-001");

        Map<String, Object> result = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "项目B", "质量", "", "", "监造意见"}
        }), "tester");

        assertEquals(Boolean.FALSE, result.get("failed"));
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<SfWorkContact>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).insertWorkContacts(captor.capture());
        assertEquals("项目B", captor.getValue().get(0).getProjectName());
    }

    @Test
    void importThrowsWhenBatchInsertReceiptIsIncomplete() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(
            project("J-001", "项目A"), project("J-002", "项目B")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        stubImportedDrafts("GZLX-001", "GZLX-002");
        org.mockito.Mockito.doReturn(List.of(new SfWorkContact())).when(mapper).insertWorkContacts(any());

        ServiceException error = assertThrows(ServiceException.class,
            () -> service.importDrafts(workContactExcel(new Object[][] {
                {"厂内", "J-001", "", "质量", "", "", "监造意见A"},
                {"厂内", "J-002", "", "技术", "", "", "监造意见B"}
            }), "tester"));

        assertEquals("工作联系单草稿导入失败，请重试", error.getMessage());
        verify(mapper).insertWorkContacts(any());
    }

    @Test
    void importRejectsFileLargerThanGlobalTenMegabyteLimit()
    {
        MockMultipartFile file = new MockMultipartFile("file", "oversized.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            new byte[10 * 1024 * 1024 + 1]);

        Map<String, Object> result = service.importDrafts(file, "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：文件不能超过10MB", result.get("message"));
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importRejectsSparseWorksheetBeyondBusinessRowLimit() throws Exception
    {
        Map<String, Object> result = service.importDrafts(workContactExcelWithSparseCell(5011, 0, "厂内"),
            "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：业务数据不能超过5000行", result.get("message"));
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importRejectsWorksheetUsingColumnsOutsideTemplateBoundary() throws Exception
    {
        Map<String, Object> result = service.importDrafts(workContactExcelWithSparseCell(0, 20, "额外列"),
            "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：工作表使用列不能超过10列", result.get("message"));
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importRejectsOversizedSecondarySheetEvenWhenTargetSheetIsCompliant() throws Exception
    {
        Map<String, Object> result = service.importDrafts(workbookWithOversizedSecondarySheet(), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：工作簿单个工作表行数不能超过10000行", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).selectInternalProjectOptions(any());
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importRejectsXlsxEntryWhoseExpandedSharedStringsExceedsLimit() throws Exception
    {
        Map<String, Object> result = service.importDrafts(compressedXlsx(
            new String[] {"xl/sharedStrings.xml"},
            new int[] {32 * 1024 * 1024 + 1}), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：XLSX内部文件解压后不能超过32MB", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importRejectsXlsxWhoseEntryCountExceedsLimit() throws Exception
    {
        Map<String, Object> result = service.importDrafts(compressedXlsxWithEntryCount(513), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：XLSX内部文件数量不能超过512个", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importRejectsRenamedXlsxWhoseEntryCountExceedsLimit() throws Exception
    {
        MockMultipartFile xlsx = compressedXlsxWithEntryCount(513);
        MockMultipartFile renamed = new MockMultipartFile("file", "many-entries.xls",
            "application/vnd.ms-excel", xlsx.getBytes());

        Map<String, Object> result = service.importDrafts(renamed, "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：XLSX内部文件数量不能超过512个", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importTreatsPoiZipBombAsResourceLimitWithoutGeneratingErrorWorkbook() throws Exception
    {
        Map<String, Object> result = service.importDrafts(workbookTriggeringPoiZipBomb(), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：Excel压缩内容触发资源安全限制", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importAcceptsRealOle2XlsWithoutZipPreflight() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(project("J-001", "项目A")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        stubImportedDrafts("GZLX-001");

        Map<String, Object> result = service.importDrafts(legacyWorkContactExcel(), "tester");

        assertEquals(Boolean.FALSE, result.get("failed"));
        assertEquals(1, result.get("success"));
        verify(mapper).insertWorkContacts(any());
    }

    @Test
    void importRejectsOle2XlsSparseRowBeforeWorkbookMaterialization() throws Exception
    {
        Map<String, Object> result = service.importDrafts(legacyWorkContactExcelWithSparseRow(10000), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：工作簿单个工作表行数不能超过10000行", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).selectInternalProjectOptions(any());
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importRejectsXlsxWhoseTotalExpandedWorksheetXmlExceedsLimit() throws Exception
    {
        Map<String, Object> result = service.importDrafts(compressedXlsx(
            new String[] {
                "xl/worksheets/sheet1.xml", "xl/worksheets/sheet2.xml",
                "xl/worksheets/sheet3.xml", "xl/worksheets/sheet4.xml"
            },
            new int[] {
                25 * 1024 * 1024, 25 * 1024 * 1024,
                25 * 1024 * 1024, 25 * 1024 * 1024
            }), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：XLSX解压后总大小不能超过96MB", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importStreamsNormalXlsxWorksheetBeforeWorkbookMaterialization() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(project("J-001", "项目A")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        stubImportedDrafts("GZLX-001");

        Map<String, Object> result = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "", "质量", "", "", "监造意见"}
        }), "tester");

        assertEquals(Boolean.FALSE, result.get("failed"));
        assertEquals(1, result.get("success"));
        verify(mapper).insertWorkContacts(any());
    }

    @Test
    void importRejectsXlsxWorksheetPhysicalCellsBeforeWorkbookMaterialization() throws Exception
    {
        Map<String, Object> result = service.importDrafts(
            xlsxWithWorksheetPhysicalCellCount(100001), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：工作簿单元格总数不能超过100000个", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).selectInternalProjectOptions(any());
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void importCountsNamespacePrefixedWorksheetElementsBeforeWorkbookMaterialization() throws Exception
    {
        Map<String, Object> result = service.importDrafts(
            xlsxWithWorksheetXml("worksheets/prefixed.xml", prefixedWorksheetWithRow(10001)), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：工作簿单个工作表行数不能超过10000行", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).selectInternalProjectOptions(any());
    }

    @Test
    void importResolvesRelocatedWorksheetPartBeforeWorkbookMaterialization() throws Exception
    {
        Map<String, Object> result = service.importDrafts(
            xlsxWithWorksheetXml("custom/relocated.xml", worksheetWithRow(10001)), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：工作簿单个工作表行数不能超过10000行", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).selectInternalProjectOptions(any());
    }

    @Test
    void importCountsRepeatedPhysicalWorksheetRowsBeforeWorkbookMaterialization() throws Exception
    {
        StringBuilder worksheet = new StringBuilder("<worksheet><sheetData>");
        for (int rowIndex = 0; rowIndex <= 10000; rowIndex++)
        {
            worksheet.append("<row r=\"1\"/>");
        }
        worksheet.append("</sheetData></worksheet>");

        Map<String, Object> result = service.importDrafts(
            xlsxWithWorksheetXml("worksheets/repeated.xml", worksheet.toString()), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：工作簿单个工作表行数不能超过10000行", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).selectInternalProjectOptions(any());
    }

    @Test
    void importRejectsExcessWorksheetRelationshipsBeforeWorkbookMaterialization() throws Exception
    {
        Map<String, Object> result = service.importDrafts(
            xlsxWithWorksheetRelationshipCount(34, worksheetWithRow(1)), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：XLSX工作表数量不能超过33个", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).selectInternalProjectOptions(any());
    }

    @Test
    void importRejectsSpoofedAttributeWorksheetRelationshipsBeforeWorkbookMaterialization() throws Exception
    {
        Map<String, Object> result = service.importDrafts(
            xlsxWithSpoofedTypeWorksheetRelationshipCount(34, worksheetWithRow(1)), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：XLSX工作表数量不能超过33个", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).selectInternalProjectOptions(any());
    }

    @Test
    void reimportRejectsVisibleToolMetadata() throws Exception
    {
        Map<String, Object> result = reimportMutatedErrorWorkbook(workbook -> {
            int metadataIndex = workbook.getSheetIndex("__sfj_import_marks");
            workbook.setSheetVisibility(metadataIndex, SheetVisibility.VISIBLE);
        });

        assertRejectedMetadata(result);
        assertTrue(String.valueOf(result.get("message")).contains("深度隐藏"), result.toString());
    }

    @Test
    void reimportRejectsForgedToolMetadataHeader() throws Exception
    {
        Map<String, Object> result = reimportMutatedErrorWorkbook(workbook ->
            workbook.getSheet("__sfj_import_marks").getRow(0).getCell(0).setCellValue("FORGED"));

        assertRejectedMetadata(result);
        assertTrue(String.valueOf(result.get("message")).contains("版本、签名或摘要"), result.toString());
    }

    @Test
    void reimportRejectsOutOfRangeToolMetadata() throws Exception
    {
        Map<String, Object> result = reimportMutatedErrorWorkbook(workbook ->
            workbook.getSheet("__sfj_import_marks").getRow(1).getCell(2).setCellValue("99999"));

        assertRejectedMetadata(result);
        assertTrue(String.valueOf(result.get("message")).contains("坐标或列宽越界"), result.toString());
    }

    @Test
    void reimportRejectsDuplicateToolMetadataRecord() throws Exception
    {
        Map<String, Object> result = reimportMutatedErrorWorkbook(workbook -> {
            Sheet metadata = workbook.getSheet("__sfj_import_marks");
            Row source = metadata.getRow(metadata.getLastRowNum());
            Row duplicate = metadata.createRow(metadata.getLastRowNum() + 1);
            for (int columnIndex = 0; columnIndex < source.getLastCellNum(); columnIndex++)
            {
                duplicate.createCell(columnIndex).setCellValue(source.getCell(columnIndex).getStringCellValue());
            }
            Row header = metadata.getRow(0);
            if (header.getLastCellNum() >= 4)
            {
                int rowCount = Integer.parseInt(header.getCell(3).getStringCellValue());
                header.getCell(3).setCellValue(String.valueOf(rowCount + 1));
            }
        });

        assertRejectedMetadata(result);
        assertTrue(String.valueOf(result.get("message")).contains("重复行记录"), result.toString());
    }

    @Test
    void reimportRejectsMetadataThatRequestsBusinessRowDeletion() throws Exception
    {
        Map<String, Object> result = reimportMutatedErrorWorkbook(workbook -> {
            Sheet metadata = workbook.getSheet("__sfj_import_marks");
            metadata.getRow(2).getCell(3).setCellValue("0");
        });

        assertRejectedMetadata(result);
        assertTrue(String.valueOf(result.get("message")).contains("不得删除业务行"), result.toString());
    }

    @Test
    void reimportMetadataCannotDeleteNonEmptyValueOrFormula() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(project("J-001", "项目A")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        Map<String, Object> firstResult = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "", "进度", "", "", "监造意见"}
        }), "tester");
        Path firstErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(firstResult.get("errorFileName")));
        byte[] forgedBytes;
        try (Workbook workbook = WorkbookFactory.create(firstErrorFile.toFile());
            ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Row businessRow = workbook.getSheet("工作联系单草稿").getRow(1);
            businessRow.getCell(0).setCellValue("不可覆盖");
            businessRow.getCell(4).setCellFormula("\"保留公式\"");
            Sheet metadata = workbook.getSheet("__sfj_import_marks");
            Cell states = metadata.getRow(metadata.getLastRowNum()).getCell(5);
            states.setCellValue(markCellsAsOriginallyAbsent(states.getStringCellValue(), 0, 6));
            resignToolMetadata(workbook);
            workbook.write(output);
            forgedBytes = output.toByteArray();
        }

        Map<String, Object> result = service.importDrafts(new MockMultipartFile(
            "file", "forged-values.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", forgedBytes), "tester");

        Path secondErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(result.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(secondErrorFile.toFile()))
        {
            Row row = workbook.getSheet("工作联系单草稿").getRow(1);
            assertEquals("不可覆盖", row.getCell(0).getStringCellValue());
            assertEquals(CellType.FORMULA, row.getCell(4).getCellType());
            assertEquals("\"保留公式\"", row.getCell(4).getCellFormula());
        }
    }

    @Test
    void reimportAcceptsLegacyDispatchMetadataWithoutRestoringBusinessContent() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(project("J-001", "项目A")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        Map<String, Object> firstResult = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "", "进度", "", "", "监造意见"}
        }), "tester");
        Path firstErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(firstResult.get("errorFileName")));
        byte[] legacyBytes;
        try (Workbook workbook = WorkbookFactory.create(firstErrorFile.toFile());
            ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Row businessRow = workbook.getSheet("工作联系单草稿").getRow(1);
            businessRow.getCell(0).setCellValue("不可覆盖");
            businessRow.getCell(4).setCellFormula("\"保留公式\"");
            var comment = workbook.getSheet("工作联系单草稿").createDrawingPatriarch().createCellComment(
                workbook.getCreationHelper().createClientAnchor());
            comment.setString(workbook.getCreationHelper().createRichTextString("保留批注"));
            businessRow.getCell(4).setCellComment(comment);
            convertToolMetadataToLegacyV1(workbook, 6, "被旧元数据覆盖");
            workbook.write(output);
            legacyBytes = output.toByteArray();
        }

        Map<String, Object> result = service.importDrafts(new MockMultipartFile(
            "file", "legacy-dispatch-error.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", legacyBytes), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"), result.toString());
        Path secondErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(result.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(secondErrorFile.toFile()))
        {
            Row row = workbook.getSheet("工作联系单草稿").getRow(1);
            assertEquals("不可覆盖", row.getCell(0).getStringCellValue());
            assertEquals(CellType.FORMULA, row.getCell(4).getCellType());
            assertEquals("\"保留公式\"", row.getCell(4).getCellFormula());
            assertEquals("保留批注", row.getCell(4).getCellComment().getString().getString());
        }
        verify(mapper, never()).insertWorkContact(any(SfWorkContact.class));
    }

    @Test
    void importRemovesExistingResultSheetAndCreatesErrorMarkSheet() throws Exception
    {
        Map<String, Object> result = service.importDrafts(workbookWithForgedResultSheet(), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("row_marked", result.get("errorWorkbookMode"));
        Path errorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(result.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(errorFile.toFile()))
        {
            assertNull(workbook.getSheet("导入结果说明"));
            assertNotNull(workbook.getSheet("导入错误标注"));
        }
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void reimportKeepsThirtyBusinessSheetsWithinTotalSheetBudget() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(
            project("J-001", "项目A"), project("J-002", "项目B")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        Map<String, Object> firstResult = service.importDrafts(workContactExcelWithBusinessSheetCount(30), "tester");
        Path firstErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(firstResult.get("errorFileName")));
        byte[] correctedWorkbook;
        try (Workbook workbook = WorkbookFactory.create(firstErrorFile.toFile());
            ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            assertEquals(32, workbook.getNumberOfSheets());
            workbook.getSheet("工作联系单草稿").getRow(1).getCell(3).setCellValue("质量");
            workbook.write(output);
            correctedWorkbook = output.toByteArray();
        }

        Map<String, Object> secondResult = service.importDrafts(new MockMultipartFile(
            "file", "thirty-sheets-error.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", correctedWorkbook), "tester");

        assertTrue(secondResult.containsKey("errorFileName"), secondResult.toString());
        Path secondErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(secondResult.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(secondErrorFile.toFile()))
        {
            assertEquals(32, workbook.getNumberOfSheets());
        }
    }

    @Test
    void importRejectsThirtyOneBusinessSheetsBeforeGeneratingSystemSheets() throws Exception
    {
        Map<String, Object> result = service.importDrafts(workContactExcelWithBusinessSheetCount(31), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"));
        assertEquals("导入失败：工作簿最多包含30个业务工作表和3个系统工作表", result.get("message"));
        assertFalse(result.containsKey("errorFileName"));
        verify(mapper, never()).insertWorkContacts(any());
    }

    @Test
    void reimportClearsPreviousStylesWithoutDeletingExistingExplanationValue() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(
            project("J-001", "项目A"), project("J-002", "项目B")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        Map<String, Object> firstResult = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "", "进度", "", "", "监造意见A"},
            {"厂内", "J-002", "", "资料", "", "", "监造意见B"}
        }), "tester");
        Path firstErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(firstResult.get("errorFileName")));
        byte[] correctedWorkbook;
        String previousExplanation;
        try (Workbook workbook = WorkbookFactory.create(firstErrorFile.toFile());
            ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Row correctedRow = workbook.getSheet("工作联系单草稿").getRow(1);
            correctedRow.getCell(3).setCellValue("质量");
            previousExplanation = correctedRow.getCell(7).getStringCellValue();
            workbook.write(output);
            correctedWorkbook = output.toByteArray();
        }

        Map<String, Object> secondResult = service.importDrafts(new MockMultipartFile(
            "file", "corrected-error.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", correctedWorkbook), "tester");

        assertTrue(secondResult.containsKey("errorFileName"), secondResult.toString());
        Path secondErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(secondResult.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(secondErrorFile.toFile()))
        {
            Sheet sheet = workbook.getSheet("工作联系单草稿");
            Row correctedRow = sheet.getRow(1);
            Row stillInvalidRow = sheet.getRow(2);
            assertFalse(hasToolYellow(correctedRow.getCell(0)));
            assertFalse(hasToolYellow(correctedRow.getCell(3)));
            assertEquals(previousExplanation, correctedRow.getCell(7).getStringCellValue());
            assertTrue(hasToolYellow(stillInvalidRow.getCell(0)));
            assertTrue(hasToolYellow(stillInvalidRow.getCell(3)));
            assertFalse(stillInvalidRow.getCell(7).getStringCellValue().isBlank());
        }
    }

    @Test
    void reimportKeepsValueEnteredIntoOriginallyAbsentBusinessCell() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(
            project("J-001", "项目A"), project("J-002", "项目B")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        Map<String, Object> firstResult = service.importDrafts(
            workContactExcel(new Object[][] {
                {"厂内", "J-001", "", null, "", "", "监造意见A"},
                {"厂内", "J-002", "", "进度", "", "", "监造意见B"}
            }), "tester");
        Path firstErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(firstResult.get("errorFileName")));
        byte[] correctedWorkbook;
        try (Workbook workbook = WorkbookFactory.create(firstErrorFile.toFile());
            ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            workbook.getSheet("工作联系单草稿").getRow(1).getCell(3).setCellValue("质量");
            workbook.write(output);
            correctedWorkbook = output.toByteArray();
        }

        Map<String, Object> result = service.importDrafts(new MockMultipartFile(
            "file", "corrected-absent-cell.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", correctedWorkbook), "tester");

        assertEquals(Boolean.TRUE, result.get("failed"), result.toString());
        Path secondErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(result.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(secondErrorFile.toFile()))
        {
            assertEquals("质量", workbook.getSheet("工作联系单草稿")
                .getRow(1).getCell(3).getStringCellValue());
        }
        verify(mapper, never()).insertWorkContact(any(SfWorkContact.class));
    }

    @Test
    void reimportRestoresOriginalErrorColumnValueAndStyleForCorrectedRow() throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(
            project("J-001", "项目A"), project("J-002", "项目B")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        Map<String, Object> firstResult = service.importDrafts(workContactExcelWithOriginalErrorCell(), "tester");
        Path firstErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(firstResult.get("errorFileName")));
        byte[] correctedWorkbook;
        try (Workbook workbook = WorkbookFactory.create(firstErrorFile.toFile());
            ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            workbook.getSheet("工作联系单草稿").getRow(1).getCell(3).setCellValue("质量");
            workbook.write(output);
            correctedWorkbook = output.toByteArray();
        }

        Map<String, Object> secondResult = service.importDrafts(new MockMultipartFile(
            "file", "corrected-error.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", correctedWorkbook), "tester");

        assertTrue(secondResult.containsKey("errorFileName"), secondResult.toString());
        Path secondErrorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(secondResult.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(secondErrorFile.toFile()))
        {
            Cell restoredCell = workbook.getSheet("工作联系单草稿").getRow(1).getCell(7);
            assertEquals("用户保留说明", restoredCell.getStringCellValue());
            assertEquals(IndexedColors.LIGHT_BLUE.getIndex(),
                restoredCell.getCellStyle().getFillForegroundColor());
            assertEquals(FillPatternType.SOLID_FOREGROUND, restoredCell.getCellStyle().getFillPattern());
        }
    }

    @Test
    void importErrorFileExplainsMissingSheetAndCorrection() throws Exception
    {
        Map<String, Object> result = service.importDrafts(workbookWithSheetName("错误工作表"), "tester");

        assertEquals("file_summary", result.get("errorWorkbookMode"));
        Path errorFile = tempDirectory.resolve("download").resolve(String.valueOf(result.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(errorFile.toFile()))
        {
            assertNull(workbook.getSheet("导入结果说明"));
            Sheet errorMark = workbook.getSheet("导入错误标注");
            assertNotNull(errorMark);
            assertEquals("错误信息", errorMark.getRow(0).getCell(3).getStringCellValue());
            assertEquals("导入失败：缺少工作表“工作联系单草稿”，请使用标准模板",
                errorMark.getRow(1).getCell(3).getStringCellValue());
        }
    }

    @Test
    void importTruncatesLongErrorPreviewAndPreservesOriginalCell() throws Exception
    {
        String originalCategory = "超".repeat(32767);
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(project("J-001", "项目A")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        Map<String, Object> result = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "", originalCategory, "", "", "监造意见"}
        }), "tester");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> errors = (List<Map<String, Object>>) result.get("errors");
        assertTrue(String.valueOf(errors.get(0).get("originalValue")).length() <= 500);
        Path errorFile = tempDirectory.resolve("download").resolve(String.valueOf(result.get("errorFileName")));
        try (Workbook workbook = WorkbookFactory.create(errorFile.toFile()))
        {
            Row errorRow = workbook.getSheet("工作联系单草稿").getRow(1);
            assertEquals(32767, errorRow.getCell(3).getStringCellValue().length());
            assertTrue(errorRow.getCell(7).getStringCellValue().length() <= 32767);
        }
    }

    @Test
    void generatingErrorFileCleansExpiredImportErrorFiles() throws Exception
    {
        Path downloadDirectory = Files.createDirectories(tempDirectory.resolve("download"));
        Path expired = downloadDirectory.resolve(
            "11111111-1111-1111-1111-111111111111_old_错误标注.xlsx");
        Path recent = downloadDirectory.resolve(
            "22222222-2222-2222-2222-222222222222_recent_错误标注.xlsx");
        Files.write(expired, new byte[] {1});
        Files.write(recent, new byte[] {1});
        Files.setLastModifiedTime(expired,
            FileTime.from(Instant.now().minus(25, ChronoUnit.HOURS)));

        service.importDrafts(workbookWithSheetName("错误工作表"), "tester");

        assertFalse(Files.exists(expired));
        assertTrue(Files.exists(recent));
    }

    @Test
    void removesOnlyCreatorOwnedDraftWithoutWorkflowHistory()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("tester");
        existing.setRevision(2);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(null);
        when(dqtUploadRecordMapper.selectCreatedUploadIdsByContactIdForUpdate(8L)).thenReturn(List.of());
        when(mapper.softDeleteWorkContact(existing)).thenReturn(1);

        assertEquals(1, service.removeDraft(8L, "tester"));
        assertEquals(3, existing.getRevision());
        assertEquals("tester", existing.getUpdateBy());
        verify(mapper).softDeleteWorkContact(existing);
    }

    @Test
    void removesFirstNodeWorkflowDraftAndWorkflowInstance()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("creator");
        existing.setRevision(2);
        SysWorkflowInstance instance = workflowInstance(0, "信息录入");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(instance);
        when(dqtUploadRecordMapper.selectCreatedUploadIdsByContactIdForUpdate(8L)).thenReturn(List.of());
        when(mapper.softDeleteWorkContact(existing)).thenReturn(1);

        assertEquals(1, service.removeDraft(8L, "manager"));

        ArgumentCaptor<Long[]> captor = ArgumentCaptor.forClass(Long[].class);
        verify(workflowInstanceService).deleteWorkflowInstanceByIds(captor.capture());
        assertArrayEquals(new Long[] { 88L }, captor.getValue());
        verify(mapper).softDeleteWorkContact(existing);
    }

    @Test
    void rejectsRemovalWhenWorkflowIsRunning()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("tester");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(workflowInstance(1, "项目经理协调"));

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.removeDraft(8L, "tester"));

        assertEquals("工作联系单【ID=8】流程仍在运行，不能删除", error.getMessage());
        verify(mapper, never()).softDeleteWorkContact(any(SfWorkContact.class));
    }

    @Test
    void displaysFirstNodeRunningWorkflowAsDraft()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactId(8L);
        when(mapper.selectWorkContactById(8L)).thenReturn(contact);
        when(mapper.countVisibleWorkContact(8L, "handler", 10L, false,
                Map.of("visibleWorkflowRecordTypes", List.of(0, 2)))).thenReturn(1);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(workflowInstance(0, "信息录入"));
        when(workflowInstanceService.selectWorkflowTaskHistory(88L)).thenReturn(List.of());

        SfWorkContact detail = service.selectWorkContactById(8L, "handler", 10L);

        assertEquals("草稿", detail.getWorkflowStatus());
        assertEquals(0, detail.getCurrentNodeIndex());
    }

    @Test
    void rejectsCancelledContactWithSpecificReason()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-008");
        SysWorkflowInstance instance = workflowInstance(1, "项目经理协调");
        instance.setInstanceStatus(WorkflowInstanceStatus.CANCELLED.getCode());
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(instance);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.removeDraft(8L, "tester"));

        assertEquals("工作联系单【GZLX-008】流程已撤回或被系统取消，不能删除", error.getMessage());
        verify(mapper, never()).softDeleteWorkContact(any(SfWorkContact.class));
    }

    @Test
    void rejectsWholeBatchBeforeDeletingAnyContact()
    {
        SfWorkContact completed = validFactoryDraft();
        completed.setContactId(8L);
        completed.setContactNo("GZLX-008");
        SfWorkContact running = validFactoryDraft();
        running.setContactId(9L);
        running.setContactNo("GZLX-009");
        SysWorkflowInstance completedInstance = workflowInstance(1, "审核");
        completedInstance.setInstanceStatus(WorkflowInstanceStatus.COMPLETED.getCode());
        SysWorkflowInstance runningInstance = workflowInstance(1, "项目经理协调");
        runningInstance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(completed);
        when(mapper.selectWorkContactByIdForUpdate(9L)).thenReturn(running);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(completedInstance);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 9L)).thenReturn(runningInstance);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.removeDraftByIds(new Long[] { 8L, 9L }, "manager"));

        assertEquals("工作联系单【GZLX-009】流程仍在运行，不能删除", error.getMessage());
        verify(mapper, never()).softDeleteWorkContact(any(SfWorkContact.class));
        verify(dqtUploadRecordMapper, never()).softDeleteCreatedContactSources(any(), anyString());
    }

    @Test
    void removesClosedAndTerminatedContactsWithoutRestoringDqtUploads()
    {
        for (WorkflowInstanceStatus status : List.of(
                WorkflowInstanceStatus.COMPLETED, WorkflowInstanceStatus.TERMINATED))
        {
            long contactId = 8L + status.getCode();
            long uploadId = 60L + status.getCode();
            SfWorkContact existing = validFactoryDraft();
            existing.setContactId(contactId);
            existing.setCreateBy("creator");
            existing.setRevision(2);
            SysWorkflowInstance instance = workflowInstance(1, "项目经理协调");
            instance.setInstanceStatus(status.getCode());
            when(mapper.selectWorkContactByIdForUpdate(contactId)).thenReturn(existing);
            when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                    BusinessFormKey.WORK_CONTACT.code(), contactId)).thenReturn(instance);
            when(dqtUploadRecordMapper.selectCreatedUploadIdsByContactIdForUpdate(contactId))
                    .thenReturn(List.of(uploadId));
            when(dqtUploadRecordMapper.softDeleteCreatedContactSources(contactId, "manager")).thenReturn(1);
            when(mapper.softDeleteWorkContact(existing)).thenReturn(1);

            assertEquals(1, service.removeDraft(contactId, "manager"));
        }

        verify(dqtUploadRecordMapper, never()).restorePendingUploadById(any(), anyInt(), anyInt(), anyString());
    }

    @Test
    void exportsDerivedWorkflowStatusWithoutPersistingIt()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactNo("GZLX-001");
        contact.setCurrentNode("信息录入");
        contact.setWorkflowStatus("草稿");
        contact.setCreateBy("tester");
        when(mapper.selectWorkContactList(any(SfWorkContact.class))).thenReturn(List.of(contact));

        List<SfWorkContactExportVo> rows = service.selectWorkContactExportList(
                new SfWorkContact(), "tester", 10L);

        assertEquals(1, rows.size());
        assertEquals("厂内", rows.get(0).getContactScope());
        assertEquals("质量", rows.get(0).getProblemCategory());
        assertEquals("草稿", rows.get(0).getWorkflowStatus());
    }

    @Test
    void projectsWorkflowHistoryWithoutExposingTaskEntity()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactId(8L);
        SysWorkflowInstance instance = workflowInstance(1, "项目经理协调");
        SysWorkflowTask task = new SysWorkflowTask();
        task.setTaskId(99L);
        task.setNodeRound(1);
        task.setNodeIndex(1);
        task.setNodeName("项目经理协调");
        task.setAssigneeUserName("项目经理");
        task.setTaskStatus(1);
        when(mapper.selectWorkContactById(8L)).thenReturn(contact);
        when(mapper.countVisibleWorkContact(8L, "handler", 1L, true,
                Map.of("visibleWorkflowRecordTypes", List.of(0, 2)))).thenReturn(1);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(instance);
        when(workflowInstanceService.selectWorkflowLogsByInstanceId(88L)).thenReturn(List.of());
        when(workflowInstanceService.selectWorkflowTaskHistory(88L)).thenReturn(List.of(task));

        JSONObject result = service.selectWorkflowHistory(8L, "handler", 1L);

        assertEquals(1, result.getJSONArray("rounds").size());
        JSONObject projectedTask = result.getJSONArray("rounds").getJSONObject(0)
                .getJSONArray("tasks").getJSONObject(0);
        assertEquals(99L, projectedTask.getLong("taskId"));
        assertEquals("项目经理", projectedTask.getString("assigneeUserName"));
    }

    /** 导入测试使用批量取号与数据库回执，业务字段断言仍检查传入的完整草稿集合。 */
    private void stubImportedDrafts(String... codes)
    {
        when(formCodeService.nextCodes(BusinessFormKey.WORK_CONTACT.code(), codes.length, "tester"))
            .thenReturn(List.of(codes));
        when(mapper.insertWorkContacts(any())).thenAnswer(invocation -> {
            List<SfWorkContact> contacts = invocation.getArgument(0);
            List<SfWorkContact> inserted = new java.util.ArrayList<>();
            for (int index = 0; index < contacts.size(); index++)
            {
                SfWorkContact row = new SfWorkContact(); row.setContactId((long) index + 1);
                row.setContactNo(contacts.get(index).getContactNo()); inserted.add(row);
            }
            return inserted;
        });
    }

    private SfWorkContact validFactoryDraft()
    {
        SfWorkContact contact = new SfWorkContact();
        contact.setContactScope(1);
        contact.setJobNo("J-001");
        contact.setProjectName("项目A");
        contact.setSubject("关于【J-001】的工作联系单");
        contact.setProblemCategory(0);
        contact.setSupervisionOpinion("需要协调的质量问题说明");
        contact.setRevision(0);
        return contact;
    }

    private SfWorkContact project(String jobNo, String projectName)
    {
        SfWorkContact project = new SfWorkContact();
        project.setJobNo(jobNo);
        project.setProjectName(projectName);
        return project;
    }

    private MockMultipartFile workContactExcel(Object[][] rows) throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("工作联系单草稿");
            writeImportHeader(sheet);
            writeImportRows(sheet, rows);
            workbook.write(output);
            return new MockMultipartFile("file", "work-contact.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile workContactExcelWithSparseCell(int rowIndex, int columnIndex, String value)
        throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("工作联系单草稿");
            writeImportHeader(sheet);
            Row row = sheet.getRow(rowIndex);
            if (row == null)
            {
                row = sheet.createRow(rowIndex);
            }
            row.createCell(columnIndex).setCellValue(value);
            workbook.write(output);
            return new MockMultipartFile("file", "work-contact.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile workContactExcelWithOriginalErrorCell() throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("工作联系单草稿");
            writeImportHeader(sheet);
            sheet.getRow(0).createCell(7).setCellValue("错误说明");
            Object[][] rows = {
                {"厂内", "J-001", "", "进度", "", "", "监造意见A"},
                {"厂内", "J-002", "", "资料", "", "", "监造意见B"}
            };
            writeImportRows(sheet, rows);
            CellStyle originalStyle = workbook.createCellStyle();
            originalStyle.setFillForegroundColor(IndexedColors.LIGHT_BLUE.getIndex());
            originalStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Cell originalErrorCell = sheet.getRow(1).createCell(7);
            originalErrorCell.setCellValue("用户保留说明");
            originalErrorCell.setCellStyle(originalStyle);
            workbook.write(output);
            return new MockMultipartFile("file", "work-contact-existing-error-column.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile workContactExcelWithBusinessSheetCount(int businessSheetCount) throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("工作联系单草稿");
            writeImportHeader(sheet);
            Object[][] rows = {
                {"厂内", "J-001", "", "进度", "", "", "监造意见A"},
                {"厂内", "J-002", "", "资料", "", "", "监造意见B"}
            };
            writeImportRows(sheet, rows);
            for (int sheetIndex = 1; sheetIndex < businessSheetCount; sheetIndex++)
            {
                workbook.createSheet("业务资料" + sheetIndex);
            }
            workbook.write(output);
            return new MockMultipartFile("file", "thirty-business-sheets.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile workbookWithSheetName(String sheetName) throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            workbook.createSheet(sheetName);
            workbook.write(output);
            return new MockMultipartFile("file", "work-contact.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile workbookTriggeringPoiZipBomb() throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("工作联系单草稿");
            writeImportHeader(sheet);
            for (int rowIndex = 1; rowIndex <= 8; rowIndex++)
            {
                sheet.createRow(rowIndex).createCell(0)
                    .setCellValue("A".repeat(32766) + rowIndex);
            }
            workbook.write(output);
            return new MockMultipartFile("file", "poi-zip-bomb.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile legacyWorkContactExcel() throws Exception
    {
        try (Workbook workbook = new HSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("工作联系单草稿");
            writeImportHeader(sheet);
            writeImportRows(sheet, new Object[][] {
                {"厂内", "J-001", "", "质量", "", "", "监造意见"}
            });
            workbook.write(output);
            return new MockMultipartFile("file", "work-contact.xls",
                "application/vnd.ms-excel", output.toByteArray());
        }
    }

    private MockMultipartFile legacyWorkContactExcelWithSparseRow(int rowIndex) throws Exception
    {
        try (Workbook workbook = new HSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("工作联系单草稿");
            writeImportHeader(sheet);
            sheet.createRow(rowIndex).createCell(0).setCellValue("厂内");
            workbook.write(output);
            return new MockMultipartFile("file", "sparse-work-contact.xls",
                "application/vnd.ms-excel", output.toByteArray());
        }
    }

    private MockMultipartFile workbookWithForgedResultSheet() throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet sheet = workbook.createSheet("工作联系单草稿");
            writeImportHeader(sheet);
            writeImportRows(sheet, new Object[][] {
                {"厂内", "J-001", "", "进度", "", "", "监造意见"}
            });
            Sheet forged = workbook.createSheet("导入结果说明");
            Row marker = forged.createRow(0);
            marker.createCell(0).setCellValue("原文件名称");
            Cell preserved = marker.createCell(1);
            preserved.setCellValue("旧版结果或业务说明");
            CellStyle style = workbook.createCellStyle();
            style.setFillForegroundColor(IndexedColors.LIGHT_BLUE.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            preserved.setCellStyle(style);
            workbook.write(output);
            return new MockMultipartFile("file", "forged-result.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile workbookWithOversizedSecondarySheet() throws Exception
    {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            Sheet target = workbook.createSheet("工作联系单草稿");
            writeImportHeader(target);
            workbook.createSheet("其他资料").createRow(10000).createCell(0).setCellValue("超限");
            workbook.write(output);
            return new MockMultipartFile("file", "work-contact.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile compressedXlsx(String[] entryNames, int[] expandedSizes) throws Exception
    {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
            ZipOutputStream zip = new ZipOutputStream(output))
        {
            byte[] buffer = new byte[8192];
            for (int i = 0; i < entryNames.length; i++)
            {
                zip.putNextEntry(new ZipEntry(entryNames[i]));
                int remaining = expandedSizes[i];
                while (remaining > 0)
                {
                    int length = Math.min(buffer.length, remaining);
                    zip.write(buffer, 0, length);
                    remaining -= length;
                }
                zip.closeEntry();
            }
            zip.finish();
            return new MockMultipartFile("file", "expanded.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile compressedXlsxWithEntryCount(int entryCount) throws Exception
    {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
            ZipOutputStream zip = new ZipOutputStream(output))
        {
            for (int i = 0; i < entryCount; i++)
            {
                zip.putNextEntry(new ZipEntry("xl/entries/entry-" + i + ".xml"));
                zip.closeEntry();
            }
            zip.finish();
            return new MockMultipartFile("file", "many-entries.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile xlsxWithWorksheetPhysicalCellCount(int physicalCellCount) throws Exception
    {
        StringBuilder worksheet = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?><worksheet><sheetData>");
        int currentRow = 0;
        for (int cellIndex = 0; cellIndex < physicalCellCount; cellIndex++)
        {
            int rowNumber = cellIndex / 256 + 1;
            if (rowNumber != currentRow)
            {
                if (currentRow > 0)
                {
                    worksheet.append("</row>");
                }
                worksheet.append("<row r=\"").append(rowNumber).append("\">");
                currentRow = rowNumber;
            }
            worksheet.append("<c r=\"").append(excelColumnName(cellIndex % 256 + 1))
                .append(rowNumber).append("\"/>");
        }
        worksheet.append("</row></sheetData></worksheet>");
        return xlsxWithWorksheetXml("worksheets/sheet1.xml", worksheet.toString());
    }

    private MockMultipartFile xlsxWithWorksheetXml(String worksheetTarget, String worksheetXml) throws Exception
    {
        String workbookXml = "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
            + " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
            + "<sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>";
        String relationshipsXml = "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\""
            + " Target=\"" + worksheetTarget + "\"/></Relationships>";
        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
            ZipOutputStream zip = new ZipOutputStream(output))
        {
            writeZipEntry(zip, "xl/workbook.xml", workbookXml);
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", relationshipsXml);
            writeZipEntry(zip, "xl/" + worksheetTarget, worksheetXml);
            zip.finish();
            return new MockMultipartFile("file", "worksheet-cell-limit.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private MockMultipartFile xlsxWithWorksheetRelationshipCount(int relationshipCount, String worksheetXml)
        throws Exception
    {
        return xlsxWithWorksheetRelationshipCount(relationshipCount, worksheetXml, false);
    }

    private MockMultipartFile xlsxWithSpoofedTypeWorksheetRelationshipCount(int relationshipCount, String worksheetXml)
        throws Exception
    {
        return xlsxWithWorksheetRelationshipCount(relationshipCount, worksheetXml, true);
    }

    private MockMultipartFile xlsxWithWorksheetRelationshipCount(int relationshipCount, String worksheetXml,
        boolean spoofTypeAttribute) throws Exception
    {
        String workbookXml = "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
            + " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
            + "<sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>";
        StringBuilder relationshipsXml = new StringBuilder(
            "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\""
                + " xmlns:evil=\"urn:evil\">");
        for (int relationshipIndex = 1; relationshipIndex <= relationshipCount; relationshipIndex++)
        {
            relationshipsXml.append("<Relationship Id=\"rId").append(relationshipIndex)
                .append("\"");
            if (spoofTypeAttribute)
            {
                relationshipsXml.append(" evil:Type=\"not-a-worksheet\"");
            }
            relationshipsXml.append(" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\"")
                .append(" Target=\"worksheets/sheet1.xml\"/>");
        }
        relationshipsXml.append("</Relationships>");
        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
            ZipOutputStream zip = new ZipOutputStream(output))
        {
            writeZipEntry(zip, "xl/workbook.xml", workbookXml);
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", relationshipsXml.toString());
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", worksheetXml);
            zip.finish();
            return new MockMultipartFile("file", "worksheet-relationship-limit.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        }
    }

    private String worksheetWithRow(int rowNumber)
    {
        return "<worksheet><sheetData><row r=\"" + rowNumber + "\"/></sheetData></worksheet>";
    }

    private String prefixedWorksheetWithRow(int rowNumber)
    {
        return "<x:worksheet xmlns:x=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
            + "<x:sheetData><x:row r=\"" + rowNumber + "\"><x:c r=\"A" + rowNumber
            + "\"/></x:row></x:sheetData></x:worksheet>";
    }

    private void writeZipEntry(ZipOutputStream zip, String entryName, String content) throws Exception
    {
        zip.putNextEntry(new ZipEntry(entryName));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private String excelColumnName(int oneBasedColumn)
    {
        StringBuilder name = new StringBuilder();
        int value = oneBasedColumn;
        while (value > 0)
        {
            value--;
            name.append((char) ('A' + value % 26));
            value /= 26;
        }
        return name.reverse().toString();
    }

    private Map<String, Object> reimportMutatedErrorWorkbook(Consumer<Workbook> mutator) throws Exception
    {
        when(mapper.selectInternalProjectOptions(null)).thenReturn(List.of(project("J-001", "项目A")));
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of());
        Map<String, Object> firstResult = service.importDrafts(workContactExcel(new Object[][] {
            {"厂内", "J-001", "", "进度", "", "", "监造意见"}
        }), "tester");
        Path errorFile = tempDirectory.resolve("download")
            .resolve(String.valueOf(firstResult.get("errorFileName")));
        byte[] mutatedBytes;
        try (Workbook workbook = WorkbookFactory.create(errorFile.toFile());
            ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            mutator.accept(workbook);
            resignToolMetadata(workbook);
            workbook.write(output);
            mutatedBytes = output.toByteArray();
        }
        return service.importDrafts(new MockMultipartFile("file", "mutated-error.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", mutatedBytes), "tester");
    }

    private void resignToolMetadata(Workbook workbook) throws Exception
    {
        Sheet metadata = workbook.getSheet("__sfj_import_marks");
        Method digestMethod = ExcelImportErrorFileUtils.class.getDeclaredMethod("metadataDigest", Sheet.class);
        digestMethod.setAccessible(true);
        metadata.getRow(0).getCell(4).setCellValue((String) digestMethod.invoke(null, metadata));
    }

    private void convertToolMetadataToLegacyV1(Workbook workbook, int originalValueColumn, String originalValue)
    {
        Sheet metadata = workbook.getSheet("__sfj_import_marks");
        List<List<String>> records = new java.util.ArrayList<>();
        for (int rowIndex = 1; rowIndex <= metadata.getLastRowNum(); rowIndex++)
        {
            Row source = metadata.getRow(rowIndex);
            int columnCount = "SHEET".equals(source.getCell(0).getStringCellValue()) ? 4 : 6;
            List<String> values = new java.util.ArrayList<>();
            for (int columnIndex = 0; columnIndex < columnCount; columnIndex++)
            {
                values.add(source.getCell(columnIndex).getStringCellValue());
            }
            if ("ROW".equals(values.get(0)))
            {
                values.add(String.valueOf(originalValueColumn));
                values.add(CellType.STRING.name());
                values.add(originalValue);
            }
            records.add(values);
        }
        for (int rowIndex = metadata.getLastRowNum(); rowIndex >= 0; rowIndex--)
        {
            metadata.removeRow(metadata.getRow(rowIndex));
        }
        metadata.createRow(0).createCell(0).setCellValue("1");
        for (int rowIndex = 0; rowIndex < records.size(); rowIndex++)
        {
            Row row = metadata.createRow(rowIndex + 1);
            List<String> values = records.get(rowIndex);
            for (int columnIndex = 0; columnIndex < values.size(); columnIndex++)
            {
                row.createCell(columnIndex).setCellValue(values.get(columnIndex));
            }
        }
    }

    private String markCellsAsOriginallyAbsent(String encodedStates, int... targetColumns)
    {
        List<Integer> columns = java.util.Arrays.stream(targetColumns).boxed().toList();
        String[] states = encodedStates.split(";");
        for (int index = 0; index < states.length; index++)
        {
            String[] parts = states[index].split(":");
            if (columns.contains(Integer.parseInt(parts[0])))
            {
                states[index] = parts[0] + ":0:0";
            }
        }
        return String.join(";", states);
    }

    private void assertRejectedMetadata(Map<String, Object> result)
    {
        assertEquals(Boolean.TRUE, result.get("failed"));
        assertFalse(result.containsKey("errorFileName"), result.toString());
        assertTrue(String.valueOf(result.get("message")).contains("元数据"), result.toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> currentResult = (Map<String, Object>) result.get("currentResult");
        assertTrue(String.valueOf(currentResult.get("message")).contains("元数据"), result.toString());
        verify(mapper, never()).insertWorkContact(any(SfWorkContact.class));
    }

    private boolean hasToolYellow(Cell cell)
    {
        if (!(cell.getCellStyle() instanceof XSSFCellStyle style)
            || style.getFillForegroundXSSFColor() == null)
        {
            return false;
        }
        return "FFFFF566".equals(style.getFillForegroundXSSFColor().getARGBHex());
    }

    private void writeImportHeader(Sheet sheet)
    {
        Row header = sheet.createRow(0);
        String[] headers = {
            "联系单范围", "项目工号", "项目名称", "问题分类",
            "主题", "涉及事业部", "监造意见"
        };
        for (int i = 0; i < headers.length; i++)
        {
            header.createCell(i).setCellValue(headers[i]);
        }
    }

    private void writeImportRows(Sheet sheet, Object[][] values)
    {
        for (int rowIndex = 0; rowIndex < values.length; rowIndex++)
        {
            Row row = sheet.createRow(rowIndex + 1);
            for (int columnIndex = 0; columnIndex < values[rowIndex].length; columnIndex++)
            {
                if (values[rowIndex][columnIndex] != null)
                {
                    row.createCell(columnIndex).setCellValue(String.valueOf(values[rowIndex][columnIndex]));
                }
            }
        }
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfWorkContactServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }

    @Test
    void exportsSelectedContactIds()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactNo("GZLX-002");
        contact.setContactId(22L);
        contact.setCurrentNode("项目经理协调");
        contact.setWorkflowStatus("审批中");
        contact.setCreateBy("tester");
        when(mapper.selectWorkContactList(any(SfWorkContact.class))).thenReturn(List.of(contact));

        SfWorkContact query = new SfWorkContact();
        query.setContactIds(new Long[] { 22L });
        List<SfWorkContactExportVo> rows = service.selectWorkContactExportList(
                query, "tester", 10L);

        assertEquals(1, rows.size());
        assertEquals("GZLX-002", rows.get(0).getContactNo());
        verify(mapper).selectWorkContactList(query);
    }

    @Test
    void selectWorkContactMetaReturnsInitialCanStartBasedOnFirstNodeAssignee()
    {
        SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
        snapshot.setConfigSnapshot(workflowInstance(0, "信息录入").getConfigSnapshot());
        when(workflowInstanceService.ensureEnabledWorkflowSnapshot(
                BusinessFormKey.WORK_CONTACT.code(), null)).thenReturn(snapshot);

        try (MockedStatic<SecurityUtils> securityUtilsMock = mockStatic(SecurityUtils.class))
        {
            securityUtilsMock.when(SecurityUtils::getUserId).thenReturn(10L);
            when(workflowInstanceService.isFirstNodeAssignee(
                    BusinessFormKey.WORK_CONTACT.code(), 10L)).thenReturn(true);

            Map<String, Object> meta = service.selectWorkContactMeta();

            assertTrue((Boolean) meta.get("initialCanStart"));
            assertTrue((Boolean) meta.get("firstNodeHasAssignees"));
        }
    }

    /** 所有人不落具体快照名单，但元数据仍必须要求菜单流程办理资格。 */
    @Test
    void allFirstNodeMetadataDoesNotTreatEmptySnapshotAsUnrestricted()
    {
        SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
        snapshot.setConfigSnapshot("{\"nodes\":[{\"type\":0,\"operatorStrategy\":0,\"assignees\":[]}]}");
        when(workflowInstanceService.ensureEnabledWorkflowSnapshot(BusinessFormKey.WORK_CONTACT.code(), null)).thenReturn(snapshot);
        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class))
        {
            security.when(SecurityUtils::getUserId).thenReturn(99L);
            Map<String, Object> denied = service.selectWorkContactMeta();
            assertTrue((Boolean) denied.get("firstNodeHasAssignees"));
            assertFalse((Boolean) denied.get("initialCanStart"));
            when(workflowInstanceService.isFirstNodeAssignee(BusinessFormKey.WORK_CONTACT.code(), 99L)).thenReturn(true);
            assertTrue((Boolean) service.selectWorkContactMeta().get("initialCanStart"));
        }
    }

    @Test
    void selectWorkContactMetaReturnsFalseForInitialCanStartWhenUserIsNotFirstNodeAssignee()
    {
        SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
        snapshot.setConfigSnapshot(workflowInstance(0, "信息录入").getConfigSnapshot());
        when(workflowInstanceService.ensureEnabledWorkflowSnapshot(
                BusinessFormKey.WORK_CONTACT.code(), null)).thenReturn(snapshot);

        try (MockedStatic<SecurityUtils> securityUtilsMock = mockStatic(SecurityUtils.class))
        {
            securityUtilsMock.when(SecurityUtils::getUserId).thenReturn(99L);
            when(workflowInstanceService.isFirstNodeAssignee(
                    BusinessFormKey.WORK_CONTACT.code(), 99L)).thenReturn(false);

            Map<String, Object> meta = service.selectWorkContactMeta();

            assertFalse((Boolean) meta.get("initialCanStart"));
        }
    }

    @Test
    void selectWorkContactMetaDegradesInitialCanStartToFalseWhenSecurityContextIsUnavailable()
    {
        SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
        snapshot.setConfigSnapshot(workflowInstance(0, "信息录入").getConfigSnapshot());
        when(workflowInstanceService.ensureEnabledWorkflowSnapshot(
                BusinessFormKey.WORK_CONTACT.code(), null)).thenReturn(snapshot);

        // SecurityUtils 未 Mock 时内部将抛出 ServiceException 异常，应安全退化为 false
        Map<String, Object> meta = service.selectWorkContactMeta();

        assertFalse((Boolean) meta.get("initialCanStart"));
    }
}

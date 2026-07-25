package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.exception.ServiceException;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.mapper.SfWorkContactMapper;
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
class SfWorkContactServiceImplTest
{
    private SfWorkContactServiceImpl service;

    private SfWorkContactMapper mapper;

    private ISysFormCodeService formCodeService;

    private SysDeptMapper deptMapper;

    private ISysWorkflowInstanceService workflowInstanceService;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfWorkContactServiceImpl();
        mapper = org.mockito.Mockito.mock(SfWorkContactMapper.class);
        formCodeService = org.mockito.Mockito.mock(ISysFormCodeService.class);
        deptMapper = org.mockito.Mockito.mock(SysDeptMapper.class);
        workflowInstanceService = org.mockito.Mockito.mock(ISysWorkflowInstanceService.class);
        setField("workContactMapper", mapper);
        setField("formCodeService", formCodeService);
        setField("deptMapper", deptMapper);
        setField("workflowInstanceService", workflowInstanceService);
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
    void rejectsDraftOutsideActiveInternalWitnessPlans()
    {
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(validFactoryDraft(), "tester"));

        assertEquals("所选项目工号不在有效厂内见证计划中", error.getMessage());
    }

    @Test
    void requiresNcrNumberWhenFactoryNcrIsInvolved()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setInvolvesFactoryNcr(1);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester"));

        assertEquals("涉及厂内NCR时必须填写厂内NCR编号", error.getMessage());
    }

    @Test
    void rejectsSupplierScopeEvenWhenItIsSubmittedDirectly()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactScope(0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester"));

        assertEquals("当前仅支持厂内工作联系单草稿", error.getMessage());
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
    void storesOnlyTrustedAttachmentFields()
    {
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
        assertFalse(stored.containsKey("url"));
        assertFalse(stored.containsKey("extra"));
    }

    @Test
    void revalidatesInternalProjectBeforeStartingWorkflow()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L));

        assertEquals("所选项目工号不在有效厂内见证计划中", error.getMessage());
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
        SysWorkflowInstance started = workflowInstance(0, "信息录入");
        SysWorkflowInstance coordinated = workflowInstance(1, "项目经理协调");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(workflowInstanceService.startWorkflowInstance(
                BusinessFormKey.WORK_CONTACT.code(), 8L, "GZLX-2026-0725-001", "tester"))
            .thenReturn(started);
        when(workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), 88L, 10L)).thenReturn(true);
        when(workflowInstanceService.advanceWorkflowInstance(
                88L, 0, "submit", 10L, "tester", null, "tester"))
            .thenReturn(coordinated);

        SysWorkflowInstance result = service.startWorkflow(8L, 0, "tester", 10L);

        assertEquals(1, result.getCurrentNodeIndex());
        assertEquals("项目经理协调", result.getCurrentNodeName());
        verify(workflowInstanceService).advanceWorkflowInstance(
                88L, 0, "submit", 10L, "tester", null, "tester");
    }

    @Test
    void rejectsStartWhenCreatorIsNotFirstSnapshotAssignee()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        SysWorkflowInstance started = workflowInstance(0, "信息录入");
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(workflowInstanceService.startWorkflowInstance(
                BusinessFormKey.WORK_CONTACT.code(), 8L, "GZLX-2026-0725-001", "tester"))
            .thenReturn(started);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L));

        assertEquals("当前用户不是流程快照中的信息录入节点办理人", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"));
    }

    @Test
    void draftCanStartOnlyWhenCreatorIsFirstConfiguredAssignee()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("tester");
        SysWorkflowConfigSnapshot snapshot = new SysWorkflowConfigSnapshot();
        snapshot.setConfigSnapshot(workflowInstance(0, "信息录入").getConfigSnapshot());
        when(mapper.selectWorkContactById(8L)).thenReturn(existing);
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
        existing.setRevision(3);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 2, "tester", 10L));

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
        existing.setRevision(0);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, null, "tester", 10L));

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
        existing.setRevision(0);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), 8L)).thenReturn(new SysWorkflowInstance());

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L));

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
                () -> service.startWorkflow(8L, 0, "tester", 10L));

        assertEquals("工作联系单流程第1节点只能映射「stage1_info」业务分块", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"));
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
                () -> service.startWorkflow(8L, 0, "tester", 10L));

        assertEquals("工作联系单流程配置必须恰好包含四个业务节点", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"));
    }

    @Test
    void rejectsSnapshotWhoseFirstNodeUsesAllSign()
    {
        SysWorkflowInstance started = startableWorkflowInstance();
        started.setConfigSnapshot(started.getConfigSnapshot().replace(
                "\"signMode\":0", "\"signMode\":1"));
        prepareSuccessfulStart(started);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L));

        assertEquals("工作联系单流程首节点必须使用系统默认、或签或单人办理", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"));
    }

    @Test
    void rejectsSnapshotWhoseFirstNodeHasNoSubmitAction()
    {
        SysWorkflowInstance started = startableWorkflowInstance();
        started.setConfigSnapshot(started.getConfigSnapshot().replace(
                "\"actions\":[\"submit\"]", "\"actions\":[\"save\"]"));
        prepareSuccessfulStart(started);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.startWorkflow(8L, 0, "tester", 10L));

        assertEquals("工作联系单流程首节点必须配置提交动作", error.getMessage());
        verify(workflowInstanceService, never()).advanceWorkflowInstance(
                eq(88L), eq(0), eq("submit"), eq(10L), eq("tester"), eq(null), eq("tester"));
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
                  {"name":"信息录入","type":0,"signMode":0,"actions":["submit"],"sectionKeys":["stage1_info"]},
                  {"name":"项目经理协调","type":1,"sectionKeys":["stage2_pm"]},
                  {"name":"业务部门处理","type":0,"sectionKeys":["stage3_biz"]},
                  {"name":"审核","type":1,"sectionKeys":["stage4_audit"]}
                ]}
                """);
        return instance;
    }

    private SysWorkflowInstance startableWorkflowInstance()
    {
        return workflowInstance(0, "信息录入");
    }

    private void prepareSuccessfulStart(SysWorkflowInstance started)
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        existing.setRevision(0);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(workflowInstanceService.startWorkflowInstance(
                BusinessFormKey.WORK_CONTACT.code(), 8L, "GZLX-2026-0725-001", "tester"))
            .thenReturn(started);
    }

    private SfWorkContact validFactoryDraft()
    {
        SfWorkContact contact = new SfWorkContact();
        contact.setContactScope(1);
        contact.setJobNo("J-001");
        contact.setProjectName("项目A");
        contact.setSubject("关于【J-001】的工作联系单");
        contact.setProblemCategory(0);
        contact.setInvolvesFactoryNcr(0);
        contact.setSupervisionOpinion("需要协调的质量问题说明");
        contact.setRevision(0);
        return contact;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfWorkContactServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}

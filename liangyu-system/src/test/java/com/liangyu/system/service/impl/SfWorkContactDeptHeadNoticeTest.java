package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.DeptPostUserCandidate;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.dto.SfWorkContactProcessRequest;
import com.liangyu.system.domain.vo.WorkContactDeptHeadPreview;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.mapper.SfDqtUploadRecordMapper;
import com.liangyu.system.mapper.SfInternalWitnessPlanMapper;
import com.liangyu.system.mapper.SfWorkContactAttachmentReceiptMapper;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.mapper.SysWorkflowPostMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 工作联系单第1节点事业部负责人通知（预览、首次发起、失败不发、退回重提防重与换部门补发）回归测试。
 */
class SfWorkContactDeptHeadNoticeTest
{
    private static final String SNAPSHOT = "{\"nodes\":["
            + "{\"nodeCode\":\"stage1_info\",\"name\":\"信息录入\",\"sectionKeys\":[\"stage1_info\"],\"actions\":[\"submit\"]},"
            + "{\"nodeCode\":\"stage2_pm\",\"name\":\"项目经理协调\",\"sectionKeys\":[\"stage2_pm\"],\"actions\":[\"submit\",\"reject\"]},"
            + "{\"nodeCode\":\"stage3_biz\",\"name\":\"业务部门处理\",\"sectionKeys\":[\"stage3_biz\"],\"actions\":[\"submit\"]},"
            + "{\"nodeCode\":\"stage4_audit\",\"name\":\"审核\",\"sectionKeys\":[\"stage4_audit\"],\"actions\":[\"submit\"]}"
            + "]}";

    private SfWorkContactServiceImpl service;
    private SfWorkContactMapper workContactMapper;
    private SfInternalWitnessPlanMapper internalWitnessPlanMapper;
    private SfWorkContactAttachmentReceiptMapper attachmentReceiptMapper;
    private SfDqtUploadRecordMapper dqtUploadRecordMapper;
    private SysDeptMapper deptMapper;
    private ISysWorkflowInstanceService workflowInstanceService;
    private SysWorkflowPostMapper workflowPostMapper;
    private SysWorkflowTaskMapper workflowTaskMapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfWorkContactServiceImpl();
        workContactMapper = mock(SfWorkContactMapper.class);
        internalWitnessPlanMapper = mock(SfInternalWitnessPlanMapper.class);
        attachmentReceiptMapper = mock(SfWorkContactAttachmentReceiptMapper.class);
        dqtUploadRecordMapper = mock(SfDqtUploadRecordMapper.class);
        deptMapper = mock(SysDeptMapper.class);
        workflowInstanceService = mock(ISysWorkflowInstanceService.class);
        workflowPostMapper = mock(SysWorkflowPostMapper.class);
        workflowTaskMapper = mock(SysWorkflowTaskMapper.class);
        setField("workContactMapper", workContactMapper);
        setField("internalWitnessPlanMapper", internalWitnessPlanMapper);
        setField("attachmentReceiptMapper", attachmentReceiptMapper);
        setField("dqtUploadRecordMapper", dqtUploadRecordMapper);
        setField("deptMapper", deptMapper);
        setField("workflowInstanceService", workflowInstanceService);
        setField("workflowPostMapper", workflowPostMapper);
        setField("workflowTaskMapper", workflowTaskMapper);

        when(workContactMapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of(
                dept(201L, "能源电力事业部", "发电机厂"),
                dept(193L, "服务事业部", "发电机厂"),
                dept(212L, "技术中心工艺部", "技术中心")));
        when(deptMapper.selectDeptById(201L)).thenReturn(dept(201L, "能源电力事业部", "发电机厂"));
        when(deptMapper.selectDeptById(193L)).thenReturn(dept(193L, "服务事业部", "发电机厂"));
        when(deptMapper.selectDeptById(212L)).thenReturn(dept(212L, "技术中心工艺部", "技术中心"));
    }

    @Test
    void previewIncludesDeputiesAssistantsAndAttachedMinisters()
    {
        when(workflowPostMapper.selectDeptPostUserCandidates(201L, "部长")).thenReturn(List.of(
                candidate(11L, "zhangsan", "张三", 201L, "部长兼结构设计专业总工程师", "Y"),
                candidate(12L, "lisi", "李四", 201L, "能源电力事业部部长", "N"),
                candidate(13L, "wangwu", "王五", 201L, "副部长", "Y"),
                candidate(14L, "zhaoliu", "赵六", 201L, "部长助理", "Y"),
                candidate(15L, "other", "他部部长", 201L, "调相机事业部部长", "Y")));

        WorkContactDeptHeadPreview preview = service.previewDeptHeadNotification(201L);

        assertEquals(201L, preview.getDeptId());
        assertEquals("能源电力事业部", preview.getDeptName());
        assertEquals(List.of(11L, 13L, 14L, 15L), preview.getActiveUsers().stream().map(WorkContactDeptHeadPreview.UserSummary::getUserId).toList());
        assertEquals("张三", preview.getActiveUsers().get(0).getNickName());
        assertEquals(List.of(12L), preview.getInactiveUsers().stream().map(WorkContactDeptHeadPreview.UserSummary::getUserId).toList());
        assertEquals("李四", preview.getInactiveUsers().get(0).getNickName());
    }

    @Test
    void memoryUsesLiveAccountsAndFallsBackWhenAllAreInvalid()
    {
        when(workContactMapper.selectDeptHeadMemory(201L)).thenReturn("[{\"userId\":11},{\"userId\":12}]");
        when(workContactMapper.selectEligibleDeptHeads(List.of(11L, 12L)))
                .thenReturn(List.of(new WorkContactDeptHeadPreview.UserSummary(12L, "user", "负责人", "N")))
                .thenReturn(List.of());
        var remembered = service.previewDeptHeadNotification(201L);
        assertEquals("memory", remembered.getSource());
        assertEquals(12L, remembered.getInactiveUsers().get(0).getUserId());
        assertEquals("post", service.previewDeptHeadNotification(201L).getSource());
    }

    @Test
    void editingOtherFieldsPreservesSnapshotAndSharedDefault()
    {
        var existing = draftContact(8L, 201L, "能源电力事业部", "原标题");
        existing.setInvolvedDeptHeadJson("[{\"userId\":11,\"nickName\":\"原负责人\"}]");
        when(workContactMapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        var edit = draftContact(8L, 201L, "能源电力事业部", "仅改标题");
        edit.setInvolvedDeptHeadIds(List.of(11L));
        service.updateDraft(edit, "creator", 10L);
        assertEquals(existing.getInvolvedDeptHeadJson(), edit.getInvolvedDeptHeadJson());
        verify(workContactMapper, never()).rememberDeptHeads(any(), any(), any(), any());
    }

    @Test
    void onlyManualSingleDepartmentEditsRefreshMemory()
    {
        var existing = draftContact(8L, 201L, "能源电力事业部", "原标题");
        when(workContactMapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(workContactMapper.selectEligibleDeptHeads(List.of(11L)))
                .thenReturn(List.of(new WorkContactDeptHeadPreview.UserSummary(11L, "user", "未激活负责人", "N")));
        var edit = draftContact(8L, 201L, "能源电力事业部", "调整负责人");
        edit.setInvolvedDeptHeadIds(List.of(11L));
        edit.setDeptHeadsManuallyChanged(true);
        service.updateDraft(edit, "creator", 10L);
        verify(workContactMapper).rememberDeptHeads(201L, edit.getInvolvedDeptHeadJson(), "creator", 10L);
        edit.setRevision(1);
        edit.setInvolvedDeptIds(List.of(201L, 193L));
        service.updateDraft(edit, "creator", 10L);
        verify(workContactMapper, org.mockito.Mockito.times(1)).rememberDeptHeads(any(), any(), any(), any());
    }

    @Test
    void clearedSnapshotNeverFallsBackDuringStart()
    {
        SfWorkContact draft = draftContact(8L, 201L, "能源电力事业部", "已清空");
        draft.setInvolvedDeptHeadJson("[]");
        when(workContactMapper.selectWorkContactByIdForUpdate(8L)).thenReturn(draft);
        when(workflowInstanceService.startWorkflowInstance(BusinessFormKey.WORK_CONTACT.code(), 8L, "GZLX-001", "creator"))
                .thenReturn(instance(88L, 1, 0, "stage1_info", "信息录入"));
        when(workflowInstanceService.advanceWorkflowInstance(88L, 0, "submit", 10L, "creator", null, "creator", null))
                .thenReturn(instance(88L, 2, 1, "stage2_pm", "项目经理协调"));
        service.startWorkflow(8L, 1, "creator", 10L, true, false, null);
        verify(workContactMapper, never()).selectDeptHeadMemory(any());
        verify(workflowTaskMapper, never()).insertWorkflowTasks(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void startWorkflowUsesSelectedSnapshotInsteadOfDepartmentDefaultPosts()
    {
        SfWorkContact draft = draftContact(8L, 201L, "能源电力事业部", "手选跨部门负责人");
        draft.setInvolvedDeptHeadJson("[{\"userId\":301,\"userName\":\"u301\",\"nickName\":\"蒋佳敏\"},{\"userId\":302,\"userName\":\"u302\",\"nickName\":\"未激活人\"}]");
        when(workContactMapper.selectWorkContactByIdForUpdate(8L)).thenReturn(draft);
        when(workContactMapper.selectEligibleDeptHeads(List.of(301L, 302L))).thenReturn(List.of(
                new WorkContactDeptHeadPreview.UserSummary(301L, "u301", "蒋佳敏", "Y"),
                new WorkContactDeptHeadPreview.UserSummary(302L, "u302", "未激活人", "N")));
        when(workflowInstanceService.startWorkflowInstance(BusinessFormKey.WORK_CONTACT.code(), 8L, "GZLX-001", "creator"))
                .thenReturn(instance(88L, 1, 0, "stage1_info", "信息录入"));
        when(workflowInstanceService.advanceWorkflowInstance(88L, 0, "submit", 10L, "creator", null, "creator", null))
                .thenReturn(instance(88L, 2, 1, "stage2_pm", "项目经理协调"));
        when(workflowTaskMapper.selectWorkflowNoticesByAction(88L, WorkflowTaskRecordType.CC_NOTICE.getCode(),
                SfWorkContactServiceImpl.DEPT_HEAD_NOTICE_ACTION_CODE)).thenReturn(List.of());

        service.startWorkflow(8L, 1, "creator", 10L, true, false, null);

        verify(workflowPostMapper, never()).selectDeptPostUserCandidates(any(), any());
        ArgumentCaptor<List<SysWorkflowTask>> captor = ArgumentCaptor.forClass(List.class);
        verify(workflowTaskMapper).insertWorkflowTasks(captor.capture());
        List<SysWorkflowTask> inserted = captor.getValue();
        assertEquals(1, inserted.size());
        assertEquals(301L, inserted.get(0).getAssigneeUserId());
        assertEquals("蒋佳敏", inserted.get(0).getAssigneeUserName());
    }

    @Test
    void detailResponseRefreshesLiveActiveFlagForSavedHeadsAndToleratesBlankSnapshot()
    {
        SfWorkContact contact = draftContact(8L, 201L, "能源电力事业部", "详情回显");
        contact.setInvolvedDeptHeadJson("[{\"userId\":301,\"userName\":\"u301\",\"nickName\":\"蒋佳敏\"},{\"userId\":302,\"userName\":\"u302\",\"nickName\":\"已停用人\"}]");
        when(workContactMapper.selectWorkContactById(8L)).thenReturn(contact);
        when(workContactMapper.countVisibleWorkContact(eq(8L), eq("viewer"), eq(10L), eq(false), any())).thenReturn(1);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(BusinessFormKey.WORK_CONTACT.code(), 8L))
                .thenReturn(instance(88L, 2, 1, "stage2_pm", "项目经理协调"));
        when(workflowInstanceService.selectWorkflowTaskHistory(88L)).thenReturn(List.of());
        when(workContactMapper.selectEligibleDeptHeads(List.of(301L, 302L))).thenReturn(List.of(
                new WorkContactDeptHeadPreview.UserSummary(301L, "u301", "蒋佳敏", "Y")));

        SfWorkContact detail = service.selectWorkContactById(8L, "viewer", 10L);

        assertEquals(List.of(301L, 302L), detail.getInvolvedDeptHeadIds());
        assertEquals("Y", detail.getInvolvedDeptHeads().get(0).getActiveFlag());
        assertEquals("N", detail.getInvolvedDeptHeads().get(1).getActiveFlag());

        SfWorkContact blankSnapshot = draftContact(9L, 201L, "能源电力事业部", "空白快照");
        blankSnapshot.setInvolvedDeptHeadJson("");
        when(workContactMapper.selectWorkContactById(9L)).thenReturn(blankSnapshot);
        when(workContactMapper.countVisibleWorkContact(eq(9L), eq("viewer"), eq(10L), eq(false), any())).thenReturn(1);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(BusinessFormKey.WORK_CONTACT.code(), 9L))
                .thenReturn(instance(89L, 2, 1, "stage2_pm", "项目经理协调"));
        when(workflowInstanceService.selectWorkflowTaskHistory(89L)).thenReturn(List.of());
        SfWorkContact blankDetail = service.selectWorkContactById(9L, "viewer", 10L);
        assertTrue(blankDetail.getInvolvedDeptHeadIds().isEmpty());
        assertTrue(blankDetail.getInvolvedDeptHeads().isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void startWorkflowNotifiesOnlyActiveMinistersWithSubjectSnapshot()
    {
        SfWorkContact draft = draftContact(8L, 201L, "能源电力事业部", "关于【J-001】的工作联系单");
        when(workContactMapper.selectWorkContactByIdForUpdate(8L)).thenReturn(draft);
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(BusinessFormKey.WORK_CONTACT.code(), 8L))
                .thenReturn(null);
        SysWorkflowInstance started = instance(88L, 1, 0, "stage1_info", "信息录入");
        SysWorkflowInstance advanced = instance(88L, 2, 1, "stage2_pm", "项目经理协调");
        when(workflowInstanceService.startWorkflowInstance(BusinessFormKey.WORK_CONTACT.code(), 8L, "GZLX-001", "creator"))
                .thenReturn(started);
        when(workflowInstanceService.advanceWorkflowInstance(88L, 0, "submit", 10L, "creator", null, "creator", null))
                .thenReturn(advanced);
        when(workflowPostMapper.selectDeptPostUserCandidates(201L, "部长")).thenReturn(List.of(
                candidate(101L, "head1", "施俊俊", 201L, "部长兼总工", "Y"),
                candidate(102L, "head2", "未激活部长", 201L, "部长", "N")));
        when(workflowTaskMapper.selectWorkflowNoticesByAction(88L, WorkflowTaskRecordType.CC_NOTICE.getCode(),
                SfWorkContactServiceImpl.DEPT_HEAD_NOTICE_ACTION_CODE)).thenReturn(List.of());

        service.startWorkflow(8L, 1, "creator", 10L, true, false, null);

        ArgumentCaptor<List<SysWorkflowTask>> captor = ArgumentCaptor.forClass(List.class);
        verify(workflowTaskMapper).insertWorkflowTasks(captor.capture());
        List<SysWorkflowTask> inserted = captor.getValue();
        assertEquals(1, inserted.size());
        SysWorkflowTask notice = inserted.get(0);
        assertEquals(88L, notice.getInstanceId());
        assertEquals(WorkflowTaskRecordType.CC_NOTICE.getCode(), notice.getRecordType());
        assertEquals(1, notice.getNodeRound());
        assertEquals(0, notice.getNodeIndex());
        assertEquals(101L, notice.getAssigneeUserId());
        assertEquals("施俊俊", notice.getAssigneeUserName());
        assertEquals("deptHeadNotice", notice.getActionCode());
        assertEquals(BusinessFormKey.WORK_CONTACT.code(), notice.getFormKey());
        assertEquals("关于【J-001】的工作联系单", notice.getRemark());
        assertEquals(1, notice.getNotifyStatus());
        assertEquals(1, notice.getNoticeEnabled());
    }

    @Test
    void startWorkflowDoesNotBlockWhenDepartmentHasNoActiveMinisters()
    {
        SfWorkContact draft = draftContact(8L, 212L, "技术中心工艺部", "关于工艺问题");
        when(workContactMapper.selectWorkContactByIdForUpdate(8L)).thenReturn(draft);
        SysWorkflowInstance started = instance(88L, 1, 0, "stage1_info", "信息录入");
        SysWorkflowInstance advanced = instance(88L, 2, 1, "stage2_pm", "项目经理协调");
        when(workflowInstanceService.startWorkflowInstance(BusinessFormKey.WORK_CONTACT.code(), 8L, "GZLX-001", "creator"))
                .thenReturn(started);
        when(workflowInstanceService.advanceWorkflowInstance(88L, 0, "submit", 10L, "creator", null, "creator", null))
                .thenReturn(advanced);
        when(workflowPostMapper.selectDeptPostUserCandidates(212L, "部长")).thenReturn(List.of(
                candidate(201L, "inactive", "工艺未激活", 212L, "部长兼工艺", "N")));

        SysWorkflowInstance result = service.startWorkflow(8L, 1, "creator", 10L, true, false, null);

        assertEquals(88L, result.getInstanceId());
        verify(workflowTaskMapper, never()).insertWorkflowTasks(any());
    }

    @Test
    void startWorkflowFailureNeverCreatesDepartmentHeadNotice()
    {
        SfWorkContact draft = draftContact(8L, 201L, "能源电力事业部", "关于【J-001】的工作联系单");
        when(workContactMapper.selectWorkContactByIdForUpdate(8L)).thenReturn(draft);
        SysWorkflowInstance started = instance(88L, 1, 0, "stage1_info", "信息录入");
        when(workflowInstanceService.startWorkflowInstance(BusinessFormKey.WORK_CONTACT.code(), 8L, "GZLX-001", "creator"))
                .thenReturn(started);
        when(workflowInstanceService.advanceWorkflowInstance(88L, 0, "submit", 10L, "creator", null, "creator", null))
                .thenThrow(new ServiceException("流程推进失败"));

        assertThrows(ServiceException.class, () -> service.startWorkflow(8L, 1, "creator", 10L, true, false, null));
        verify(workflowTaskMapper, never()).insertWorkflowTasks(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void resubmitAtNodeZeroDeduplicatesNotifiedUsersAndSupplementsNewDepartmentHead()
    {
        SfWorkContact running = draftContact(8L, 201L, "能源电力事业部", "关于【J-001】的工作联系单");
        running.setRevision(3);
        when(workContactMapper.selectWorkContactByIdForUpdate(8L)).thenReturn(running);
        when(workContactMapper.updateWorkContact(any(SfWorkContact.class))).thenReturn(1);
        SysWorkflowInstance returnedAtNode0 = instance(88L, 3, 0, "stage1_info", "信息录入");
        SysWorkflowInstance advanced = instance(88L, 4, 1, "stage2_pm", "项目经理协调");
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(BusinessFormKey.WORK_CONTACT.code(), 8L))
                .thenReturn(returnedAtNode0);
        when(workflowInstanceService.isCurrentAssignee(BusinessFormKey.WORK_CONTACT.code(), 88L, 10L)).thenReturn(true);
        when(workflowInstanceService.advanceWorkflowInstance(eq(88L), eq(0), eq("submit"), eq(10L), eq("creator"),
                anyString(), eq("creator"), any())).thenReturn(advanced);
        when(workflowPostMapper.selectDeptPostUserCandidates(193L, "部长")).thenReturn(List.of(
                candidate(101L, "head1", "施俊俊", 193L, "部长", "Y"),
                candidate(202L, "head2", "叶翔", 193L, "部长兼运营总监", "Y")));
        SysWorkflowTask alreadyNotified = new SysWorkflowTask();
        alreadyNotified.setAssigneeUserId(101L);
        when(workflowTaskMapper.selectWorkflowNoticesByAction(88L, WorkflowTaskRecordType.CC_NOTICE.getCode(),
                SfWorkContactServiceImpl.DEPT_HEAD_NOTICE_ACTION_CODE)).thenReturn(List.of(alreadyNotified));

        SfWorkContact info = new SfWorkContact();
        info.setContactScope(1);
        info.setJobNo("J-001");
        info.setProjectName("项目A");
        info.setSubject("更换事业部后重提");
        info.setProblemCategory(0);
        info.setInvolvedDeptIds(List.of(193L));
        info.setSupervisionOpinion("更新监造意见");
        SfWorkContactProcessRequest request = new SfWorkContactProcessRequest();
        request.setExpectedRevision(3);
        request.setExpectedNodeIndex(0);
        request.setInformation(info);

        service.processCurrentNode(8L, request, "creator", 10L);

        ArgumentCaptor<List<SysWorkflowTask>> captor = ArgumentCaptor.forClass(List.class);
        verify(workflowTaskMapper).insertWorkflowTasks(captor.capture());
        List<SysWorkflowTask> inserted = captor.getValue();
        assertEquals(1, inserted.size());
        assertEquals(202L, inserted.get(0).getAssigneeUserId());
        assertEquals("叶翔", inserted.get(0).getAssigneeUserName());
        assertEquals(3, inserted.get(0).getNodeRound());
        assertEquals("更换事业部后重提", inserted.get(0).getRemark());
    }

    @Test
    void detailResponsePopulatesNotifiedDepartmentHeadSnapshots()
    {
        SfWorkContact contact = draftContact(8L, 201L, "能源电力事业部", "关于【J-001】的工作联系单");
        when(workContactMapper.selectWorkContactById(8L)).thenReturn(contact);
        when(workContactMapper.countVisibleWorkContact(eq(8L), eq("viewer"), eq(10L), eq(false), any())).thenReturn(1);
        SysWorkflowInstance running = instance(88L, 2, 1, "stage2_pm", "项目经理协调");
        when(workflowInstanceService.selectWorkflowInstanceByBusiness(BusinessFormKey.WORK_CONTACT.code(), 8L))
                .thenReturn(running);
        SysWorkflowTask notice = new SysWorkflowTask();
        notice.setRecordType(WorkflowTaskRecordType.CC_NOTICE.getCode());
        notice.setActionCode("deptHeadNotice");
        notice.setAssigneeUserId(101L);
        notice.setAssigneeUserName("施俊俊");
        SysWorkflowTask cc = new SysWorkflowTask();
        cc.setRecordType(WorkflowTaskRecordType.CC_NOTICE.getCode());
        cc.setActionCode("cc");
        cc.setAssigneeUserId(999L);
        cc.setAssigneeUserName("抄送人");
        when(workflowInstanceService.selectWorkflowTaskHistory(88L)).thenReturn(List.of(notice, cc));

        SfWorkContact detail = service.selectWorkContactById(8L, "viewer", 10L);

        assertEquals(1, detail.getDeptHeadNotices().size());
        assertEquals(101L, detail.getDeptHeadNotices().get(0).getUserId());
        assertEquals("施俊俊", detail.getDeptHeadNotices().get(0).getNickName());
        assertTrue(detail.getDeptHeadNotices().stream().noneMatch(item -> Long.valueOf(999L).equals(item.getUserId())));
    }

    private static SysDept dept(Long id, String name, String parentName)
    {
        SysDept dept = new SysDept();
        dept.setDeptId(id);
        dept.setDeptName(name);
        dept.setParentName(parentName);
        dept.setStatus("0");
        dept.setDelFlag("0");
        return dept;
    }

    private static DeptPostUserCandidate candidate(Long userId, String userName, String nickName,
            Long deptId, String postName, String activeFlag)
    {
        DeptPostUserCandidate item = new DeptPostUserCandidate();
        item.setUserId(userId);
        item.setUserName(userName);
        item.setNickName(nickName);
        item.setDeptId(deptId);
        item.setPostName(postName);
        item.setActiveFlag(activeFlag);
        return item;
    }

    private static SfWorkContact draftContact(Long id, Long deptId, String deptName, String subject)
    {
        SfWorkContact contact = new SfWorkContact();
        contact.setContactId(id);
        contact.setContactNo("GZLX-001");
        contact.setContactScope(1);
        contact.setJobNo("J-001");
        contact.setProjectName("项目A");
        contact.setSubject(subject);
        contact.setProblemCategory(0);
        contact.setInvolvedDeptIds(List.of(deptId));
        contact.setInvolvedDeptJson("[{\"deptId\":" + deptId + ",\"deptName\":\"" + deptName + "\"}]");
        contact.setSupervisionOpinion("监造意见内容");
        contact.setCreateBy("creator");
        contact.setCreateUserId(10L);
        contact.setRevision(1);
        return contact;
    }

    private static SysWorkflowInstance instance(Long id, int round, int nodeIndex, String nodeCode, String nodeName)
    {
        SysWorkflowInstance instance = new SysWorkflowInstance();
        instance.setInstanceId(id);
        instance.setFormKey(BusinessFormKey.WORK_CONTACT.code());
        instance.setInstanceStatus(WorkflowInstanceStatus.RUNNING.getCode());
        instance.setCurrentNodeRound(round);
        instance.setCurrentNodeIndex(nodeIndex);
        instance.setCurrentNodeCode(nodeCode);
        instance.setCurrentNodeName(nodeName);
        instance.setConfigSnapshot(SNAPSHOT);
        return instance;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfWorkContactServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}

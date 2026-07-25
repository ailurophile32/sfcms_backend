package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.service.ISfWorkContactService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowInstanceService;

/**
 * 工作联系单草稿服务实现。
 *
 * 功能职责：保存厂内联系单草稿、发起通用流程，并校验项目、NCR、涉及事业部和附件元数据。
 * 输入：信息录入节点字段和当前登录用户名。
 * 输出：草稿列表、详情、项目候选或保存结果。
 * 约束：流程启动与节点办理严格使用通用流程实例快照，不维护独立业务状态。
 */
@Service
public class SfWorkContactServiceImpl implements ISfWorkContactService
{
    private static final int FACTORY_SCOPE = 1;

    private static final int NO = 0;

    private static final int YES = 1;

    @Autowired
    private SfWorkContactMapper workContactMapper;

    @Autowired
    private SysDeptMapper deptMapper;

    @Autowired
    private ISysFormCodeService formCodeService;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    /**
     * 组装信息录入页元数据。
     * 输入：无。
     * 输出：问题分类与启用部门候选。
     * 约束：候选部门来自组织架构且仅保留启用项。
     */
    @Override
    public Map<String, Object> selectWorkContactMeta()
    {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("problemCategoryOptions", List.of(
                option("质量", 0), option("技术", 1), option("管理", 2), option("其他", 3)));
        meta.put("departmentOptions", selectActiveDepartmentOptions());
        meta.put("workflowNodes", workflowNodes(
                workflowInstanceService.ensureEnabledWorkflowSnapshot(
                        BusinessFormKey.WORK_CONTACT.code(), null).getConfigSnapshot()));
        return meta;
    }

    /**
     * 查询草稿列表并补充推导字段。
     * 输入：普通搜索条件和当前用户名。
     * 输出：未删除草稿列表。
     * 约束：不从表中读取独立流程状态。
     */
    @Override
    public List<SfWorkContact> selectWorkContactList(SfWorkContact contact, String currentUsername, Long currentUserId)
    {
        contact.setCurrentUsername(currentUsername);
        contact.setCurrentUserId(currentUserId);
        List<SfWorkContact> rows = workContactMapper.selectWorkContactList(contact);
        rows.forEach(this::fillListDisplay);
        return rows;
    }

    /**
     * 查询草稿详情并判断当前用户是否可编辑。
     * 输入：联系单主键和当前用户名。
     * 输出：草稿详情。
     * 约束：已删除或不存在数据抛出业务异常。
     */
    @Override
    public SfWorkContact selectWorkContactById(Long contactId, String currentUsername, Long currentUserId)
    {
        SfWorkContact contact = workContactMapper.selectWorkContactById(contactId);
        if (contact == null)
        {
            throw new ServiceException("工作联系单不存在或已删除");
        }
        fillWorkflowDisplay(contact, currentUsername, currentUserId);
        return contact;
    }

    /**
     * 新增草稿。
     * 输入：草稿表单和当前操作人。
     * 输出：数据库受影响行数。
     * 约束：拒绝客户端携带既有主键，保存时生成 GZLX 编号。
     */
    @Override
    @Transactional
    public int addDraft(SfWorkContact contact, String operName)
    {
        if (contact == null)
        {
            throw new ServiceException("工作联系单不能为空");
        }
        if (contact.getContactId() != null)
        {
            throw new ServiceException("新增草稿不能携带联系单ID");
        }
        normalizeAndValidateDraft(contact);
        contact.setContactNo(formCodeService.nextCode(BusinessFormKey.WORK_CONTACT.code(), operName));
        contact.setCreateBy(operName);
        contact.setUpdateBy(operName);
        contact.setDelFlag("0");
        contact.setRevision(0);
        return workContactMapper.insertWorkContact(contact);
    }

    /**
     * 修改草稿。
     * 输入：携带主键的草稿表单和当前操作人。
     * 输出：数据库受影响行数。
     * 约束：仅创建人可修改，且客户端必须提交读取详情时的版本号。
     */
    @Override
    @Transactional
    public int updateDraft(SfWorkContact contact, String operName)
    {
        if (contact == null || contact.getContactId() == null)
        {
            throw new ServiceException("修改草稿必须提供联系单ID");
        }
        SfWorkContact existing = requireDraftForUpdate(
                contact.getContactId(), contact.getRevision(), operName);
        normalizeAndValidateDraft(contact);
        contact.setContactNo(existing.getContactNo());
        contact.setCreateBy(existing.getCreateBy());
        contact.setUpdateBy(operName);
        contact.setRevision(existing.getRevision() + 1);
        return workContactMapper.updateWorkContact(contact);
    }

    /**
     * 发起草稿并立即完成信息录入节点。
     * 输入：草稿主键、读取详情时的预期版本、当前用户名和用户ID。
     * 输出：已进入项目经理协调节点的通用流程实例。
     * 约束：锁定草稿并核对版本后，实例、首节点任务和推进动作处于同一事务，任一步失败均不保留实例。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysWorkflowInstance startWorkflow(Long contactId, Integer expectedRevision,
            String operName, Long currentUserId)
    {
        SfWorkContact contact = requireDraftForUpdate(contactId, expectedRevision, operName);
        validateActiveInternalProject(contact);
        SysWorkflowInstance instance = workflowInstanceService.startWorkflowInstance(
                BusinessFormKey.WORK_CONTACT.code(), contactId, contact.getContactNo(), operName);
        requireWorkContactSnapshot(instance.getConfigSnapshot());
        if (!workflowInstanceService.isCurrentAssignee(
                BusinessFormKey.WORK_CONTACT.code(), instance.getInstanceId(), currentUserId))
        {
            throw new ServiceException("当前用户不是流程快照中的信息录入节点办理人");
        }
        return workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), 0, "submit",
                currentUserId, operName, null, operName);
    }

    /**
     * 获取厂内见证计划的项目候选。
     * 输入：工号或项目名称过滤词。
     * 输出：去重项目工号和项目名称。
     * 约束：仅返回未删除、未撤回计划。
     */
    @Override
    public List<SfWorkContact> selectInternalProjectOptions(String filter)
    {
        return workContactMapper.selectInternalProjectOptions(StringUtils.trimToNull(filter));
    }

    /**
     * 锁定并校验待编辑草稿。
     * 输入：联系单主键、客户端读取详情时的版本号和当前操作人。
     * 输出：数据库中的草稿记录。
     * 约束：先锁行并严格比较版本，再检查是否已有流程实例；仅创建人可以继续编辑。
     */
    private SfWorkContact requireDraftForUpdate(Long contactId, Integer expectedRevision, String operName)
    {
        SfWorkContact existing = workContactMapper.selectWorkContactByIdForUpdate(contactId);
        if (existing == null)
        {
            throw new ServiceException("工作联系单不存在或已删除");
        }
        if (!Objects.equals(existing.getCreateBy(), operName))
        {
            throw new ServiceException("仅创建人可以编辑草稿");
        }
        if (expectedRevision == null || !Objects.equals(existing.getRevision(), expectedRevision))
        {
            throw new ServiceException("工作联系单已被更新，请刷新后重试");
        }
        if (workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId) != null)
        {
            throw new ServiceException("工作联系单已发起流程，信息录入内容不可修改");
        }
        return existing;
    }

    /**
     * 规范化并校验信息录入字段。
     * 输入：待保存草稿。
     * 输出：已清理的草稿字段和部门、附件快照。
     * 约束：只接收厂内范围，项目必须仍属于有效厂内见证计划。
     */
    private void normalizeAndValidateDraft(SfWorkContact contact)
    {
        contact.setJobNo(StringUtils.trimToEmpty(contact.getJobNo()));
        contact.setProjectName(StringUtils.trimToEmpty(contact.getProjectName()));
        contact.setSubject(StringUtils.trimToEmpty(contact.getSubject()));
        contact.setFactoryNcrNo(StringUtils.trimToEmpty(contact.getFactoryNcrNo()));
        contact.setSupervisionOpinion(StringUtils.trimToEmpty(contact.getSupervisionOpinion()));
        if (!Objects.equals(contact.getContactScope(), FACTORY_SCOPE))
        {
            throw new ServiceException("当前仅支持厂内工作联系单草稿");
        }
        if (contact.getProblemCategory() == null || contact.getProblemCategory() < 0 || contact.getProblemCategory() > 3)
        {
            throw new ServiceException("问题分类只能为质量、技术、管理或其他");
        }
        if (!Objects.equals(contact.getInvolvesFactoryNcr(), NO) && !Objects.equals(contact.getInvolvesFactoryNcr(), YES))
        {
            throw new ServiceException("是否涉及厂内NCR只能为是或否");
        }
        if (Objects.equals(contact.getInvolvesFactoryNcr(), YES) && StringUtils.isBlank(contact.getFactoryNcrNo()))
        {
            throw new ServiceException("涉及厂内NCR时必须填写厂内NCR编号");
        }
        if (Objects.equals(contact.getInvolvesFactoryNcr(), NO))
        {
            contact.setFactoryNcrNo("");
        }
        if (StringUtils.isBlank(contact.getJobNo()) || StringUtils.isBlank(contact.getProjectName()))
        {
            throw new ServiceException("请选择厂内见证计划项目工号");
        }
        validateActiveInternalProject(contact);
        normalizeAndValidateDepartments(contact);
        normalizeAndValidateAttachments(contact);
    }

    /**
     * 重新校验厂内项目快照仍有有效来源。
     * 输入：工作联系单中的范围、项目工号和项目名称。
     * 输出：无返回值。
     * 约束：保存和发起共用同一校验，发起时不会信任草稿保存时的历史结果。
     */
    private void validateActiveInternalProject(SfWorkContact contact)
    {
        if (!Objects.equals(contact.getContactScope(), FACTORY_SCOPE)
                || StringUtils.isBlank(contact.getJobNo()) || StringUtils.isBlank(contact.getProjectName())
                || workContactMapper.countActiveInternalProject(contact.getJobNo(), contact.getProjectName()) < 1)
        {
            throw new ServiceException("所选项目工号不在有效厂内见证计划中");
        }
    }

    /**
     * 校验部门多选并生成名称快照。
     * 输入：前端提交的部门 ID 列表。
     * 输出：JSON 快照和去重后的部门 ID。
     * 约束：所有部门必须存在且处于启用状态。
     */
    private void normalizeAndValidateDepartments(SfWorkContact contact)
    {
        List<Long> deptIds = contact.getInvolvedDeptIds() == null ? List.of()
                : contact.getInvolvedDeptIds().stream().filter(Objects::nonNull).distinct().toList();
        if (deptIds.isEmpty())
        {
            contact.setInvolvedDeptIds(List.of());
            contact.setInvolvedDeptJson("[]");
            return;
        }
        Map<Long, SysDept> activeDepartments = selectActiveDepartments().stream()
                .collect(Collectors.toMap(SysDept::getDeptId, item -> item));
        List<Map<String, Object>> snapshots = new ArrayList<>();
        for (Long deptId : deptIds)
        {
            SysDept department = activeDepartments.get(deptId);
            if (department == null)
            {
                throw new ServiceException("涉及事业部包含不存在或已停用的部门");
            }
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("deptId", department.getDeptId());
            snapshot.put("deptName", department.getDeptName());
            snapshots.add(snapshot);
        }
        contact.setInvolvedDeptIds(deptIds);
        contact.setInvolvedDeptJson(JSON.toJSONString(snapshots));
    }

    /**
     * 校验反馈附件元数据。
     * 输入：附件 JSON。
     * 输出：规范化后的附件 JSON。
     * 约束：只接受系统上传目录中的文件引用。
     */
    private void normalizeAndValidateAttachments(SfWorkContact contact)
    {
        String attachmentJson = StringUtils.trimToEmpty(contact.getFeedbackAttachmentJson());
        if (StringUtils.isBlank(attachmentJson))
        {
            contact.setFeedbackAttachmentJson("[]");
            return;
        }
        JSONArray attachments;
        try
        {
            attachments = JSON.parseArray(attachmentJson);
        }
        catch (Exception e)
        {
            throw new ServiceException("反馈附件数据格式不正确");
        }
        if (attachments == null)
        {
            throw new ServiceException("反馈附件数据格式不正确");
        }
        List<Map<String, Object>> normalizedAttachments = new ArrayList<>();
        for (Object item : attachments)
        {
            JSONObject attachment = JSON.parseObject(JSON.toJSONString(item));
            String fileName = attachment == null ? null : attachment.getString("fileName");
            String displayName = attachment == null ? null : attachment.getString("name");
            if (StringUtils.isBlank(displayName) || StringUtils.isBlank(fileName)
                    || displayName.length() > 255 || !fileName.startsWith("/profile/upload/")
                    || fileName.contains("..") || fileName.contains("\\"))
            {
                throw new ServiceException("反馈附件信息不合法");
            }
            Map<String, Object> normalizedAttachment = new LinkedHashMap<>();
            normalizedAttachment.put("name", displayName);
            normalizedAttachment.put("fileName", fileName);
            Long size = attachment.getLong("size");
            if (size != null && size >= 0)
            {
                normalizedAttachment.put("size", size);
            }
            normalizedAttachments.add(normalizedAttachment);
        }
        contact.setFeedbackAttachmentJson(JSON.toJSONString(normalizedAttachments));
    }

    /**
     * 将启用部门转换为前端选项。
     * 输入：组织架构部门。
     * 输出：标签和值组成的选项列表。
     * 约束：不包含停用部门。
     */
    private List<Map<String, Object>> selectActiveDepartmentOptions()
    {
        return selectActiveDepartments().stream().map(item -> option(item.getDeptName(), item.getDeptId())).toList();
    }

    /**
     * 查询组织架构中的启用部门。
     * 输入：无。
     * 输出：启用部门列表。
     * 约束：状态非 0 的部门不得参与选择和校验。
     */
    private List<SysDept> selectActiveDepartments()
    {
        return deptMapper.selectDeptList(new SysDept()).stream()
                .filter(item -> "0".equals(item.getStatus())).toList();
    }

    /**
     * 设置草稿列表和详情的推导展示字段。
     * 输入：草稿记录和当前用户名。
     * 输出：当前节点、流程状态和编辑权限。
     * 约束：一期固定推导为“信息录入 / 草稿”。
     */
    private void fillListDisplay(SfWorkContact contact)
    {
        contact.setInvolvedDeptIds(readDepartmentIds(contact.getInvolvedDeptJson()));
        if (contact.getWorkflowInstanceId() == null)
        {
            contact.setCurrentNode("信息录入");
            contact.setWorkflowStatus("草稿");
            contact.setCanOperate(false);
        }
    }

    /**
     * 按业务主键读取流程实例并组装详情权限。
     * 输入：联系单、当前用户名和用户ID。
     * 输出：流程节点快照、当前节点、展示状态及可编辑性。
     * 约束：草稿使用当前已发布快照预览，已发起单据只使用实例冻结快照。
     */
    private void fillWorkflowDisplay(SfWorkContact contact, String currentUsername, Long currentUserId)
    {
        contact.setInvolvedDeptIds(readDepartmentIds(contact.getInvolvedDeptJson()));
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contact.getContactId());
        if (instance == null)
        {
            contact.setCurrentNode("信息录入");
            contact.setWorkflowStatus("草稿");
            boolean isCreator = Objects.equals(contact.getCreateBy(), currentUsername);
            contact.setCanEdit(isCreator);
            contact.setCanOperate(false);
            contact.setCanStart(isCreator && workflowInstanceService.isFirstNodeAssignee(
                    BusinessFormKey.WORK_CONTACT.code(), currentUserId));
            contact.setWorkflowNodes(workflowNodes(
                    workflowInstanceService.ensureEnabledWorkflowSnapshot(
                            BusinessFormKey.WORK_CONTACT.code(), null).getConfigSnapshot()));
            return;
        }
        contact.setWorkflowInstanceId(instance.getInstanceId());
        contact.setCurrentNodeIndex(instance.getCurrentNodeIndex());
        contact.setCurrentNodeCode(instance.getCurrentNodeCode());
        contact.setCurrentNode(instance.getCurrentNodeName());
        contact.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        contact.setInstanceStatus(instance.getInstanceStatus());
        contact.setWorkflowStatus(workflowStatus(instance.getInstanceStatus()));
        contact.setWorkflowNodes(workflowNodes(instance.getConfigSnapshot()));
        boolean canOperate = Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && workflowInstanceService.isCurrentAssignee(
                        BusinessFormKey.WORK_CONTACT.code(), instance.getInstanceId(), currentUserId);
        contact.setCanOperate(canOperate);
        contact.setCanEdit(canOperate);
        contact.setCanStart(false);
    }

    /**
     * 校验实例快照仍映射四个固定业务分块。
     * 输入：实例冻结的配置 JSON。
     * 输出：无返回值。
     * 约束：页面字段固定，配置只能决定办理人和动作，不能移除或改序业务分块。
     */
    private void requireWorkContactSnapshot(String configSnapshot)
    {
        JSONArray nodes = readNodes(configSnapshot);
        String[] sections = { "stage1_info", "stage2_pm", "stage3_biz", "stage4_audit" };
        if (nodes.size() != sections.length)
        {
            throw new ServiceException("工作联系单流程配置必须恰好包含四个业务节点");
        }
        for (int i = 0; i < sections.length; i++)
        {
            JSONArray sectionKeys = nodes.getJSONObject(i).getJSONArray("sectionKeys");
            if (sectionKeys == null || sectionKeys.size() != 1
                    || !Objects.equals(sectionKeys.getString(0), sections[i]))
            {
                throw new ServiceException("工作联系单流程第" + (i + 1)
                        + "节点只能映射「" + sections[i] + "」业务分块");
            }
        }
        JSONObject firstNode = nodes.getJSONObject(0);
        Integer signMode = firstNode.getInteger("signMode");
        if (signMode != null && signMode != WorkflowSignMode.OR_SIGN.getCode())
        {
            throw new ServiceException("工作联系单流程首节点必须使用系统默认、或签或单人办理");
        }
        JSONArray actions = firstNode.getJSONArray("actions");
        if (actions == null || !actions.contains("submit"))
        {
            throw new ServiceException("工作联系单流程首节点必须配置提交动作");
        }
    }

    /** 将实例状态映射为联系单展示状态，不写入业务表。 */
    private String workflowStatus(Integer status)
    {
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(status))
        {
            return "已关闭";
        }
        if (Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(status)
                || Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(status))
        {
            return "已终止";
        }
        return "审批中";
    }

    /** 从配置或实例快照读取流程节点。 */
    private JSONArray readNodes(String configSnapshot)
    {
        JSONObject root = JSON.parseObject(StringUtils.defaultIfBlank(configSnapshot, "{}"));
        JSONArray nodes = root == null ? null : root.getJSONArray("nodes");
        return nodes == null ? new JSONArray() : nodes;
    }

    /**
     * 生成前端流程节点视图。
     * 输入：配置或实例中的节点快照。
     * 输出：仅包含节点展示和业务分块映射的数据。
     * 约束：不向业务页面暴露办理人规则原始配置。
     */
    private JSONArray workflowNodes(String configSnapshot)
    {
        JSONArray nodes = readNodes(configSnapshot);
        JSONArray result = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i);
            JSONObject node = new JSONObject();
            node.put("nodeCode", StringUtils.defaultIfBlank(
                    StringUtils.upperCase(source.getString("nodeCode")), "NODE_" + (i + 1)));
            node.put("name", StringUtils.trimToEmpty(source.getString("name")));
            node.put("type", source.get("type"));
            node.put("role", StringUtils.trimToEmpty(source.getString("role")));
            node.put("sectionKeys", source.getJSONArray("sectionKeys"));
            node.put("stage", i + 1);
            result.add(node);
        }
        return result;
    }

    /**
     * 从部门快照 JSON 恢复多选部门 ID。
     * 输入：持久化的部门快照。
     * 输出：部门 ID 列表。
     * 约束：历史快照格式异常时仅返回空列表，不阻断查看。
     */
    private List<Long> readDepartmentIds(String involvedDeptJson)
    {
        if (StringUtils.isBlank(involvedDeptJson))
        {
            return List.of();
        }
        try
        {
            return JSON.parseArray(involvedDeptJson).stream()
                    .map(item -> JSON.parseObject(JSON.toJSONString(item)).getLong("deptId"))
                    .filter(Objects::nonNull).toList();
        }
        catch (Exception e)
        {
            return List.of();
        }
    }

    /**
     * 创建前端下拉选项。
     * 输入：显示文本和值。
     * 输出：包含 label 和 value 的映射。
     * 约束：保持插入顺序，便于接口序列化稳定。
     */
    private Map<String, Object> option(String label, Object value)
    {
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("label", label);
        option.put("value", value);
        return option;
    }
}

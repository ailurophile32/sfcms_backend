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
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.service.ISfWorkContactService;
import com.liangyu.system.service.ISysFormCodeService;

/**
 * 工作联系单草稿服务实现。
 *
 * 功能职责：保存厂内联系单草稿，并校验项目、NCR、涉及事业部和附件元数据。
 * 输入：信息录入节点字段和当前登录用户名。
 * 输出：草稿列表、详情、项目候选或保存结果。
 * 约束：本实现不启动流程；状态和当前节点固定由草稿语义推导。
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
        return meta;
    }

    /**
     * 查询草稿列表并补充推导字段。
     * 输入：普通搜索条件和当前用户名。
     * 输出：未删除草稿列表。
     * 约束：不从表中读取独立流程状态。
     */
    @Override
    public List<SfWorkContact> selectWorkContactList(SfWorkContact contact, String currentUsername)
    {
        List<SfWorkContact> rows = workContactMapper.selectWorkContactList(contact);
        rows.forEach(item -> fillDraftDisplay(item, currentUsername));
        return rows;
    }

    /**
     * 查询草稿详情并判断当前用户是否可编辑。
     * 输入：联系单主键和当前用户名。
     * 输出：草稿详情。
     * 约束：已删除或不存在数据抛出业务异常。
     */
    @Override
    public SfWorkContact selectWorkContactById(Long contactId, String currentUsername)
    {
        SfWorkContact contact = workContactMapper.selectWorkContactById(contactId);
        if (contact == null)
        {
            throw new ServiceException("工作联系单不存在或已删除");
        }
        fillDraftDisplay(contact, currentUsername);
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
        SfWorkContact existing = requireDraftForUpdate(contact.getContactId(), operName);
        if (contact.getRevision() == null || !Objects.equals(existing.getRevision(), contact.getRevision()))
        {
            throw new ServiceException("工作联系单已被更新，请刷新后重试");
        }
        normalizeAndValidateDraft(contact);
        contact.setContactNo(existing.getContactNo());
        contact.setCreateBy(existing.getCreateBy());
        contact.setUpdateBy(operName);
        contact.setRevision(existing.getRevision() + 1);
        return workContactMapper.updateWorkContact(contact);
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
     * 输入：联系单主键和当前操作人。
     * 输出：数据库中的草稿记录。
     * 约束：仅创建人可以继续编辑。
     */
    private SfWorkContact requireDraftForUpdate(Long contactId, String operName)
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
        if (workContactMapper.countActiveInternalProject(contact.getJobNo(), contact.getProjectName()) < 1)
        {
            throw new ServiceException("所选项目工号不在有效厂内见证计划中");
        }
        normalizeAndValidateDepartments(contact);
        normalizeAndValidateAttachments(contact);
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
    private void fillDraftDisplay(SfWorkContact contact, String currentUsername)
    {
        contact.setCurrentNode("信息录入");
        contact.setWorkflowStatus("草稿");
        contact.setCanEdit(Objects.equals(contact.getCreateBy(), currentUsername));
        contact.setInvolvedDeptIds(readDepartmentIds(contact.getInvolvedDeptJson()));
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

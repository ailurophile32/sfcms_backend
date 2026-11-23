package com.liangyu.system.service.impl;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.system.domain.SfDqtUploadRecord;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.mapper.SfDqtUploadRecordMapper;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.service.ISfDqtUploadRecordService;
import com.liangyu.system.service.ISfWorkContactService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.domain.vo.SfDqtUploadIgnoreRequest;
import com.liangyu.system.domain.vo.SfDqtUploadLinkRequest;
import com.liangyu.system.domain.vo.SfWorkContactCandidate;
import com.liangyu.system.enums.SfDqtUploadProcessStatus;
import com.liangyu.system.enums.SfDqtUploadDisplayStatus;
import com.liangyu.system.enums.SfWorkContactWorkflowStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.utils.OptionSearchUtils;

/**
 * 电气通上传记录服务实现。
 *
 * 功能职责：登记和维护 CMS 手工上传的电气通来源记录，据此创建草稿并实时派生待处理提醒数量。
 * 输入：来源文本、唯一主文档元数据及当前用户身份。
 * 输出：待处理记录、详情和计数。
 * 约束：不把来源项目名称解释为正式项目；据此创建只保存草稿和来源关系，不产生流程任务。
 */
@Service
public class SfDqtUploadRecordServiceImpl implements ISfDqtUploadRecordService
{
    private static final int CREATE_RELATION = 1;

    private static final int LINK_EXISTING_RELATION = 2;

    private static final Set<String> ALLOWED_EXTENSIONS =
            Set.of("doc", "docx", "pdf", "bmp", "gif", "jpg", "jpeg", "png");

    @Autowired
    private SfDqtUploadRecordMapper uploadRecordMapper;

    @Autowired
    private SfWorkContactMapper workContactMapper;

    @Autowired
    private ISfWorkContactService workContactService;

    @Autowired
    private ISysNotificationService notificationService;

    /**
     * 查询上传记录列表。
     * 输入：普通搜索、处理状态、当前用户和处理权限。
     * 输出：未删除记录及当前用户编辑能力。
     * 约束：列表可见范围不因当前用户是否处理专员而缩小。
     */
    @Override
    public List<SfDqtUploadRecord> selectUploadRecordList(SfDqtUploadRecord record, Long currentUserId,
            boolean handler)
    {
        if (record != null)
        {
            record.getParams().put("filterDisplayStatusCodes",
                    SfDqtUploadDisplayStatus.matchingCodes(record.getFilter()));
        }
        List<SfDqtUploadRecord> rows = uploadRecordMapper.selectUploadRecordList(record);
        rows.forEach(item -> fillCanEdit(item, currentUserId, handler));
        return rows;
    }

    /**
     * 查询上传记录详情。
     * 输入：上传记录主键、当前用户和处理权限。
     * 输出：来源原文、主文档与编辑能力。
     * 约束：已删除或不存在记录不可读取。
     */
    @Override
    public SfDqtUploadRecord selectUploadRecordById(Long uploadId, Long currentUserId, boolean handler)
    {
        SfDqtUploadRecord record = uploadRecordMapper.selectUploadRecordById(uploadId);
        if (record == null)
        {
            throw new ServiceException("电气通上传记录不存在");
        }
        fillCanEdit(record, currentUserId, handler);
        return record;
    }

    /**
     * 新增待处理记录。
     * 输入：来源表单及服务端登录用户快照。
     * 输出：数据库影响行数。
     * 约束：客户端不得指定主键、状态或上传人。
     */
    @Override
    @Transactional
    public int addPending(SfDqtUploadRecord record, Long currentUserId, String username, String uploaderName)
    {
        if (record == null)
        {
            throw new ServiceException("电气通上传记录不能为空");
        }
        if (record.getUploadId() != null)
        {
            throw new ServiceException("新增上传记录不能携带记录ID");
        }
        if (currentUserId == null || StringUtils.isBlank(username))
        {
            throw new ServiceException("当前登录用户无效");
        }
        normalizeAndValidate(record);
        record.setProcessStatus(SfDqtUploadProcessStatus.PENDING.getCode());
        record.setUploaderUserId(currentUserId);
        record.setUploaderName(StringUtils.defaultIfBlank(StringUtils.trim(uploaderName), username));
        record.setCreateBy(username);
        record.setUpdateBy(username);
        record.setRevision(0);
        record.setDelFlag("0");
        int rows = uploadRecordMapper.insertUploadRecord(record);
        if (rows > 0)
        {
            record.setNotificationAvailable(notificationService.syncDqtUpload(record.getUploadId()));
        }
        return rows;
    }

    /**
     * 修改待处理记录。
     * 输入：来源表单、当前用户及处理权限。
     * 输出：数据库影响行数。
     * 约束：仅上传人或处理专员可编辑，已处理记录只读，并校验版本冲突。
     */
    @Override
    @Transactional
    public int updatePending(SfDqtUploadRecord record, Long currentUserId, String username, boolean handler)
    {
        if (record == null || record.getUploadId() == null)
        {
            throw new ServiceException("修改上传记录必须提供记录ID");
        }
        if (currentUserId == null || StringUtils.isBlank(username))
        {
            throw new ServiceException("当前登录用户无效");
        }
        SfDqtUploadRecord existing = uploadRecordMapper.selectUploadRecordByIdForUpdate(record.getUploadId());
        if (existing == null)
        {
            throw new ServiceException("电气通上传记录不存在");
        }
        if (!Objects.equals(existing.getProcessStatus(), SfDqtUploadProcessStatus.PENDING.getCode()))
        {
            throw new ServiceException("已处理的电气通上传记录不允许修改");
        }
        if (!handler && !Objects.equals(existing.getUploaderUserId(), currentUserId))
        {
            throw new ServiceException("仅上传人或处理专员可以编辑待处理记录");
        }
        if (record.getRevision() == null || !Objects.equals(existing.getRevision(), record.getRevision()))
        {
            throw new ServiceException("电气通上传记录已被更新，请刷新后重试");
        }
        normalizeAndValidate(record);
        record.setProcessStatus(existing.getProcessStatus());
        record.setUploaderUserId(existing.getUploaderUserId());
        record.setUploaderName(existing.getUploaderName());
        record.setCreateBy(existing.getCreateBy());
        record.setUpdateBy(username);
        record.setRevision(existing.getRevision() + 1);
        record.getParams().put("pendingStatus", SfDqtUploadProcessStatus.PENDING.getCode());
        int rows = uploadRecordMapper.updateUploadRecord(record);
        if (rows > 0)
        {
            record.setNotificationAvailable(notificationService.syncDqtUpload(record.getUploadId()));
        }
        return rows;
    }

    /**
     * 从待处理上传记录创建内部联系单草稿。
     * 输入：上传记录主键、读取版本、专员重新选择正式项目后的草稿和当前操作人。
     * 输出：已生成编号和主键的草稿。
     * 约束：锁定来源后依次创建草稿、建立唯一来源关系并更新处理结果；任一步失败全部回滚。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWorkContact createInternalDraft(Long uploadId, Integer expectedRevision,
            SfWorkContact draft, String username, Long currentUserId)
    {
        if (uploadId == null || draft == null)
        {
            throw new ServiceException("电气通上传记录和工作联系单草稿不能为空");
        }
        if (StringUtils.isBlank(username))
        {
            throw new ServiceException("当前登录用户无效");
        }
        SfDqtUploadRecord source = uploadRecordMapper.selectUploadRecordByIdForUpdate(uploadId);
        if (source == null)
        {
            throw new ServiceException("电气通上传记录不存在");
        }
        if (!Objects.equals(source.getProcessStatus(), SfDqtUploadProcessStatus.PENDING.getCode()))
        {
            throw new ServiceException("电气通上传记录已处理，请刷新后重试");
        }
        if (expectedRevision == null || !Objects.equals(source.getRevision(), expectedRevision))
        {
            throw new ServiceException("电气通上传记录已被更新，请刷新后重试");
        }
        JSONObject sourceAttachment = JSON.parseObject(normalizeMainDocument(source.getMainDocumentJson()));
        JSONArray clientAttachments = parseFeedbackAttachments(draft.getFeedbackAttachmentJson());
        String sourceFileName = sourceAttachment.getString("fileName");
        boolean retained = false;
        JSONArray clientAttachmentsWithoutSource = new JSONArray();
        for (Object item : clientAttachments)
        {
            JSONObject attachment = JSON.parseObject(JSON.toJSONString(item));
            if (attachment != null && Objects.equals(sourceFileName, attachment.getString("fileName")))
            {
                retained = true;
            }
            else if (attachment != null)
            {
                clientAttachmentsWithoutSource.add(attachment);
            }
        }
        if (!retained && clientAttachmentsWithoutSource.isEmpty())
        {
            throw new ServiceException("删除来源附件后请至少上传一份替代附件");
        }
        draft.setFeedbackAttachmentJson(JSON.toJSONString(clientAttachmentsWithoutSource));
        if (workContactService.addDraft(draft, username, currentUserId) != 1 || draft.getContactId() == null)
        {
            throw new ServiceException("工作联系单草稿创建失败，请重试");
        }
        JSONArray finalAttachments = parseFeedbackAttachments(draft.getFeedbackAttachmentJson());
        if (retained)
        {
            finalAttachments.add(0, sourceAttachment);
        }
        if (finalAttachments.isEmpty())
        {
            throw new ServiceException("反馈单附件不能为空");
        }
        String resultAttachmentJson = JSON.toJSONString(finalAttachments);
        draft.setFeedbackAttachmentJson(resultAttachmentJson);
        if (workContactMapper.updateFeedbackAttachmentJson(draft.getContactId(), resultAttachmentJson, username) != 1)
        {
            throw new ServiceException("工作联系单反馈附件保存失败，请重试");
        }
        String attachmentAction = retained
                ? (clientAttachmentsWithoutSource.isEmpty() ? "RETAINED" : "RETAINED_AND_ADDED") : "REPLACED";
        try
        {
            if (uploadRecordMapper.insertContactSource(
                    uploadId, draft.getContactId(), CREATE_RELATION, username, attachmentAction,
                    JSON.toJSONString(sourceAttachment), resultAttachmentJson, currentUserId) != 1)
            {
                throw new ServiceException("电气通来源关系建立失败，请重试");
            }
        }
        catch (DuplicateKeyException e)
        {
            throw new ServiceException("电气通上传记录已处理，请刷新后重试");
        }
        if (uploadRecordMapper.markCreatedInternalDraft(uploadId, expectedRevision,
                SfDqtUploadProcessStatus.CREATED_INTERNAL_DRAFT.getCode(),
                SfDqtUploadProcessStatus.PENDING.getCode(), username) != 1)
        {
            throw new ServiceException("电气通上传记录已被更新，请刷新后重试");
        }
        source.setProcessStatus(SfDqtUploadProcessStatus.CREATED_INTERNAL_DRAFT.getCode());
        notificationService.syncDqtUpload(uploadId);
        return draft;
    }

    /**
     * 查询人工关联候选。
     * 输入：专员明确选择的联系单范围和项目工号。
     * 输出：未删除联系单的编号、主题和当前流程状态。
     * 约束：不依据电气通来源文本自动匹配，也不读取候选单正文。
     */
    @Override
    public List<SfWorkContactCandidate> selectContactCandidates(Integer contactScope, String jobNo)
    {
        validateContactScopeAndJobNo(contactScope, jobNo);
        return workContactMapper.selectContactCandidates(contactScope, StringUtils.trim(jobNo),
                WorkflowInstanceStatus.RUNNING.getCode(), WorkflowInstanceStatus.COMPLETED.getCode(),
                WorkflowInstanceStatus.TERMINATED.getCode(), WorkflowInstanceStatus.CANCELLED.getCode(),
                SfWorkContactWorkflowStatus.DRAFT.getLabel(), SfWorkContactWorkflowStatus.PROCESSING.getLabel(),
                SfWorkContactWorkflowStatus.CLOSED.getLabel(), SfWorkContactWorkflowStatus.TERMINATED.getLabel());
    }

    /**
     * 查询人工关联候选远程下拉。
     * 输入：联系单范围、正式工号、搜索词、当前选中联系单和分页参数。
     * 输出：未删除联系单的编号、主题和流程状态。
     * 约束：不依据电气通来源文本自动匹配，也不读取候选单正文。
     */
    @Override
    public List<SfWorkContactCandidate> selectContactCandidates(Integer contactScope, String jobNo, String keyword,
            String selectedValue, Integer pageNum, Integer pageSize)
    {
        validateContactScopeAndJobNo(contactScope, jobNo);
        return workContactMapper.selectContactCandidateOptions(contactScope, StringUtils.trim(jobNo),
                OptionSearchUtils.normalizeKeyword(keyword), OptionSearchUtils.parseIds(selectedValue),
                OptionSearchUtils.pageOffset(pageNum, pageSize), OptionSearchUtils.normalizePageSize(pageSize),
                WorkflowInstanceStatus.RUNNING.getCode(), WorkflowInstanceStatus.COMPLETED.getCode(),
                WorkflowInstanceStatus.TERMINATED.getCode(), WorkflowInstanceStatus.CANCELLED.getCode(),
                SfWorkContactWorkflowStatus.DRAFT.getLabel(), SfWorkContactWorkflowStatus.PROCESSING.getLabel(),
                SfWorkContactWorkflowStatus.CLOSED.getLabel(), SfWorkContactWorkflowStatus.TERMINATED.getLabel());
    }

    /** 关联工号只从已存在的厂内联系单读取，不受见证计划状态限制。 */
    @Override
    public List<SfWorkContact> selectLinkJobOptions(String filter)
    {
        return workContactMapper.selectDqtLinkJobOptions(
                StringUtils.trimToNull(OptionSearchUtils.normalizeFilter(filter)));
    }

    /**
     * 查询人工关联工号远程下拉。
     * 输入：兼容过滤词、远程搜索词、当前选中工号和分页参数。
     * 输出：既有厂内联系单中的去重工号和项目名称。
     * 约束：只从已存在的厂内联系单读取，不受见证计划状态限制。
     */
    @Override
    public List<SfWorkContact> selectLinkJobOptions(String filter, String keyword, String selectedValue,
            Integer pageNum, Integer pageSize)
    {
        String normalized = OptionSearchUtils.normalizeKeyword(StringUtils.defaultIfBlank(keyword, filter));
        return workContactMapper.selectDqtLinkJobOptionPage(StringUtils.trimToNull(normalized),
                StringUtils.trimToNull(selectedValue), OptionSearchUtils.pageOffset(pageNum, pageSize),
                OptionSearchUtils.normalizePageSize(pageSize));
    }

    /**
     * 查询来源项目名称候选。
     * 输入：当前用户ID与显示姓名、处理权限、可选上传记录ID、搜索词和分页参数。
     * 输出：监理在监造协议台账中关联的项目名称及工号。
     * 约束：候选仅作输入提示，不校验最终提交的来源项目名称。
     */
    @Override
    public List<Map<String, Object>> selectSupervisorProjectOptions(Long currentUserId, String currentDisplayName,
            boolean handler, Long uploadId, String keyword, Integer pageNum, Integer pageSize)
    {
        Long supervisorUserId = currentUserId;
        String supervisorName = StringUtils.trimToNull(currentDisplayName);
        if (handler && uploadId != null)
        {
            SfDqtUploadRecord existing = uploadRecordMapper.selectUploadRecordById(uploadId);
            if (existing == null)
            {
                throw new ServiceException("电气通上传记录不存在");
            }
            supervisorUserId = existing.getUploaderUserId();
            supervisorName = StringUtils.trimToNull(existing.getUploaderName());
        }
        if (supervisorUserId == null && supervisorName == null)
        {
            return List.of();
        }
        return uploadRecordMapper.selectSupervisorProjectOptions(supervisorUserId, supervisorName,
                StringUtils.trimToNull(OptionSearchUtils.normalizeKeyword(keyword)),
                OptionSearchUtils.pageOffset(pageNum, pageSize), OptionSearchUtils.normalizePageSize(pageSize));
    }

    /**
     * 关联既有工作联系单。
     * 输入：待处理上传记录、读取时版本、人工筛选条件和目标联系单。
     * 输出：无；处理结果由上传记录状态和来源关系表表达。
     * 约束：只建立来源关系，不复制字段、不修改目标联系单且不推进其流程。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void linkExistingContact(Long uploadId, Integer expectedRevision,
            SfDqtUploadLinkRequest request, String username)
    {
        if (request == null)
        {
            throw new ServiceException("关联工作联系单不能为空");
        }
        validateContactScopeAndJobNo(request.getContactScope(), request.getJobNo());
        lockPendingSource(uploadId, expectedRevision, username);
        if (request.getContactId() == null || request.getContactId() <= 0)
        {
            throw new ServiceException("请选择要关联的工作联系单");
        }
        SfWorkContact contact = workContactMapper.selectWorkContactByIdForUpdate(request.getContactId());
        if (contact == null || !Objects.equals(contact.getContactScope(), request.getContactScope())
                || !StringUtils.equals(contact.getJobNo(), StringUtils.trim(request.getJobNo())))
        {
            throw new ServiceException("所选工作联系单不属于当前联系单范围和项目工号");
        }
        try
        {
            if (uploadRecordMapper.insertContactSource(uploadId, contact.getContactId(),
                    LINK_EXISTING_RELATION, username, null, null, null, null) != 1)
            {
                throw new ServiceException("电气通来源关系建立失败，请重试");
            }
        }
        catch (DuplicateKeyException e)
        {
            throw new ServiceException("电气通上传记录已处理，请刷新后重试");
        }
        if (uploadRecordMapper.markLinkedExistingContact(uploadId, expectedRevision,
                SfDqtUploadProcessStatus.LINKED_EXISTING_CONTACT.getCode(),
                SfDqtUploadProcessStatus.PENDING.getCode(), username) != 1)
        {
            throw new ServiceException("电气通上传记录已被更新，请刷新后重试");
        }
        notificationService.syncDqtUpload(uploadId);
    }

    /**
     * 忽略待处理上传记录。
     * 输入：待处理上传记录、读取时版本、必填忽略原因和当前办理专员。
     * 输出：无；状态和忽略原因在同一事务内更新。
     * 约束：已关联、已创建或已忽略记录不可再次处理，原始上传备注不得覆盖。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void ignoreUploadRecord(Long uploadId, Integer expectedRevision,
            SfDqtUploadIgnoreRequest request, String username)
    {
        lockPendingSource(uploadId, expectedRevision, username);
        String ignoreReason = request == null ? null : StringUtils.trim(request.getIgnoreReason());
        if (StringUtils.isBlank(ignoreReason))
        {
            throw new ServiceException("请填写无需转开原因");
        }
        if (ignoreReason.length() > 500)
        {
            throw new ServiceException("无需转开原因长度不能超过500个字符");
        }
        if (uploadRecordMapper.markIgnored(uploadId, expectedRevision, ignoreReason,
                SfDqtUploadProcessStatus.IGNORED.getCode(),
                SfDqtUploadProcessStatus.PENDING.getCode(), username) != 1)
        {
            throw new ServiceException("电气通上传记录已被更新，请刷新后重试");
        }
        notificationService.syncDqtUpload(uploadId);
    }

    /** 实时统计待处理记录，不新建第二套普通通知表。 */
    @Override
    public int countPendingUploadRecords()
    {
        return uploadRecordMapper.countPendingUploadRecords(SfDqtUploadProcessStatus.PENDING.getCode());
    }

    /** 锁定并验证仍可处理的上传记录；关联和忽略共用同一并发边界。 */
    private SfDqtUploadRecord lockPendingSource(Long uploadId, Integer expectedRevision, String username)
    {
        if (uploadId == null || expectedRevision == null || StringUtils.isBlank(username))
        {
            throw new ServiceException("电气通上传记录处理参数无效");
        }
        SfDqtUploadRecord source = uploadRecordMapper.selectUploadRecordByIdForUpdate(uploadId);
        if (source == null)
        {
            throw new ServiceException("电气通上传记录不存在");
        }
        if (!Objects.equals(source.getProcessStatus(), SfDqtUploadProcessStatus.PENDING.getCode()))
        {
            throw new ServiceException("电气通上传记录已处理，请刷新后重试");
        }
        if (!Objects.equals(source.getRevision(), expectedRevision))
        {
            throw new ServiceException("电气通上传记录已被更新，请刷新后重试");
        }
        return source;
    }

    /** 校验人工候选筛选条件，避免通过接口查询或关联非正式范围的记录。 */
    private void validateContactScopeAndJobNo(Integer contactScope, String jobNo)
    {
        if (!Integer.valueOf(1).equals(contactScope))
        {
            throw new ServiceException("当前仅支持厂内联系单范围");
        }
        String normalizedJobNo = StringUtils.trimToEmpty(jobNo);
        if (StringUtils.isBlank(normalizedJobNo) || normalizedJobNo.length() > 100)
        {
            throw new ServiceException("项目工号不合法");
        }
    }

    /** 将客户端反馈附件解析为数组；不接受对象或其他 JSON 类型。 */
    private JSONArray parseFeedbackAttachments(String attachmentJson)
    {
        if (StringUtils.isBlank(attachmentJson))
        {
            return new JSONArray();
        }
        try
        {
            JSONArray attachments = JSON.parseArray(attachmentJson);
            if (attachments == null)
            {
                throw new ServiceException("反馈附件数据格式不正确");
            }
            return attachments;
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("反馈附件数据格式不正确");
        }
    }

    /**
     * 规范化并校验来源文本和唯一主文档。
     * 输入：待保存上传记录。
     * 输出：清理后的来源字段和可信主文档元数据。
     * 约束：来源项目名称只按文本保存，绝不查询项目或联系单。
     */
    private void normalizeAndValidate(SfDqtUploadRecord record)
    {
        record.setExternalSupervisorName(requireText(record.getExternalSupervisorName(), "外部监理名", 100));
        record.setSourceProjectName(requireText(record.getSourceProjectName(), "来源项目名称", 200));
        record.setProblemDescription(requireText(record.getProblemDescription(), "问题说明", 4000));
        record.setRemark(StringUtils.trimToEmpty(record.getRemark()));
        if (record.getRemark().length() > 500)
        {
            throw new ServiceException("备注长度不能超过500个字符");
        }
        record.setMainDocumentJson(normalizeMainDocument(record.getMainDocumentJson()));
    }

    /** 校验必填文本并统一去除首尾空白。 */
    private String requireText(String value, String label, int maxLength)
    {
        String text = StringUtils.trimToEmpty(value);
        if (StringUtils.isBlank(text))
        {
            throw new ServiceException(label + "不能为空");
        }
        if (text.length() > maxLength)
        {
            throw new ServiceException(label + "长度不能超过" + maxLength + "个字符");
        }
        return text;
    }

    /**
     * 校验并缩减主文档元数据。
     * 输入：通用上传接口返回的单文件 JSON。
     * 输出：仅保留名称、系统资源路径和大小的 JSON。
     * 约束：只能是一个 Word、PDF 或图片，且路径必须位于系统上传目录。
     */
    private String normalizeMainDocument(String documentJson)
    {
        if (StringUtils.isBlank(documentJson))
        {
            throw new ServiceException("请上传联系单主文档");
        }
        JSONObject document;
        try
        {
            document = JSON.parseObject(documentJson);
        }
        catch (Exception e)
        {
            throw new ServiceException("联系单主文档数据格式不正确");
        }
        if (document == null)
        {
            throw new ServiceException("联系单主文档数据格式不正确");
        }
        String name = StringUtils.trimToEmpty(document.getString("name"));
        String fileName = StringUtils.trimToEmpty(document.getString("fileName"));
        if (StringUtils.isBlank(name) || name.length() > 255 || StringUtils.isBlank(fileName)
                || !fileName.startsWith("/profile/upload/") || fileName.contains("..") || fileName.contains("\\"))
        {
            throw new ServiceException("联系单主文档信息不合法");
        }
        String nameExtension = FilenameUtils.getExtension(name).toLowerCase(Locale.ROOT);
        String pathExtension = FilenameUtils.getExtension(fileName).toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTENSIONS.contains(nameExtension) || !Objects.equals(nameExtension, pathExtension))
        {
            throw new ServiceException("联系单主文档仅支持 Word、PDF 或图片");
        }
        long size = resolveMainDocumentSize(fileName);
        if (size > FileUploadUtils.DEFAULT_MAX_SIZE)
        {
            throw new ServiceException("联系单主文档大小不能超过10MB");
        }
        Map<String, Object> normalized = new LinkedHashMap<>();
        normalized.put("name", name);
        normalized.put("fileName", fileName);
        String previewFileName = FileUploadUtils.buildPdfPreviewFileName(fileName);
        if (StringUtils.isNotBlank(previewFileName))
        {
            normalized.put("previewFileName", previewFileName);
        }
        normalized.put("size", size);
        return JSON.toJSONString(normalized);
    }

    /**
     * 根据服务器文件引用读取真实大小。
     * 输入：通用上传接口返回的资源路径。
     * 输出：服务器文件真实字节数。
     * 约束：文件必须位于系统 upload 根目录内、真实存在且为常规文件。
     */
    private long resolveMainDocumentSize(String fileName)
    {
        String relativePath = StringUtils.defaultString(FileUtils.stripPrefix(fileName)).replace('\\', '/');
        while (relativePath.startsWith("/"))
        {
            relativePath = relativePath.substring(1);
        }
        Path profileRoot = Paths.get(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
        Path uploadRoot = Paths.get(LiangYuConfig.getUploadPath()).toAbsolutePath().normalize();
        Path filePath = profileRoot.resolve(relativePath.replace("/", File.separator)).normalize();
        if (!filePath.startsWith(uploadRoot) || !Files.isRegularFile(filePath))
        {
            throw new ServiceException("联系单主文档服务器文件不存在或路径非法");
        }
        try
        {
            return Files.size(filePath);
        }
        catch (Exception e)
        {
            throw new ServiceException("联系单主文档服务器文件无法读取");
        }
    }

    /** 根据待处理状态、上传人和处理权限计算页面编辑能力。 */
    private void fillCanEdit(SfDqtUploadRecord record, Long currentUserId, boolean handler)
    {
        record.setCanEdit(Objects.equals(record.getProcessStatus(), SfDqtUploadProcessStatus.PENDING.getCode())
                && (handler || Objects.equals(record.getUploaderUserId(), currentUserId)));
    }
}

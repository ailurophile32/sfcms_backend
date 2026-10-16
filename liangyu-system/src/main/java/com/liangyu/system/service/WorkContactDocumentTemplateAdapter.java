package com.liangyu.system.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import javax.imageio.ImageIO;
import org.apache.poi.xwpf.usermodel.Document;
import org.springframework.stereotype.Component;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.enums.WorkflowTaskRecordType;
import com.liangyu.system.enums.WorkflowTaskStatus;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.BusinessDocument;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.FieldDefinition;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.FieldType;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.FieldValue;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.ImageGalleryDefinition;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.ImageValue;
import com.liangyu.system.service.DocumentTemplateBusinessAdapter.IndexedFieldDefinition;

/**
 * 工作联系单 Word 模板导出适配器。
 *
 * <p>职责：从现有详情服务重新加载用户可见的已保存记录，并将页面业务字段、流程办理事实和图片附件映射到固定字段词典。</p>
 */
@Component
public class WorkContactDocumentTemplateAdapter implements DocumentTemplateBusinessAdapter
{
    public static final String BUSINESS_CODE = "WORK_CONTACT";
    private static final String PERMISSION = "workContact:internalContact:export";
    private static final String SUPERVISOR_PARTY_DICT = "supervisor_party";
    private final ISfWorkContactService workContactService;
    private final SfSupervisionAgreementMapper supervisionAgreementMapper;
    private final ISfDictDataService dictDataService;
    private final SysUserMapper userMapper;
    private final SysWorkflowConfigMapper workflowConfigMapper;
    private final ISysWorkflowInstanceService workflowInstanceService;
    private final SysUserSignatureService userSignatureService;

    /** 注入现有详情、台账、字典、用户和流程服务，复用当前数据权限与业务快照。 */
    public WorkContactDocumentTemplateAdapter(ISfWorkContactService workContactService,
            SfSupervisionAgreementMapper supervisionAgreementMapper, ISfDictDataService dictDataService,
            SysUserMapper userMapper, SysWorkflowConfigMapper workflowConfigMapper,
            ISysWorkflowInstanceService workflowInstanceService, SysUserSignatureService userSignatureService)
    {
        this.workContactService = workContactService;
        this.supervisionAgreementMapper = supervisionAgreementMapper;
        this.dictDataService = dictDataService;
        this.userMapper = userMapper;
        this.workflowConfigMapper = workflowConfigMapper;
        this.workflowInstanceService = workflowInstanceService;
        this.userSignatureService = userSignatureService;
    }

    /** {@inheritDoc} */
    @Override
    public String businessCode()
    {
        return BUSINESS_CODE;
    }

    /** {@inheritDoc} */
    @Override
    public String directoryName()
    {
        return "work-contact";
    }

    /** {@inheritDoc} */
    @Override
    public String permission()
    {
        return PERMISSION;
    }

    /** {@inheritDoc} */
    @Override
    public String businessName()
    {
        return "工作联系单";
    }

    /** 返回与当前编辑详情可见中文字段一致的严格词典。 */
    @Override
    public List<FieldDefinition> fields()
    {
        return List.of(
                text("contactNo", "联系单编号", "工作联系单编号", "联系单号", "单据编号", "通知单编号"),
                text("contactScope", "联系单范围"),
                text("jobNo", "项目工号", "工号", "项目编号"),
                text("projectName", "项目名称", "工程名称"),
                text("subject", "主题", "标题", "通知主题"),
                text("equipmentName", "设备名称", "设备名称及代号", "产品"),
                text("supervisionUnit", "监造单位", "项目单位"),
                text("componentName", "部件", "部件名称", "部件名称及代号"),
                text("drawingNo", "图号", "部件图号", "部件图号/编号"),
                text("quantity", "数量"),
                text("problemCategory", "问题分类"),
                text("involvesFactoryNcr", "质量问题是否涉及厂内 NCR", "是否涉及厂内 NCR", "是否涉及厂内NCR"),
                text("factoryNcrNo", "厂内 NCR 编号", "厂内NCR编号"),
                text("involvedDepartments", "涉及事业部", "单位或主管部门盖章"),
                textBlock("supervisionOpinion", "监造意见", "问题情况要点", "致上海电气电站设备有限公司上海发电机厂"),
                images("feedbackAttachments", "反馈单附件", "反馈附件"),
                textArea("projectManagerOpinion", "项目经理意见"),
                text("projectManagerAssignee", "项目经理办理人", "项目经理"),
                text("projectManagerTime", "项目经理办理日期", "项目经理办理时间"),
                textArea("businessOpinion", "处理意见", "业务部门处理意见"),
                textBlock("businessOpinion", "设备专工意见"),
                text("businessAssignee", "业务办理人", "业务部门办理人"),
                text("businessTime", "业务办理日期", "业务办理时间", "业务部门办理时间"),
                images("businessReplyAttachments", "回复附件", "业务回复附件"),
                textArea("auditOpinion", "审核意见", "主送单位签收意见"),
                text("auditAssignee", "审核人"),
                text("auditTime", "审核日期", "审核时间"),
                text("workflowStatus", "流程状态"),
                text("currentNode", "当前节点"),
                text("currentAssignee", "当前办理人"),
                text("createBy", "创建人", "监造工程师", "监理工程师"),
                text("createTime", "创建时间"),
                text("updateBy", "更新人"),
                text("updateTime", "更新时间"),
                staticField("fixedManufacturer", "制造企业"),
                signatureDate("projectManagerSignatureDate", "监理人员（签字）", 1),
                signatureDate("finalSupervisorSignatureDate", "监理人员（签字）", 2),
                signatureDate("businessSignatureDate", "专工签字", 0),
                text("manufacturerReceiverSignature", "制造厂接收人签字"),
                text("manufacturerReceiveDate", "日期"),
                textBlock("causeAnalysis", "原因分析及处理措施"),
                textBlock("problemResult", "问题处理结果"),
                staticField("fixedCopy", "抄送", "抄送1"),
                staticField("fixedNote", "注"));
    }

    /** 工作联系单的流程抄送节点从模板“抄送2”开始连续编号。 */
    @Override
    public List<IndexedFieldDefinition> indexedFields()
    {
        return List.of(new IndexedFieldDefinition("ccCompany", "抄送", 2, FieldType.TEXT));
    }

    /** 监理通知单按模板中的两列附图样式扩展节点1反馈图片。 */
    @Override
    public List<ImageGalleryDefinition> imageGalleries()
    {
        return List.of(new ImageGalleryDefinition("feedbackAttachments", "附图", 1, 2));
    }

    /** 按当前用户的数据边界读取详情，不接受前端表单字段。 */
    @Override
    public BusinessDocument load(String recordId, String username, Long userId)
    {
        Long contactId;
        try
        {
            contactId = Long.valueOf(StringUtils.defaultString(recordId).trim());
        }
        catch (NumberFormatException e)
        {
            throw new ServiceException("工作联系单记录 ID 无效");
        }
        SfWorkContact contact = workContactService.selectWorkContactById(contactId, username, userId);
        List<String> warnings = new ArrayList<>();
        SfSupervisionAgreement agreement = supervisionAgreement(contact.getJobNo(), warnings);
        Map<String, FieldValue> values = new LinkedHashMap<>();
        values.put("contactNo", value(contact.getContactNo()));
        values.put("contactScope", value(contactScopeName(contact.getContactScope())));
        values.put("jobNo", value(contact.getJobNo()));
        values.put("projectName", value(agreement == null
                ? contact.getProjectName() : agreement.getProjectName()));
        values.put("subject", value(contact.getSubject()));
        values.put("equipmentName", value(agreement == null ? "" : agreement.getProductType()));
        values.put("supervisionUnit", value(supervisionUnitName(agreement, warnings)));
        values.put("componentName", value(""));
        values.put("drawingNo", value(""));
        values.put("quantity", value(""));
        values.put("problemCategory", value(problemCategoryName(contact.getProblemCategory())));
        values.put("involvesFactoryNcr", value(yesNoName(contact.getInvolvesFactoryNcr())));
        values.put("factoryNcrNo", value(contact.getFactoryNcrNo()));
        values.put("involvedDepartments", value(departmentNames(contact.getInvolvedDeptJson())));
        values.put("supervisionOpinion", value(contact.getSupervisionOpinion()));
        values.put("feedbackAttachments", FieldValue.images(
                imageAttachments(contact.getFeedbackAttachmentJson(), "反馈单附件", warnings)));
        SysWorkflowTask projectManagerTask = putWorkflowValues(values, contact.getWorkflowTaskHistory(), 1,
                "projectManagerOpinion", "projectManagerAssignee", "projectManagerTime");
        values.put("projectManagerSignatureDate",
                signatureDateValue(projectManagerTask, "项目经理协调", warnings));
        SysWorkflowTask businessTask = putWorkflowValues(values, contact.getWorkflowTaskHistory(), 2,
                "businessOpinion", "businessAssignee", "businessTime");
        values.put("businessSignatureDate", signatureDateValue(businessTask, "业务部门处理", warnings));
        values.put("businessReplyAttachments", FieldValue.images(
                imageAttachments(contact.getBusinessReplyAttachmentJson(), "回复附件", warnings)));
        putWorkflowValues(values, contact.getWorkflowTaskHistory(), 3,
                "auditOpinion", "auditAssignee", "auditTime");
        values.put("workflowStatus", value(contact.getWorkflowStatus()));
        values.put("currentNode", value(contact.getCurrentNode()));
        values.put("currentAssignee", value(contact.getCurrentAssigneeName()));
        values.put("createBy", value(creatorName(contact.getCreateBy())));
        values.put("createTime", value(formatDate(contact.getCreateTime())));
        values.put("updateBy", value(contact.getUpdateBy()));
        values.put("updateTime", value(formatDate(contact.getUpdateTime())));
        values.put("finalSupervisorSignatureDate", new FieldValue("", List.of()));
        values.put("manufacturerReceiverSignature", value(""));
        values.put("manufacturerReceiveDate", value(""));
        values.put("causeAnalysis", value(""));
        values.put("problemResult", value(""));
        putCopyCompanyValues(values, contactId, warnings);
        return new BusinessDocument(contact.getContactNo(), values, warnings);
    }

    /** 按工号精确读取唯一有效协议；历史重复数据阻断，未命中时由调用方使用联系单快照兜底。 */
    private SfSupervisionAgreement supervisionAgreement(String jobNo, List<String> warnings)
    {
        String normalizedJobNo = StringUtils.defaultString(jobNo).trim();
        if (normalizedJobNo.isEmpty())
        {
            warnings.add("项目工号为空，未关联到有效监造协议台账；工程名称使用联系单快照，其余协议字段留空");
            return null;
        }
        List<SfSupervisionAgreement> matches = supervisionAgreementMapper
                .selectSupervisionAgreementsByJobNo(normalizedJobNo);
        if (matches != null && matches.size() > 1)
        {
            throw new ServiceException("项目工号「" + normalizedJobNo + "」匹配到多条有效监造协议台账，请先清理重复数据");
        }
        if (matches == null || matches.isEmpty())
        {
            warnings.add("项目工号「" + normalizedJobNo
                    + "」未匹配到有效监造协议台账；工程名称使用联系单快照，其余协议字段留空");
            return null;
        }
        return matches.get(0);
    }

    /** 监理方只输出启用字典的展示标签；兼容历史已保存标签，无匹配时留空并提示维护数据。 */
    private String supervisionUnitName(SfSupervisionAgreement agreement, List<String> warnings)
    {
        String storedValue = agreement == null ? ""
                : StringUtils.defaultString(agreement.getSupervisorParty()).trim();
        if (storedValue.isEmpty())
        {
            return "";
        }
        List<SfDictData> options = dictDataService.selectDictDataByDictType(SUPERVISOR_PARTY_DICT);
        for (SfDictData option : options == null ? List.<SfDictData>of() : options)
        {
            String label = StringUtils.defaultString(option.getDictLabel()).trim();
            String value = StringUtils.defaultString(option.getDictValue()).trim();
            if (storedValue.equals(value) || storedValue.equals(label))
            {
                if (!label.isEmpty())
                {
                    return label;
                }
                break;
            }
        }
        warnings.add("监造协议台账的监理方「" + storedValue
                + "」未匹配到有效字典标签，项目单位/监造单位留空");
        return "";
    }

    /** 创建人展示昵称，历史账号缺少用户记录或昵称时回退到保存的账号。 */
    private String creatorName(String account)
    {
        String normalizedAccount = StringUtils.defaultString(account).trim();
        if (normalizedAccount.isEmpty())
        {
            return "";
        }
        SysUser user = userMapper.selectUserByUserName(normalizedAccount);
        if (user == null)
        {
            return normalizedAccount;
        }
        return StringUtils.defaultIfBlank(user.getNickName(),
                StringUtils.defaultIfBlank(user.getUserName(), normalizedAccount));
    }

    /** 按流程顺序把每个启用抄送的节点映射为抄送2、抄送3……，值只输出外部公司。 */
    private void putCopyCompanyValues(Map<String, FieldValue> values, Long contactId, List<String> warnings)
    {
        JSONArray nodes = workflowNodes(contactId, warnings);
        int copyIndex = 2;
        for (int nodeIndex = 0; nodeIndex < nodes.size(); nodeIndex++)
        {
            JSONObject node = nodes.getJSONObject(nodeIndex);
            if (node == null || !enabled(node.get("ccEnabled")))
            {
                continue;
            }
            String nodeName = StringUtils.defaultIfBlank(node.getString("name"), "第" + (nodeIndex + 1) + "个流程节点");
            LinkedHashSet<String> companies = new LinkedHashSet<>();
            for (Long targetUserId : copyTargetUserIds(node))
            {
                SysUser target = userMapper.selectUserById(targetUserId);
                if (target == null)
                {
                    warnings.add("抄送节点「" + nodeName + "」的目标人（用户ID " + targetUserId
                            + "）不存在，外部公司未导出");
                    continue;
                }
                String company = StringUtils.defaultString(target.getExternalCompany()).trim();
                if (company.isEmpty())
                {
                    String targetName = StringUtils.defaultIfBlank(target.getNickName(), target.getUserName());
                    warnings.add("抄送节点「" + nodeName + "」的目标人「" + targetName
                            + "」未维护外部公司，未输出公司名称");
                    continue;
                }
                companies.add(company);
            }
            values.put("ccCompany" + copyIndex++, value(String.join("\n", companies)));
        }
    }

    /** 已启动单据读取实例冻结快照；无实例的草稿只读当前启用配置。 */
    private JSONArray workflowNodes(Long contactId, List<String> warnings)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                BusinessFormKey.WORK_CONTACT.code(), contactId);
        String configJson;
        if (instance != null)
        {
            configJson = instance.getConfigSnapshot();
        }
        else
        {
            SysWorkflowConfig config = workflowConfigMapper.selectEnabledWorkflowConfigByFormKey(
                    BusinessFormKey.WORK_CONTACT.code(), null);
            configJson = config == null ? "" : config.getConfigJson();
        }
        if (StringUtils.isBlank(configJson))
        {
            warnings.add(instance == null ? "当前未配置启用的工作联系单流程，未导出动态抄送信息"
                    : "工作联系单流程实例缺少冻结配置，未导出动态抄送信息");
            return new JSONArray();
        }
        try
        {
            JSONObject config = JSON.parseObject(configJson);
            JSONArray nodes = config == null ? null : config.getJSONArray("nodes");
            return nodes == null ? new JSONArray() : nodes;
        }
        catch (Exception e)
        {
            warnings.add("工作联系单流程配置格式异常，未导出动态抄送信息");
            return new JSONArray();
        }
    }

    /** 冻结实例优先读 ccAssignees，草稿配置兼容读取 ccTargetIds。 */
    private List<Long> copyTargetUserIds(JSONObject node)
    {
        JSONArray source = node.getJSONArray("ccAssignees");
        if (source == null || source.isEmpty())
        {
            source = node.getJSONArray("ccTargetIds");
        }
        LinkedHashSet<Long> result = new LinkedHashSet<>();
        for (Object item : source == null ? List.of() : source)
        {
            Long userId = copyTargetUserId(item);
            if (userId != null)
            {
                result.add(userId);
            }
        }
        return List.copyOf(result);
    }

    private Long copyTargetUserId(Object item)
    {
        if (item instanceof Number number)
        {
            return number.longValue();
        }
        if (item instanceof JSONObject object)
        {
            return object.getLong("userId");
        }
        String text = StringUtils.defaultString(item == null ? null : item.toString()).trim();
        try
        {
            return text.isEmpty() ? null : Long.valueOf(text);
        }
        catch (NumberFormatException ignored)
        {
            return null;
        }
    }

    private boolean enabled(Object value)
    {
        if (value instanceof Boolean bool)
        {
            return bool;
        }
        if (value instanceof Number number)
        {
            return number.intValue() != 0;
        }
        String text = StringUtils.defaultString(value == null ? null : value.toString()).trim();
        return "1".equals(text) || "true".equalsIgnoreCase(text)
                || "yes".equalsIgnoreCase(text) || "on".equalsIgnoreCase(text);
    }

    private SysWorkflowTask putWorkflowValues(Map<String, FieldValue> values, List<SysWorkflowTask> history,
            int nodeIndex,
            String opinionKey, String assigneeKey, String timeKey)
    {
        SysWorkflowTask task = latestFinishedTask(history, nodeIndex);
        values.put(opinionKey, value(task == null ? "" : task.getOpinion()));
        values.put(assigneeKey, value(task == null ? "" : task.getAssigneeUserName()));
        values.put(timeKey, value(task == null ? "" : formatDate(task.getOperateTime())));
        return task;
    }

    /** 电子签名和中文日期始终取自同一条最新已完成正常任务。 */
    private FieldValue signatureDateValue(SysWorkflowTask task, String nodeName, List<String> warnings)
    {
        String date = task == null ? "" : formatDocumentDate(task.getOperateTime());
        if (task == null)
        {
            return new FieldValue(date, List.of());
        }
        String assigneeName = StringUtils.defaultIfBlank(task.getAssigneeUserName(), nodeName + "办理人");
        if (task.getAssigneeUserId() == null)
        {
            warnings.add(nodeName + "办理人「" + assigneeName + "」未关联系统用户，电子签名留空");
            return new FieldValue(date, List.of());
        }
        SysUser user = userMapper.selectUserById(task.getAssigneeUserId());
        if (user == null)
        {
            warnings.add(nodeName + "办理人「" + assigneeName + "」的用户记录不存在，电子签名留空");
            return new FieldValue(date, List.of());
        }
        String fileName = StringUtils.defaultString(user.getSignatureFileName()).trim();
        if (fileName.isEmpty())
        {
            warnings.add(nodeName + "办理人「" + assigneeName + "」未维护电子签名，签名留空");
            return new FieldValue(date, List.of());
        }
        Path signature = userSignatureService.resolveStoredSignature(fileName);
        if (signature == null)
        {
            warnings.add(nodeName + "办理人「" + assigneeName + "」的电子签名文件缺失，签名留空");
            return new FieldValue(date, List.of());
        }
        try
        {
            byte[] bytes = Files.readAllBytes(signature);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null)
            {
                warnings.add(nodeName + "办理人「" + assigneeName + "」的电子签名文件无效，签名留空");
                return new FieldValue(date, List.of());
            }
            ImageValue value = new ImageValue(fileName, bytes, Document.PICTURE_TYPE_PNG,
                    image.getWidth(), image.getHeight());
            return new FieldValue(date, List.of(value));
        }
        catch (IOException e)
        {
            warnings.add(nodeName + "办理人「" + assigneeName + "」的电子签名文件无法读取，签名留空");
            return new FieldValue(date, List.of());
        }
    }

    private SysWorkflowTask latestFinishedTask(List<SysWorkflowTask> history, int nodeIndex)
    {
        return (history == null ? List.<SysWorkflowTask>of() : history).stream()
                .filter(task -> Objects.equals(task.getNodeIndex(), nodeIndex))
                .filter(task -> Objects.equals(task.getRecordType(), WorkflowTaskRecordType.TASK.getCode()))
                .filter(task -> Objects.equals(task.getTaskStatus(), WorkflowTaskStatus.DONE.getCode()))
                .filter(task -> task.getOperateTime() != null)
                .max(Comparator.comparing(SysWorkflowTask::getOperateTime))
                .orElse(null);
    }

    private List<ImageValue> imageAttachments(String json, String label, List<String> warnings)
    {
        if (StringUtils.isBlank(json))
        {
            return List.of();
        }
        JSONArray attachments;
        try
        {
            attachments = JSON.parseArray(json);
        }
        catch (Exception e)
        {
            throw new ServiceException(label + "历史数据格式不正确");
        }
        List<ImageValue> images = new ArrayList<>();
        for (Object item : attachments == null ? List.of() : attachments)
        {
            JSONObject attachment = JSON.parseObject(JSON.toJSONString(item));
            String fileName = attachment == null ? "" : attachment.getString("fileName");
            String originalName = attachment == null ? "" : attachment.getString("name");
            originalName = StringUtils.defaultIfBlank(originalName, attachmentBaseName(fileName));
            if (hasExplicitNonImageExtension(originalName))
            {
                warnings.add("非图片附件已忽略：" + originalName);
                continue;
            }
            Path path = resolveAttachmentFile(fileName, label);
            byte[] bytes;
            BufferedImage image;
            try
            {
                bytes = Files.readAllBytes(path);
                image = ImageIO.read(new ByteArrayInputStream(bytes));
            }
            catch (IOException e)
            {
                throw new ServiceException(label + "文件无法读取: " + originalName);
            }
            if (image == null)
            {
                warnings.add("非图片附件已忽略：" + originalName);
                continue;
            }
            int pictureType = pictureType(bytes);
            if (pictureType < 0)
            {
                warnings.add("不支持的图片附件已忽略：" + originalName);
                continue;
            }
            images.add(new ImageValue(originalName, bytes, pictureType, image.getWidth(), image.getHeight()));
        }
        return images;
    }

    /** 复用工作联系单附件规则：只允许 profile/upload 下的真实普通文件。 */
    private Path resolveAttachmentFile(String fileName, String label)
    {
        String relativePath = StringUtils.defaultString(FileUtils.stripPrefix(fileName)).replace('\\', '/');
        while (relativePath.startsWith("/")) relativePath = relativePath.substring(1);
        Path profileRoot = Path.of(LiangYuConfig.getProfile()).toAbsolutePath().normalize();
        Path uploadRoot = Path.of(LiangYuConfig.getUploadPath()).toAbsolutePath().normalize();
        Path filePath = profileRoot.resolve(relativePath.replace("/", File.separator)).normalize();
        if (!filePath.startsWith(uploadRoot))
        {
            throw new ServiceException(label + "服务器文件不存在或路径非法");
        }
        try
        {
            Path realUploadRoot = uploadRoot.toRealPath();
            Path realFilePath = filePath.toRealPath();
            if (!realFilePath.startsWith(realUploadRoot)
                    || !Files.isRegularFile(realFilePath, LinkOption.NOFOLLOW_LINKS))
            {
                throw new ServiceException(label + "服务器文件不存在或路径非法");
            }
            return realFilePath;
        }
        catch (IOException e)
        {
            throw new ServiceException(label + "服务器文件不存在或路径非法");
        }
    }

    private int pictureType(byte[] bytes)
    {
        if (bytes.length >= 8 && bytes[0] == (byte) 0x89 && bytes[1] == 0x50
                && bytes[2] == 0x4E && bytes[3] == 0x47) return Document.PICTURE_TYPE_PNG;
        if (bytes.length >= 3 && bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xD8
                && bytes[2] == (byte) 0xFF) return Document.PICTURE_TYPE_JPEG;
        if (bytes.length >= 6 && bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F')
            return Document.PICTURE_TYPE_GIF;
        if (bytes.length >= 2 && bytes[0] == 'B' && bytes[1] == 'M') return Document.PICTURE_TYPE_BMP;
        if (bytes.length >= 4 && ((bytes[0] == 'I' && bytes[1] == 'I') || (bytes[0] == 'M' && bytes[1] == 'M')))
            return Document.PICTURE_TYPE_TIFF;
        return -1;
    }

    private boolean hasExplicitNonImageExtension(String name)
    {
        String lower = StringUtils.defaultString(name).toLowerCase(java.util.Locale.ROOT);
        int separator = lower.lastIndexOf('.');
        if (separator < 0) return false;
        String extension = lower.substring(separator + 1);
        return !List.of("png", "jpg", "jpeg", "gif", "bmp", "tif", "tiff").contains(extension);
    }

    private String attachmentBaseName(String fileName)
    {
        String normalized = StringUtils.defaultString(fileName).replace('\\', '/');
        int separator = normalized.lastIndexOf('/');
        return separator >= 0 ? normalized.substring(separator + 1) : normalized;
    }

    private String departmentNames(String json)
    {
        if (StringUtils.isBlank(json)) return "";
        try
        {
            JSONArray departments = JSON.parseArray(json);
            if (departments == null) return "";
            List<String> names = new ArrayList<>();
            for (Object item : departments)
            {
                JSONObject department = JSON.parseObject(JSON.toJSONString(item));
                String name = department == null ? "" : StringUtils.defaultIfBlank(
                        department.getString("deptName"), department.getString("name"));
                if (StringUtils.isNotBlank(name)) names.add(name.trim());
            }
            return String.join("、", names);
        }
        catch (Exception e)
        {
            throw new ServiceException("涉及事业部历史数据格式不正确");
        }
    }

    private String contactScopeName(Integer scope)
    {
        if (scope == null) return "";
        return scope == 1 ? "厂内" : scope == 0 ? "供方" : "";
    }

    private String problemCategoryName(Integer category)
    {
        if (category == null) return "";
        return switch (category)
        {
            case 0 -> "质量";
            case 1 -> "技术";
            case 2 -> "管理";
            case 3 -> "其他";
            default -> "";
        };
    }

    private String yesNoName(Integer code)
    {
        Integer parsed = BusinessYesNo.parseCode(code);
        if (parsed == null) return "";
        return parsed == 1 ? BusinessYesNo.YES.getLabel() : BusinessYesNo.NO.getLabel();
    }

    private String formatDate(Date date)
    {
        return date == null ? "" : DateUtils.parseDateToStr(DateUtils.YYYY_MM_DD_HH_MM_SS, date);
    }

    private String formatDocumentDate(Date date)
    {
        return date == null ? "" : DateUtils.parseDateToStr("yyyy年MM月dd日", date);
    }

    private FieldValue value(String value)
    {
        return FieldValue.text(StringUtils.defaultString(value));
    }

    private FieldDefinition text(String key, String label, String... aliases)
    {
        return new FieldDefinition(key, label, List.of(aliases), FieldType.TEXT);
    }

    private FieldDefinition textBlock(String key, String label, String... aliases)
    {
        return new FieldDefinition(key, label, List.of(aliases), FieldType.TEXT_BLOCK);
    }

    private FieldDefinition textArea(String key, String label, String... aliases)
    {
        return new FieldDefinition(key, label, List.of(aliases), FieldType.TEXT_AREA);
    }

    private FieldDefinition images(String key, String label, String... aliases)
    {
        return new FieldDefinition(key, label, List.of(aliases), FieldType.IMAGES);
    }

    private FieldDefinition signatureDate(String key, String label, int occurrence)
    {
        return new FieldDefinition(key, label, List.of(), FieldType.SIGNATURE_DATE, occurrence);
    }

    private FieldDefinition staticField(String key, String label, String... aliases)
    {
        return new FieldDefinition(key, label, List.of(aliases), FieldType.STATIC);
    }
}

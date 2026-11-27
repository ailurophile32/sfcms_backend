package com.liangyu.system.service.impl;

import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.utils.WorkflowNodeActions;
import com.liangyu.system.utils.WitnessNoticeBatchContext;
import com.liangyu.system.utils.WitnessNoticeBatchRules;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.SysWorkflowConfig;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.utils.WorkflowHistoryRoundSupport;
import com.liangyu.system.utils.WorkflowBusinessFormAudit;
import com.liangyu.system.utils.WitnessNoticeSupplementSupport;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.SfWitnessNoticeCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfWitnessNoticeCandidatePlan;
import com.liangyu.system.domain.vo.SfWitnessNoticeExportVo;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.NuclearTemplateType;
import com.liangyu.system.enums.SfInternalWitnessPlanSourceType;
import com.liangyu.system.enums.BusinessYesNo;
import com.liangyu.system.enums.SfInternalWitnessResult;
import com.liangyu.system.enums.SfInternalWitnessPlanStatus;
import com.liangyu.system.enums.SfSupplierWitnessPlanStatus;
import com.liangyu.system.enums.SfWitnessNoticeStage;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.enums.SfWitnessNoticeParticipation;
import com.liangyu.system.enums.SfWitnessNoticePlanSourceType;
import com.liangyu.system.enums.SfWitnessNoticeYesNo;
import com.liangyu.system.enums.SfWitnessProductClass;
import com.liangyu.system.enums.WorkflowAction;
import com.liangyu.system.enums.WorkflowConfigStatus;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.enums.WorkflowNodeType;
import com.liangyu.system.enums.WorkflowOperatorStrategy;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.utils.SupplierBusinessScope;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfWitnessNoticeService;
import com.liangyu.system.service.ISfSupplierWitnessPlanService;
import com.liangyu.system.service.ISysFormCodeService;
import com.liangyu.system.service.ISysWorkflowConfigService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.ArrayList;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.DateTimeException;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SfWitnessNoticeServiceImpl implements ISfWitnessNoticeService
{
    /**
     * 文档生成独立于保存和提交；只读取来源与当前节点事实，禁止借生成动作发布配置或推进来源任务。
     */
    @Override
    @Transactional(readOnly = true)
    public SfWitnessNotice prepareDocumentNotice(SfWitnessNotice incoming, String username, Long userId,
            boolean hasDraftMenuPermission)
    {
        if (incoming == null) throw new ServiceException("通知单生成内容不能为空");
        if (userId == null) throw new ServiceException("请登录后生成通知单");
        SfWitnessNotice notice;
        boolean editable = false;
        JSONArray sections = new JSONArray();
        if (incoming.getNoticeId() != null)
        {
            // 独立副本避免修改 MyBatis 会话内缓存的业务对象；客户端身份和流程字段不参与合并。
            notice = JSON.parseObject(JSON.toJSONString(requireExisting(incoming.getNoticeId())), SfWitnessNotice.class);
            if (!isTerminal(notice) && notice.getWorkflowInstanceId() != null)
            {
                SysWorkflowInstance instance = requireWorkflowInstance(notice);
                JSONArray nodes = readNodes(instance.getConfigSnapshot());
                int index = currentNodeIndex(instance);
                if (index >= 0 && index < nodes.size())
                {
                    sections = nodes.getJSONObject(index).getJSONArray("sectionKeys");
                    editable = workflowInstanceService.isCurrentAssignee(instance.getFormKey(), instance.getInstanceId(), userId);
                }
            }
            else if (!isTerminal(notice))
            {
                // 未启动草稿与暂存接口使用相同编辑权限；首节点提交资格不限制合法的屏幕草稿取值。
                editable = hasDraftMenuPermission;
                sections.add("notice_entry");
            }
        }
        else
        {
            requireInternalSourceEntry();
            if (incoming.getInternalPlanId() == null || incoming.getSupplierPlanId() != null)
                throw new ServiceException("请先选择有效来源见证计划");
            SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanById(incoming.getInternalPlanId());
            if (source == null) throw new ServiceException("厂内见证计划不存在");
            SysWorkflowInstance sourceInstance = workflowInstanceService.selectWorkflowInstanceByBusiness(INTERNAL_FORM_KEY, source.getPlanId());
            if (sourceInstance != null && Objects.equals(sourceInstance.getInstanceStatus(), WorkflowInstanceStatus.RUNNING.getCode()))
                requireInternalWorkflowTask(source, userId);
            else
            {
                // 整批再开、历史来源和删除草稿后的准备页可能没有待办，仍可按原草稿权限只读生成。
                requireReopenPlanStatus(source);
                if (!hasDraftMenuPermission) throw new ServiceException("当前用户无来源通知草稿填写权限");
                if (witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(source.getPlanId()) != null)
                    throw new ServiceException("已有进行中的见证通知单，请打开已有通知单生成");
            }
            notice = inheritSource(source);
            notice.setInternalPlanId(source.getPlanId());
            notice.setCreateBy(username);
            editable = true;
            sections.add("notice_entry");
        }
        if (editable && containsText(sections, "notice_entry"))
        {
            notice.setCategoryType(SupplierBusinessScope.scope());
            // 文档预览与保存使用相同分类；供方已有通知保留原值，新重发草稿已固定核电。
            if (!Integer.valueOf(1).equals(notice.getCategoryType())) notice.setProductType(incoming.getProductType());
            notice.setJobNo(incoming.getJobNo());
            notice.setComponentName(incoming.getComponentName());
            if (SupplierBusinessScope.supplier()) notice.setSupplierName(incoming.getSupplierName());
            notice.setWitnessPoint(incoming.getWitnessPoint());
            notice.setPlanProcess(incoming.getPlanProcess());
            notice.setWitnessDate(incoming.getWitnessDate());
            JSONObject form = parseJsonObject(notice.getFormJson(), "见证通知表单");
            JSONObject patch = parseJsonObject(incoming.getFormJson(), "见证通知表单");
            for (String key : List.of("witnessLocation", "witnessEndDate", "onsiteContacts", "contactPhone", "mqcpNo"))
                if (patch.containsKey(key)) form.put(key, patch.get(key));
            notice.setFormJson(form.toJSONString());
        }
        notice.setBatchItems(null);
        syncClassificationFlags(notice);
        clearSupplierPlanProcess(notice);
        return notice;
    }

    /** 仅覆盖当前事务已锁定的完整批次，保存中间值供原白名单和版本校验复用。 */
    private final ThreadLocal<Map<Long, SfWitnessNotice>> batchWriteNotices = new ThreadLocal<>();

    @Autowired
    private SfNuclearQualityPlanMapper nuclearQualityPlanMapper;

    /** 只在一次整批准备/创建内复用原关联版本，退出（包括异常）即清理。 */
    private final ThreadLocal<Map<Long, SfNuclearQualityPlan>> mqcpSources = new ThreadLocal<>();

    private <T> T withMqcpSources(java.util.function.Supplier<T> work)
    {
        if (mqcpSources.get() != null) return work.get();
        mqcpSources.set(new LinkedHashMap<>());
        try { return work.get(); }
        finally { mqcpSources.remove(); }
    }

    /** 单张流程写入返回最终业务实体及同步后的流程事实，供集中写回和来源联动使用。 */
    private record NoticeWorkflowSubmission(SfWitnessNotice notice, SysWorkflowInstance instance, boolean firstSubmit) { }
    @Autowired
    private com.liangyu.system.service.SfWitnessMaterialService materialService;
    @Autowired
    private com.liangyu.system.service.IWorkflowDynamicPermissionService dynamicPermissionService;

    private boolean canEditSupplement(SfWitnessNotice notice, Long userId)
    {
        if (notice == null || userId == null || notice.getWorkflowInstanceId() == null || isTerminal(notice)
                || Boolean.TRUE.equals(notice.getHistoricalVersion())) return false;
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        return WitnessNoticeSupplementSupport.isActive(instance)
                && (canOperate(notice, userId) || (WitnessNoticeSupplementSupport.containsUser(instance, userId)
                    && (!WitnessNoticeSupplementSupport.isManual(instance) || WitnessNoticeSupplementSupport.isInvited(instance))));
    }

    private void requireSupplementPermission(SfWitnessNotice notice, Long userId)
    {
        if (!canEditSupplement(notice, userId))
            throw new ServiceException("仅当前客户出席节点办理人或有效邀请的项目经理可修改补充内容");
    }

    private void requireSupplementView(SfWitnessNotice notice, Long userId)
    {
        if (dynamicPermissionService != null && dynamicPermissionService.isWitnessSupplementOnlyViewer(userId)
                && (notice.getWorkflowInstanceId() == null
                    || !WitnessNoticeSupplementSupport.containsUser(requireWorkflowInstance(notice), userId)))
            throw new ServiceException("当前用户无此见证通知的查看权限");
    }

    @Override
    public JSONObject uploadProjectManagerSupplement(Long noticeId, Long userId, String username,
            org.springframework.web.multipart.MultipartFile file)
    {
        requireSupplementPermission(requireExisting(noticeId), userId);
        return materialService.upload(noticeId, userId, username, file, WitnessNoticeSupplementSupport.SECTION);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice saveProjectManagerSupplement(Long noticeId, JSONObject body, String username, Long userId)
    {
        return writeProjectManagerSupplement(noticeId, body, username, userId, "opinion");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice addProjectManagerSupplementAttachment(Long noticeId, JSONObject body, String username, Long userId)
    {
        return writeProjectManagerSupplement(noticeId, body, username, userId, "add");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice removeProjectManagerSupplementAttachment(Long noticeId, JSONObject body, String username, Long userId)
    {
        return writeProjectManagerSupplement(noticeId, body, username, userId, "remove");
    }

    /** 同批先锁来源、再锁完整单据及实例；全部权限和版本通过后才开始写入。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice operateProjectManagerInvitation(Long noticeId, JSONObject body, String action,
            String operName, Long userId)
    {
        if (!Set.of("invite", "withdraw", "submit").contains(action)) throw new ServiceException("无效的邀请操作");
        return writeProjectManagerSupplement(noticeId, body, operName, userId, action);
    }

    private SfWitnessNotice writeProjectManagerSupplement(Long noticeId, JSONObject body, String username, Long userId, String action)
    {
        if (body == null || body.getInteger("expectedVersion") == null) throw new ServiceException("请提交单据版本后重试");
        boolean invitationAction = Set.of("invite", "withdraw", "submit").contains(action);
        Set<String> allowed = invitationAction
                ? Set.of("expectedVersion", "batchItems", "opinion", "attachments", "projectManagerUserId", "nodeRound", "invitationVersion")
                : Set.of("expectedVersion", "batchItems", "opinion", "attachment", "uid", "nodeRound", "invitationVersion");
        if (!allowed.containsAll(body.keySet())) throw new ServiceException("补充接口只允许修改意见及附件");
        SfWitnessNotice anchor = requireExisting(noticeId);
        List<SfWitnessNotice> all;
        if (anchor.getBatchId() == null) all = List.of(requireLockedExisting(noticeId));
        else
        {
            batchSourcePlans(anchor.getInternalPlanId(), true);
            all = witnessNoticeMapper.selectBatchNoticesForUpdate(anchor.getBatchId());
        }
        Map<Long, Integer> versions = new LinkedHashMap<>();
        if (anchor.getBatchId() != null)
        {
            JSONArray requested = body.getJSONArray("batchItems");
            if (requested == null || requested.size() != all.size()) throw new ServiceException("必须提交完整批次及各单版本，请刷新后重试");
            for (int i = 0; i < requested.size(); i++)
            {
                JSONObject row = requested.getJSONObject(i);
                Long id = row == null ? null : row.getLong("noticeId");
                if (id == null || row.getInteger("version") == null || versions.put(id, row.getInteger("version")) != null)
                    throw new ServiceException("批次通知单ID或版本无效");
            }
            if (!versions.keySet().equals(all.stream().map(SfWitnessNotice::getNoticeId).collect(Collectors.toSet())))
                throw new ServiceException("不允许替换批次成员");
        }
        else versions.put(noticeId, body.getInteger("expectedVersion"));
        SfWitnessNotice lockedAnchor = all.stream().filter(item -> Objects.equals(noticeId, item.getNoticeId())).findFirst()
                .orElseThrow(() -> new ServiceException("通知单已不属于当前批次"));
        if (!Objects.equals(body.getInteger("expectedVersion"), lockedAnchor.getVersion()))
            throw new ServiceException("通知单已被更新，请刷新后重试；未保存的意见请先保留");
        for (SfWitnessNotice item : all)
            if (!Objects.equals(item.getVersion(), versions.get(item.getNoticeId())))
                throw new ServiceException("通知单【" + item.getNoticeNo() + "】已被更新，请刷新整批后重试");
        List<SfWitnessNotice> targets = all.stream().filter(item -> !isTerminal(item)).toList();
        if (targets.isEmpty() || isTerminal(lockedAnchor)) throw new ServiceException("当前通知单已结束，不能修改补充内容");
        requireBatchAligned(targets);
        withSupplementLocks(targets, userId, () -> {
            for (SfWitnessNotice item : targets)
            {
                if (invitationAction && !WitnessNoticeSupplementSupport.isManual(item.getFormJson()))
                    throw new ServiceException("历史通知仍沿用原项目经理处理规则");
                if ("invite".equals(action) || "withdraw".equals(action))
                {
                    if (!canOperate(item, userId)) throw new ServiceException("只有第二节点当前办理人可以邀请或撤回项目经理");
                }
                else requireSupplementPermission(item, userId);
                requireInvitationVersion(item, invitationRequest(body, item.getNoticeId()));
            }
            String opinion = null;
            JSONObject attachment = null;
            String uid = body.getString("uid");
            if ("opinion".equals(action))
            {
                if (!(body.get("opinion") instanceof String)) throw new ServiceException("意见必须为文本，清空请提交空字符串");
                opinion = body.getString("opinion");
                if (opinion.length() > 500) throw new ServiceException("项目经理意见不能超过500字");
            }
            else if ("add".equals(action))
            {
                JSONObject candidate = body.getJSONObject("attachment");
                if (candidate == null || !WitnessNoticeSupplementSupport.SECTION.equals(candidate.getString("sectionKey")))
                    throw new ServiceException("请选择有效的补充分区附件");
                attachment = materialService.resolve(noticeId, userId, new JSONArray(List.of(candidate)), new JSONArray()).getJSONObject(0);
            }
            else if (!invitationAction && trim(uid).isEmpty()) throw new ServiceException("附件标识不能为空");
            for (SfWitnessNotice item : targets)
            {
                JSONObject before = WorkflowBusinessFormAudit.capture(item);
                if (invitationAction)
                {
                    applyProjectManagerInvitation(item, lockedAnchor, body, action, username, userId);
                }
                else if ("opinion".equals(action))
                {
                    JSONObject data = parseJsonObject(item.getCustomerAttendJson(), "客户出席信息");
                    if (Objects.equals(StringUtils.defaultString(data.getString(WitnessNoticeSupplementSupport.OPINION)), opinion)) continue;
                    data.put(WitnessNoticeSupplementSupport.OPINION, opinion);
                    item.setCustomerAttendJson(data.toJSONString());
                }
                else
                {
                    JSONArray files = JSON.parseArray(defaultJsonArray(item.getAttachmentJson()));
                    if ("add".equals(action))
                    {
                        JSONObject trusted = attachment;
                        if (files.stream().filter(value -> value instanceof JSONObject file
                                && WitnessNoticeSupplementSupport.SECTION.equals(file.getString("sectionKey"))).count() >= 50)
                            throw new ServiceException("每张通知最多关联50项项目经理附件");
                        if (files.stream().anyMatch(value -> value instanceof JSONObject file
                                && WitnessNoticeSupplementSupport.SECTION.equals(file.getString("sectionKey"))
                                && (Objects.equals(file.getString("uid"), trusted.getString("uid"))
                                    || Objects.equals(file.getString("name"), trusted.getString("name")))))
                            throw new ServiceException("补充附件已存在，请勿重复上传同名文件");
                        files.add(JSON.parseObject(trusted.toJSONString()));
                    }
                    else if (!files.removeIf(value -> value instanceof JSONObject file
                            && WitnessNoticeSupplementSupport.SECTION.equals(file.getString("sectionKey"))
                            && Objects.equals(uid, file.getString("uid"))))
                        throw new ServiceException("补充附件不存在，请刷新后重试");
                    item.setAttachmentJson(files.toJSONString());
                }
                item.setVersion(item.getVersion() + 1);
                item.setUpdateBy(username);
                if (persistWitnessNotice(item) <= 0) throw new ServiceException("补充内容保存失败，请重试");
                recordFormChange(before, item, userId, username, "项目经理补充");
            }
            return null;
        });
        // 专用写上下文已刷新实例及任务后再装配响应，避免详情SQL重读旧邀请快照。
        return selectWitnessNoticeById(noticeId, userId);
    }

    private JSONObject invitationRequest(JSONObject body, Long noticeId)
    {
        JSONArray batch = body.getJSONArray("batchItems");
        if (batch == null) return body;
        for (int i = 0; i < batch.size(); i++)
            if (Objects.equals(noticeId, batch.getJSONObject(i).getLong("noticeId"))) return batch.getJSONObject(i);
        throw new ServiceException("批次成员缺少邀请版本");
    }

    private void requireInvitationVersion(SfWitnessNotice notice, JSONObject token)
    {
        if (!WitnessNoticeSupplementSupport.isManual(notice.getFormJson())) return;
        SysWorkflowInstance instance = requireWorkflowInstance(notice);
        JSONObject manager = WitnessNoticeSupplementSupport.invitation(instance);
        if (!WitnessNoticeSupplementSupport.isActive(instance)
                || !Objects.equals(token.getInteger("nodeRound"), instance.getCurrentNodeRound())
                || token.getInteger("invitationVersion") == null
                || token.getIntValue("invitationVersion") != manager.getIntValue("invitationVersion"))
            throw new ServiceException("项目经理邀请已变化，请刷新后重试");
    }

    private void applyProjectManagerInvitation(SfWitnessNotice item, SfWitnessNotice anchor, JSONObject body,
            String action, String username, Long userId)
    {
        SysWorkflowInstance instance = requireWorkflowInstance(item);
        JSONObject token = invitationRequest(body, item.getNoticeId());
        JSONObject form = parseJsonObject(item.getFormJson(), "见证通知表单");
        if ("invite".equals(action))
        {
            form.put("projectManagerUserId", body.get("projectManagerUserId"));
            normalizeProjectManager(item, form);
            if (form.getLong("projectManagerUserId") == null) throw new ServiceException("请选择项目经理后邀请");
        }
        if ("submit".equals(action))
        {
            if (!(body.get("opinion") instanceof String) || body.getString("opinion").length() > 500)
                throw new ServiceException("项目经理意见必须为不超过500字的文本");
            JSONArray requested = body.getJSONArray("attachments");
            if (requested == null || requested.size() > 50) throw new ServiceException("项目经理附件最多50项");
            Set<String> names = new HashSet<>();
            Set<String> ids = new HashSet<>();
            for (int i = 0; i < requested.size(); i++)
            {
                JSONObject file = requested.getJSONObject(i);
                if (file == null || !WitnessNoticeSupplementSupport.SECTION.equals(file.getString("sectionKey"))
                        || !ids.add(file.getString("uid")))
                    throw new ServiceException("请选择有效且不重复的项目经理附件");
            }
            JSONArray trusted = materialService.resolve(anchor.getNoticeId(), userId, requested,
                    JSON.parseArray(defaultJsonArray(anchor.getAttachmentJson())));
            for (int i = 0; i < trusted.size(); i++)
                if (!names.add(trusted.getJSONObject(i).getString("name")))
                    throw new ServiceException("补充附件已存在，请勿重复上传同名文件");
            if (body.getString("opinion").isBlank() && trusted.isEmpty())
                throw new ServiceException("请至少填写项目经理意见或上传一个附件");
            JSONObject attend = parseJsonObject(item.getCustomerAttendJson(), "客户出席信息");
            attend.put(WitnessNoticeSupplementSupport.OPINION, body.getString("opinion"));
            item.setCustomerAttendJson(attend.toJSONString());
            JSONArray files = JSON.parseArray(defaultJsonArray(item.getAttachmentJson()));
            files.removeIf(value -> value instanceof JSONObject file && WitnessNoticeSupplementSupport.SECTION.equals(file.getString("sectionKey")));
            files.addAll(JSON.parseArray(trusted.toJSONString()));
            item.setAttachmentJson(files.toJSONString());
        }
        workflowInstanceService.updateWitnessProjectManagerInvitation(instance.getInstanceId(), token.getInteger("nodeRound"),
                token.getInteger("invitationVersion"), action, form.getLong("projectManagerUserId"),
                form.getString("projectManagerUserName"), userId, username);
        if ("withdraw".equals(action))
        {
            JSONObject attend = parseJsonObject(item.getCustomerAttendJson(), "客户出席信息");
            attend.remove(WitnessNoticeSupplementSupport.OPINION);
            item.setCustomerAttendJson(attend.toJSONString());
            JSONArray files = JSON.parseArray(defaultJsonArray(item.getAttachmentJson()));
            files.removeIf(value -> value instanceof JSONObject file && WitnessNoticeSupplementSupport.SECTION.equals(file.getString("sectionKey")));
            item.setAttachmentJson(files.toJSONString());
        }
        item.setFormJson(form.toJSONString());
    }

    private void fillProjectManagerInvitation(SfWitnessNotice notice, Long userId)
    {
        if (!WitnessNoticeSupplementSupport.isManual(notice.getFormJson())) return;
        SysWorkflowInstance instance = notice.getWorkflowInstanceId() == null ? null : requireWorkflowInstance(notice);
        JSONObject manager = WitnessNoticeSupplementSupport.invitation(instance);
        boolean active = !Boolean.TRUE.equals(notice.getHistoricalVersion()) && !isTerminal(notice)
                && WitnessNoticeSupplementSupport.isActive(instance);
        boolean invited = active && WitnessNoticeSupplementSupport.isInvited(instance);
        boolean handler = active && canOperate(notice, userId);
        JSONObject info = new JSONObject();
        info.put("manual", true);
        info.put("invited", invited);
        info.put("invitationVersion", manager.getIntValue("invitationVersion"));
        info.put("nodeRound", instance == null ? null : instance.getCurrentNodeRound());
        info.put("canSelect", handler && !invited);
        info.put("canInvite", handler && !invited);
        info.put("canWithdraw", handler && invited);
        info.put("canFill", invited && WitnessNoticeSupplementSupport.containsUser(instance, userId));
        info.put("disabledReason", !active ? "仅当前客户出席节点可处理" : !invited ? "请先邀请项目经理" : "仅被邀请的项目经理可填写");
        notice.setProjectManagerInvitation(info);
    }

    private <T> T withSupplementLocks(List<SfWitnessNotice> items, Long userId, java.util.function.Supplier<T> write)
    {
        if (items.get(0).getBatchId() != null)
            return WitnessNoticeBatchContext.run(() -> workflowInstanceService.withWorkflowWriteBatch(
                    items.stream().map(SfWitnessNotice::getWorkflowInstanceId).toList(), userId, write));
        SfWitnessNotice item = items.get(0);
        return workflowInstanceService.withLockedWorkflowInstance(formKey(item), item.getWorkflowInstanceId(), userId, write);
    }

    /** 普通整单载荷不拥有补充分区；仅明确的意见补丁允许更新，附件始终由专用接口维护。 */
    private void protectProjectManagerSupplement(SfWitnessNotice incoming, SfWitnessNotice previous, Long userId)
    {
        JSONObject old = parseJsonObject(previous.getCustomerAttendJson(), "客户出席信息");
        JSONObject data = parseJsonObject(incoming.getCustomerAttendJson() == null ? previous.getCustomerAttendJson() : incoming.getCustomerAttendJson(), "客户出席信息");
        JSONObject patch = incoming.getProjectManagerSupplement();
        if (patch != null)
        {
            requireSupplementPermission(previous, userId);
            if (!Objects.equals(previous.getVersion(), patch.getInteger("expectedVersion")))
                throw new ServiceException("项目经理补充内容已被更新，请刷新后重试；未保存的意见请先保留");
            if (!(patch.get("opinion") instanceof String) || patch.getString("opinion").length() > 500)
                throw new ServiceException("项目经理意见必须为不超过500字的文本");
            data.put(WitnessNoticeSupplementSupport.OPINION, patch.getString("opinion"));
        }
        else if (old.containsKey(WitnessNoticeSupplementSupport.OPINION))
            data.put(WitnessNoticeSupplementSupport.OPINION, old.get(WitnessNoticeSupplementSupport.OPINION));
        else data.remove(WitnessNoticeSupplementSupport.OPINION);
        incoming.setCustomerAttendJson(data.toJSONString());
        JSONArray files = JSON.parseArray(defaultJsonArray(incoming.getAttachmentJson() == null ? previous.getAttachmentJson() : incoming.getAttachmentJson()));
        files.removeIf(value -> value instanceof JSONObject file && WitnessNoticeSupplementSupport.SECTION.equals(file.getString("sectionKey")));
        for (Object value : JSON.parseArray(defaultJsonArray(previous.getAttachmentJson())))
            if (value instanceof JSONObject file && WitnessNoticeSupplementSupport.SECTION.equals(file.getString("sectionKey"))) files.add(file);
        incoming.setAttachmentJson(files.toJSONString());
    }
    @Autowired
    private com.liangyu.system.service.SfMeteringReportClient meteringReportClient;

    /** 查询并形成待保存报告副本；每次查询都执行当前节点权限检查。 */
    @Override
    public JSONObject queryMeteringReport(Long noticeId, Long userId, String username, String gaugeNo)
    {
        requireExecutionOperator(requireExisting(noticeId), userId);
        return materialService.report(noticeId, userId, username, meteringReportClient.fetch(gaugeNo));
    }

    /** 文件上传与整单保存使用同一执行节点权限，避免只依赖页面禁用状态。 */
    @Override
    public JSONObject uploadSiteMaterial(Long noticeId, Long userId, String username,
            org.springframework.web.multipart.MultipartFile file)
    {
        SfWitnessNotice notice = requireExisting(noticeId);
        requireExecutionOperator(notice, userId);
        return materialService.upload(noticeId, userId, username, file);
    }

    private boolean isExecutionNode(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() == null) return false;
        SysWorkflowInstance instance = requireWorkflowInstance(notice);
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = currentNodeIndex(instance);
        return index >= 0 && index < nodes.size()
                && containsText(nodes.getJSONObject(index).getJSONArray("sectionKeys"), "exec_entry");
    }

    private void requireExecutionOperator(SfWitnessNotice notice, Long userId)
    {
        requireEditable(notice);
        if (!isExecutionNode(notice)) throw new ServiceException("只有当前执行节点可修改现场资料和量具报告");
        requireCanOperate(notice, userId, "修改执行资料");
    }

    /** 整单请求仅允许执行办理人改变现场资料；回执将客户端元数据替换为服务端事实。 */
    private void protectExecutionMaterials(SfWitnessNotice incoming, SfWitnessNotice previous, Long userId)
    {
        protectProjectManagerSupplement(incoming, previous, userId);
        JSONArray oldAttachments = JSON.parseArray(defaultJsonArray(previous.getAttachmentJson()));
        JSONArray attachments = incoming.getAttachmentJson() == null ? oldAttachments
                : JSON.parseArray(defaultJsonArray(incoming.getAttachmentJson()));
        JSONArray oldSite = siteMaterials(oldAttachments);
        JSONArray site = siteMaterials(attachments);
        if (!oldSite.equals(site))
        {
            requireExecutionOperator(previous, userId);
            JSONArray resolved = materialService.resolve(previous.getNoticeId(), userId, site, oldSite);
            attachments.removeIf(value -> value instanceof JSONObject item && "exec_site".equals(item.getString("sectionKey")));
            attachments.addAll(resolved);
        }
        incoming.setAttachmentJson(attachments.toJSONString());
        JSONObject oldExecution = parseJsonObject(previous.getExecutionJson(), "见证执行信息");
        JSONObject execution = incoming.getExecutionJson() == null ? oldExecution
                : parseJsonObject(incoming.getExecutionJson(), "见证执行信息");
        // 暂存与提交共用写入边界；后续节点只保留历史执行信息，不重新限制历史文本。
        if (isExecutionNode(previous) && execution.getString("detail") != null
                && execution.getString("detail").length() > 500)
            throw new ServiceException("见证详细情况长度不能超过500个字符");
        JSONArray oldReports = oldExecution.getJSONArray("gaugeReports");
        if (oldReports == null) oldReports = new JSONArray();
        JSONArray reports = execution.getJSONArray("gaugeReports");
        if (reports == null) reports = oldReports;
        if (!reports.equals(oldReports))
        {
            requireExecutionOperator(previous, userId);
            if (reports.size() > 50) throw new ServiceException("最多关联50件量具");
            JSONArray resolved = new JSONArray();
            Set<String> numbers = new HashSet<>();
            for (int i = 0; i < reports.size(); i++)
            {
                JSONObject row = reports.getJSONObject(i);
                String no = row == null ? "" : trim(row.getString("gaugeNo"));
                if (no.isEmpty()) continue;
                if (no.length() > 100 || !numbers.add(no)) throw new ServiceException("量具编号过长或重复");
                if (StringUtils.isEmpty(row.getString("uid")))
                {
                    JSONObject pending = new JSONObject();
                    pending.put("gaugeNo", no);
                    resolved.add(pending);
                }
                else
                {
                    if (!"exec_report".equals(row.getString("sectionKey")))
                        throw new ServiceException("量具报告引用无效，请重新查询");
                    JSONArray one = new JSONArray();
                    one.add(row);
                    resolved.addAll(materialService.resolve(previous.getNoticeId(), userId, one, oldReports));
                }
            }
            reports = resolved;
        }
        if (!reports.isEmpty() || execution.containsKey("gaugeReports")) execution.put("gaugeReports", reports);
        // 执行正文也只能在执行节点修改，其他节点整单提交必须保留已保存的执行事实。
        incoming.setExecutionJson(isExecutionNode(previous) ? execution.toJSONString() : previous.getExecutionJson());
        if (!isExecutionNode(previous)) incoming.setWitnessResult(previous.getWitnessResult());
    }

    /** 单张入口只做批次分流，完整成员始终由数据库查询，不能由客户端缩减。 */
    private boolean sourceIsBatch(Long planId)
    {
        requireInternalSourceEntry();
        if (WitnessNoticeBatchContext.active()) return false;
        SfInternalWitnessPlan plan = internalBatchMapper.selectInternalWitnessPlanById(planId);
        return plan != null && plan.getBatchId() != null;
    }

    private boolean noticeIsBatch(Long noticeId)
    {
        return !WitnessNoticeBatchContext.active() && requireExisting(noticeId).getBatchId() != null;
    }

    /** 所有批次事务先按计划ID锁定来源，再按通知ID锁定通知，避免不同入口反向抢锁。 */
    private List<SfInternalWitnessPlan> batchSourcePlans(Long planId, boolean lock)
    {
        requireInternalSourceEntry();
        if (lock)
        {
            List<SfInternalWitnessPlan> plans = internalBatchMapper.selectSourceBatchPlansForUpdate(planId);
            if (plans.isEmpty()) throw new ServiceException("来源批次不存在");
            if (plans.size() < 2) throw new ServiceException("批次成员不完整，请联系管理员核查");
            return plans;
        }
        SfInternalWitnessPlan anchor = internalBatchMapper.selectInternalWitnessPlanById(planId);
        if (anchor == null || anchor.getBatchId() == null) throw new ServiceException("来源批次不存在");
        List<SfInternalWitnessPlan> plans = internalBatchMapper.selectBatchPlans(anchor.getBatchId());
        if (plans.size() < 2) throw new ServiceException("批次成员不完整，请联系管理员核查");
        return plans;
    }

    /** 手动新建、待办、厂内计划三个入口共用只读准备；取消不会占用编号或办结来源任务。 */
    @Override
    public JSONObject prepareBatchNotices(Long planId, String operator, Long userId, boolean reopen)
    {
        return withMqcpSources(() -> prepareBatchNoticesWithSources(planId, operator, userId, reopen));
    }

    private JSONObject prepareBatchNoticesWithSources(Long planId, String operator, Long userId, boolean reopen)
    {
        if (!sourceIsBatch(planId)) return null;
        List<SfInternalWitnessPlan> plans = batchSourcePlans(planId, false);
        WitnessNoticeBatchRules.requireSamePlans(plans);
        List<SfWitnessNotice> active = ongoingBatchNotices(plans);
        if (!active.isEmpty())
        {
            SfWitnessNotice notice = selectWitnessNoticeById(active.get(0).getNoticeId(), userId);
            JSONObject result = new JSONObject();
            result.put("notice", notice);
            result.put("meta", witnessNoticeOptions(notice.getWorkflowNodes()));
            result.put("runtimeActions", notice.getBatchRuntimeActions());
            return result;
        }
        List<SfWitnessNotice> items = new ArrayList<>();
        String preparationBatchId = java.util.UUID.randomUUID().toString();
        JSONObject result = null;
        for (SfInternalWitnessPlan plan : plans)
        {
            SfWitnessNotice latest = witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(plan.getPlanId());
            if (latest != null && !reopen) throw new ServiceException("该批次已创建过通知单，请使用整批再开通知单");
            if (reopen) requireReopenPlanStatus(plan);
            JSONObject prepared;
            try
            {
                prepared = WitnessNoticeBatchContext.run(() ->
                        prepareFromInternalPlanWorkflowTask(plan.getPlanId(), operator, userId));
            }
            catch (ServiceException error)
            { throw new ServiceException("厂内计划【" + plan.getPlanId() + "】" + error.getMessage()); }
            SfWitnessNotice notice = (SfWitnessNotice) prepared.get("notice");
            notice.setBatchId(preparationBatchId);
            notice.setBatchReopen(reopen);
            items.add(notice);
            if (result == null) result = prepared;
            else if (!Objects.equals(result.get("runtimeActions"), prepared.get("runtimeActions")))
                throw new ServiceException("整批通知单配置或首节点办理权限不一致");
        }
        SfWitnessNotice common = JSON.parseObject(JSON.toJSONString(items.get(0)), SfWitnessNotice.class);
        common.setBatchItems(items);
        result.put("notice", common);
        return result;
    }

    /** 并发和重复建单在全部来源行锁内检查，只允许无通知或同一轮完整通知。 */
    private List<SfWitnessNotice> ongoingBatchNotices(List<SfInternalWitnessPlan> plans)
    {
        List<SfWitnessNotice> existing = new ArrayList<>();
        for (SfInternalWitnessPlan plan : plans)
        {
            SfWitnessNotice notice = witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(plan.getPlanId());
            if (notice != null) existing.add(notice);
        }
        if (!existing.isEmpty())
        {
            String id = existing.get(0).getBatchId();
            if (existing.size() != plans.size() || id == null
                    || existing.stream().anyMatch(item -> !id.equals(item.getBatchId()))
                    || witnessNoticeMapper.selectBatchNotices(id).size() != plans.size())
                throw new ServiceException("来源批次已有不完整或不同轮次的通知单，不能重复创建");
        }
        return existing;
    }

    /** 创建、可选首次提交及来源任务办结全部处于调用方同一事务，不留下半个批次。 */
    private SfWitnessNotice createBatchNotices(Long planId, SfWitnessNotice incoming, boolean submit,
            boolean reopen, String operator, Long userId)
    {
        return withMqcpSources(() -> createBatchNoticesWithSources(planId, incoming, submit, reopen, operator, userId));
    }

    private SfWitnessNotice createBatchNoticesWithSources(Long planId, SfWitnessNotice incoming, boolean submit,
            boolean reopen, String operator, Long userId)
    {
        List<SfInternalWitnessPlan> plans = batchSourcePlans(planId, true);
        // 准备时生成本轮UUID作为幂等键；即使首次提交已直接办结，重试仍返回同一批通知。
        if (incoming != null && incoming.getBatchId() != null)
        {
            try
            {
                if (!java.util.UUID.fromString(incoming.getBatchId()).toString().equals(incoming.getBatchId()))
                    throw new IllegalArgumentException();
            }
            catch (IllegalArgumentException error) { throw new ServiceException("批次标识无效，请重新打开表单"); }
            List<SfWitnessNotice> sameRequest = witnessNoticeMapper.selectBatchNotices(incoming.getBatchId());
            if (!sameRequest.isEmpty())
            {
                if (sameRequest.size() != plans.size() || !sameRequest.stream().map(SfWitnessNotice::getInternalPlanId)
                        .collect(Collectors.toSet()).equals(plans.stream().map(SfInternalWitnessPlan::getPlanId).collect(Collectors.toSet())))
                    throw new ServiceException("批次标识已被其他来源使用");
                return selectWitnessNoticeById(sameRequest.get(0).getNoticeId(), userId);
            }
        }
        List<SfWitnessNotice> existing = ongoingBatchNotices(plans);
        if (!existing.isEmpty()) return selectWitnessNoticeById(existing.get(0).getNoticeId(), userId);
        WitnessNoticeBatchRules.requireSamePlans(plans);
        boolean reopening = reopen || incoming != null && Boolean.TRUE.equals(incoming.getBatchReopen());
        Map<Long, SfWitnessNotice> requested = new LinkedHashMap<>();
        if (incoming != null)
        {
            if (incoming.getBatchItems() == null || incoming.getBatchItems().size() != plans.size())
                throw new ServiceException("必须提交完整批次明细，请刷新后重试");
            for (SfWitnessNotice item : incoming.getBatchItems())
                if (item == null || item.getInternalPlanId() == null
                        || requested.put(item.getInternalPlanId(), item) != null)
                    throw new ServiceException("批次来源计划无效或重复");
            if (!requested.keySet().equals(plans.stream().map(SfInternalWitnessPlan::getPlanId).collect(Collectors.toSet())))
                throw new ServiceException("不允许增删或替换批次来源计划");
        }
        // 在任何写入前检查所有来源任务和提交预览，避免配置在一批中途发生变化。
        prepareBatchNotices(planId, operator, userId, reopening);
        if (submit) previewInternalPlanWorkflowTaskSubmit(planId, userId);
        String batchId = incoming != null && incoming.getBatchId() != null
                ? incoming.getBatchId() : java.util.UUID.randomUUID().toString();
        List<SfWitnessNotice> created = WitnessNoticeBatchContext.run(() -> {
            List<SfWitnessNotice> notices = new ArrayList<>();
            Map<Long, SysWorkflowInstance> sourceInstances = new LinkedHashMap<>();
            // 先取得全体通知的主键和单号，首次发起/提交流程日志不能只记录到已创建的一部分成员。
            for (SfInternalWitnessPlan plan : plans)
            {
                SfWitnessNotice payload = incoming == null ? null : JSON.parseObject(JSON.toJSONString(incoming), SfWitnessNotice.class);
                if (payload != null)
                {
                    payload.setBatchItems(null);
                    SfWitnessNotice row = requested.get(plan.getPlanId());
                    payload.setWitnessPoint(row.getWitnessPoint());
                    payload.setPlanProcess(row.getPlanProcess());
                    payload.setFormJson(memberMqcpForm(payload.getFormJson(), row.getFormJson()));
                }
                SfWitnessNotice notice;
                if (reopening)
                {
                    notice = reopenFromInternalPlan(plan.getPlanId(), operator, userId);
                    if (payload != null)
                    {
                        payload.setNoticeId(notice.getNoticeId());
                        updateWitnessNotice(payload, operator, userId, true);
                    }
                }
                else
                {
                    SysWorkflowInstance sourceInstance = workflowInstanceService.selectWorkflowInstanceByBusiness(INTERNAL_FORM_KEY, plan.getPlanId());
                    if (sourceInstance != null && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(sourceInstance.getInstanceStatus()))
                        sourceInstances.put(plan.getPlanId(), requireInternalWorkflowTask(plan, userId));
                    else requireCreatePlanStatus(plan);
                    notice = payload == null ? insertFromInternalPlan(plan, operator) : insertWorkflowTaskEntry(plan, payload, operator);
                }
                if (witnessNoticeMapper.assignNoticeBatch(notice.getNoticeId(), batchId) != 1)
                    throw new ServiceException("通知单批次绑定失败");
                notices.add(requireExisting(notice.getNoticeId()));
            }
            return WitnessNoticeBatchContext.run(batchId, notices, () -> {
                for (int index = 0; index < notices.size(); index++)
                {
                    SfWitnessNotice notice = notices.get(index);
                    SfInternalWitnessPlan plan = plans.get(index);
                    SysWorkflowInstance sourceInstance = sourceInstances.get(plan.getPlanId());
                    // 保留旧直建入口的首节点待办；表单暂存仍不提前发起通知流程。
                    if (incoming == null && sourceInstance != null) ensureWorkflowTaskDraft(notice, userId, operator);
                    if (submit)
                    {
                        SfWitnessNotice payload = requireExisting(notice.getNoticeId());
                        if (incoming != null)
                        {
                            payload.setWorkflowOpinion(incoming.getWorkflowOpinion());
                            payload.setAdditionalTargetAssigneeIds(incoming.getAdditionalTargetAssigneeIds());
                        }
                        submitWitnessNotice(notice.getNoticeId(), payload, operator, userId, true);
                    }
                    if (sourceInstance != null) finishInternalWorkflowTask(plan, sourceInstance, userId, operator);
                    else reconcileInternalPlanNoticeState(plan.getPlanId(), operator);
                }
                List<SfWitnessNotice> saved = witnessNoticeMapper.selectBatchNotices(batchId);
                requireBatchAligned(saved);
                return saved;
            });
        });
        return selectWitnessNoticeById(created.get(0).getNoticeId(), userId);
    }

    /** 使用冻结快照、当前轮次和真实任务状态判断整批能否同步流转，包括会签进度。 */
    private Object batchWorkflowState(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() == null) return List.of(notice.getStage(), notice.getStatus());
        SysWorkflowInstance instance = requireWorkflowInstance(notice);
        JSONObject state = new JSONObject();
        state.put("snapshot", JSON.parse(instance.getConfigSnapshot()));
        state.put("node", instance.getCurrentNodeIndex());
        state.put("round", instance.getCurrentNodeRound());
        state.put("status", instance.getInstanceStatus());
        JSONObject rollback = instance.getRollbackContextJson() == null ? null : JSON.parseObject(instance.getRollbackContextJson());
        // 各实例的任务主键和审计时刻天然不同，不属于批次流向或办理人差异。
        if (rollback != null) { rollback.remove("rollbackTaskId"); rollback.remove("createdAt"); }
        state.put("rollback", rollback);
        List<String> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId()).stream()
                .filter(task -> Objects.equals(task.getNodeRound(), instance.getCurrentNodeRound())
                        && Objects.equals(task.getRecordType(), com.liangyu.system.enums.WorkflowTaskRecordType.TASK.getCode()))
                .map(task -> task.getAssigneeUserId() + ":" + task.getTaskStatus() + ":" + task.getActionCode())
                .sorted().toList();
        state.put("tasks", tasks);
        return state;
    }

    /** 预览只比较实际流向和稳定办理人，名称及数组顺序不作为身份判断依据。 */
    private JSONObject batchPreviewState(JSONObject preview)
    {
        JSONObject state = new JSONObject();
        for (String key : List.of("currentNodeCode", "targetNodeCode", "completed", "stayOnCurrentNode", "requireManualAssignee", "emptyReason"))
            state.put(key, preview.get(key));
        JSONArray people = preview.getJSONArray("assignees");
        state.put("assignees", people == null ? List.of() : people.stream().map(value -> (JSONObject) value)
                .map(person -> person.get("userId") + ":" + person.get("roleId")).sorted().toList());
        return state;
    }

    private void requireBatchAligned(List<SfWitnessNotice> items)
    {
        items = items.stream().filter(item -> !isTerminal(item)).toList();
        if (items.isEmpty()) return;
        Object state = batchWorkflowState(items.get(0));
        for (SfWitnessNotice item : items)
            if (!Objects.equals(state, batchWorkflowState(item)))
                throw new ServiceException("通知单【" + item.getNoticeNo() + "】流程配置、节点或会签办理状态与整批不一致");
    }

    /** 单张详情携带整批明细和动作交集，正文仍使用用户实际打开的单据签字与历史。 */
    private SfWitnessNotice expandBatchNotice(SfWitnessNotice storedAnchor, Long userId)
    {
        List<SfWitnessNotice> stored = witnessNoticeMapper.selectBatchNotices(storedAnchor.getBatchId());
        List<SfWitnessNotice> all = new ArrayList<>(stored);
        all.add(storedAnchor);
        List<Long> planIds = all.stream().map(SfWitnessNotice::getInternalPlanId).filter(Objects::nonNull).distinct().toList();
        Map<Long, SfInternalWitnessPlan> sources = new LinkedHashMap<>();
        if (!planIds.isEmpty())
            for (SfInternalWitnessPlan source : witnessNoticeMapper.selectInternalWitnessPlansByIds(planIds))
                sources.put(source.getPlanId(), source);
        // 完整成员由服务端读取；同次回调复用原判权及会签逻辑，不逐单再查通知、实例和任务。
        return workflowInstanceService.withWorkflowReadSnapshot(all.stream().map(SfWitnessNotice::getWorkflowInstanceId).toList(), () -> {
            if (dynamicPermissionService != null && dynamicPermissionService.isWitnessSupplementOnlyViewer(userId))
                for (SfWitnessNotice item : stored)
                    if (item.getWorkflowInstanceId() == null || !WitnessNoticeSupplementSupport.containsUser(requireWorkflowInstance(item), userId))
                        throw new ServiceException("批次包含当前用户无权查看的通知单，请单张查看");
            return combineBatchNotice(noticeDetail(storedAnchor, userId, sources),
                    stored.stream().map(item -> noticeDetail(item, userId, sources)).toList(), userId);
        });
    }

    /** 明细集中读取后仍逐单比较流向与动作权限，不能用入口单权限代替整批权限。 */
    private SfWitnessNotice combineBatchNotice(SfWitnessNotice anchor, List<SfWitnessNotice> items, Long userId)
    {
        List<SfWitnessNotice> allItems = items;
        items = isTerminal(anchor) ? List.of(anchor) : items.stream().filter(item -> !isTerminal(item)).toList();
        JSONObject runtime = null;
        try { requireBatchAligned(items); }
        catch (ServiceException error) { anchor.setBatchBlockedReason(error.getMessage()); }
        for (SfWitnessNotice item : items)
        {
            JSONObject one = workflowInstanceService.selectWorkflowRuntimeActions(formKey(item), item.getNoticeId(),
                    item.getWorkflowInstanceId(), "detail", userId);
            if (runtime == null) runtime = JSON.parseObject(one.toJSONString());
            else
            {
                JSONArray actions = runtime.getJSONArray("actions");
                JSONArray other = one.getJSONArray("actions");
                if (actions == null) continue;
                for (int i = 0; i < actions.size(); i++)
                {
                    JSONObject action = actions.getJSONObject(i);
                    JSONObject matching = null;
                    if (other != null) for (int j = 0; j < other.size(); j++)
                        if (Objects.equals(action.getString("code"), other.getJSONObject(j).getString("code")))
                            matching = other.getJSONObject(j);
                    if (matching == null || !Boolean.TRUE.equals(matching.getBoolean("enabled")))
                    {
                        action.put("enabled", false);
                        action.put("disabledReason", "通知单【" + item.getNoticeNo() + "】"
                                + (matching == null ? "未配置此操作" : matching.getString("disabledReason")));
                    }
                }
            }
        }
        if (runtime != null && anchor.getBatchBlockedReason() != null && runtime.getJSONArray("actions") != null)
            for (int i = 0; i < runtime.getJSONArray("actions").size(); i++)
            {
                JSONObject action = runtime.getJSONArray("actions").getJSONObject(i);
                action.put("enabled", false);
                action.put("disabledReason", anchor.getBatchBlockedReason());
            }
        anchor.setCanOperate(anchor.getBatchBlockedReason() == null && items.stream().allMatch(item -> Boolean.TRUE.equals(item.getCanOperate())));
        anchor.setCanEditProjectManagerSupplement(anchor.getBatchBlockedReason() == null && !items.isEmpty()
                && items.stream().allMatch(item -> Boolean.TRUE.equals(item.getCanEditProjectManagerSupplement())));
        anchor.setCanTerminate(anchor.getBatchBlockedReason() == null && items.stream().allMatch(item -> Boolean.TRUE.equals(item.getCanTerminate())));
        anchor.setCanWithdraw(anchor.getBatchBlockedReason() == null && items.stream().allMatch(item -> Boolean.TRUE.equals(item.getCanWithdraw())));
        if (anchor.getProjectManagerInvitation() != null)
        {
            JSONObject info = anchor.getProjectManagerInvitation();
            for (String key : List.of("canSelect", "canInvite", "canWithdraw", "canFill"))
                info.put(key, anchor.getBatchBlockedReason() == null && !items.isEmpty()
                        && items.stream().allMatch(item -> item.getProjectManagerInvitation() != null
                            && Boolean.TRUE.equals(item.getProjectManagerInvitation().getBoolean(key))));
        }
        anchor.setBatchItems(allItems);
        anchor.setBatchRuntimeActions(runtime);
        return anchor;
    }

    /** 只合并当前节点的业务字段；客户端提交整单也不能改未来节点和成员身份。 */
    private SfWitnessNotice batchPayload(SfWitnessNotice stored, SfWitnessNotice common, SfWitnessNotice row,
            SfWitnessNotice anchor, Long userId)
    {
        SfWitnessNotice result = JSON.parseObject(JSON.toJSONString(stored), SfWitnessNotice.class);
        enrichWorkflowSummary(result);
        String section = result.getWorkflowNodes() == null ? "notice_entry"
                : result.getWorkflowNodes().stream().filter(value -> value instanceof JSONObject)
                    .map(value -> (JSONObject) value)
                    .filter(node -> Objects.equals(node.getString("nodeCode"), result.getCurrentNodeCode()))
                    .map(node -> node.getJSONArray("sectionKeys"))
                    .filter(Objects::nonNull).filter(keys -> !keys.isEmpty())
                    .map(keys -> keys.getString(0)).findFirst().orElse("notice_entry");
        List<String> fields = switch (section)
        {
            case "notice_entry" -> List.of("productType", "componentName", "jobNo",
                    "witnessDate", "noticeDate", "workArea", "formJson", "attachmentJson");
            case "cust_attend" -> List.of("customerAttendJson", "customerAttendDate", "attachmentJson");
            case "exec_entry" -> List.of("internalAttendJson", "executionJson", "attachmentJson");
            case "notice_close" -> List.of("auditJson", "auditResult");
            default -> throw new ServiceException("当前节点未配置可办理的表单区域");
        };
        var target = new org.springframework.beans.BeanWrapperImpl(result);
        var input = new org.springframework.beans.BeanWrapperImpl(common);
        for (String field : fields) target.setPropertyValue(field, input.getPropertyValue(field));
        if (fields.contains("attachmentJson"))
        {
            Set<String> editableSections = "exec_entry".equals(section) ? Set.of("int_attend", "exec_entry", "exec_site") : Set.of(section);
            JSONArray attachments = JSON.parseArray(defaultJsonArray(stored.getAttachmentJson()));
            if (common.getAttachmentJson() != null)
            {
                attachments.removeIf(value -> value instanceof JSONObject file && editableSections.contains(file.getString("sectionKey")));
                JSONArray uploaded = JSON.parseArray(defaultJsonArray(common.getAttachmentJson()));
                for (int i = 0; i < uploaded.size(); i++)
                {
                    JSONObject file = uploaded.getJSONObject(i);
                    if (file != null && editableSections.contains(file.getString("sectionKey"))) attachments.add(file);
                }
            }
            result.setAttachmentJson(attachments.toJSONString());
        }
        if ("notice_close".equals(section))
        {
            result.setWitnessStatus(row.getWitnessStatus());
            result.setIsOverPoint(row.getIsOverPoint());
            JSONObject audit = parseJsonObject(stored.getAuditJson(), "审核信息");
            JSONObject patch = parseJsonObject(common.getAuditJson(), "审核信息");
            if (patch.containsKey("reNotify")) audit.put("reNotify", patch.get("reNotify"));
            result.setAuditJson(audit.toJSONString());
        }
        if ("notice_entry".equals(section))
        {
            result.setWitnessPoint(row.getWitnessPoint());
            result.setPlanProcess(row.getPlanProcess());
            JSONObject form = parseJsonObject(stored.getFormJson(), "见证通知表单");
            JSONObject patch = parseJsonObject(common.getFormJson(), "见证通知表单");
            for (String key : List.of("witnessLocation", "onsiteContacts", "contactPhone",
                    "witnessEndDate", "noticeOffsetDays", "projectManagerUserId", "projectManagerUserName"))
                if (patch.containsKey(key)) form.put(key, patch.get(key));
            result.setFormJson(memberMqcpForm(form.toJSONString(), preserveMqcpForm(row.getFormJson(), stored.getFormJson())));
        }
        if ("cust_attend".equals(section) && WitnessNoticeSupplementSupport.isManual(stored.getFormJson()))
        {
            JSONObject form = parseJsonObject(stored.getFormJson(), "见证通知表单");
            JSONObject patch = parseJsonObject(common.getFormJson(), "见证通知表单");
            for (String key : List.of("projectManagerUserId", "projectManagerUserName"))
                if (patch.containsKey(key)) form.put(key, patch.get(key));
            result.setFormJson(form.toJSONString());
        }
        if ("exec_entry".equals(section))
        {
            // 人员、日期和资料仍共用；情况及结论只取当前成员，空值也不能回退到入口单。
            JSONObject execution = parseJsonObject(common.getExecutionJson(), "见证执行信息");
            JSONObject rowExecution = parseJsonObject(row.getExecutionJson(), "见证执行信息");
            execution.put("detail", rowExecution.get("detail"));
            result.setExecutionJson(execution.toJSONString());
            result.setWitnessResult(row.getWitnessResult());
            if (!Objects.equals(anchor.getNoticeId(), stored.getNoticeId()))
                remapBatchMaterials(result, anchor, stored, userId);
        }
        result.setWorkflowOpinion(common.getWorkflowOpinion());
        result.setAdditionalTargetAssigneeIds(common.getAdditionalTargetAssigneeIds());
        if (common.getProjectManagerSupplement() != null)
        {
            JSONObject patch = JSON.parseObject(common.getProjectManagerSupplement().toJSONString());
            patch.put("expectedVersion", row.getVersion());
            result.setProjectManagerSupplement(patch);
        }
        result.setRollbackTargetNodeCode(common.getRollbackTargetNodeCode());
        return result;
    }

    /** 先校验入口单的真实附件/报告，再对目标单独立签发回执，绝不复用其他单的凭据。 */
    private void remapBatchMaterials(SfWitnessNotice payload, SfWitnessNotice anchor, SfWitnessNotice target, Long userId)
    {
        requireExecutionOperator(anchor, userId);
        requireExecutionOperator(target, userId);
        JSONArray attachments = JSON.parseArray(defaultJsonArray(payload.getAttachmentJson()));
        JSONArray site = materialService.resolve(anchor.getNoticeId(), userId, siteMaterials(attachments),
                siteMaterials(JSON.parseArray(defaultJsonArray(anchor.getAttachmentJson()))));
        attachments.removeIf(value -> value instanceof JSONObject item && "exec_site".equals(item.getString("sectionKey")));
        for (int i = 0; i < site.size(); i++) attachments.add(materialService.issueReceipt(target.getNoticeId(), userId,
                JSON.parseObject(site.getJSONObject(i).toJSONString())));
        payload.setAttachmentJson(attachments.toJSONString());
        JSONObject execution = parseJsonObject(payload.getExecutionJson(), "见证执行信息");
        JSONArray reports = execution.getJSONArray("gaugeReports");
        JSONArray previous = parseJsonObject(anchor.getExecutionJson(), "见证执行信息").getJSONArray("gaugeReports");
        if (previous == null) previous = new JSONArray();
        if (reports != null) for (int i = 0; i < reports.size(); i++)
        {
            JSONObject report = reports.getJSONObject(i);
            if (report == null || StringUtils.isEmpty(report.getString("uid"))) continue;
            JSONArray one = new JSONArray();
            one.add(report);
            JSONObject trusted = materialService.resolve(anchor.getNoticeId(), userId, one, previous).getJSONObject(0);
            reports.set(i, materialService.issueReceipt(target.getNoticeId(), userId, JSON.parseObject(trusted.toJSONString())));
        }
        payload.setExecutionJson(execution.toJSONString());
    }

    /** 整批保存和流转复用原有单单服务，锁定、版本和权限任一失败时回滚全部写入。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice operateBatchNotices(Long noticeId, SfWitnessNotice incoming, String action,
            String operator, Long userId, boolean draftPermission)
    {
        SfWitnessNotice anchor = requireExisting(noticeId);
        if (anchor.getBatchId() == null) throw new ServiceException("该通知单不属于批次");
        List<SfInternalWitnessPlan> sources = batchSourcePlans(anchor.getInternalPlanId(), true);
        List<SfWitnessNotice> stored = witnessNoticeMapper.selectBatchNoticesForUpdate(anchor.getBatchId());
        if (incoming == null || incoming.getBatchItems() == null || incoming.getBatchItems().size() != stored.size())
            throw new ServiceException("必须提交完整批次及各单版本，请刷新后重试");
        Map<Long, SfWitnessNotice> requested = new LinkedHashMap<>();
        for (SfWitnessNotice row : incoming.getBatchItems())
            if (row == null || row.getNoticeId() == null || requested.put(row.getNoticeId(), row) != null)
                throw new ServiceException("批次通知单ID无效或重复");
        if (!requested.keySet().equals(stored.stream().map(SfWitnessNotice::getNoticeId).collect(Collectors.toSet())))
            throw new ServiceException("不允许增删或替换批次成员");
        for (SfWitnessNotice item : stored)
        {
            SfWitnessNotice row = requested.get(item.getNoticeId());
            if (row.getVersion() == null || !Objects.equals(row.getVersion(), item.getVersion())
                    || !Objects.equals(row.getStage(), item.getStage()))
                throw new ServiceException("通知单【" + item.getNoticeNo() + "】已被更新，请刷新整批后重试");
        }
        SfWitnessNotice lockedAnchor = stored.stream().filter(item -> item.getNoticeId().equals(noticeId)).findFirst().orElseThrow();
        requireEditable(lockedAnchor);
        stored = stored.stream().filter(item -> !isTerminal(item)).toList();
        if ("submit".equals(action) && stored.stream().allMatch(item -> item.getWorkflowInstanceId() != null))
        {
            submitLockedNotices(stored, incoming, requested, lockedAnchor, sources, operator, userId, draftPermission);
            return selectWitnessNoticeById(noticeId, userId);
        }
        if (Set.of("transfer", "communicate").contains(action))
            return operateLockedBatchCommunication(stored, lockedAnchor, incoming, action, operator, userId);
        if (!Set.of("save", "submit", "reject", "rollback", "withdraw", "terminate").contains(action))
            throw new ServiceException("不支持的批次操作");
        return operateLockedNoticeBatch(stored, incoming, requested, lockedAnchor, sources,
                action, operator, userId, draftPermission);
    }

    /** 正反向办理均在推进前准备完整载荷，避免先处理的入口单改变其它成员的资料校验依据。 */
    private SfWitnessNotice operateLockedNoticeBatch(List<SfWitnessNotice> stored, SfWitnessNotice incoming,
            Map<Long, SfWitnessNotice> requested, SfWitnessNotice anchor, List<SfInternalWitnessPlan> sources,
            String action, String operator, Long userId, boolean draftPermission)
    {
        Set<Long> sourceIds = sources.stream().map(SfInternalWitnessPlan::getPlanId).collect(Collectors.toSet());
        if (stored.stream().anyMatch(item -> item.getInternalPlanId() == null || !sourceIds.contains(item.getInternalPlanId())))
            throw new ServiceException("来源批次已变化，请刷新后重试");
        Map<Long, SfWitnessNotice> current = stored.stream().collect(Collectors.toMap(
                SfWitnessNotice::getNoticeId, Function.identity(), (left, right) -> left, LinkedHashMap::new));
        Map<Long, Integer> versions = new LinkedHashMap<>();
        stored.forEach(item -> versions.put(item.getNoticeId(), item.getVersion()));
        boolean existingFlows = stored.stream().allMatch(item -> item.getWorkflowInstanceId() != null);
        batchWriteNotices.set(current);
        try
        {
            java.util.function.Supplier<Void> write = () -> {
                requireBatchAligned(stored);
                Map<Long, SfWitnessNotice> payloads = new LinkedHashMap<>();
                for (SfWitnessNotice item : stored)
                {
                    SfWitnessNotice payload;
                    if (Set.of("save", "submit", "reject", "rollback").contains(action))
                        payload = batchPayload(item, incoming, requested.get(item.getNoticeId()), anchor, userId);
                    else
                    {
                        payload = JSON.parseObject(JSON.toJSONString(item), SfWitnessNotice.class);
                        payload.setWorkflowOpinion(incoming.getWorkflowOpinion());
                    }
                    payloads.put(item.getNoticeId(), payload);
                }
                for (SfWitnessNotice item : stored)
                {
                    try
                    {
                        SfWitnessNotice payload = payloads.get(item.getNoticeId());
                        switch (action)
                        {
                            case "save" -> updateWitnessNotice(payload, operator, userId, draftPermission);
                            case "submit" -> submitWitnessNotice(item.getNoticeId(), payload, operator, userId, draftPermission);
                            case "reject" -> rejectWitnessNotice(item.getNoticeId(), payload, operator, userId);
                            case "rollback" -> rollbackWitnessNotice(item.getNoticeId(), payload, operator, userId);
                            case "withdraw" -> withdrawWitnessNotice(item.getNoticeId(), payload, operator, userId);
                            case "terminate" -> terminateWitnessNotice(item.getNoticeId(), payload, operator, userId);
                            default -> throw new ServiceException("不支持的批次操作");
                        }
                        SfWitnessNotice saved = requireExisting(item.getNoticeId());
                        if (Objects.equals(saved.getVersion(), versions.get(item.getNoticeId())))
                        {
                            saved.setVersion((versions.get(item.getNoticeId()) == null ? 0 : versions.get(item.getNoticeId())) + 1);
                            persistWitnessNotice(saved);
                        }
                    }
                    catch (ServiceException error)
                    { throw new ServiceException("通知单【" + item.getNoticeNo() + "】" + error.getMessage()); }
                }
                requireBatchAligned(new ArrayList<>(current.values()));
                if (existingFlows) workflowInstanceService.flushWorkflowWriteBatch();
                List<SfWitnessNotice> updated = witnessNoticeMapper.updateWitnessNotices(new ArrayList<>(current.values()));
                if (updated.size() != current.size()) throw new ServiceException("见证通知单流程状态写回失败");
                for (SfWitnessNotice item : updated)
                        {
                            SfWitnessNotice written = current.get(item.getNoticeId());
                            written.setUpdateTime(item.getUpdateTime());
                            written.setUpdateBy(item.getUpdateBy());
                            written.setUpdateUserId(item.getUpdateUserId());
                        }
                // 集中更新之前的单单回调不读取旧业务行；所有成员写回后才按全量通知换算来源及提醒。
                List<Long> syncIds = sources.stream().filter(source -> !Integer.valueOf(SOURCE_MANUALLY_CLOSED).equals(source.getPlanStatus()))
                        .map(SfInternalWitnessPlan::getPlanId).distinct().toList();
                if (!syncIds.isEmpty())
                {
                    witnessNoticeMapper.reconcileInternalPlanNotices(syncIds, operator);
                    notificationService.syncInternalWitnessPlans(syncIds);
                }
                return null;
            };
            WitnessNoticeBatchContext.run(anchor.getBatchId(), stored, () -> existingFlows
                    ? workflowInstanceService.withWorkflowWriteBatch(stored.stream()
                            .map(SfWitnessNotice::getWorkflowInstanceId).toList(), userId, write)
                    : write.get());
        }
        finally { batchWriteNotices.remove(); }
        return selectWitnessNoticeById(anchor.getNoticeId(), userId);
    }

    /** 沟通与转办复用已锁定的整批事实，逐单校验并在返回完整详情前同步写入全部结果。 */
    private SfWitnessNotice operateLockedBatchCommunication(List<SfWitnessNotice> stored, SfWitnessNotice anchor,
            SfWitnessNotice incoming, String action, String operator, Long userId)
    {
        Map<Long, SfWitnessNotice> current = stored.stream().collect(Collectors.toMap(
                SfWitnessNotice::getNoticeId, Function.identity(), (left, right) -> left, LinkedHashMap::new));
        batchWriteNotices.set(current);
        try
        {
            WitnessNoticeBatchContext.run(anchor.getBatchId(), stored, () ->
                workflowInstanceService.withWorkflowWriteBatch(stored.stream()
                        .map(SfWitnessNotice::getWorkflowInstanceId).toList(), userId, () -> {
                    requireBatchAligned(stored);
                    for (SfWitnessNotice item : stored)
                    {
                        try
                        {
                            if ("transfer".equals(action))
                            {
                                var transfer = incoming.getBatchTransfer();
                                if (transfer == null || transfer.getExpectedNodeIndex() == null)
                                    throw new ServiceException("转办参数不能为空");
                                workflowInstanceService.transferCurrentWorkflowTask(item.getWorkflowInstanceId(),
                                        transfer.getExpectedNodeIndex(), transfer.getTargetUserId(), userId, operator,
                                        transfer.getOpinion(), operator);
                                item.setVersion((item.getVersion() == null ? 0 : item.getVersion()) + 1);
                            }
                            else
                            {
                                var message = incoming.getBatchCommunication();
                                if (message == null || message.getExpectedNodeIndex() == null)
                                    throw new ServiceException("沟通参数不能为空");
                                workflowInstanceService.communicateWorkflowInstance(item.getWorkflowInstanceId(),
                                        message.getExpectedNodeIndex(), item.getNoticeId().equals(anchor.getNoticeId())
                                                ? message.getReplyToMessageId() : null,
                                        message.getRecipientUserIds(), message.getContent(), message.getAttachmentJson(),
                                        userId, operator, operator);
                            }
                        }
                        catch (ServiceException error)
                        { throw new ServiceException("通知单【" + item.getNoticeNo() + "】" + error.getMessage()); }
                    }
                    requireBatchAligned(stored);
                    workflowInstanceService.flushWorkflowWriteBatch();
                    if ("transfer".equals(action) && witnessNoticeMapper.updateWitnessNotices(stored).size() != stored.size())
                        throw new ServiceException("见证通知单流程状态写回失败");
                    return null;
                }));
        }
        finally { batchWriteNotices.remove(); }
        return selectWitnessNoticeById(anchor.getNoticeId(), userId);
    }

    /** 复用单单校验和推进规则，所有成员通过后才集中落库，任一异常由外层事务整体回滚。 */
    private SfWitnessNotice submitLockedNotices(List<SfWitnessNotice> stored, SfWitnessNotice incoming,
            Map<Long, SfWitnessNotice> requested, SfWitnessNotice anchor, List<SfInternalWitnessPlan> sources,
            String operator, Long userId, boolean draftPermission)
    {
        Map<Long, SfWitnessNotice> current = new LinkedHashMap<>();
        Set<Long> firstSubmitIds = stored.stream().filter(item -> Integer.valueOf(STAGE_ENTRY).equals(item.getStage())
                && Integer.valueOf(STATUS_DRAFT).equals(item.getStatus())).map(SfWitnessNotice::getNoticeId).collect(Collectors.toSet());
        Set<Long> sourceIds = sources.stream().map(SfInternalWitnessPlan::getPlanId).collect(Collectors.toSet());
        boolean standalone = stored.size() == 1 && anchor.getBatchId() == null
                && anchor.getInternalPlanId() == null && anchor.getSupplierPlanId() == null;
        if (!standalone && stored.stream().anyMatch(item -> item.getInternalPlanId() == null || !sourceIds.contains(item.getInternalPlanId())))
            throw new ServiceException("来源批次已变化，请刷新后重试");
        for (SfWitnessNotice item : stored) current.put(item.getNoticeId(), item);
        batchWriteNotices.set(current);
        try
        {
            java.util.function.Supplier<SfWitnessNotice> operation = () ->
                    workflowInstanceService.withWorkflowWriteBatch(stored.stream()
                            .map(SfWitnessNotice::getWorkflowInstanceId).toList(), userId, () -> {
                        if (anchor.getBatchId() != null) requireBatchAligned(stored);
                        Map<Long, SfWitnessNotice> payloads = new LinkedHashMap<>();
                        // 附件和回执必须按推进前的办理事实集中校验，不能被前一成员推进后的节点影响。
                        for (SfWitnessNotice item : stored)
                            payloads.put(item.getNoticeId(), anchor.getBatchId() == null ? incoming : batchPayload(item, incoming,
                                    requested.get(item.getNoticeId()), anchor, userId));
                        for (SfWitnessNotice item : stored)
                        {
                            try { submitWitnessNotice(item.getNoticeId(), payloads.get(item.getNoticeId()), operator, userId, draftPermission); }
                            catch (ServiceException error)
                            {
                                // 单张提交保留原错误文案和业务错误码；批次仍标明失败成员。
                                if (anchor.getBatchId() == null) throw error;
                                throw new ServiceException("通知单【" + item.getNoticeNo() + "】" + error.getMessage());
                            }
                        }
                        if (anchor.getBatchId() != null) requireBatchAligned(new ArrayList<>(current.values()));
                        workflowInstanceService.flushWorkflowWriteBatch();
                        // RETURNING 回填数据库生成的时间和本次操作人ID，响应不能保留上一办理人的审计字段。
                        List<SfWitnessNotice> updated = witnessNoticeMapper.updateWitnessNotices(new ArrayList<>(current.values()));
                        if (updated.size() != current.size()) throw new ServiceException("见证通知单流程状态写回失败");
                        for (SfWitnessNotice item : updated)
                        {
                            SfWitnessNotice written = current.get(item.getNoticeId());
                            written.setUpdateTime(item.getUpdateTime());
                            written.setUpdateBy(item.getUpdateBy());
                            written.setUpdateUserId(item.getUpdateUserId());
                        }
                        Map<Long, SfInternalWitnessPlan> sourceMap = sources.stream().collect(Collectors.toMap(
                                SfInternalWitnessPlan::getPlanId, Function.identity()));
                        List<Long> syncIds = stored.stream().filter(item -> firstSubmitIds.contains(item.getNoticeId())
                                || isTerminal(current.get(item.getNoticeId())))
                                .map(SfWitnessNotice::getInternalPlanId).filter(Objects::nonNull).distinct()
                                .filter(id -> !Integer.valueOf(SOURCE_MANUALLY_CLOSED).equals(sourceMap.get(id).getPlanStatus())).toList();
                        if (!syncIds.isEmpty())
                        {
                            witnessNoticeMapper.reconcileInternalPlanNotices(syncIds, operator);
                            notificationService.syncInternalWitnessPlans(syncIds);
                        }
                        // 完整响应只组装一次，复用已锁定并已持久化的最新事实，不再读回同一批通知和实例。
                        if (anchor.getBatchId() == null) return noticeDetail(current.get(anchor.getNoticeId()), userId, sourceMap);
                        return combineBatchNotice(noticeDetail(current.get(anchor.getNoticeId()), userId, sourceMap),
                                current.values().stream().map(item -> noticeDetail(item, userId, sourceMap)).toList(), userId);
                    });
            return anchor.getBatchId() == null ? WitnessNoticeBatchContext.run(operation)
                    : WitnessNoticeBatchContext.run(anchor.getBatchId(), stored, operation);
        }
        finally { batchWriteNotices.remove(); }
    }

    /** 已持有完整批次行锁时只保存最终值，普通保存继续立即写库并保留返回行数校验。 */
    private int persistWitnessNotice(SfWitnessNotice notice)
    {
        clearSupplierPlanProcess(notice);
        initializeInternalQualityDefaults(notice);
        syncClassificationFlags(notice);
        Map<Long, SfWitnessNotice> current = batchWriteNotices.get();
        if (current == null) return witnessNoticeMapper.updateWitnessNotice(notice);
        if (!current.containsKey(notice.getNoticeId())) throw new ServiceException("整批事务不能写入其它通知单");
        current.put(notice.getNoticeId(), notice);
        return 1;
    }

    @Autowired
    private com.liangyu.system.mapper.SfWorkAreaStaffMapper workAreaStaffMapper;

    /** 提交事务中同步本轮基础名单；读取详情、节点内保存及追加人员不改出席名单。 */
    private void syncInternalAttendanceOnEntry(SfWitnessNotice notice, SysWorkflowInstance instance)
    {
        if (!Integer.valueOf(STAGE_CUSTOMER).equals(notice.getStage())
                || !Integer.valueOf(2).equals(instance.getCurrentNodeIndex())
                || !Integer.valueOf(4).equals(instance.getFormKey())) return;
        JSONObject node = readNodes(instance.getConfigSnapshot()).getJSONObject(2);
        if (!Boolean.TRUE.equals(node.getBoolean("internalAttendanceAssigneeSource"))) return;
        JSONArray attendees = new JSONArray();
        for (Object value : node.getJSONArray("internalAttendanceAssignees"))
        {
            JSONObject person = (JSONObject) value;
            attendees.add(new JSONObject().fluentPut("userId", person.getLong("userId"))
                    .fluentPut("name", StringUtils.defaultIfBlank(person.getString("nickName"), person.getString("userName"))));
        }
        JSONObject data = parseJsonObject(notice.getInternalAttendJson(), "内部出席信息");
        data.put("attendees", attendees);
        data.put("qualityDefaultsApplied", true);
        notice.setInternalAttendJson(data.toJSONString());
    }

    /** 仅写入路径初始化一次；空名单也保留标记，读取详情和退回重进不刷新人工选择。 */
    private void initializeInternalQualityDefaults(SfWitnessNotice notice)
    {
        if (!Integer.valueOf(STAGE_EXECUTION).equals(notice.getStage())) return;
        JSONObject data = parseJsonObject(notice.getInternalAttendJson(), "内部出席信息");
        if (Boolean.TRUE.equals(data.getBoolean("qualityDefaultsApplied"))) return;
        JSONArray people = new JSONArray();
        if (StringUtils.isNotBlank(notice.getWorkArea()))
        {
            for (var user : workAreaStaffMapper.selectActiveQualityUsersByWorkArea(notice.getWorkArea()))
                people.add(new JSONObject().fluentPut("userId", user.getUserId())
                        .fluentPut("name", StringUtils.defaultIfBlank(user.getNickName(), user.getUserName())));
        }
        data.put("attendees", people);
        data.put("qualityDefaultsApplied", true);
        notice.setInternalAttendJson(data.toJSONString());
    }

    private JSONArray siteMaterials(JSONArray attachments)
    {
        JSONArray result = new JSONArray();
        for (int i = 0; i < attachments.size(); i++)
        {
            JSONObject item = attachments.getJSONObject(i);
            if (item != null && "exec_site".equals(item.getString("sectionKey"))) result.add(item);
        }
        return result;
    }

    private Integer formKey() { return SupplierBusinessScope.supplier() ? 8 : 4; }

    private Integer formKey(SfWitnessNotice notice)
    {
        if (notice != null && notice.getWorkflowInstanceId() != null)
        {
            SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
            if (instance == null || !BusinessFormKey.isWitnessNotice(instance.getFormKey())
                    || !Objects.equals(instance.getBusinessId(), notice.getNoticeId()))
                throw new ServiceException("通知单与流程实例不匹配");
            return instance.getFormKey();
        }
        return notice != null && (notice.getSupplierPlanId() != null || Integer.valueOf(1).equals(notice.getCategoryType())) ? 8 : formKey();
    }

    private void assertNoticeScope(SfWitnessNotice notice)
    {
        var request = SupplierBusinessScope.request();
        if (request == null || !(request.getServletPath().isEmpty() ? request.getRequestURI() : request.getServletPath()).matches("(?:/api)?/planManagement/(?:supplierWitnessNotice|witnessNotice)(?:/.*)?")) return;
        int scope = notice.getSupplierPlanId() != null ? 1 : notice.getInternalPlanId() != null ? 0
                : Integer.valueOf(1).equals(notice.getCategoryType()) ? 1 : 0;
        if (scope != SupplierBusinessScope.scope()) throw new ServiceException("通知单不属于当前业务范围");
    }

    private static final Integer INTERNAL_FORM_KEY = BusinessFormKey.INTERNAL_WITNESS_PLAN.code();
    private static final Integer SOURCE_READY = SfInternalWitnessPlanStatus.NOTICE_READY.getCode();
    private static final Integer SOURCE_WAIT_EXECUTION = SfInternalWitnessPlanStatus.WAIT_EXECUTION.getCode();
    private static final Integer SOURCE_EXECUTING = SfInternalWitnessPlanStatus.EXECUTING.getCode();
    private static final Integer SOURCE_NOTICE_COMPLETED = SfInternalWitnessPlanStatus.NOTICE_COMPLETED.getCode();
    private static final Integer SOURCE_MANUALLY_CLOSED = SfInternalWitnessPlanStatus.MANUALLY_CLOSED.getCode();
    private static final int STATUS_DRAFT = SfWitnessNoticeStatus.DRAFT.getCode();
    private static final int STATUS_PROCESSING = SfWitnessNoticeStatus.PROCESSING.getCode();
    private static final int STATUS_CLOSED = SfWitnessNoticeStatus.CLOSED.getCode();
    private static final int STATUS_TERMINATED = SfWitnessNoticeStatus.TERMINATED.getCode();
    private static final int STATUS_UNQUALIFIED = SfWitnessNoticeStatus.UNQUALIFIED.getCode();
    private static final int STAGE_ENTRY = SfWitnessNoticeStage.NOTICE_ENTRY.getCode();
    private static final int STAGE_CUSTOMER = SfWitnessNoticeStage.CUSTOMER_ATTEND.getCode();
    private static final int STAGE_EXECUTION = SfWitnessNoticeStage.EXECUTION.getCode();
    private static final int STAGE_CLOSE = SfWitnessNoticeStage.CLOSE.getCode();
    private static final int STAGE_COMPLETED = SfWitnessNoticeStage.COMPLETED.getCode();
    private static final String WORK_AREA_DICT = "work_area";
    private static final String WITNESS_POINT_DICT = "witness_point";
    private static final String PLAN_PROCESS_DICT = "plan_process";

    @Autowired
    private CurrentViewExportColumnTitleResolver currentViewExportColumnTitleResolver;

    @Autowired
    private SfWitnessNoticeMapper witnessNoticeMapper;

    @Autowired
    private com.liangyu.system.mapper.SfInternalWitnessPlanMapper internalBatchMapper;

    @Autowired
    private ISysWorkflowInstanceService workflowInstanceService;

    @Autowired
    private ISysWorkflowConfigService workflowConfigService;

    @Autowired
    private ISysFormCodeService formCodeService;

    @Autowired
    private ISysNotificationService notificationService;

    @Autowired
    private ISfSupplierWitnessPlanService supplierWitnessPlanService;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private SfSupervisionAgreementMapper supervisionAgreementMapper;

    @Autowired
    private SysUserMapper userMapper;

    public void setWitnessNoticeMapper(SfWitnessNoticeMapper witnessNoticeMapper)
    {
        this.witnessNoticeMapper = witnessNoticeMapper;
    }

    @Override
    public JSONObject selectWitnessNoticeMeta(boolean includeWorkflow, Long userId)
    {
        JSONArray nodes = readEnabledNodesOrEmpty();
        JSONObject data = witnessNoticeOptions(nodes);
        data.put("initialCanOperate", canStartWorkflow(userId));
        data.put("firstNodeHasAssignees", workflowInstanceService.hasFirstNodeAssignees(formKey()));
        if (includeWorkflow)
        {
            data.put("workflowNodes", workflowNodes(nodes));
        }
        return data;
    }

    /** 业务选项本身只读；未落库预填页不能经普通meta触发工作流快照自动发布。 */
    private JSONObject witnessNoticeOptions(JSONArray nodes)
    {
        JSONObject data = new JSONObject();
        data.put("yesNoOptions", SfWitnessNoticeYesNo.options());
        data.put("witnessStatusOptions", SfInternalWitnessResult.options().stream().filter(item -> item.value() == SfInternalWitnessResult.FIRST_PASS.getCode()
                || item.value() == SfInternalWitnessResult.NON_FIRST_PASS.getCode()).toList());
        data.put("defaultIsOverPoint", SfWitnessNoticeYesNo.NO.getCode());
        data.put("reNotifyDefault", SfWitnessNoticeYesNo.NO.getCode());
        data.put("reNotifyOptions", SfWitnessNoticeYesNo.options(SfWitnessNoticeYesNo.YES, SfWitnessNoticeYesNo.NO));
        data.put("participationDefault", SfWitnessNoticeParticipation.PARTICIPATE.getCode());
        data.put("participationOptions", SfWitnessNoticeParticipation.options());
        data.put("statusOptions", SfWitnessNoticeStatus.options());
        data.put("terminalStatuses", SfWitnessNoticeStatus.terminalStatuses());
        JSONArray stageOptions = SfWitnessNoticeStage.options();
        Map<Integer, String> labels = stageLabels(nodes);
        for (int i = 0; i < stageOptions.size(); i++)
        {
            JSONObject option = stageOptions.getJSONObject(i);
            option.put("label", labels.get(option.getInteger("value")));
        }
        data.put("stageOptions", stageOptions);
        data.put("productTypeOptions", options(new Object[][] { { "常规", 0 }, { "核电", 1 } }));
        data.put("menuId", com.liangyu.system.service.BusinessFormMenuService.resolve(BusinessFormKey.fromCode(formKey())));
        data.put("formKey", formKey());
        data.put("dictTypes", Map.of("workArea", WORK_AREA_DICT,
                "planProcess", PLAN_PROCESS_DICT, "witnessPoint", WITNESS_POINT_DICT));
        data.put("planProcessOptions", dictOptions(PLAN_PROCESS_DICT));
        data.put("witnessPointOptions", dictOptions(WITNESS_POINT_DICT));
        data.put("workAreaOptions", dictOptions(WORK_AREA_DICT));
        data.put("witnessResultOptions", options(new Object[][] { { "合格", 1 }, { "不合格", 2 } }));
        data.put("auditResultOptions", options(new Object[][] { { "通过", 1 }, { "退回", 2 } }));
        return data;
    }

    @Override
    // 同页状态文案与办理资格共用当前事务的配置读取；草稿兼容原有惰性发布，不设只读事务。
    @Transactional
    public List<SfWitnessNotice> selectWitnessNoticeList(SfWitnessNotice notice)
    {
        normalizeQuery(notice);
        notice.setCategoryType(SupplierBusinessScope.scope());
        Long userId = SecurityUtils.getUserId();
        notice.getParams().remove("supplementViewerId");
        if (dynamicPermissionService != null && dynamicPermissionService.isWitnessSupplementOnlyViewer(userId))
            notice.getParams().put("supplementViewerId", userId);
        List<SfWitnessNotice> rows = witnessNoticeMapper.selectWitnessNoticeList(notice);
        Map<Integer, String> labels = stageLabels(readEnabledNodesOrEmpty());
        for (SfWitnessNotice row : rows)
        {
            fillLabels(row, labels);
        }
        Runnable fillPermissions = () -> rows.stream().collect(java.util.stream.Collectors.groupingBy(this::formKey))
                .forEach((key, members) -> workflowInstanceService.fillWorkflowListPermissions(key, members, userId,
                        SfWitnessNotice::getWorkflowInstanceId, this::isTerminal, SfWitnessNotice::setCanOperate));
        List<Long> instances = rows.stream().map(SfWitnessNotice::getWorkflowInstanceId).filter(Objects::nonNull).distinct().toList();
        if (!instances.isEmpty()) workflowInstanceService.withWorkflowReadSnapshot(instances, () -> {
            fillPermissions.run();
            for (SfWitnessNotice row : rows)
            {
                row.setCanEditProjectManagerSupplement(canEditSupplement(row, userId));
                fillProjectManagerInvitation(row, userId);
            }
            return null;
        });
        if (instances.isEmpty()) fillPermissions.run();
        return rows;
    }

    @Override
    public List<SfWitnessNoticeExportVo> selectWitnessNoticeExportList(SfWitnessNotice notice)
    {
        List<SfWitnessNoticeExportVo> rows = new ArrayList<>();
        for (SfWitnessNotice item : selectWitnessNoticeList(notice))
        {
            SfWitnessNoticeExportVo row = new SfWitnessNoticeExportVo();
            row.setNoticeNo(item.getNoticeNo());
            row.setProductTypeLabel(item.getProductTypeLabel());
            row.setComponentName(item.getComponentName());
            row.setSupplierName(item.getSupplierName());
            row.setCustomerWitnessLabel(item.getCustomerWitnessLabel());
            row.setWitnessDate(item.getWitnessDate());
            row.setProgress(item.getProgress());
            row.setStageLabel(item.getStageLabel());
            row.setStatusLabel(item.getStatusLabel());
            rows.add(row);
        }
        return rows;
    }

    /**
     * 按见证通知当前可见列导出全部匹配或所选记录。
     *
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    @Override
    public void exportCurrentView(HttpServletResponse response, SfWitnessNoticeCurrentViewExportRequest request)
    {
        validateCurrentViewRequest(request);
        List<CurrentViewExcelExporter.Column<SfWitnessNotice>> columns = resolveCurrentViewColumns(
            request.getView().getColumns(), currentViewRegistry());
        columns = currentViewExportColumnTitleResolver.resolve(
            request.getView().getTableName(), columns);
        List<SfWitnessNotice> rows = resolveCurrentViewNotices(request);
        if (rows.isEmpty())
        {
            throw badRequest(CurrentViewExportScope.ALL.equals(request.getScope())
                ? "当前筛选条件下没有可导出的见证通知" : "请选择要导出的见证通知");
        }
        CurrentViewExcelExporter.export(response, rows, columns, "见证通知当前列表",
            "见证通知当前列表.xlsx");
    }

    /** 校验见证通知当前视图的结构、表格标识、筛选枚举和排序参数。 */
    private void validateCurrentViewRequest(SfWitnessNoticeCurrentViewExportRequest request)
    {
        if (request == null)
        {
            throw badRequest("导出参数不能为空");
        }
        request.assertNoUnknownFields();
        if (request.getScope() == null)
        {
            throw badRequest("导出范围必须为 ALL 或 SELECTED");
        }
        if (request.getView() == null || StringUtils.isBlank(trimToNull(request.getView().getTableName())))
        {
            throw badRequest("当前视图表格标识不能为空");
        }
        if (!(SupplierBusinessScope.supplier() ? "plan-supplier-witness-notice" : "plan-witness-notice").equals(request.getView().getTableName().trim()))
        {
            throw badRequest("当前接口不支持表格标识：" + request.getView().getTableName());
        }
        if (request.getView().getColumns() == null || request.getView().getColumns().isEmpty())
        {
            throw badRequest("当前视图至少保留一个可导出业务列");
        }
        validateRange(request.getCustomerWitness(), 0, 1, "客户见证筛选值不正确");
        normalizeProductTypeFilter(request.getProductType(), request.getIsNuclear());
        validateRange(request.getStage(), STAGE_ENTRY, STAGE_COMPLETED, "阶段筛选值不正确");
        validateRange(request.getStatus(), STATUS_DRAFT, STATUS_UNQUALIFIED, "状态筛选值不正确");
        if (StringUtils.isBlank(trimToNull(request.getOrderByColumn()))
                && StringUtils.isNotBlank(trimToNull(request.getIsAsc())))
        {
            throw badRequest("排序方向必须与排序字段同时提交");
        }
    }

    /** 导出请求的日期是字符串；非法日期明确报错，避免静默丢弃筛选后导出超出预期的数据。 */
    private Date parseExportDate(String value, String label)
    {
        String text = trimToNull(value);
        if (text == null) return null;
        Date parsed = DateUtils.parseDate(text);
        if (parsed == null) throw badRequest(label + "格式不正确");
        return parsed;
    }

    /** 按全部或所选范围查询见证通知，并保留 Mapper 返回的当前列表数据库排序。 */
    private List<SfWitnessNotice> resolveCurrentViewNotices(SfWitnessNoticeCurrentViewExportRequest request)
    {
        SfWitnessNotice query = new SfWitnessNotice();
        query.getParams().put("exportSummary", Boolean.TRUE);
        List<Long> selectedIds = List.of();
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            selectedIds = normalizeSelectedNoticeIds(request.getNoticeIds());
            query.setNoticeIds(selectedIds.stream().map(String::valueOf).collect(Collectors.joining(",")));
        }
        else
        {
            query.setNoticeNo(trimToNull(request.getNoticeNo()));
            query.setComponentName(trimToNull(request.getComponentName()));
            query.setSupplierName(trimToNull(request.getSupplierName()));
            query.setCustomerWitness(request.getCustomerWitness());
            query.setProductType(normalizeProductTypeFilter(request.getProductType(), request.getIsNuclear()));
            query.setStage(request.getStage());
            query.setStatus(request.getStatus());
            query.setBeginCreateTime(parseExportDate(request.getBeginCreateTime(), "开始创建时间"));
            query.setEndCreateTime(parseExportDate(request.getEndCreateTime(), "结束创建时间"));
            query.setFilter(trimToNull(request.getFilter()));
        }
        applyCurrentViewOrder(query, request.getOrderByColumn(), request.getIsAsc());

        List<SfWitnessNotice> queried = selectWitnessNoticeList(query);
        List<SfWitnessNotice> notices = queried == null ? new ArrayList<>() : new ArrayList<>(queried);
        if (CurrentViewExportScope.SELECTED.equals(request.getScope()))
        {
            Set<Long> foundNoticeIds = new HashSet<>();
            for (SfWitnessNotice notice : notices)
            {
                if (notice != null && notice.getNoticeId() != null)
                {
                    foundNoticeIds.add(notice.getNoticeId());
                }
            }
            for (Long noticeId : selectedIds)
            {
                if (!foundNoticeIds.contains(noticeId))
                {
                    throw badRequest("见证通知ID " + noticeId + " 不存在或不可导出");
                }
            }
        }
        return notices;
    }

    /** 校验当前列表排序字段和方向，并写入仅供 Mapper 使用的固定白名单参数。 */
    private void applyCurrentViewOrder(SfWitnessNotice query, String orderByColumn, String isAsc)
    {
        String requestedColumn = trimToNull(orderByColumn);
        if (requestedColumn == null)
        {
            return;
        }
        if (!SupplierBusinessScope.supplier() && List.of("supplierName", "supplierContact", "supplierPhone").contains(requestedColumn))
            throw badRequest("厂内通知列表不支持排序字段：" + requestedColumn);
        String normalizedColumn = switch (requestedColumn)
        {
            case "noticeNo", "productType", "componentName", "supplierName",
                    "customerWitness", "witnessDate", "progress", "stage", "status",
                    "jobNo", "projectName", "planBasis", "planProcess", "witnessPoint",
                    "plannedWitnessDate", "noticeDays", "noticeDate", "workArea", "serialNo",
                    "supplierContact", "supplierPhone", "customerAttendDate",
                    "witnessResult", "auditResult", "currentNodeName", "currentAssigneeName",
                    "createBy", "createTime", "remark", "updateBy", "updateTime" -> requestedColumn;
            default -> throw badRequest("当前列表不支持排序字段：" + orderByColumn);
        };

        String direction = trimToNull(isAsc);
        boolean descending = "descending".equalsIgnoreCase(direction) || "desc".equalsIgnoreCase(direction);
        if (direction != null && !descending && !"ascending".equalsIgnoreCase(direction)
                && !"asc".equalsIgnoreCase(direction))
        {
            throw badRequest("当前列表不支持排序方向：" + isAsc);
        }
        query.getParams().put("exportOrderByColumn", normalizedColumn);
        query.getParams().put("exportDescending", descending);
    }

    /** 校验并规范化所选见证通知ID，禁止空值、非正数和重复值。 */
    private List<Long> normalizeSelectedNoticeIds(List<Long> noticeIds)
    {
        if (noticeIds == null || noticeIds.isEmpty())
        {
            throw badRequest("请选择要导出的见证通知");
        }
        LinkedHashSet<Long> normalized = new LinkedHashSet<>();
        for (Long noticeId : noticeIds)
        {
            if (noticeId == null || noticeId <= 0)
            {
                throw badRequest("见证通知ID必须为正整数");
            }
            if (!normalized.add(noticeId))
            {
                throw badRequest("见证通知ID存在重复值：" + noticeId);
            }
        }
        return new ArrayList<>(normalized);
    }

    /** 注册见证通知当前列表允许导出的业务列及页面显示值。 */
    private Map<String, CurrentViewExcelExporter.Column<SfWitnessNotice>> currentViewRegistry()
    {
        Map<String, CurrentViewExcelExporter.Column<SfWitnessNotice>> registry = new LinkedHashMap<>();
        registry.put("noticeNo", registeredColumn("noticeNo", "通知单编号", 190, SfWitnessNotice::getNoticeNo));
        registry.put("productType", registeredColumn("productType", "产品类型", 120,
            SfWitnessNotice::getProductTypeLabel));
        registry.put("componentName", registeredColumn("componentName", "部件名称", 180,
            SfWitnessNotice::getComponentName));
        registry.put("supplierName", registeredColumn("supplierName", "供方名称", 180,
            SfWitnessNotice::getSupplierName));
        registry.put("customerWitness", registeredColumn("customerWitness", "客户见证", 110,
            notice -> currentViewText(notice.getCustomerWitnessLabel())));
        registry.put("witnessDate", registeredColumn("witnessDate", "见证日期", 130,
            notice -> formatCurrentViewDate(notice.getWitnessDate())));
        registry.put("progress", registeredColumn("progress", "进度", 160, SfWitnessNotice::getProgress));
        registry.put("stage", registeredColumn("stage", "当前阶段", 190, SfWitnessNotice::getStageLabel));
        registry.put("status", registeredColumn("status", "状态", 120, SfWitnessNotice::getStatus));
        registry.put("jobNo", registeredColumn("jobNo", "项目工号", 150, SfWitnessNotice::getJobNo));
        registry.put("projectName", registeredColumn("projectName", "项目名称", 180, SfWitnessNotice::getProjectName));
        registry.put("planBasis", registeredColumn("planBasis", "计划依据类型", 150, SfWitnessNotice::getPlanBasis));
        registry.put("planProcess", registeredColumn("planProcess", "工序名称", 180, SfWitnessNotice::getPlanProcess));
        registry.put("witnessPoint", registeredColumn("witnessPoint", "见证点", 220, SfWitnessNotice::getWitnessPoint));
        registry.put("plannedWitnessDate", registeredColumn("plannedWitnessDate", "计划见证日期", 140,
            notice -> formatCurrentViewDate(notice.getPlannedWitnessDate())));
        registry.put("noticeDays", registeredColumn("noticeDays", "提前通知天数", 120, SfWitnessNotice::getNoticeDays));
        registry.put("noticeDate", registeredColumn("noticeDate", "提前通知日期", 140,
            notice -> formatCurrentViewDate(notice.getNoticeDate())));
        registry.put("workArea", registeredColumn("workArea", "工区", 130, SfWitnessNotice::getWorkArea));
        registry.put("serialNo", registeredColumn("serialNo", "序号", 100, SfWitnessNotice::getSerialNo));
        registry.put("supplierContact", registeredColumn("supplierContact", "供方联系人", 130, SfWitnessNotice::getSupplierContact));
        registry.put("supplierPhone", registeredColumn("supplierPhone", "供方联系电话", 140, SfWitnessNotice::getSupplierPhone));
        registry.put("customerAttendDate", registeredColumn("customerAttendDate", "客户参加日期", 140,
            notice -> formatCurrentViewDate(notice.getCustomerAttendDate())));
        registry.put("witnessResult", registeredColumn("witnessResult", "见证结果", 140, SfWitnessNotice::getWitnessResult));
        registry.put("auditResult", registeredColumn("auditResult", "审核结果", 140, SfWitnessNotice::getAuditResult));
        registry.put("currentNodeName", registeredColumn("currentNodeName", "当前节点", 160, SfWitnessNotice::getCurrentNodeName));
        registry.put("currentAssigneeName", registeredColumn("currentAssigneeName", "当前办理人", 140, SfWitnessNotice::getCurrentAssigneeName));
        registry.put("createBy", registeredColumn("createBy", "创建人", 130, SfWitnessNotice::getCreateBy));
        registry.put("createTime", registeredColumn("createTime", "创建时间", 180,
            notice -> formatCurrentViewDate(notice.getCreateTime())));
        registry.put("remark", registeredColumn("remark", "备注", 240, SfWitnessNotice::getRemark));
        registry.put("updateBy", registeredColumn("updateBy", "更新人", 130, SfWitnessNotice::getUpdateBy));
        registry.put("updateTime", registeredColumn("updateTime", "更新时间", 180,
            notice -> formatCurrentViewDate(notice.getUpdateTime())));
        if (!SupplierBusinessScope.supplier())
        {
            registry.remove("supplierName");
            registry.remove("supplierContact");
            registry.remove("supplierPhone");
        }
        return registry;
    }

    /** 创建服务端固定标题、默认宽度和值提取函数绑定的注册列。 */
    private <T> CurrentViewExcelExporter.Column<T> registeredColumn(String key, String title, int width,
            Function<T, Object> extractor)
    {
        return new CurrentViewExcelExporter.Column<>(key, title, width, extractor);
    }

    /** 按前端最终列顺序解析白名单列，并校验重复列和列宽。 */
    private <T> List<CurrentViewExcelExporter.Column<T>> resolveCurrentViewColumns(
            List<ExportViewColumn> requested, Map<String, CurrentViewExcelExporter.Column<T>> registry)
    {
        List<CurrentViewExcelExporter.Column<T>> resolved = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ExportViewColumn requestColumn : requested)
        {
            if (requestColumn == null || StringUtils.isBlank(trimToNull(requestColumn.getColumnKey())))
            {
                throw badRequest("当前视图存在空列标识");
            }
            String columnKey = requestColumn.getColumnKey().trim();
            if (!seen.add(columnKey))
            {
                throw badRequest("当前视图存在重复列：" + columnKey);
            }
            CurrentViewExcelExporter.Column<T> registered = registry.get(columnKey);
            if (registered == null)
            {
                throw badRequest("当前视图包含未注册或不可导出的列：" + columnKey);
            }
            Integer requestedWidth = requestColumn.getWidth();
            if (requestedWidth != null && (requestedWidth < 80 || requestedWidth > 2000))
            {
                throw badRequest("列宽必须在80到2000像素之间：" + columnKey);
            }
            int width = requestedWidth == null ? registered.width() : requestedWidth;
            resolved.add(new CurrentViewExcelExporter.Column<>(registered.key(), registered.title(), width,
                registered.valueExtractor()));
        }
        return resolved;
    }

    /** 校验可选整数筛选范围。 */
    private void validateRange(Integer value, int min, int max, String message)
    {
        if (value != null && (value < min || value > max))
        {
            throw badRequest(message);
        }
    }

    /** 将页面以短横线展示的空文本转换为相同导出值。 */
    private String currentViewText(String value)
    {
        return StringUtils.isEmpty(value) ? "-" : value;
    }

    /** 将见证日期转换为当前列表使用的日期格式。 */
    private String formatCurrentViewDate(Date value)
    {
        return value == null ? "-" : DateUtils.parseDateToStr("yyyy-MM-dd", value);
    }

    /** 创建统一的HTTP 400导出参数异常。 */
    private ServiceException badRequest(String message)
    {
        return new ServiceException(message, HttpStatus.BAD_REQUEST);
    }

    @Override
    public List<SfWitnessNoticeCandidatePlan> selectCandidateWitnessPlanList(SfWitnessNoticeCandidatePlan plan)
    {
        normalizeCandidate(plan);
        SfWitnessNoticeCandidatePlan query = plan == null ? new SfWitnessNoticeCandidatePlan() : plan;
        query.getParams().put("supplierScope", SupplierBusinessScope.supplier());
        query.getParams().put("candidatePlanStatus", SupplierBusinessScope.supplier()
                ? SfSupplierWitnessPlanStatus.NOTICE_READY.getCode() : SfInternalWitnessPlanStatus.NOTICE_READY.getCode());
        return witnessNoticeMapper.selectCandidateWitnessPlanList(query);
    }

    /** 两个详情入口共用本次事务会话，避免整批组装反复读取同一实例、任务及权限。 */
    @Override
    @Transactional
    public SfWitnessNotice selectWitnessNoticeById(Long noticeId, Long userId)
    {
        return selectWitnessNoticeById(noticeId, userId, true);
    }

    /** 单张只读入口跳过整批成员及动作交集，写操作仍独立校验完整批次。 */
    @Override
    // 草稿判权沿用原有配置快照惰性发布能力，不设 readOnly；已有写事务仍直接复用。
    @Transactional
    public SfWitnessNotice selectWitnessNoticeById(Long noticeId, Long userId, boolean expandBatch)
    {
        if (batchWriteNotices.get() != null && batchWriteNotices.get().containsKey(noticeId))
            return batchWriteNotices.get().get(noticeId);
        SfWitnessNotice stored = requireExisting(noticeId);
        requireSupplementView(stored, userId);
        if (expandBatch && !Boolean.TRUE.equals(stored.getHistoricalVersion()) && stored.getBatchId() != null && !WitnessNoticeBatchContext.active())
            return expandBatchNotice(stored, userId);
        if (stored.getWorkflowInstanceId() == null) return noticeDetail(stored, userId, null);
        // 普通详情也按单次实时 SQL 读取流程事实，保留完整标签和权限装配。
        return workflowInstanceService.withWorkflowReadSnapshot(List.of(stored.getWorkflowInstanceId()),
                () -> noticeDetail(stored, userId, null));
    }

    /** 批量查询与普通查询共用详情装配，避免减少查询时丢失逐单字段或改变权限规则。 */
    private SfWitnessNotice noticeDetail(SfWitnessNotice stored, Long userId, Map<Long, SfInternalWitnessPlan> sources)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        // 事务内主键查询可能复用 MyBatis 缓存对象；独立组装详情，避免批次明细引用外层自身。
        BeanUtils.copyProperties(stored, notice,
                "batchItems", "batchRuntimeActions", "batchBlockedReason");
        fillSourcePlanText(notice, sources);
        fillLedgerSupervisor(notice);
        enrichWorkflowSummary(notice);
        // 先确定实例真实阶段，再生成文案，避免旧业务阶段与完成节点名称混用。
        fillLabels(notice, stageLabels(notice.getWorkflowNodes()));
        notice.setCanOperate(canOperate(notice, userId));
        notice.setCanEditProjectManagerSupplement(canEditSupplement(notice, userId));
        fillProjectManagerInvitation(notice, userId);
        notice.setCanTerminate(canTerminate(notice, userId));
        notice.setCanWithdraw(canWithdraw(notice, userId));
        return notice;
    }

    /**
     * 按项目工号从监造协议台账带出监理人及联系方式，供客户出席节点展示和空值预填。
     * 台账监理为 / 分隔文本：历史 userId 直接取启用账号；姓名仅在启用账号昵称唯一相同时关联，
     * 否则只带姓名，由前端提示重新选择，避免错配电子签名。
     */
    private void fillLedgerSupervisor(SfWitnessNotice notice)
    {
        String jobNo = trim(notice.getJobNo());
        if (StringUtils.isEmpty(jobNo) || supervisionAgreementMapper == null)
        {
            return;
        }
        SfSupervisionAgreement agreement = supervisionAgreementMapper.selectCurrentSupervisionAgreementByJobNo(jobNo);
        if (agreement == null)
        {
            return;
        }
        JSONArray attendees = new JSONArray();
        Set<String> seen = new HashSet<>();
        String supervisors = agreement.getSupervisors() == null ? "" : agreement.getSupervisors();
        for (String part : supervisors.split("/"))
        {
            String token = part.trim();
            if (token.isEmpty())
            {
                continue;
            }
            SysUser user = token.matches("\\d+") ? activeUserById(Long.valueOf(token)) : activeUserByNickName(token);
            if (user == null && token.matches("\\d+"))
            {
                continue;
            }
            JSONObject person = new JSONObject();
            person.put("name", user == null ? token : trim(user.getNickName()));
            if (user != null)
            {
                person.put("userId", user.getUserId());
            }
            if (seen.add(user == null ? "n:" + token : "u:" + user.getUserId()))
            {
                attendees.add(person);
            }
        }
        JSONObject ledger = new JSONObject();
        ledger.put("agreementId", agreement.getAgreementId());
        ledger.put("supervisorParty", trim(agreement.getSupervisorParty()));
        ledger.put("supervisorContact", trim(agreement.getSupervisorContact()));
        ledger.put("attendees", attendees);
        notice.setLedgerSupervisor(ledger);
    }

    private SysUser activeUserById(Long userId)
    {
        SysUser user = userMapper == null ? null : userMapper.selectUserById(userId);
        return isActiveUser(user) ? user : null;
    }

    private SysUser activeUserByNickName(String nickName)
    {
        if (userMapper == null)
        {
            return null;
        }
        SysUser query = new SysUser();
        query.setStatus("0");
        query.setActiveFlag("Y");
        query.setFilter(nickName);
        query.getParams().put("optionPageSize", 20);
        query.getParams().put("optionOffset", 0L);
        List<SysUser> matches = userMapper.selectUserOptionMatches(query).stream()
                .filter(user -> nickName.equals(trim(user.getNickName())))
                .toList();
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private boolean isActiveUser(SysUser user)
    {
        return user != null && "0".equals(user.getDelFlag()) && "0".equals(user.getStatus())
                && "Y".equals(user.getActiveFlag());
    }

    @Override
    // 历史聚合在本次查询内复用实例读取，保留任务、日志、沟通记录的原有校验。
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public JSONObject selectWorkflowHistory(Long noticeId)
    {
        SfWitnessNotice notice = requireExisting(noticeId);
        if (dynamicPermissionService != null) requireSupplementView(notice, SecurityUtils.getUserId());
        JSONObject result = new JSONObject();
        JSONArray rounds = new JSONArray();
        result.put("rounds", rounds);
        if (notice.getWorkflowInstanceId() == null)
        {
            result.put("logs", new JSONArray());
            return result;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        result.put("instanceStartTime", instance.getCreateTime());
        result.put("instanceEndTime", instance.getUpdateTime());
        result.put("logs", workflowInstanceService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        result.put("messages", workflowInstanceService.selectWorkflowMessagesByInstanceId(instance.getInstanceId(), null));
        Map<Integer, JSONObject> grouped = new LinkedHashMap<>();
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                JSONObject group = grouped.computeIfAbsent(task.getNodeRound(), key -> workflowRound(task));
                group.getJSONArray("tasks").add(workflowTask(task));
            }
        }
        WorkflowHistoryRoundSupport.applySignModes(grouped.values(), instance, tasks);
        rounds.addAll(grouped.values());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice createFromInternalPlan(Long planId, String operName, Long userId)
    {
        if (sourceIsBatch(planId))
            return createBatchNotices(planId, null, false, false, operName, userId);
        SfInternalWitnessPlan source = requireLockedInternalPlan(planId);
        SfWitnessNotice exists = witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(planId);
        if (exists != null)
        {
            throw new ServiceException("已有进行中的见证通知单，不能再次发起");
        }
        if (witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(planId) != null)
        {
            throw new ServiceException("该厂内见证计划已发起过通知单，请使用再开通知单");
        }
        SysWorkflowInstance sourceInstance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                INTERNAL_FORM_KEY, planId);
        if (sourceInstance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(sourceInstance.getInstanceStatus()))
        {
            return createFromInternalPlanWorkflowTask(source, sourceInstance, operName, userId);
        }
        requireCreatePlanStatus(source);
        SfWitnessNotice notice = insertFromInternalPlan(source, operName);
        reconcileLockedInternalPlanNoticeState(source, operName);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    /**
     * 历史通知保持创建时快照；重开在计划行锁内重新读取计划当前值。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice reopenFromInternalPlan(Long planId, String operName, Long userId)
    {
        if (sourceIsBatch(planId))
            return createBatchNotices(planId, null, false, true, operName, userId);
        SfInternalWitnessPlan source = requireLockedInternalPlan(planId);
        if (witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(planId) != null)
        {
            throw new ServiceException("已有进行中的见证通知单，不能再次发起");
        }
        requireReopenPlanStatus(source);
        SfWitnessNotice latest = witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(planId);
        if (latest == null)
        {
            throw new ServiceException("该厂内见证计划从未发起过通知单，请使用发通知单");
        }
        if (!Integer.valueOf(STATUS_CLOSED).equals(latest.getStatus())
                && !Integer.valueOf(STATUS_TERMINATED).equals(latest.getStatus()))
        {
            throw new ServiceException("最新见证通知单尚未结束，不能再次发起");
        }
        // 兼容历史关闭数据：只释放技术唯一键，不修改旧通知的业务快照。
        witnessNoticeMapper.releaseTerminalInternalPlanActiveKeys(planId);
        SfWitnessNotice notice = insertFromInternalPlan(source, operName);
        reconcileLockedInternalPlanNoticeState(source, operName);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice createFromInternalPlanWorkflowTask(Long planId, SfWitnessNotice incoming,
            String operName, Long userId)
    {
        if (sourceIsBatch(planId))
            return createBatchNotices(planId, incoming, false, false, operName, userId);
        SfInternalWitnessPlan source = requireLockedInternalPlan(planId);
        // 来源业务行先锁定，流程实例与任务在同一事务内复验、集中写入；通知创建失败仍整体回滚。
        SfWitnessNotice notice = workflowInstanceService.withLockedWorkflowInstance(INTERNAL_FORM_KEY,
                source.getWorkflowInstanceId(), userId, () -> {
                    SysWorkflowInstance instance = requireInternalWorkflowTask(source, userId);
                    SfWitnessNotice created = insertWorkflowTaskEntry(source, incoming, operName);
                    workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), currentNodeIndex(instance),
                            WorkflowAction.GENERATE_NOTICE.getCode(), userId, operName, null, operName);
                    return created;
                });
        reconcileLockedInternalPlanNoticeState(source, operName);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    /** 打开待办只准备表单，既不占用单号，也不改变来源任务或关联状态。 */
    @Override
    public JSONObject prepareFromInternalPlanWorkflowTask(Long planId, String operName, Long userId)
    {
        if (sourceIsBatch(planId)) return prepareBatchNotices(planId, operName, userId, false);
        SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanById(planId);
        boolean reopen = WitnessNoticeBatchContext.active()
                && witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(planId) != null;
        if (reopen) requireReopenPlanStatus(source);
        else if (WitnessNoticeBatchContext.active())
        {
            SysWorkflowInstance sourceInstance = workflowInstanceService.selectWorkflowInstanceByBusiness(INTERNAL_FORM_KEY, planId);
            if (sourceInstance == null || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(sourceInstance.getInstanceStatus()))
                requireCreatePlanStatus(source); // 整批草稿删除后，已办结的来源流程不再伪造第二次建单待办。
            else requireInternalWorkflowTask(source, userId);
        }
        else requireInternalWorkflowTask(source, userId);
        SfWitnessNotice notice = inheritSource(source);
        notice.setBatchReopen(reopen);
        notice.setInternalPlanId(planId);
        notice.setCreateBy(operName);
        fillSourcePlanText(notice);
        JSONObject context;
        try
        {
            context = workflowInstanceService.prepareUnstartedWorkflow(formKey(), userId, true);
        }
        catch (ServiceException error)
        {
            // 停用或缺少配置仍能保存普通草稿；默认文档模板不能授予提交权限。
            context = new JSONObject();
            context.put("nodes", readNodes(workflowConfigService.buildWorkflowConfigDraft(
                    com.liangyu.system.service.BusinessFormMenuService.resolve(BusinessFormKey.WITNESS_NOTICE)).getConfigJson()));
            context.put("canOperate", false);
            context.put("runtimeActions", disabledSubmitRuntime(error.getMessage()));
        }
        JSONArray nodes = context.getJSONArray("nodes");
        notice.setWorkflowNodes(workflowNodes(nodes));
        notice.setCanOperate(context.getBoolean("canOperate"));
        enrichWorkflowButtons(notice, nodes, 0);
        if (!nodes.isEmpty())
        {
            notice.setCurrentNodeCode(nodes.getJSONObject(0).getString("nodeCode"));
            JSONArray assignees = nodes.getJSONObject(0).getJSONArray("assignees");
            if (assignees != null)
            {
                List<Long> ids = new ArrayList<>();
                List<String> names = new ArrayList<>();
                for (int i = 0; i < assignees.size(); i++)
                {
                    JSONObject person = assignees.getJSONObject(i);
                    ids.add(person.getLong("userId"));
                    names.add(firstNotBlank(person.getString("nickName"), person.getString("userName")));
                }
                notice.setCurrentAssigneeIds(ids);
                notice.setCurrentAssigneeName(String.join("、", names));
            }
        }
        fillLabels(notice, stageLabels(nodes));
        JSONObject result = new JSONObject();
        result.put("notice", notice);
        result.put("runtimeActions", context.getJSONObject("runtimeActions"));
        result.put("firstNodeHasAssignees", context.getBoolean("firstNodeHasAssignees"));
        JSONObject meta = witnessNoticeOptions(nodes);
        meta.put("firstNodeHasAssignees", context.getBoolean("firstNodeHasAssignees"));
        meta.put("initialCanOperate", context.getBoolean("canOperate"));
        result.put("meta", meta);
        return result;
    }

    private JSONObject disabledSubmitRuntime(String reason)
    {
        JSONObject action = new JSONObject();
        action.put("code", "submit");
        action.put("label", "提交");
        action.put("visible", true);
        action.put("enabled", false);
        action.put("disabledReason", reason);
        JSONArray actions = new JSONArray();
        actions.add(action);
        JSONObject runtime = new JSONObject();
        runtime.put("actions", actions);
        return runtime;
    }

    /** 未落库通知不借用来源计划ID充当通知业务ID。 */
    @Override
    public JSONObject previewInternalPlanWorkflowTaskSubmit(Long planId, Long userId)
    {
        if (sourceIsBatch(planId))
        {
            List<SfInternalWitnessPlan> plans = batchSourcePlans(planId, false);
            JSONObject result = null;
            for (SfInternalWitnessPlan plan : plans)
            {
                JSONObject next = WitnessNoticeBatchContext.run(() -> {
                    if (witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(plan.getPlanId()) != null)
                    {
                        requireReopenPlanStatus(plan);
                        return workflowInstanceService.previewWitnessNoticeStartSubmit(plan.getJobNo(), userId);
                    }
                    SysWorkflowInstance sourceInstance = workflowInstanceService.selectWorkflowInstanceByBusiness(INTERNAL_FORM_KEY, plan.getPlanId());
                    if (sourceInstance == null || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(sourceInstance.getInstanceStatus()))
                    {
                        requireCreatePlanStatus(plan);
                        return workflowInstanceService.previewWitnessNoticeStartSubmit(plan.getJobNo(), userId);
                    }
                    return previewInternalPlanWorkflowTaskSubmit(plan.getPlanId(), userId);
                });
                if (result != null && !batchPreviewState(result).equals(batchPreviewState(next)))
                    throw new ServiceException("整批下一节点或办理人不一致，不能批量提交");
                result = next;
            }
            return result;
        }
        SfInternalWitnessPlan plan = witnessNoticeMapper.selectInternalWitnessPlanById(planId);
        requireInternalWorkflowTask(plan, userId);
        return workflowInstanceService.previewWitnessNoticeStartSubmit(plan.getJobNo(), userId);
    }

    /** 两个流程的写入同事务提交；任一权限、必填或推进失败都不能留下半张通知。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice submitFromInternalPlanWorkflowTask(Long planId, SfWitnessNotice incoming,
            String operName, Long userId)
    {
        if (sourceIsBatch(planId))
            return createBatchNotices(planId, incoming, true, false, operName, userId);
        SfInternalWitnessPlan source = requireLockedInternalPlan(planId);
        SysWorkflowInstance instance = requireInternalWorkflowTask(source, userId);
        SfWitnessNotice notice = insertWorkflowTaskEntry(source, incoming, operName);
        SfWitnessNotice submitted = submitWitnessNotice(notice.getNoticeId(), notice, operName, userId, true);
        finishInternalWorkflowTask(source, instance, userId, operName);
        return submitted;
    }

    /** 来源待办权限独立于通知首节点权限，且所有写入前必须重新校验。 */
    private SysWorkflowInstance requireInternalWorkflowTask(SfInternalWitnessPlan source, Long userId)
    {
        if (source == null) throw new ServiceException("厂内见证计划不存在");
        if (witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(source.getPlanId()) != null)
            throw new ServiceException("已有进行中的见证通知单，不能再次发起");
        requireCandidatePlanStatus(source);
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceByBusiness(
                INTERNAL_FORM_KEY, source.getPlanId());
        if (instance == null || !Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus()))
            throw new ServiceException("厂内见证计划当前没有可办理的待发通知单流程任务");
        requireInternalNoticeNode(instance, userId);
        return instance;
    }

    /** 仅接收通知首节点可编辑字段；来源身份、后续节点、流程和审计字段全部由后端确定。 */
    private SfWitnessNotice insertWorkflowTaskEntry(SfInternalWitnessPlan source, SfWitnessNotice incoming, String operName)
    {
        SfWitnessNotice notice = inheritSource(source);
        if (incoming != null)
        {
            notice.setCategoryType(SupplierBusinessScope.scope());
            notice.setProductType(incoming.getProductType());
            notice.setComponentName(incoming.getComponentName());
            notice.setJobNo(incoming.getJobNo());
            if (SupplierBusinessScope.supplier()) notice.setSupplierName(incoming.getSupplierName());
            notice.setWitnessPoint(incoming.getWitnessPoint());
            notice.setPlanProcess(incoming.getPlanProcess());
            notice.setWitnessDate(incoming.getWitnessDate());
            notice.setNoticeDate(incoming.getNoticeDate());
            notice.setWorkArea(incoming.getWorkArea());
            JSONObject form = parseJsonObject(incoming.getFormJson(), "见证通知表单");
            form.keySet().retainAll(Set.of("witnessLocation", "onsiteContacts", "mqcpNo", "contactPhone",
                    "witnessEndDate", "noticeOffsetDays", "projectManagerUserId", "projectManagerUserName"));
            notice.setFormJson(preserveMqcpForm(form.toJSONString(), notice.getFormJson()));
            JSONArray attachments = JSON.parseArray(notice.getAttachmentJson());
            attachments.removeIf(value -> value instanceof JSONObject item && "notice_entry".equals(item.getString("sectionKey")));
            if (incoming.getAttachmentJson() != null)
            {
                JSONArray uploaded = JSON.parseArray(normalizeJsonArray(incoming.getAttachmentJson(), "附件信息"));
                for (int i = 0; i < uploaded.size(); i++)
                {
                    JSONObject item = uploaded.getJSONObject(i);
                    if (item != null && "notice_entry".equals(item.getString("sectionKey"))) attachments.add(item);
                }
            }
            notice.setAttachmentJson(attachments.toJSONString());
            notice.setWorkflowOpinion(incoming.getWorkflowOpinion());
            notice.setAdditionalTargetAssigneeIds(incoming.getAdditionalTargetAssigneeIds());
        }
        notice.setInternalPlanId(source.getPlanId());
        notice.setActiveKey("IWP:" + source.getPlanId());
        notice.setCreateBy(operName);
        normalize(notice);
        notice.setNoticeNo(formCodeService.nextCode(formKey(notice), operName));
        initializeNewProjectManager(notice);
        witnessNoticeMapper.insertWitnessNotice(notice);
        return notice;
    }

    /** 保存草稿和直接提交都算完成来源办理，通知实例则只由首次提交创建。 */
    private void finishInternalWorkflowTask(SfInternalWitnessPlan source, SysWorkflowInstance instance,
            Long userId, String operName)
    {
        workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), currentNodeIndex(instance),
                WorkflowAction.GENERATE_NOTICE.getCode(), userId, operName, null, operName);
        reconcileLockedInternalPlanNoticeState(source, operName);
    }

    /** 创建草稿与完成来源计划节点必须同事务，避免出现有通知单但待办仍未办结。 */
    private SfWitnessNotice createFromInternalPlanWorkflowTask(SfInternalWitnessPlan source,
            SysWorkflowInstance instance, String operName, Long userId)
    {
        requireCandidatePlanStatus(source);
        requireInternalNoticeNode(instance, userId);
        SfWitnessNotice notice = insertFromInternalPlan(source, operName);
        ensureWorkflowTaskDraft(notice, userId, operName);
        workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), currentNodeIndex(instance),
                WorkflowAction.GENERATE_NOTICE.getCode(), userId, operName, null, operName);
        reconcileLockedInternalPlanNoticeState(source, operName);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    /**
     * 来源节点办理人继续作为通知单首节点办理人，避免来源流程办结后动态菜单和草稿编辑权限失效。
     */
    private void ensureWorkflowTaskDraft(SfWitnessNotice notice, Long userId, String operName)
    {
        if (notice.getWorkflowInstanceId() != null)
        {
            return;
        }
        SysWorkflowInstance noticeInstance = workflowInstanceService.startWorkflowInstance(formKey(),
                notice.getNoticeId(), notice.getNoticeNo(), operName, Map.of(0, List.of(userId)));
        applyWorkflow(notice, noticeInstance);
        notice.setVersion((notice.getVersion() == null ? 0 : notice.getVersion()) + 1);
        notice.setUpdateBy(operName);
        if (persistWitnessNotice(notice) <= 0)
        {
            throw new ServiceException("见证通知单流程状态写回失败");
        }
    }

    /** 重发只取来源计划基础字段，历史执行资料和签字仍属于上一通知。 */
    @Override
    public SfWitnessNotice prepareReissue(Long noticeId, Long userId)
    {
        SfWitnessNotice old = requireExisting(noticeId);
        requireReissuable(old);
        SfWitnessNotice draft = old.getInternalPlanId() != null
                ? inheritSource(witnessNoticeMapper.selectInternalWitnessPlanById(old.getInternalPlanId()))
                : inheritSupplierSource(witnessNoticeMapper.selectSupplierWitnessPlanById(old.getSupplierPlanId()));
        draft.setInternalPlanId(old.getInternalPlanId());
        draft.setSupplierPlanId(old.getSupplierPlanId());
        if (old.getSupplierPlanId() != null)
            draft.setSourceProductType(trimToNull(witnessNoticeMapper.selectSupplierSourceProductType(old.getSupplierPlanId())));
        draft.setPreviousNoticeId(old.getNoticeId());
        draft.setRevisionRootId(old.getRevisionRootId());
        draft.setRevisionNo(witnessNoticeMapper.nextRevisionNo(old.getRevisionRootId()));
        draft.setWitnessResult(null);
        draft.setExecutionJson("{}");
        draft.setAuditJson("{}");
        draft.setAuditResult(null);
        draft.setAttachmentJson("[]");
        enrichWorkflowSummary(draft);
        draft.setCanOperate(true);
        fillLabels(draft, stageLabels(draft.getWorkflowNodes()));
        return draft;
    }

    /** canOperate 仍保留给暂存；提交资格只由首节点运行时动作决定。 */
    @Override
    public SfWitnessNotice prepareReissue(Long noticeId, Long userId, boolean hasDraftSubmitPermission)
    {
        SfWitnessNotice draft = prepareReissue(noticeId, userId);
        JSONObject runtime;
        try
        {
            runtime = workflowInstanceService.prepareUnstartedWorkflow(formKey(), userId, hasDraftSubmitPermission)
                    .getJSONObject("runtimeActions");
        }
        catch (ServiceException error)
        {
            runtime = disabledSubmitRuntime(error.getMessage());
        }
        draft.setReissueRuntimeActions(runtime);
        return draft;
    }

    @Override
    public JSONObject previewReissueSubmit(Long noticeId, Long userId, boolean hasDraftSubmitPermission)
    {
        SfWitnessNotice draft = prepareReissue(noticeId, userId);
        requireReissueSubmitAllowed(userId, hasDraftSubmitPermission);
        return workflowInstanceService.previewWitnessNoticeStartSubmit(draft.getJobNo(), userId);
    }

    /** 与"暂存后处理"共用建单和首次提交，保证两条路径的来源计划回写一致。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice reissueAndSubmit(Long noticeId, SfWitnessNotice incoming, String operator, Long userId,
            boolean hasDraftSubmitPermission)
    {
        requireReissueSubmitAllowed(userId, hasDraftSubmitPermission);
        SfWitnessNotice next = insertReissue(noticeId, incoming, operator, userId);
        next.setWorkflowOpinion(incoming.getWorkflowOpinion());
        next.setAdditionalTargetAssigneeIds(incoming.getAdditionalTargetAssigneeIds());
        return submitWitnessNotice(next.getNoticeId(), next, operator, userId, hasDraftSubmitPermission);
    }

    /** 供方通知权限只能发起重发草稿，不能借此绕过首节点提交资格。 */
    private void requireReissueSubmitAllowed(Long userId, boolean hasDraftSubmitPermission)
    {
        JSONObject context = workflowInstanceService.prepareUnstartedWorkflow(formKey(), userId, hasDraftSubmitPermission);
        if (context.getBooleanValue("canSubmit")) return;
        JSONArray actions = context.getJSONObject("runtimeActions") == null ? null
                : context.getJSONObject("runtimeActions").getJSONArray("actions");
        String reason = actions == null || actions.isEmpty() ? null : actions.getJSONObject(0).getString("disabledReason");
        throw new ServiceException(StringUtils.isNotBlank(reason) ? reason : "当前用户没有见证通知首节点提交权限");
    }

    private void requireReissuable(SfWitnessNotice notice)
    {
        if (!SecurityUtils.hasPermi(SupplierBusinessScope.permission("planManagement:witnessNotice:add"))
                && !(notice.getSupplierPlanId() != null && SecurityUtils.hasPermi("planManagement:supplierWitnessPlan:notice")))
            throw new ServiceException("当前用户没有该来源见证通知的下发权限");
        if (!Integer.valueOf(STATUS_UNQUALIFIED).equals(notice.getStatus()))
            throw new ServiceException("只有不合格结束的见证通知可以重发");
        List<SfWitnessNotice> versions = witnessNoticeMapper.selectNoticeVersions(notice.getRevisionRootId());
        if (!Objects.equals(versions.get(0).getNoticeId(), notice.getNoticeId()))
            throw new ServiceException("已生成新的通知单，请打开最新版本继续填写");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice reissue(Long noticeId, SfWitnessNotice incoming, String operator, Long userId)
    {
        SfWitnessNotice next = insertReissue(noticeId, incoming, operator, userId);
        return selectWitnessNoticeById(next.getNoticeId(), userId);
    }

    private SfWitnessNotice insertReissue(Long noticeId, SfWitnessNotice incoming, String operator, Long userId)
    {
        checkBody(incoming);
        SfWitnessNotice original = requireExisting(noticeId);
        SfInternalWitnessPlan internal = original.getInternalPlanId() == null ? null : requireLockedInternalPlan(original.getInternalPlanId());
        SfSupplierWitnessPlan supplier = original.getSupplierPlanId() == null ? null : supplierWitnessPlanService.requireReissueReady(original.getSupplierPlanId());
        SfWitnessNotice old = requireLockedExisting(noticeId);
        requireReissuable(old);
        if (internal != null && (!internal.getRequiresReissue()
                || witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(internal.getPlanId()) != null))
            throw new ServiceException("该见证计划已有进行中的通知单或不需要重发");
        SfWitnessNotice next = prepareReissue(noticeId, userId);
        // 只接收通知录入字段，不能携带旧执行结论或客户端流程身份。
        next.setCategoryType(old.getCategoryType());
        next.setProductType(supplier != null ? SfWitnessProductClass.NUCLEAR.getCode() : incoming.getProductType());
        next.setComponentName(incoming.getComponentName());
        if (supplier != null) next.setSupplierName(incoming.getSupplierName());
        next.setWitnessPoint(incoming.getWitnessPoint());
        next.setPlanProcess(incoming.getPlanProcess());
        next.setWitnessDate(incoming.getWitnessDate());
        next.setNoticeDate(incoming.getNoticeDate());
        next.setWorkArea(incoming.getWorkArea());
        next.setFormJson(preserveMqcpForm(incoming.getFormJson(), next.getFormJson()));
        next.setAttachmentJson(incoming.getAttachmentJson());
        next.setRemark(incoming.getRemark());
        next.setNoticeNo(formCodeService.nextCode(formKey(next), operator));
        next.setActiveKey((internal != null ? "IWP:" : "SWP:") + (internal != null ? internal.getPlanId() : supplier.getPlanId()));
        if (supplier != null) next.setSupplierPlanVersion(supplier.getVersion());
        next.setCreateBy(operator);
        normalize(next);
        initializeNewProjectManager(next);
        witnessNoticeMapper.insertWitnessNotice(next);
        if (internal != null) reconcileLockedInternalPlanNoticeState(internal, operator);
        else supplierWitnessPlanService.bindReissuedNotice(old, next, operator, userId);
        return next;
    }

    @Override
    public List<SfWitnessNotice> selectVersions(Long noticeId)
    {
        SfWitnessNotice notice = requireExisting(noticeId);
        if (dynamicPermissionService != null) requireSupplementView(notice, SecurityUtils.getUserId());
        List<SfWitnessNotice> versions = witnessNoticeMapper.selectNoticeVersions(notice.getRevisionRootId());
        if (dynamicPermissionService != null && dynamicPermissionService.isWitnessSupplementOnlyViewer(SecurityUtils.getUserId()))
        {
            Long userId = SecurityUtils.getUserId();
            List<SfWitnessNotice> candidates = versions;
            versions = workflowInstanceService.withWorkflowReadSnapshot(candidates.stream().map(SfWitnessNotice::getWorkflowInstanceId)
                    .filter(Objects::nonNull).toList(), () -> candidates.stream().filter(item -> item.getWorkflowInstanceId() != null
                    && WitnessNoticeSupplementSupport.containsUser(requireWorkflowInstance(item), userId)).toList());
        }
        Map<Integer, String> labels = stageLabels(readEnabledNodesOrEmpty());
        versions.forEach(item -> fillLabels(item, labels));
        return versions;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice createFromSupplierPlan(Long planId, String operName, Long userId)
    {
        if (SupplierBusinessScope.request() != null && !SupplierBusinessScope.supplier()) throw new ServiceException("请从供方见证通知单入口创建");
        SfWitnessNotice exists = witnessNoticeMapper.selectActiveWitnessNoticeBySupplierPlanId(planId);
        if (exists != null)
        {
            return selectWitnessNoticeById(exists.getNoticeId(), userId);
        }
        SfSupplierWitnessPlan source = supplierWitnessPlanService.requireNoticeReadyForCreate(planId);
        exists = witnessNoticeMapper.selectActiveWitnessNoticeBySupplierPlanId(planId);
        if (exists != null)
        {
            return selectWitnessNoticeById(exists.getNoticeId(), userId);
        }
        SfWitnessNotice notice = inheritSupplierSource(source);
        notice.setSourceProductType(trimToNull(
                source.getProductType()));
        notice.setNoticeNo(formCodeService.nextCode(formKey(notice), operName));
        notice.setSupplierPlanId(source.getPlanId());
        notice.setSupplierPlanVersion(source.getVersion());
        notice.setActiveKey("SWP:" + source.getPlanId());
        notice.setCreateBy(operName);
        initializeNewProjectManager(notice);
        witnessNoticeMapper.insertWitnessNotice(notice);
        supplierWitnessPlanService.bindCreatedNotice(source.getPlanId(), notice.getNoticeId(), notice.getNoticeNo(),
                operName, userId);
        return selectWitnessNoticeById(notice.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateWitnessNotice(SfWitnessNotice notice, String operName, Long userId,
            boolean hasDraftMenuPermission)
    {
        checkBody(notice);
        if (noticeIsBatch(notice.getNoticeId()))
        {
            operateBatchNotices(notice.getNoticeId(), notice, "save", operName, userId, hasDraftMenuPermission);
            return 1;
        }
        SfWitnessNotice old = requireLockedExisting(notice.getNoticeId());
        requireEditable(old);
        requireExpectedStage(old, notice);
        if (old.getWorkflowInstanceId() != null)
        {
            requireCanOperate(old, userId, "编辑");
        }
        else if (!hasDraftMenuPermission)
        {
            throw new ServiceException("当前用户没有对应按钮权限，不能编辑");
        }
        protectExecutionMaterials(notice, old, userId);
        mergeStableFields(notice, old);
        normalize(notice);
        syncCustomerWitnessFromCustomerAttendance(notice, old);
        notice.setUpdateBy(operName);
        notice.setVersion((old.getVersion() == null ? 0 : old.getVersion()) + 1);
        int rows = persistWitnessNotice(notice);
        if (rows > 0 && old.getWorkflowInstanceId() != null) recordFormChange(WorkflowBusinessFormAudit.capture(old),
                requireLockedExisting(old.getNoticeId()), userId, operName, "暂存");
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice copyWitnessNotice(Long noticeId, String operName, Long userId)
    {
        SfWitnessNotice old = requireExisting(noticeId);

        SfWitnessNotice copy = new SfWitnessNotice();
        copyEditableFields(copy, old);
        copy.setInternalAttendJson("{}");
        if (Integer.valueOf(1).equals(copy.getCategoryType())) copy.setProductType(SfWitnessProductClass.NUCLEAR.getCode());
        copy.setNoticeNo(formCodeService.nextCode(formKey(), operName));
        copy.setInternalPlanId(null);
        copy.setSupplierPlanId(null);
        copy.setSupplierPlanVersion(null);
        copy.setSourceProductType(null);
        copy.setSerialNo(null);
        copy.setActiveKey(null);
        copy.setCustomerWitness(defaultCustomerWitness());
        copy.setWorkflowInstanceId(null);
        copy.setStage(STAGE_ENTRY);
        copy.setProgress(SfWitnessNoticeStage.NOTICE_ENTRY.getProgress());
        copy.setStatus(STATUS_DRAFT);
        copy.setVersion(0);
        copy.setBatchId(null);
        copy.setBatchItems(null);
        copy.setDelFlag("0");
        copy.setCreateBy(operName);
        normalize(copy);
        initializeNewProjectManager(copy);
        witnessNoticeMapper.insertWitnessNotice(copy);
        return selectWitnessNoticeById(copy.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice linkSupplierWitnessPlan(Long noticeId, Long planId, String operName, Long userId)
    {
        if (!SupplierBusinessScope.supplier()) throw new ServiceException("请从供方通知入口关联供方计划");
        SfSupplierWitnessPlan source = supplierWitnessPlanService.requireNoticeReadyForCreate(planId);
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireLinkableDraft(current);
        if (current.getInternalPlanId() != null || current.getSupplierPlanId() != null)
            throw new ServiceException("通知单已有关联来源，不能重新绑定");
        SfWitnessNotice inherited = inheritSupplierSource(source);
        current.setCategoryType(1); current.setProductType(inherited.getProductType());
        current.setSourceProductType(source.getProductType());
        current.setJobNo(source.getJobNo()); current.setProjectName(source.getProjectName());
        current.setPlanBasis(source.getPlanBasis()); current.setComponentName(source.getComponentName());
        current.setPlanProcess(inherited.getPlanProcess()); current.setWitnessPoint(inherited.getWitnessPoint());
        current.setSupplierName(source.getSupplierName()); current.setSupplierContact(source.getSupplierContact());
        current.setSupplierPhone(source.getSupplierPhone()); current.setPlannedWitnessDate(source.getPlannedWitnessDate());
        current.setWitnessDate(source.getPlannedWitnessDate()); current.setNoticeDays(source.getNoticeDays());
        current.setNoticeDate(source.getNoticeDate()); current.setSerialNo(inherited.getSerialNo()); current.setSupplierPlanId(source.getPlanId());
        current.setFormJson(memberMqcpForm(current.getFormJson(), inherited.getFormJson()));
        current.setSupplierPlanVersion(source.getVersion()); current.setActiveKey("SWP:" + source.getPlanId());
        current.setUpdateBy(operName); current.setVersion((current.getVersion() == null ? 0 : current.getVersion()) + 1);
        normalize(current); persistWitnessNotice(current);
        supplierWitnessPlanService.bindCreatedNotice(source.getPlanId(), current.getNoticeId(), current.getNoticeNo(), operName, userId);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice linkInternalWitnessPlan(Long noticeId, Long planId, String operName, Long userId,
            boolean hasDraftMenuPermission)
    {
        if (requireExisting(noticeId).getBatchId() != null || sourceIsBatch(planId))
            throw new ServiceException("固定批次不允许单独关联或更换来源计划");
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireLinkableDraft(current);
        if (!hasDraftMenuPermission)
        {
            throw new ServiceException("当前用户没有对应按钮权限，不能选择来源计划");
        }
        SfInternalWitnessPlan source = requireCandidatePlan(planId);
        SfWitnessNotice exists = witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(planId);
        if (exists != null && !current.getNoticeId().equals(exists.getNoticeId()))
        {
            throw new ServiceException("该厂内见证计划已生成见证通知");
        }
        SfWitnessNotice latest = witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(planId);
        if (latest != null && !current.getNoticeId().equals(latest.getNoticeId()))
        {
            throw new ServiceException("该厂内见证计划已发起过通知单，请从厂内见证计划再开通知单");
        }
        applySource(current, source);
        normalize(current);
        current.setInternalPlanId(source.getPlanId());
        current.setActiveKey("IWP:" + source.getPlanId());
        current.setUpdateBy(operName);
        current.setVersion((current.getVersion() == null ? 0 : current.getVersion()) + 1);
        persistWitnessNotice(current);
        reconcileLockedInternalPlanNoticeState(source, operName);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice submitWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId,
            boolean hasDraftSubmitPermission)
    {
        if (noticeIsBatch(noticeId))
            return operateBatchNotices(noticeId, incoming, "submit", operName, userId, hasDraftSubmitPermission);
        if (!WitnessNoticeBatchContext.active())
        {
            SfWitnessNotice anchor = requireExisting(noticeId);
            if (anchor.getBatchId() == null && anchor.getWorkflowInstanceId() != null && anchor.getInternalPlanId() != null)
            {
                SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanByIdForUpdate(anchor.getInternalPlanId());
                if (source != null)
                {
                    SfWitnessNotice locked = requireLockedExisting(noticeId);
                    return submitLockedNotices(List.of(locked), incoming, java.util.Collections.singletonMap(noticeId, incoming),
                            locked, List.of(source), operName, userId, hasDraftSubmitPermission);
                }
            }
            else if (anchor.getBatchId() == null && anchor.getWorkflowInstanceId() != null
                    && anchor.getInternalPlanId() == null && anchor.getSupplierPlanId() == null)
            {
                // 已有独立实例不涉及来源联动，复用相同锁定和集中写入，首启草稿仍沿用原创建路径。
                SfWitnessNotice locked = requireLockedExisting(noticeId);
                return submitLockedNotices(List.of(locked), incoming, java.util.Collections.singletonMap(noticeId, incoming),
                        locked, List.of(), operName, userId, hasDraftSubmitPermission);
            }
        }
        SfWitnessNotice locked = requireLockedExisting(noticeId);
        // 事务内复用锁定实例和任务，来源联动与完整响应仍在流程同步落库之后执行。
        NoticeWorkflowSubmission result = workflowInstanceService.withLockedWorkflowInstance(formKey(locked),
                locked.getWorkflowInstanceId(), userId, () -> {
            SfWitnessNotice current = locked;
            requireEditable(current);
            requireExpectedStage(current, incoming);
            requireCanOperate(current, userId, "提交", hasDraftSubmitPermission);
            requireLinkedSourceBeforeStart(current);
            current = saveIncoming(current, incoming, operName, userId, "提交");
            syncClassificationFlags(current);
            syncCustomerWitnessFromCustomerAttendance(current, current);
            backfillCloseAuditSnapshot(current, operName);
            validateCurrentStage(current);
            String opinion = incoming == null ? null : incoming.getWorkflowOpinion();
            List<Long> additionalTargetAssigneeIds = incoming == null ? null : incoming.getAdditionalTargetAssigneeIds();
            SysWorkflowInstance instance;
            boolean startWorkflow = current.getWorkflowInstanceId() == null;
            boolean firstSubmit = startWorkflow
                    || (Integer.valueOf(STAGE_ENTRY).equals(current.getStage())
                        && Integer.valueOf(STATUS_DRAFT).equals(current.getStatus()));
            if (startWorkflow)
            {
                instance = workflowInstanceService.startWorkflowInstance(formKey(), current.getNoticeId(), current.getNoticeNo(), operName);
                rememberProjectManager(current, instance, userId, operName);
                instance = workflowInstanceService.advanceWorkflowInstance(instance.getInstanceId(), 0, primaryAction(instance),
                        userId, operName, opinion, operName, additionalTargetAssigneeIds);
                // 首次提交只进入预览确认的下一节点，后续节点必须由对应待办人办理。
            }
            else if (Integer.valueOf(STAGE_EXECUTION).equals(current.getStage()) && Integer.valueOf(2).equals(current.getWitnessResult()))
            {
                instance = workflowInstanceService.finishUnqualifiedWitnessNotice(current.getWorkflowInstanceId(), userId, operName);
                current.setStatus(STATUS_UNQUALIFIED);
                current.setActiveKey(null);
            }
            else
            {
                SysWorkflowInstance active = requireWorkflowInstance(current);
                int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
                rememberProjectManager(current, active, userId, operName);
                instance = workflowInstanceService.advanceWorkflowInstance(active.getInstanceId(), nodeIndex, primaryAction(active),
                        userId, operName, opinion, operName, additionalTargetAssigneeIds);
            }
            return new NoticeWorkflowSubmission(current, instance, firstSubmit);
        });
        SfWitnessNotice current = result.notice();
        SysWorkflowInstance instance = result.instance();
        boolean firstSubmit = result.firstSubmit();
        syncInternalAttendanceOnEntry(current, instance);
        applyWorkflow(current, instance);
        initializeInternalCloseFields(current);
        if (current.getInternalPlanId() != null
                && Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
        {
            current.setActiveKey(null);
        }
        current.setUpdateBy(operName);
        persistWitnessNotice(current);
        syncSourcePlanAfterSubmit(current, firstSubmit, instance, operName, userId);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice rejectWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId)
    {
        if (noticeIsBatch(noticeId))
            return operateBatchNotices(noticeId, incoming, "reject", operName, userId, false);
        SfWitnessNotice locked = requireLockedExisting(noticeId);
        // 保留逐单正文、版本、办理权限和反向流转校验，只复用本事务已锁定的流程事实。
        SfWitnessNotice updated = workflowInstanceService.withLockedWorkflowInstance(formKey(locked),
                locked.getWorkflowInstanceId(), userId, () -> {
            SfWitnessNotice current = locked;
            requireEditable(current);
            requireExpectedStage(current, incoming);
            requireCanOperate(current, userId, "退回");
            if (current.getWorkflowInstanceId() == null)
            {
                throw new ServiceException("流程尚未启动，不能退回");
            }
            current = saveIncoming(current, incoming, operName, userId, "退回");
            SysWorkflowInstance active = requireWorkflowInstance(current);
            int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
            if (nodeIndex <= 0)
            {
                throw new ServiceException("当前已经是首节点，不能退回");
            }
            String opinion = trim(incoming == null ? null : incoming.getWorkflowOpinion());
            SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                    active.getInstanceId(), nodeIndex, nodeIndex - 1, "reject", userId, operName, opinion, operName);
            applyWorkflow(current, instance);
            current.setUpdateBy(operName);
            return current;
        });
        persistWitnessNotice(updated);
        reconcileInternalPlanNoticeState(updated.getInternalPlanId(), operName);
        return selectWitnessNoticeById(updated.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice rollbackWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId)
    {
        if (noticeIsBatch(noticeId))
            return operateBatchNotices(noticeId, incoming, "rollback", operName, userId, false);
        SfWitnessNotice locked = requireLockedExisting(noticeId);
        // 保留逐单正文、版本、办理权限和反向流转校验，只复用本事务已锁定的流程事实。
        SfWitnessNotice updated = workflowInstanceService.withLockedWorkflowInstance(formKey(locked),
                locked.getWorkflowInstanceId(), userId, () -> {
            SfWitnessNotice current = locked;
            requireEditable(current);
            requireExpectedStage(current, incoming);
            requireCanOperate(current, userId, "回退");
            if (current.getWorkflowInstanceId() == null)
            {
                throw new ServiceException("流程尚未启动，不能回退");
            }
            current = saveIncoming(current, incoming, operName, userId, "回退");
            SysWorkflowInstance active = requireWorkflowInstance(current);
            int nodeIndex = active.getCurrentNodeIndex() == null ? 0 : active.getCurrentNodeIndex();
            SysWorkflowInstance instance = workflowInstanceService.rollbackWorkflowInstance(
                    active.getInstanceId(), nodeIndex, incoming == null ? null : incoming.getRollbackTargetNodeCode(),
                    userId, operName, trim(incoming == null ? null : incoming.getWorkflowOpinion()), operName);
            applyWorkflow(current, instance);
            current.setUpdateBy(operName);
            return current;
        });
        persistWitnessNotice(updated);
        reconcileInternalPlanNoticeState(updated.getInternalPlanId(), operName);
        return selectWitnessNoticeById(updated.getNoticeId(), userId);
    }

    @Override
    public JSONObject previewWitnessNoticeSubmit(Long noticeId, Long userId, boolean hasDraftSubmitPermission)
    {
        return previewWitnessNoticeSubmit(noticeId, null, userId, hasDraftSubmitPermission);
    }

    @Override
    public JSONObject previewWitnessNoticeSubmit(Long noticeId, SfWitnessNotice incoming, Long userId,
            boolean hasDraftSubmitPermission)
    {
        SfWitnessNotice current = requireExisting(noticeId);
        requireEditable(current);
        List<SfWitnessNotice> items = current.getBatchId() == null ? List.of(current)
                : witnessNoticeMapper.selectBatchNotices(current.getBatchId()).stream().filter(item -> !isTerminal(item)).toList();
        Map<Long, SfWitnessNotice> requested = new LinkedHashMap<>();
        if (incoming != null && incoming.getBatchItems() != null)
            for (SfWitnessNotice item : incoming.getBatchItems()) requested.put(item.getNoticeId(), item);
        return workflowInstanceService.withWorkflowReadSnapshot(
                items.stream().map(SfWitnessNotice::getWorkflowInstanceId).filter(Objects::nonNull).toList(), () -> {
            requireBatchAligned(items);
            JSONObject preview = null;
            for (SfWitnessNotice item : items)
            {
                SfWitnessNotice payload = current.getBatchId() == null ? incoming : requested.get(item.getNoticeId());
                Integer result = payload == null ? item.getWitnessResult() : payload.getWitnessResult();
                if (Integer.valueOf(STAGE_EXECUTION).equals(item.getStage()) && Integer.valueOf(2).equals(result))
                {
                    requireCanOperate(item, userId, "提交", hasDraftSubmitPermission);
                    continue;
                }
                JSONObject next = previewWitnessNoticeSubmit(item, userId, hasDraftSubmitPermission);
                if (preview != null && !batchPreviewState(preview).equals(batchPreviewState(next)))
                    throw new ServiceException("整批下一节点或办理人不一致，不能批量提交");
                preview = next;
            }
            if (preview != null) return preview;
            JSONObject ended = new JSONObject();
            ended.put("completed", true);
            ended.put("targetNodeName", "见证不合格结束");
            ended.put("assignees", new JSONArray());
            return ended;
        });
    }

    /** 使用已读取的通知逐单复验办理资格，批量预加载不能放宽任何成员的提交边界。 */
    private JSONObject previewWitnessNoticeSubmit(SfWitnessNotice current, Long userId, boolean hasDraftSubmitPermission)
    {
        requireEditable(current);
        requireCanOperate(current, userId, "提交", hasDraftSubmitPermission);
        requireLinkedSourceBeforeStart(current);
        return workflowInstanceService.previewSubmit(formKey(current), current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice withdrawWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId)
    {
        if (noticeIsBatch(noticeId))
            return operateBatchNotices(noticeId, incoming, "withdraw", operName, userId, false);
        SfWitnessNotice locked = requireLockedExisting(noticeId);
        // 保留逐单正文、版本、办理权限和反向流转校验，只复用本事务已锁定的流程事实。
        SfWitnessNotice updated = workflowInstanceService.withLockedWorkflowInstance(formKey(locked),
                locked.getWorkflowInstanceId(), userId, () -> {
            SfWitnessNotice current = locked;
            requireExpectedStage(current, incoming);
            SysWorkflowInstance instance = workflowInstanceService.withdrawWorkflowInstance(
                    requireInstanceId(current), userId, operName, operName);
            applyWorkflow(current, instance);
            current.setUpdateBy(operName);
            return current;
        });
        persistWitnessNotice(updated);
        reconcileInternalPlanNoticeState(updated.getInternalPlanId(), operName);
        return selectWitnessNoticeById(updated.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SfWitnessNotice terminateWitnessNotice(Long noticeId, SfWitnessNotice incoming, String operName, Long userId)
    {
        if (noticeIsBatch(noticeId))
            return operateBatchNotices(noticeId, incoming, "terminate", operName, userId, false);
        SfWitnessNotice current = requireLockedExisting(noticeId);
        requireEditable(current);
        requireExpectedStage(current, incoming);
        requireCanTerminate(current, userId);
        String reason = trim(incoming == null ? null : incoming.getWorkflowOpinion());
        if (StringUtils.isEmpty(reason))
        {
            reason = trim(incoming == null ? null : incoming.getRemark());
        }
        if (StringUtils.isEmpty(reason))
        {
            throw new ServiceException("请填写终止原因");
        }
        if (current.getWorkflowInstanceId() != null)
        {
            workflowInstanceService.terminateWorkflowInstance(current.getWorkflowInstanceId(), userId, operName, reason, operName);
        }
        current.setStatus(STATUS_TERMINATED);
        current.setUpdateBy(operName);
        current.setRemark(reason);
        if (current.getSupplierPlanId() != null || current.getInternalPlanId() != null)
        {
            current.setActiveKey(null);
        }
        persistWitnessNotice(current);
        reconcileInternalPlanNoticeState(current.getInternalPlanId(), operName);
        supplierWitnessPlanService.invalidateNotice(current, reason, operName, userId);
        return selectWitnessNoticeById(current.getNoticeId(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteWitnessNoticeByIds(Long[] noticeIds, String operName, Long userId)
    {
        if (noticeIds == null || noticeIds.length == 0)
        {
            throw new ServiceException("请选择要删除的见证通知");
        }
        List<Long> draftWorkflowInstanceIds = new ArrayList<>();
        List<SfWitnessNotice> notices = new ArrayList<>();
        for (Long noticeId : noticeIds)
        {
            SfWitnessNotice notice = witnessNoticeMapper.selectWitnessNoticeByIdForUpdate(noticeId);
            if (notice == null)
            {
                throw new ServiceException("见证通知【ID=" + noticeId + "】不存在或已删除，不能删除");
            }
            requireDeletable(notice, draftWorkflowInstanceIds);
            notices.add(notice);
        }
        Set<Long> selected = new HashSet<>(java.util.Arrays.asList(noticeIds));
        for (SfWitnessNotice notice : notices)
            if (notice.getBatchId() != null && !selected.containsAll(witnessNoticeMapper.selectBatchNotices(notice.getBatchId())
                    .stream().map(SfWitnessNotice::getNoticeId).toList()))
                throw new ServiceException("固定批次不允许删除部分成员，请选择完整批次");
        deleteDraftWorkflowInstances(draftWorkflowInstanceIds);
        int rows = witnessNoticeMapper.deleteWitnessNoticeByIds(noticeIds, operName);
        Set<Long> internalPlanIds = new LinkedHashSet<>();
        for (SfWitnessNotice notice : notices)
        {
            if (notice.getSupplierPlanId() != null && notice.getPreviousNoticeId() != null)
                supplierWitnessPlanService.restorePreviousNotice(notice, requireExisting(notice.getPreviousNoticeId()), operName, userId);
            else supplierWitnessPlanService.invalidateNotice(notice, "见证通知已删除或作废", operName, userId);
            if (notice.getInternalPlanId() != null)
            {
                internalPlanIds.add(notice.getInternalPlanId());
            }
        }
        for (Long internalPlanId : internalPlanIds)
        {
            reconcileInternalPlanNoticeState(internalPlanId, operName);
        }
        return rows;
    }

    private void requireDeletable(SfWitnessNotice notice, List<Long> draftWorkflowInstanceIds)
    {
        String number = StringUtils.isEmpty(notice.getNoticeNo()) ? "ID=" + notice.getNoticeId() : notice.getNoticeNo();
        String label = "见证通知【" + number + "】";
        Integer status = notice.getStatus();
        if (Integer.valueOf(STATUS_UNQUALIFIED).equals(status)
                || witnessNoticeMapper.selectNoticeVersions(notice.getRevisionRootId()).stream()
                    .anyMatch(item -> Objects.equals(item.getPreviousNoticeId(), notice.getNoticeId())))
            throw new ServiceException(label + "是不合格原单或已被历史版本引用，不能删除");
        if (status == null)
        {
            throw new ServiceException(label + "业务状态缺失，不能删除");
        }
        if (Integer.valueOf(STATUS_DRAFT).equals(status))
        {
            if (notice.getWorkflowInstanceId() == null)
            {
                return;
            }
        }
        if (!Integer.valueOf(STATUS_DRAFT).equals(status)
                && !Integer.valueOf(STATUS_PROCESSING).equals(status)
                && !Integer.valueOf(STATUS_CLOSED).equals(status)
                && !Integer.valueOf(STATUS_TERMINATED).equals(status))
        {
            throw new ServiceException(label + "业务状态未知（" + status + "），不能删除");
        }
        String businessStatus = witnessNoticeStatusLabel(status);
        if (notice.getWorkflowInstanceId() == null)
        {
            throw new ServiceException(label + "缺少流程实例（业务状态：“" + businessStatus + "”），不能删除");
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException(label + "流程实例“" + notice.getWorkflowInstanceId() + "”不存在，不能删除");
        }
        Integer workflowStatus = instance.getInstanceStatus();
        if (Integer.valueOf(STATUS_DRAFT).equals(status) && isRunningFirstNode(instance))
        {
            draftWorkflowInstanceIds.add(instance.getInstanceId());
            return;
        }
        if (Integer.valueOf(STATUS_CLOSED).equals(status)
                && Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(workflowStatus))
        {
            return;
        }
        if (Integer.valueOf(STATUS_TERMINATED).equals(status)
                && Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(workflowStatus))
        {
            return;
        }
        if (workflowStatus == null)
        {
            throw new ServiceException(label + "流程状态缺失，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(workflowStatus))
        {
            throw new ServiceException(label + "流程仍在运行（业务状态：“" + businessStatus + "”），不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.REJECTED.getCode()).equals(workflowStatus))
        {
            throw new ServiceException(label + "流程处于退回处理中，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.CANCELLED.getCode()).equals(workflowStatus))
        {
            throw new ServiceException(label + "流程已撤回或被系统取消，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(workflowStatus))
        {
            throw new ServiceException(label + "业务状态“" + businessStatus + "”与流程状态“已完成”不一致，不能删除");
        }
        if (Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(workflowStatus))
        {
            throw new ServiceException(label + "业务状态“" + businessStatus + "”与流程状态“管理员终止”不一致，不能删除");
        }
        throw new ServiceException(label + "流程状态未知（" + workflowStatus + "），不能删除");
    }

    private void deleteDraftWorkflowInstances(List<Long> workflowInstanceIds)
    {
        if (!workflowInstanceIds.isEmpty())
        {
            workflowInstanceService.deleteWorkflowInstanceByIds(workflowInstanceIds.toArray(Long[]::new));
        }
    }

    private boolean isRunningFirstNode(SysWorkflowInstance instance)
    {
        return instance != null
                && Integer.valueOf(WorkflowInstanceStatus.RUNNING.getCode()).equals(instance.getInstanceStatus())
                && (instance.getCurrentNodeIndex() == null || instance.getCurrentNodeIndex() <= 0);
    }

    private String witnessNoticeStatusLabel(Integer status)
    {
        for (SfWitnessNoticeStatus value : SfWitnessNoticeStatus.values())
        {
            if (Integer.valueOf(value.getCode()).equals(status))
            {
                return value.getLabel();
            }
        }
        return String.valueOf(status);
    }

    private SfInternalWitnessPlan requireCandidatePlan(Long planId)
    {
        SfInternalWitnessPlan source = requireLockedInternalPlan(planId);
        requireCandidatePlanStatus(source);
        return source;
    }

    private SfInternalWitnessPlan requireLockedInternalPlan(Long planId)
    {
        requireInternalSourceEntry();
        if (planId == null)
        {
            throw new ServiceException("请选择厂内见证计划");
        }
        SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanByIdForUpdate(planId);
        if (source == null)
        {
            throw new ServiceException("请选择待发通知单且没有有效通知单的厂内见证计划");
        }
        return source;
    }

    private void requireCandidatePlanStatus(SfInternalWitnessPlan source)
    {
        if (!Integer.valueOf(SOURCE_READY).equals(source.getPlanStatus()))
        {
            throw new ServiceException("请选择待发通知单且没有有效通知单的厂内见证计划");
        }
    }

    /** 历史通知全部软删除时按从未发起处理，兼容计划仍为执行完成状态。 */
    private void requireCreatePlanStatus(SfInternalWitnessPlan source)
    {
        if (Integer.valueOf(SOURCE_READY).equals(source.getPlanStatus()))
        {
            return;
        }
        if (Integer.valueOf(SOURCE_NOTICE_COMPLETED).equals(source.getPlanStatus()))
        {
            return;
        }
        throw new ServiceException("请选择待发通知单且没有有效通知单的厂内见证计划");
    }

    private void requireReopenPlanStatus(SfInternalWitnessPlan source)
    {
        if (!Integer.valueOf(SOURCE_READY).equals(source.getPlanStatus())
                && !Integer.valueOf(SOURCE_NOTICE_COMPLETED).equals(source.getPlanStatus()))
        {
            throw new ServiceException("只有待发通知单或见证通知已完成的厂内见证计划可以再开通知单");
        }
    }

    private boolean isInternalPlanNoticeCreatedStatus(Integer planStatus)
    {
        return Integer.valueOf(SOURCE_WAIT_EXECUTION).equals(planStatus)
                || Integer.valueOf(SOURCE_EXECUTING).equals(planStatus)
                || Integer.valueOf(SOURCE_NOTICE_COMPLETED).equals(planStatus);
    }

    /** 兼容新三节点和旧四节点，只按冻结节点的通知语义校验，不依赖历史下标。 */
    private void requireInternalNoticeNode(SysWorkflowInstance instance, Long userId)
    {
        int index = currentNodeIndex(instance);
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        JSONObject node = index >= 0 && index < nodes.size() ? nodes.getJSONObject(index) : null;
        JSONArray sections = node == null ? null : node.getJSONArray("sectionKeys");
        JSONArray actions = node == null ? null : node.getJSONArray("actions");
        boolean noticeNode = containsText(sections, "notice_ready")
                || containsText(actions, WorkflowAction.GENERATE_NOTICE.getCode());
        if (!noticeNode)
        {
            throw new ServiceException("当前流程节点不是待发通知单节点");
        }
        if (userId == null || !workflowInstanceService.isCurrentAssignee(INTERNAL_FORM_KEY,
                instance.getInstanceId(), userId))
        {
            throw new ServiceException("当前用户不是厂内见证计划当前节点办理人，不能创建见证通知单");
        }
    }

    private int currentNodeIndex(SysWorkflowInstance instance)
    {
        return instance == null || instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
    }

    private boolean containsText(JSONArray values, String expected)
    {
        if (values == null)
        {
            return false;
        }
        for (int i = 0; i < values.size(); i++)
        {
            if (expected.equals(values.getString(i)))
            {
                return true;
            }
        }
        return false;
    }

    private SfWitnessNotice insertFromInternalPlan(SfInternalWitnessPlan source, String operName)
    {
        SfWitnessNotice notice = inheritSource(source);
        notice.setNoticeNo(formCodeService.nextCode(formKey(notice), operName));
        notice.setInternalPlanId(source.getPlanId());
        notice.setActiveKey("IWP:" + source.getPlanId());
        notice.setCreateBy(operName);
        initializeNewProjectManager(notice);
        witnessNoticeMapper.insertWitnessNotice(notice);
        return notice;
    }

    private SfWitnessNotice inheritSource(SfInternalWitnessPlan source)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setCategoryType(0);
        // 统计看板按通知产品分类区分常规/核电；原先固定写常规会让核电来源的点被算成常规，发起人仍可在通知页修改。
        boolean nuclear = WitnessNoticeBatchRules.isNuclearSource(source);
        notice.setProductType(nuclear ? SfWitnessProductClass.NUCLEAR.getCode() : SfWitnessProductClass.REGULAR.getCode());
        applySource(notice, source);
        notice.setCustomerWitness(defaultCustomerWitness());
        notice.setStage(STAGE_ENTRY);
        notice.setProgress(SfWitnessNoticeStage.NOTICE_ENTRY.getProgress());
        notice.setStatus(STATUS_DRAFT);
        notice.setVersion(0);
        notice.setDelFlag("0");
        initializeNewProjectManager(notice);
        normalize(notice);
        return notice;
    }

    /** 将供方计划当前版本复制成通知草稿快照；通知表后续编辑不反向覆盖计划内容。 */
    private SfWitnessNotice inheritSupplierSource(SfSupplierWitnessPlan source)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setCategoryType(1);
        // 新供方通知固定核电，不受来源计划的是否核电标识影响。
        notice.setProductType(SfWitnessProductClass.NUCLEAR.getCode());
        notice.setSourceProductType(source.getProductType());
        String serialNo = source.getSerialNo();
        if (serialNo == null && source.getSourcePlanId() != null && StringUtils.isNotBlank(source.getSourceSnapshotJson()))
        {
            JSONObject sourceRow = JSON.parseObject(source.getSourceSnapshotJson()).getJSONObject("sourceRow");
            serialNo = sourceRow == null ? null : sourceRow.getString("no");
        }
        notice.setSerialNo(com.liangyu.system.utils.NuclearWitnessSequence.text(serialNo));
        notice.setJobNo(source.getJobNo());
        notice.setProjectName(source.getProjectName());
        notice.setPlanBasis(source.getPlanBasis());
        notice.setComponentName(source.getComponentName());
        notice.setSupplierName(source.getSupplierName());
        // 供方不带入工序；质量计划原文仅在唯一同名选项存在时转为有效编码。
        notice.setWitnessPoint(supplierWitnessPointCode(source.getWitnessPoint()));
        notice.setPlannedWitnessDate(source.getPlannedWitnessDate());
        notice.setWitnessDate(source.getPlannedWitnessDate());
        notice.setNoticeDays(source.getNoticeDays());
        notice.setNoticeDate(source.getNoticeDate());
        notice.setCustomerWitness(defaultCustomerWitness());
        notice.setSupplierContact(source.getSupplierContact());
        notice.setSupplierPhone(source.getSupplierPhone());
        notice.setWitnessResult(source.getWitnessResult());
        notice.setStage(STAGE_ENTRY);
        notice.setProgress(SfWitnessNoticeStage.NOTICE_ENTRY.getProgress());
        notice.setStatus(STATUS_DRAFT);
        notice.setVersion(0);
        notice.setDelFlag("0");
        notice.setRemark(source.getRemark());
        inheritMqcp(notice, source.getSourcePlanId(), 1);
        initializeNewProjectManager(notice);
        normalize(notice);
        return notice;
    }

    /** 通知草稿先按数据库默认口径初始化，客户出席节点办理后再按“参与/放弃”覆盖。 */
    private void requireInternalSourceEntry()
    {
        if (SupplierBusinessScope.supplier()) throw new ServiceException("供方通知不能关联厂内计划");
    }

    private Integer defaultCustomerWitness()
    {
        return SfWitnessNoticeYesNo.YES.getCode();
    }

    /** 将厂内计划快照写入通知单灰色来源字段，复制草稿重新选点时使用同一口径。 */
    private void applySource(SfWitnessNotice notice, SfInternalWitnessPlan source)
    {
        notice.setJobNo(source.getJobNo());
        notice.setProjectName(source.getProjectName());
        notice.setPlanBasis(source.getPlanBasis());
        notice.setComponentName(source.getComponentName());
        notice.setSourceProductType(trimToNull(source.getProductType()));
        notice.setPlanProcess(source.getPlanProcessValue());
        notice.setWitnessPoint(source.getWitnessPointValue());
        notice.setPlannedWitnessDate(source.getPlannedWitnessDate());
        notice.setWitnessDate(source.getPlannedWitnessDate());
        notice.setNoticeDays(source.getNoticeDays());
        notice.setNoticeDate(source.getNoticeDate());
        notice.setWorkArea(source.getWorkAreaValue());
        // 工序序号定位原核电版本；缺失或非法的历史序号仅允许经旧关联唯一回溯，其他来源留空。
        notice.setSerialNo(Integer.valueOf(0).equals(source.getSourceType())
                ? com.liangyu.system.utils.NuclearWitnessSequence.resolveInternal(
                        witnessNoticeMapper.selectNuclearPlanFormJson(source.getSourcePlanId()), source.getSourcePlanId(), source.getSourceRowKey(), source.getSerialNo())
                : null);
        notice.setIsAb(source.getIsAb());
        notice.setMatchOffset(source.getMatchOffset());
        notice.setAttachmentJson(defaultJsonArray(source.getAttachmentJson()));
        inheritMqcp(notice, Objects.equals(source.getSourceType(), SfInternalWitnessPlanSourceType.NUCLEAR_PLAN.getCode())
                ? source.getSourcePlanId() : null, 0);
    }

    /** 仅来源绑定/新建调用；普通读取和保存不查源，不迁移历史快照。 */
    private void inheritMqcp(SfWitnessNotice notice, Long sourcePlanId, int expectedScope)
    {
        SfNuclearQualityPlan plan = null;
        if (sourcePlanId != null)
        {
            Map<Long, SfNuclearQualityPlan> sources = mqcpSources.get();
            if (sources == null) plan = nuclearQualityPlanMapper.selectNuclearQualityPlanById(sourcePlanId);
            else
            {
                if (!sources.containsKey(sourcePlanId)) sources.put(sourcePlanId,
                        nuclearQualityPlanMapper.selectNuclearQualityPlanById(sourcePlanId));
                plan = sources.get(sourcePlanId);
            }
        }
        JSONObject form = parseJsonObject(notice.getFormJson(), "见证通知表单");
        form.remove("mqcpNo");
        if (plan != null && Objects.equals(plan.getPlanScope(), expectedScope))
        {
            JSONObject data = parseJsonObject(plan.getFormJson(), "核电质量计划").getJSONObject("data");
            String key = Objects.equals(plan.getTemplateType(), NuclearTemplateType.CNNC.getCode()) ? "qualityPlanNo"
                    : Objects.equals(plan.getTemplateType(), NuclearTemplateType.CGN.getCode()) ? "internalFileNo" : null;
            String number = data == null || key == null ? null : trimToNull(data.getString(key));
            if (number != null) form.put("mqcpNo", number);
        }
        notice.setFormJson(form.toJSONString());
    }

    /** MQCP 属于成员；公共表单中的号码不能扩散给其它通知，显式空值仍保留。 */
    private String memberMqcpForm(String commonJson, String memberJson)
    {
        JSONObject form = parseJsonObject(commonJson, "见证通知表单");
        JSONObject member = parseJsonObject(memberJson, "见证通知表单");
        form.remove("mqcpNo");
        if (member.containsKey("mqcpNo")) form.put("mqcpNo", member.get("mqcpNo"));
        return form.toJSONString();
    }

    /** 旧客户端遗漏号码时保留默认值/已存值，主动清空不再从来源补回。 */
    private String preserveMqcpForm(String incomingJson, String previousJson)
    {
        JSONObject form = parseJsonObject(incomingJson, "见证通知表单");
        JSONObject previous = parseJsonObject(previousJson, "见证通知表单");
        if (!form.containsKey("mqcpNo") && previous.containsKey("mqcpNo")) form.put("mqcpNo", previous.get("mqcpNo"));
        return form.toJSONString();
    }

    private SfWitnessNotice saveIncoming(SfWitnessNotice current, SfWitnessNotice incoming, String operName, Long userId, String source)
    {
        if (incoming == null)
        {
            // 提交接口允许空请求体，仍须复验草稿中已选择的人员，不能绕过停用校验。
            JSONObject form = parseJsonObject(current.getFormJson(), "见证通知表单");
            normalizeProjectManager(current, form);
            current.setFormJson(form.toJSONString());
            return current;
        }
        JSONObject before = current.getWorkflowInstanceId() == null ? null : WorkflowBusinessFormAudit.capture(current);
        protectExecutionMaterials(incoming, current, userId);
        mergeStableFields(incoming, current);
        normalize(incoming);
        syncCustomerWitnessFromCustomerAttendance(incoming, current);
        incoming.setUpdateBy(operName);
        incoming.setVersion((current.getVersion() == null ? 0 : current.getVersion()) + 1);
        if (persistWitnessNotice(incoming) <= 0)
            throw new ServiceException("表单保存失败，请刷新后重试");
        SfWitnessNotice saved = requireLockedExisting(current.getNoticeId());
        recordFormChange(before, saved, userId, operName, source);
        return saved;
    }

    /**
     * 客户见证摘要只跟随节点2的见证参与选择；其它节点不能用旧 payload 提前覆盖。
     */
    private void syncCustomerWitnessFromCustomerAttendance(SfWitnessNotice target, SfWitnessNotice previous)
    {
        if (target == null)
        {
            return;
        }
        Integer previousCustomerWitness = previous == null ? target.getCustomerWitness() : previous.getCustomerWitness();
        if (!Integer.valueOf(STAGE_CUSTOMER).equals(target.getStage()))
        {
            target.setCustomerWitness(previousCustomerWitness);
            return;
        }
        JSONObject data = parseAttendJsonObject(target.getCustomerAttendJson(), "客户出席信息");
        Integer participate = data.getInteger("participate");
        int customerWitness = Integer.valueOf(SfWitnessNoticeParticipation.WAIVE.getCode()).equals(participate)
                ? SfWitnessNoticeYesNo.NO.getCode()
                : SfWitnessNoticeYesNo.YES.getCode();
        target.setCustomerWitness(customerWitness);
    }

    /** 旧是否字段仅为兼容快照，始终按第一行分类派生，不能由客户端或来源计划覆盖。 */
    private void syncClassificationFlags(SfWitnessNotice target)
    {
        if (target == null)
        {
            return;
        }
        target.setIsNuclear(Objects.equals(target.getProductType(), SfWitnessProductClass.NUCLEAR.getCode())
                ? SfWitnessNoticeYesNo.YES.getCode() : SfWitnessNoticeYesNo.NO.getCode());
        target.setSupplierWitness(Objects.equals(target.getCategoryType(), SfWitnessNoticePlanSourceType.SUPPLIER.getCode())
                ? SfWitnessNoticeYesNo.YES.getCode() : SfWitnessNoticeYesNo.NO.getCode());
    }

    /** 完成态仅来自真实完成的实例；审核节点仍可办理，终止不等同于完成。 */
    private void applyWorkflow(SfWitnessNotice notice, SysWorkflowInstance instance)
    {
        notice.setWorkflowInstanceId(instance.getInstanceId());
        // 不合格是业务终态，不被工作流的终止摘要覆盖为管理员终止。
        if (Integer.valueOf(STATUS_UNQUALIFIED).equals(notice.getStatus())) return;
        if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
        {
            notice.setStage(STAGE_COMPLETED);
            notice.setProgress(SfWitnessNoticeStage.COMPLETED.getProgress());
            notice.setStatus(STATUS_CLOSED);
            return;
        }
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        int stage = Math.max(STAGE_ENTRY, Math.min(STAGE_CLOSE, index));
        notice.setStage(stage);
        notice.setProgress(SfWitnessNoticeStage.fromCode(stage).getProgress());
        notice.setStatus(Integer.valueOf(WorkflowInstanceStatus.TERMINATED.getCode()).equals(instance.getInstanceStatus())
                ? STATUS_TERMINATED : index <= 0 ? STATUS_DRAFT : STATUS_PROCESSING);
    }

    /**
     * 见证通知流转成功后回写源计划台账：首次提交进入执行态，最终审核关闭后才完成。
     */
    private void syncSourcePlanAfterSubmit(SfWitnessNotice notice, boolean firstSubmit,
            SysWorkflowInstance instance, String operName, Long userId)
    {
        // 完整通知批次只在最终通知事实落库后集中同步，不能用尚未持久化的中间状态回写计划。
        if (batchWriteNotices.get() != null) return;
        if (notice.getSupplierPlanId() != null)
        {
            if (Integer.valueOf(STATUS_UNQUALIFIED).equals(notice.getStatus()))
                supplierWitnessPlanService.markNoticeUnqualified(notice, operName, userId);
            else if (Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode()).equals(instance.getInstanceStatus()))
            {
                supplierWitnessPlanService.markNoticeCompleted(notice, operName, userId);
            }
            else if (firstSubmit)
            {
                supplierWitnessPlanService.markNoticeSubmitted(notice, operName, userId);
            }
        }
        if (notice.getInternalPlanId() == null)
        {
            return;
        }
        boolean completed = Integer.valueOf(WorkflowInstanceStatus.COMPLETED.getCode())
                .equals(instance.getInstanceStatus());
        if (firstSubmit || completed || Integer.valueOf(STATUS_UNQUALIFIED).equals(notice.getStatus()))
        {
            reconcileInternalPlanNoticeState(notice.getInternalPlanId(), operName);
        }
    }

    /**
     * 计划状态由全部未删除通知事实推导；用户手工关闭后不再允许通知事件覆盖终态。
     */
    /** 创建入口已持有来源行锁，按全部有效通知事实集中换算，保留历史通知、有效键和手工关闭终态。 */
    private void reconcileLockedInternalPlanNoticeState(SfInternalWitnessPlan source, String operName)
    {
        if (Integer.valueOf(SOURCE_MANUALLY_CLOSED).equals(source.getPlanStatus())) return;
        witnessNoticeMapper.reconcileInternalPlanNotices(List.of(source.getPlanId()), operName);
        notificationService.syncInternalWitnessPlans(List.of(source.getPlanId()));
    }

    private void reconcileInternalPlanNoticeState(Long planId, String operName)
    {
        // 本次批次的业务行尚在集中写回前，必须由批次入口在全部写回后统一换算，不能读旧行。
        if (batchWriteNotices.get() != null) return;
        if (planId == null)
        {
            return;
        }
        SfInternalWitnessPlan source = witnessNoticeMapper.selectInternalWitnessPlanByIdForUpdate(
                planId);
        if (source == null)
        {
            return;
        }
        if (Integer.valueOf(SOURCE_MANUALLY_CLOSED).equals(source.getPlanStatus()))
        {
            return;
        }

        witnessNoticeMapper.releaseTerminalInternalPlanActiveKeys(planId);
        SfWitnessNotice ongoing = witnessNoticeMapper.selectOngoingWitnessNoticeByInternalPlanId(planId);
        SfWitnessNotice latest = witnessNoticeMapper.selectLatestWitnessNoticeByInternalPlanId(planId);
        SfWitnessNotice linked = ongoing;
        Integer targetStatus;
        if (ongoing != null)
        {
            witnessNoticeMapper.ensureOngoingInternalPlanActiveKey(planId, "IWP:" + planId);
            targetStatus = Integer.valueOf(STATUS_PROCESSING).equals(ongoing.getStatus())
                    ? SOURCE_EXECUTING : SOURCE_WAIT_EXECUTION;
        }
        else if (latest != null
                && witnessNoticeMapper.countNonTerminalWitnessNoticesByInternalPlanId(planId) == 0)
        {
            linked = latest;
            targetStatus = SOURCE_NOTICE_COMPLETED;
        }
        else
        {
            linked = null;
            targetStatus = isInternalPlanNoticeCreatedStatus(source.getPlanStatus())
                    ? SOURCE_READY : source.getPlanStatus();
        }

        if (latest != null && (Integer.valueOf(STATUS_UNQUALIFIED).equals(latest.getStatus())
                || (Integer.valueOf(STATUS_DRAFT).equals(latest.getStatus()) && latest.getPreviousNoticeId() != null)))
            targetStatus = SfInternalWitnessPlanStatus.REISSUE_REQUIRED.getCode();
        int rows;
        if (linked == null)
        {
            rows = witnessNoticeMapper.clearInternalWitnessNoticeLink(planId, targetStatus, operName);
        }
        else
        {
            Date noticeDate = linked.getCustomerAttendDate() == null
                    ? linked.getWitnessDate() : linked.getCustomerAttendDate();
            rows = witnessNoticeMapper.updateInternalWitnessNoticeLink(planId, noticeDate, linked.getNoticeNo(),
                    targetStatus, operName);
        }
        notificationService.syncInternalWitnessPlan(planId);
    }

    private void enrichWorkflowSummary(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() == null)
        {
            notice.setWorkflowFormKey(formKey(notice));
            JSONArray nodes = readEnabledNodesOrEmpty();
            notice.setWorkflowNodes(workflowNodes(nodes));
            enrichWorkflowButtons(notice, nodes, nodeIndexByStage(notice.getStage()));
            notice.setCanWithdraw(false);
            return;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            return;
        }
        notice.setWorkflowFormKey(instance.getFormKey());
        applyWorkflow(notice, instance);
        notice.setCurrentNodeCode(instance.getCurrentNodeCode());
        notice.setCurrentNodeName(instance.getCurrentNodeName());
        notice.setCurrentAssigneeName(instance.getCurrentAssigneeName());
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        notice.setWorkflowNodes(workflowNodes(nodes));
        enrichWorkflowButtons(notice, nodes, instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex());
        List<Long> pendingIds = new ArrayList<>();
        int completed = 0;
        int total = 0;
        List<SysWorkflowTask> tasks = workflowInstanceService.selectWorkflowTaskHistory(instance.getInstanceId());
        if (tasks != null)
        {
            for (SysWorkflowTask task : tasks)
            {
                if (!Integer.valueOf(instance.getCurrentNodeRound()).equals(task.getNodeRound())
                        || !Integer.valueOf(0).equals(task.getRecordType())
                        || WorkflowAction.TRANSFER.getCode().equals(task.getActionCode()))
                {
                    continue;
                }
                total++;
                if (Integer.valueOf(1).equals(task.getTaskStatus()))
                {
                    completed++;
                }
                else if (Integer.valueOf(0).equals(task.getTaskStatus()) && task.getAssigneeUserId() != null)
                {
                    pendingIds.add(task.getAssigneeUserId());
                }
            }
        }
        notice.setCurrentAssigneeIds(pendingIds);
        notice.setCompletedAssigneeCount(completed);
        notice.setTotalAssigneeCount(total);
    }

    private void enrichWorkflowButtons(SfWitnessNotice notice, JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex < 0 || nodeIndex >= nodes.size())
        {
            notice.setCanReject(false);
            notice.setSubmitButtonText("提交");
            return;
        }
        JSONObject node = nodes.getJSONObject(nodeIndex);
        WorkflowNodeType nodeType = WorkflowNodeType.fromValue(node.get("type"));
        notice.setCurrentNodeType(nodeType.getCode());
        if (StringUtils.isEmpty(notice.getCurrentNodeName()))
        {
            notice.setCurrentNodeName(trim(node.getString("name")));
        }
        // 结束节点按流程配置不保存 signMode，也不展示退回/提交类动作。
        if (WorkflowNodeType.END == nodeType)
        {
            notice.setCanReject(false);
            notice.setSubmitButtonText("提交");
            return;
        }
        notice.setSignMode(WorkflowSignMode.fromCode(node.getInteger("signMode"), node.getString("name")).getCode());
        notice.setCanReject(WorkflowNodeActions.canReject(nodes, nodeIndex));
        String configured = trim(node.getString("submitButtonText"));
        notice.setSubmitButtonText(StringUtils.isEmpty(configured) ? submitButtonText(nodes, nodeIndex) : configured);
    }

    private boolean canOperate(SfWitnessNotice notice, Long userId)
    {
        if (userId == null || isTerminal(notice))
        {
            return false;
        }
        return workflowInstanceService.isCurrentAssignee(formKey(notice), notice.getWorkflowInstanceId(), userId);
    }

    /** 终止权限只代表见证通知流程管理员权限，当前办理人不能等同终止人。 */
    private boolean canTerminate(SfWitnessNotice notice, Long userId)
    {
        if (notice == null || notice.getWorkflowInstanceId() == null)
        {
            return false;
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        return isMiddleWorkflowNode(instance) && workflowInstanceService.isWorkflowManager(formKey(notice), userId);
    }

    private boolean canWithdraw(SfWitnessNotice notice, Long userId)
    {
        return notice != null && notice.getWorkflowInstanceId() != null
                && workflowInstanceService.canWithdrawWorkflowInstance(notice.getWorkflowInstanceId(), userId);
    }

    private boolean isMiddleWorkflowNode(SysWorkflowInstance instance)
    {
        if (instance == null || instance.getCurrentNodeIndex() == null)
        {
            return false;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int nodeIndex = instance.getCurrentNodeIndex();
        return nodeIndex > 0 && nodeIndex < nodes.size() - 1;
    }

    private void requireCanOperate(SfWitnessNotice notice, Long userId, String operation)
    {
        requireCanOperate(notice, userId, operation, false);
    }

    private void requireCanOperate(SfWitnessNotice notice, Long userId, String operation,
            boolean hasDraftSubmitPermission)
    {
        // 首节点无办理人提交只在草稿态退回菜单权限；实例启动后缺办理人必须报配置错误。
        if (notice.getWorkflowInstanceId() == null && !currentNodeHasAssignees(notice) && hasDraftSubmitPermission)
        {
            return;
        }
        boolean canOperate = canOperate(notice, userId);
        if (notice.getWorkflowInstanceId() != null && !currentNodeHasAssignees(notice) && !canOperate)
        {
            throw new ServiceException("当前流程节点未配置办理人，不能提交");
        }
        if (!canOperate)
        {
            throw new ServiceException("当前用户没有办理人权限，不能" + operation);
        }
    }

    private void requireLinkableDraft(SfWitnessNotice notice)
    {
        if (notice.getPreviousNoticeId() != null)
            throw new ServiceException("重发通知必须沿用原见证计划，不能重新选择来源");
        if (notice.getWorkflowInstanceId() != null || !Integer.valueOf(STATUS_DRAFT).equals(notice.getStatus()))
        {
            throw new ServiceException("见证通知已启动流程，不能重新选择来源计划");
        }
    }

    private void requireLinkedSourceBeforeStart(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() == null && notice.getInternalPlanId() == null
                && notice.getSupplierPlanId() == null)
        {
            throw new ServiceException("请先选择来源见证计划后再提交");
        }
    }

    /** 读取当前节点冻结办理人；实例或节点缺失时按已配置处理，让后续办理人校验失败关闭。 */
    private boolean currentNodeHasAssignees(SfWitnessNotice notice)
    {
        if (notice == null)
        {
            return true;
        }
        if (notice.getWorkflowInstanceId() == null)
        {
            return workflowInstanceService.hasFirstNodeAssignees(formKey());
        }
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            return true;
        }
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (index < 0 || index >= nodes.size())
        {
            return true;
        }
        JSONArray assignees = nodes.getJSONObject(index).getJSONArray("assignees");
        return assignees != null && !assignees.isEmpty();
    }

    private void requireCanTerminate(SfWitnessNotice notice, Long userId)
    {
        if (notice == null || notice.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程尚未启动，不能终止");
        }
        if (!canTerminate(notice, userId))
        {
            throw new ServiceException("当前用户不是流程管理员，不能终止流程");
        }
    }

    private Long requireInstanceId(SfWitnessNotice notice)
    {
        if (notice.getWorkflowInstanceId() == null)
        {
            throw new ServiceException("流程实例不存在，不能撤回");
        }
        return notice.getWorkflowInstanceId();
    }

    private void requireExpectedStage(SfWitnessNotice current, SfWitnessNotice incoming)
    {
        if (current.getWorkflowInstanceId() != null)
            com.liangyu.system.utils.WitnessNoticeWorkflowContract.requireNodes(
                    readNodes(requireWorkflowInstance(current).getConfigSnapshot()));
        if (incoming != null && incoming.getStage() != null
                && !incoming.getStage().equals(current.getStage()))
        {
            throw new ServiceException("见证通知当前节点已变化，请刷新后重试");
        }
    }

    /** 主流程按钮动作统一使用 submit，按钮文字由节点配置决定。 */
    private String primaryAction(SysWorkflowInstance instance)
    {
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (index < 0 || index >= nodes.size())
        {
            throw new ServiceException("当前工作流节点配置无效");
        }
        return "submit";
    }

    /** 保存允许不完整草稿，只有提交时按当前业务节点校验原型必填项。 */
    private void validateCurrentStage(SfWitnessNotice notice)
    {
        if (isExecutionNode(notice))
        {
            JSONArray reports = parseJsonObject(notice.getExecutionJson(), "见证执行信息").getJSONArray("gaugeReports");
            if (reports != null) for (int i = 0; i < reports.size(); i++)
                if (StringUtils.isEmpty(reports.getJSONObject(i).getString("uid")))
                    throw new ServiceException("请查询量具报告后提交，或移除未关联的量具编号");
        }
        int stage = notice.getStage() == null ? STAGE_ENTRY : notice.getStage();
        if (stage == STAGE_ENTRY)
        {
            requireValue(notice.getProductType(), "产品类型");
            requireText(notice.getComponentName(), "部件名称");
            requireText(notice.getJobNo(), "项目工号");
            requireText(parseJsonObject(notice.getFormJson(), "见证通知表单").getString("witnessLocation"), "见证地点");
            requireText(notice.getWitnessPoint(), "见证点");
            if (notice.getSupplierPlanId() == null
                    && !Objects.equals(notice.getCategoryType(), SfWitnessNoticePlanSourceType.SUPPLIER.getCode()))
                requireText(notice.getPlanProcess(), "工序名称");
            // 草稿可待完善；正式提交不可把来源原文或失效值伪装成供方字典编码。
            if (Objects.equals(notice.getCategoryType(), SfWitnessNoticePlanSourceType.SUPPLIER.getCode()))
            {
                if (!dictLabelMap(WITNESS_POINT_DICT).containsKey(notice.getWitnessPoint()))
                    throw new ServiceException("请选择有效的见证点");
            }
            requireValue(notice.getWitnessDate(), "见证日期");
            requireText(parseJsonObject(notice.getFormJson(), "见证通知表单").getString("witnessEndDate"), "见证结束日期");
            requireValue(notice.getNoticeDate(), "提前通知日期");
            // 供方通知允许不填写处室/工区，厂内通知保留原必填约束。
            if (notice.getSupplierPlanId() == null
                    && !Objects.equals(notice.getCategoryType(), SfWitnessNoticePlanSourceType.SUPPLIER.getCode()))
                requireText(notice.getWorkArea(), "发起通知的处室 / 工区");
            return;
        }
        if (stage == STAGE_CUSTOMER)
        {
            JSONObject data = parseAttendJsonObject(notice.getCustomerAttendJson(), "客户出席信息");
            if (!validateAttend(data, "客户出席人员", "放弃依据"))
            {
                requireValue(notice.getCustomerAttendDate(), "客户出席计划日期");
            }
            return;
        }
        if (stage == STAGE_EXECUTION)
        {
            JSONObject attendance = parseAttendJsonObject(notice.getInternalAttendJson(), "内部出席信息");
            if (!validateAttend(attendance, "内部出席人员", "放弃原因"))
                requireText(attendance.getString("confirmedDate"), "内部出席确认日期");
            JSONObject data = parseJsonObject(notice.getExecutionJson(), "见证执行信息");
            requireText(data.getString("detail"), "见证详细情况");
            requireValue(notice.getWitnessResult(), "见证结论");
            requirePeople(data.getJSONArray("personnel"), "见证人员");
            if (StringUtils.isEmpty(trim(data.getString("executionDate"))) && notice.getWitnessDate() == null)
            {
                throw new ServiceException("请填写见证日期");
            }
            return;
        }
        if (stage == STAGE_CLOSE)
        {
            parseJsonObject(notice.getAuditJson(), "审核信息");
            if (notice.getInternalPlanId() != null)
            {
                requireValue(notice.getWitnessStatus(), "见证状态");
                requireValue(notice.getIsOverPoint(), "是否越点");
            }
        }
    }

    /** 审核关闭签字来自本次流程实际办理人，避免客户端伪造或被要求手工填写。 */
    private void backfillCloseAuditSnapshot(SfWitnessNotice notice, String operName)
    {
        if (notice == null || !Integer.valueOf(STAGE_CLOSE).equals(notice.getStage()))
        {
            return;
        }
        JSONObject data = parseJsonObject(notice.getAuditJson(), "审核信息");
        data.put("reviewer", trim(operName));
        // 保存精确到秒的审核办理时间，与流程签字展示口径一致。
        data.put("reviewDate", DateUtils.getTime());
        notice.setAuditJson(data.toJSONString());
    }

    /** Returns true when the node chose waiver, so attendance-only fields stay optional. */
    private boolean validateAttend(JSONObject data, String peopleLabel, String waiverLabel)
    {
        Integer participate = data.getInteger("participate");
        requireValue(participate, "见证参与 / 放弃");
        if (Integer.valueOf(0).equals(participate))
        {
            requireText(data.getString("waiverReason"), waiverLabel);
            return true;
        }
        requirePeople(data.getJSONArray("attendees"), peopleLabel);
        return false;
    }

    private void requirePeople(JSONArray people, String label)
    {
        if (people == null || people.isEmpty())
        {
            throw new ServiceException("请填写" + label);
        }
        for (int i = 0; i < people.size(); i++)
        {
            Object item = people.get(i);
            String name = item instanceof JSONObject
                    ? ((JSONObject) item).getString("name")
                    : String.valueOf(item == null ? "" : item);
            if (!StringUtils.isEmpty(trim(name)))
            {
                return;
            }
        }
        throw new ServiceException("请填写" + label);
    }

    private void requireText(String value, String label)
    {
        if (StringUtils.isEmpty(trim(value)))
        {
            throw new ServiceException("请填写" + label);
        }
    }

    private void requireValue(Object value, String label)
    {
        if (value == null)
        {
            throw new ServiceException("请填写" + label);
        }
    }

    private boolean canStartWorkflow(Long userId)
    {
        return userId != null && workflowInstanceService.isFirstNodeAssignee(formKey(), userId);
    }

    private void requireEditable(SfWitnessNotice notice)
    {
        if (isTerminal(notice))
        {
            throw new ServiceException("见证通知已关闭或终止，不能修改");
        }
    }

    private boolean isTerminal(SfWitnessNotice notice)
    {
        return notice != null && (Integer.valueOf(STATUS_CLOSED).equals(notice.getStatus())
                || Integer.valueOf(STATUS_TERMINATED).equals(notice.getStatus())
                || Integer.valueOf(STATUS_UNQUALIFIED).equals(notice.getStatus()));
    }

    private SfWitnessNotice requireExisting(Long noticeId)
    {
        if (noticeId == null)
        {
            throw new ServiceException("见证通知ID不能为空");
        }
        SfWitnessNotice notice = batchWriteNotices.get() != null && batchWriteNotices.get().containsKey(noticeId)
                ? batchWriteNotices.get().get(noticeId) : witnessNoticeMapper.selectWitnessNoticeById(noticeId);
        if (notice == null)
        {
            throw new ServiceException("见证通知不存在");
        }
        assertNoticeScope(notice);
        return notice;
    }

    private SfWitnessNotice requireLockedExisting(Long noticeId)
    {
        if (batchWriteNotices.get() != null)
        {
            SfWitnessNotice locked = batchWriteNotices.get().get(noticeId);
            if (locked == null) throw new ServiceException("整批事务不能办理未锁定的通知单");
            assertNoticeScope(locked);
            return locked;
        }
        SfWitnessNotice notice = witnessNoticeMapper.selectWitnessNoticeByIdForUpdate(noticeId);
        if (notice == null)
        {
            throw new ServiceException("见证通知不存在");
        }
        assertNoticeScope(notice);
        return notice;
    }

    private SysWorkflowInstance requireWorkflowInstance(SfWitnessNotice notice)
    {
        SysWorkflowInstance instance = workflowInstanceService.selectWorkflowInstanceById(notice.getWorkflowInstanceId());
        if (instance == null)
        {
            throw new ServiceException("流程实例不存在");
        }
        return instance;
    }

    /** 节点1正向提交保留旧指派，或初始化新通知的手动邀请模式；不提前创建协填待办。 */
    private void rememberProjectManager(SfWitnessNotice notice, SysWorkflowInstance instance, Long userId, String operator)
    {
        JSONArray nodes = readNodes(instance.getConfigSnapshot());
        int index = instance.getCurrentNodeIndex() == null ? 0 : instance.getCurrentNodeIndex();
        if (!containsText(nodes.getJSONObject(index).getJSONArray("sectionKeys"), "notice_entry")) return;
        if (WitnessNoticeSupplementSupport.isManual(notice.getFormJson()))
        {
            workflowInstanceService.initializeWitnessProjectManagerInvitation(instance.getInstanceId(), userId, operator);
            return;
        }
        JSONObject form = parseJsonObject(notice.getFormJson(), "见证通知表单");
        workflowInstanceService.rememberWitnessProjectManager(instance.getInstanceId(),
                form.getLong("projectManagerUserId"), form.getString("projectManagerUserName"), userId, operator);
    }

    private void mergeStableFields(SfWitnessNotice target, SfWitnessNotice old)
    {
        // 审核字段仅归当前审核关闭节点；整单保存和反向流转均不能伪造其它节点字段。
        boolean canEditClose = old.getInternalPlanId() != null && Integer.valueOf(STAGE_CLOSE).equals(old.getStage());
        if (!canEditClose || target.getWitnessStatus() == null) target.setWitnessStatus(old.getWitnessStatus());
        if (!canEditClose || target.getIsOverPoint() == null) target.setIsOverPoint(old.getIsOverPoint());
        // 厂内首节点已移除供方字段；保留数据库历史值，不影响后续节点原有编辑语义。
        if (old.getSupplierPlanId() == null && !Integer.valueOf(1).equals(old.getCategoryType())
                && (old.getStage() == null || old.getStage() == STAGE_ENTRY))
        {
            target.setSupplierName(old.getSupplierName());
            target.setSupplierContact(old.getSupplierContact());
            target.setSupplierPhone(old.getSupplierPhone());
        }
        JSONObject internal = parseJsonObject(target.getInternalAttendJson() == null
                ? old.getInternalAttendJson() : target.getInternalAttendJson(), "内部出席信息");
        JSONObject oldInternal = parseJsonObject(old.getInternalAttendJson(), "内部出席信息");
        internal.remove("qualityDefaultsApplied");
        if (oldInternal.containsKey("qualityDefaultsApplied"))
            internal.put("qualityDefaultsApplied", oldInternal.get("qualityDefaultsApplied"));
        target.setInternalAttendJson(internal.toJSONString());
        target.setCategoryType(old.getCategoryType());
        // 供方分类创建后固定；历史常规或空值原样保留，不借保存动作迁移历史数据。
        if (Integer.valueOf(1).equals(old.getCategoryType())) target.setProductType(old.getProductType());
        target.setNoticeId(old.getNoticeId());
        target.setRevisionRootId(old.getRevisionRootId());
        target.setPreviousNoticeId(old.getPreviousNoticeId());
        target.setRevisionNo(old.getRevisionNo());
        target.setBatchId(old.getBatchId());
        target.setInternalPlanId(old.getInternalPlanId());
        target.setSupplierPlanId(old.getSupplierPlanId());
        target.setSupplierPlanVersion(old.getSupplierPlanVersion());
        target.setSourceProductType(old.getSourceProductType());
        target.setSerialNo(old.getSerialNo());
        target.setWorkflowInstanceId(old.getWorkflowInstanceId());
        target.setActiveKey(old.getActiveKey());
        target.setNoticeNo(old.getNoticeNo());
        target.setStage(old.getStage());
        target.setProgress(old.getProgress());
        target.setStatus(old.getStatus());
        target.setVersion(old.getVersion());
        target.setCreateBy(old.getCreateBy());
        target.setCreateTime(old.getCreateTime());
        target.setDelFlag(old.getDelFlag());
        // 兼容未携带新字段的旧客户端；显式空字符串仍表示清空号码。
        JSONObject form = parseJsonObject(target.getFormJson(), "见证通知表单");
        JSONObject oldForm = parseJsonObject(old.getFormJson(), "见证通知表单");
        form.remove(WitnessNoticeSupplementSupport.MODE_KEY);
        if (oldForm.containsKey(WitnessNoticeSupplementSupport.MODE_KEY))
            form.put(WitnessNoticeSupplementSupport.MODE_KEY, oldForm.get(WitnessNoticeSupplementSupport.MODE_KEY));
        boolean manual = WitnessNoticeSupplementSupport.isManual(old.getFormJson());
        boolean canSelectManager = manual ? Integer.valueOf(STAGE_CUSTOMER).equals(old.getStage())
                && (old.getWorkflowInstanceId() == null || !WitnessNoticeSupplementSupport.isInvited(requireWorkflowInstance(old)))
                : old.getStage() == null || old.getStage() == STAGE_ENTRY;
        for (String key : List.of("projectManagerUserId", "projectManagerUserName"))
        {
            if (!canSelectManager
                    && form.containsKey(key) && !Objects.equals(form.get(key), oldForm.get(key)))
                throw new ServiceException(manual ? "只有第二节点未邀请时可修改项目经理" : "只有节点1可修改项目经理");
            if (!form.containsKey(key) && oldForm.containsKey(key)) form.put(key, oldForm.get(key));
        }
        // 执行等后续节点只能保存实际执行日期，不能回写首节点范围和提前通知口径。
        if (old.getStage() != null && old.getStage() != STAGE_ENTRY)
        {
            target.setWitnessDate(old.getWitnessDate());
            for (String key : List.of("witnessEndDate", "noticeOffsetDays"))
            {
                form.remove(key);
                if (oldForm.containsKey(key)) form.put(key, oldForm.get(key));
            }
        }
        if (!form.containsKey("contactPhone") && oldForm.containsKey("contactPhone"))
        {
            form.put("contactPhone", oldForm.get("contactPhone"));
        }
        target.setFormJson(preserveMqcpForm(form.toJSONString(), old.getFormJson()));
    }

    private void copyEditableFields(SfWitnessNotice target, SfWitnessNotice source)
    {
        target.setCategoryType(source.getCategoryType());
        target.setProductType(source.getProductType());
        target.setJobNo(source.getJobNo());
        target.setProjectName(source.getProjectName());
        target.setPlanBasis(source.getPlanBasis());
        target.setComponentName(source.getComponentName());
        target.setSupplierName(source.getSupplierName());
        target.setPlanProcess(source.getPlanProcess());
        target.setWitnessPoint(source.getWitnessPoint());
        target.setPlannedWitnessDate(source.getPlannedWitnessDate());
        target.setWitnessDate(source.getWitnessDate());
        target.setNoticeDays(source.getNoticeDays());
        target.setNoticeDate(source.getNoticeDate());
        target.setWorkArea(source.getWorkArea());
        target.setSerialNo(source.getSerialNo());
        target.setIsAb(source.getIsAb());
        target.setMatchOffset(source.getMatchOffset());
        target.setCustomerWitness(source.getCustomerWitness());
        target.setSupplierContact(source.getSupplierContact());
        target.setSupplierPhone(source.getSupplierPhone());
        target.setCustomerAttendJson(source.getCustomerAttendJson());
        target.setInternalAttendJson(source.getInternalAttendJson());
        target.setCustomerAttendDate(source.getCustomerAttendDate());
        target.setExecutionJson(source.getExecutionJson());
        target.setWitnessResult(source.getWitnessResult());
        target.setAuditJson(source.getAuditJson());
        target.setAuditResult(source.getAuditResult());
        target.setFormJson(source.getFormJson());
        target.setAttachmentJson(source.getAttachmentJson());
        target.setRemark(source.getRemark());
    }

    /** 每张新通知首次进入审核时初始化一次；退回重提不得覆盖审核人已保存的选择。 */
    private void initializeInternalCloseFields(SfWitnessNotice notice)
    {
        if (notice.getInternalPlanId() == null || !Integer.valueOf(STAGE_CLOSE).equals(notice.getStage())
                || notice.getWitnessStatus() != null) return;
        boolean firstPass = Integer.valueOf(1).equals(notice.getWitnessResult())
                && !witnessNoticeMapper.hasPriorInternalExecution(notice.getInternalPlanId(), notice.getNoticeId());
        notice.setWitnessStatus(firstPass ? SfInternalWitnessResult.FIRST_PASS.getCode() : SfInternalWitnessResult.NON_FIRST_PASS.getCode());
        if (notice.getIsOverPoint() == null) notice.setIsOverPoint(SfWitnessNoticeYesNo.NO.getCode());
    }

    private void initializeNewProjectManager(SfWitnessNotice notice)
    {
        JSONObject form = parseJsonObject(notice.getFormJson(), "见证通知表单");
        form.put(WitnessNoticeSupplementSupport.MODE_KEY, WitnessNoticeSupplementSupport.MANUAL);
        form.remove("projectManagerUserId");
        form.remove("projectManagerUserName");
        notice.setFormJson(form.toJSONString());
        JSONObject attend = parseJsonObject(notice.getCustomerAttendJson(), "客户出席信息");
        attend.remove(WitnessNoticeSupplementSupport.OPINION);
        notice.setCustomerAttendJson(attend.toJSONString());
        JSONArray files = JSON.parseArray(defaultJsonArray(notice.getAttachmentJson()));
        files.removeIf(value -> value instanceof JSONObject file && WitnessNoticeSupplementSupport.SECTION.equals(file.getString("sectionKey")));
        notice.setAttachmentJson(files.toJSONString());
    }

    /** 写入及预览时清空供方工序，来源关联兼容旧分类；读取历史单据时不迁移原值。 */
    private void clearSupplierPlanProcess(SfWitnessNotice notice)
    {
        if (notice.getSupplierPlanId() != null
                || Objects.equals(notice.getCategoryType(), SfWitnessNoticePlanSourceType.SUPPLIER.getCode()))
            notice.setPlanProcess("");
    }

    private void normalize(SfWitnessNotice notice)
    {
        syncClassificationFlags(notice);
        if (notice.getWitnessStatus() != null && !Integer.valueOf(SfInternalWitnessResult.FIRST_PASS.getCode()).equals(notice.getWitnessStatus())
                && !Integer.valueOf(SfInternalWitnessResult.NON_FIRST_PASS.getCode()).equals(notice.getWitnessStatus()))
            throw new ServiceException("见证状态只能为一次通过或非一次通过");
        if (notice.getIsOverPoint() != null && BusinessYesNo.parseCode(notice.getIsOverPoint()) == null)
            throw new ServiceException("是否越点只能为否或是");
        if (notice.getIsOverPoint() == null) notice.setIsOverPoint(SfWitnessNoticeYesNo.NO.getCode());
        notice.setNoticeNo(trim(notice.getNoticeNo()));
        notice.setJobNo(trim(notice.getJobNo()));
        notice.setProjectName(trim(notice.getProjectName()));
        notice.setComponentName(trim(notice.getComponentName()));
        notice.setSupplierName(trim(notice.getSupplierName()));
        notice.setPlanProcess(trim(notice.getPlanProcess()));
        clearSupplierPlanProcess(notice);
        notice.setWitnessPoint(trim(notice.getWitnessPoint()));
        notice.setWorkArea(trim(notice.getWorkArea()));
        notice.setSerialNo(trim(notice.getSerialNo()));
        notice.setSupplierContact(trim(notice.getSupplierContact()));
        notice.setCustomerAttendJson(normalizeAttendJsonObject(notice.getCustomerAttendJson(), "客户出席信息"));
        notice.setInternalAttendJson(normalizeAttendJsonObject(notice.getInternalAttendJson(), "内部出席信息"));
        notice.setExecutionJson(normalizeJsonObject(notice.getExecutionJson(), "见证执行信息"));
        notice.setAuditJson(normalizeJsonObject(notice.getAuditJson(), "审核信息"));
        JSONObject form = parseJsonObject(notice.getFormJson(), "见证通知表单");
        validateContactPhone(form.get("contactPhone"), "联系方式");
        normalizeProjectManager(notice, form);
        normalizeNoticeDates(notice, form);
        notice.setFormJson(form.toJSONString());
        notice.setAttachmentJson(normalizeJsonArray(notice.getAttachmentJson(), "附件信息"));
        if (notice.getVersion() == null)
        {
            notice.setVersion(0);
        }
    }

    /** 候选取全部启用用户，拒绝名称冒充ID或由客户端伪造姓名快照。 */
    private void normalizeProjectManager(SfWitnessNotice notice, JSONObject form)
    {
        boolean manual = WitnessNoticeSupplementSupport.isManual(notice.getFormJson());
        if (manual ? !Integer.valueOf(STAGE_CUSTOMER).equals(notice.getStage())
                : notice.getStage() != null && notice.getStage() != STAGE_ENTRY) return;
        Object raw = form.get("projectManagerUserId");
        if (raw == null)
        {
            form.put("projectManagerUserName", "");
            return;
        }
        Long id;
        try
        {
            if (!(raw instanceof Number)) throw new NumberFormatException();
            id = new BigDecimal(raw.toString()).longValueExact();
            if (id <= 0) throw new NumberFormatException();
        }
        catch (ArithmeticException | NumberFormatException error)
        { throw new ServiceException("项目经理必须选择有效的系统用户"); }
        SysUser manager = activeUserById(id);
        if (manager == null) throw new ServiceException("项目经理不存在或已停用，请重新选择或清空");
        form.put("projectManagerUserId", id);
        form.put("projectManagerUserName", StringUtils.isEmpty(manager.getNickName()) ? manager.getUserName() : manager.getNickName());
    }

    /** 暂存可缺起止日期；已填写值必须有效，派生通知日期始终由服务端重算。 */
    private void normalizeNoticeDates(SfWitnessNotice notice, JSONObject form)
    {
        Object rawOffset = form.get("noticeOffsetDays");
        int offset = 0;
        if (rawOffset != null)
        {
            try
            {
                if (!(rawOffset instanceof Number)) throw new NumberFormatException();
                offset = new BigDecimal(rawOffset.toString()).intValueExact();
            }
            catch (ArithmeticException | NumberFormatException ex)
            {
                throw new ServiceException("修正天数必须为有效整数");
            }
        }
        form.put("noticeOffsetDays", offset);
        Object rawEnd = form.get("witnessEndDate");
        LocalDate end = null;
        if (rawEnd != null && !"".equals(rawEnd))
        {
            try
            {
                if (!(rawEnd instanceof String text) || !text.matches("\\d{4}-\\d{2}-\\d{2}"))
                    throw new DateTimeException("invalid date format");
                end = LocalDate.parse((String) rawEnd);
                if (end.getYear() < 1) throw new DateTimeException("invalid date year");
            }
            catch (DateTimeException ex)
            {
                throw new ServiceException("见证结束日期必须为有效日期（YYYY-MM-DD）");
            }
        }
        if (notice.getWitnessDate() == null)
        {
            notice.setNoticeDate(null);
            return;
        }
        LocalDate start = LocalDate.parse(DateUtils.parseDateToStr("yyyy-MM-dd", notice.getWitnessDate()));
        if (end != null && end.isBefore(start)) throw new ServiceException("见证结束日期不得早于开始日期");
        LocalDate calculated = start.plusDays(offset);
        if (start.getYear() < 1 || start.getYear() > 9999 || calculated.getYear() < 1 || calculated.getYear() > 9999)
            throw new ServiceException("修正后的提前通知日期超出有效日期范围");
        notice.setNoticeDate(DateUtils.parseDate(calculated.toString()));
    }

    /** 兼容旧核电筛选；冲突条件必须显式报错，不能静默扩大查询范围。 */
    private Integer normalizeProductTypeFilter(Integer productType, Integer isNuclear)
    {
        validateRange(productType, 0, 1, "产品类型筛选值不正确");
        validateRange(isNuclear, 0, 1, "是否核电筛选值不正确");
        if (productType != null && isNuclear != null && !productType.equals(isNuclear))
            throw badRequest("产品类型与是否核电筛选条件冲突");
        return productType == null ? isNuclear : productType;
    }

    private void normalizeQuery(SfWitnessNotice notice)
    {
        if (notice == null)
        {
            return;
        }
        notice.setProductType(normalizeProductTypeFilter(notice.getProductType(), notice.getIsNuclear()));
        notice.setIsNuclear(null);
        notice.setNoticeNo(trim(notice.getNoticeNo()));
        notice.setJobNo(trim(notice.getJobNo()));
        notice.setComponentName(trim(notice.getComponentName()));
        notice.setSupplierName(SupplierBusinessScope.supplier() ? trim(notice.getSupplierName()) : null);
        notice.setFilter(trim(notice.getFilter()));
        notice.setNoticeIds(trim(notice.getNoticeIds()));
    }

    private void normalizeCandidate(SfWitnessNoticeCandidatePlan plan)
    {
        if (plan == null)
        {
            return;
        }
        plan.setJobNo(trim(plan.getJobNo()));
        plan.setProjectName(trim(plan.getProjectName()));
        plan.setComponentName(trim(plan.getComponentName()));
        plan.setPlanProcessName(trim(plan.getPlanProcessName()));
        plan.setWitnessPointName(trim(plan.getWitnessPointName()));
        plan.setOwnerName(trim(plan.getOwnerName()));
        plan.setFilter(trim(plan.getFilter()));
    }

    /** 已有实例使用冻结节点名，草稿使用本次请求的启用配置；未知编码不冒充合法阶段。 */
    private void fillLabels(SfWitnessNotice notice, Map<Integer, String> labels)
    {
        SfInternalWitnessResult witnessStatus = SfInternalWitnessResult.fromCode(notice.getWitnessStatus());
        notice.setWitnessStatusLabel(witnessStatus == null ? null : witnessStatus.getLabel());
        notice.setIsOverPointLabel(Integer.valueOf(BusinessYesNo.YES.getCode()).equals(notice.getIsOverPoint())
                ? BusinessYesNo.YES.getLabel() : BusinessYesNo.NO.getLabel());
        if (notice.getCategoryType() == null)
        {
            notice.setCategoryType(0);
        }
        if (notice.getProductType() == null)
        {
            notice.setProductType(0);
        }
        syncClassificationFlags(notice);
        notice.setCategoryTypeLabel(notice.getCategoryType() == 0 ? "厂内见证点"
                : notice.getCategoryType() == 1 ? "供方见证点" : String.valueOf(notice.getCategoryType()));
        notice.setProductTypeLabel(notice.getProductType() == 0 ? "常规" : "核电");
        notice.setCustomerWitnessLabel(SfWitnessNoticeYesNo.label(notice.getCustomerWitness()));
        notice.setIsNuclearLabel(SfWitnessNoticeYesNo.label(notice.getIsNuclear()));
        SfWitnessNoticeStage stage = SfWitnessNoticeStage.fromCode(notice.getStage());
        notice.setStageLabel(stage == null ? "阶段异常"
                : firstNotBlank(notice.getCurrentNodeName(), labels.get(stage.getCode())));
        notice.setStatusLabel(SfWitnessNoticeStatus.fromCode(notice.getStatus()).getLabel());
        // 不合格结束保留执行阶段事实（重发和计划回写依赖），仅读侧展示为已结束，避免列表仍像待执行。
        if (Integer.valueOf(STATUS_UNQUALIFIED).equals(notice.getStatus()))
        {
            notice.setStageLabel(SfWitnessNoticeStatus.UNQUALIFIED.getLabel());
            notice.setProgress(SfWitnessNoticeStage.COMPLETED.getProgress());
        }
    }

    /** 来源计划展示以对应来源台账实时值为准，避免通知单快照旧值误导页面。 */
    private void fillSourcePlanText(SfWitnessNotice notice)
    {
        fillSourcePlanText(notice, null);
    }

    /** 来源名称已有快照时直接展示；整批只消费本次集中读取的来源，不再逐单补查。 */
    private void fillSourcePlanText(SfWitnessNotice notice, Map<Long, SfInternalWitnessPlan> sources)
    {
        if (notice == null)
        {
            return;
        }
        if (notice.getSupplierPlanId() != null)
        {
            SfSupplierWitnessPlan source = witnessNoticeMapper.selectSupplierWitnessPlanById(notice.getSupplierPlanId());
            if (source != null)
            {
                List<String> parts = new ArrayList<>();
                addText(parts, StringUtils.isEmpty(trim(source.getProjectName()))
                        ? source.getJobNo() : source.getProjectName());
                addText(parts, source.getComponentName());
                addText(parts, dictLabel(dictLabelMap(WITNESS_POINT_DICT), source.getWitnessPoint()));
                notice.setSourcePlanText(String.join(" · ", parts));
            }
            return;
        }
        if (notice.getInternalPlanId() == null)
        {
            return;
        }
        SfInternalWitnessPlan source = sources == null
                ? witnessNoticeMapper.selectInternalWitnessPlanById(notice.getInternalPlanId())
                : sources.get(notice.getInternalPlanId());
        if (source == null)
        {
            return;
        }
        List<String> parts = new ArrayList<>();
        addText(parts, StringUtils.isEmpty(trim(source.getProjectName()))
                ? source.getJobNo() : source.getProjectName());
        addText(parts, source.getComponentName());
        String point = trim(source.getWitnessPointName());
        if (point.isEmpty()) point = dictLabel(dictLabelMap(WITNESS_POINT_DICT), source.getWitnessPointValue());
        addText(parts, point);
        notice.setSourcePlanText(String.join(" · ", parts));
    }

    private void addText(List<String> parts, String value)
    {
        String text = trim(value);
        if (!StringUtils.isEmpty(text))
        {
            parts.add(text);
        }
    }

    private JSONArray readNodes(String configSnapshot)
    {
        JSONObject config = JSON.parseObject(StringUtils.defaultIfEmpty(configSnapshot, "{}"));
        JSONArray nodes = config.getJSONArray("nodes");
        return nodes == null ? new JSONArray() : nodes;
    }

    /** 仅查询启用配置，不为列表、筛选或草稿展示自动发布流程快照。 */
    private JSONArray readEnabledNodesOrEmpty()
    {
        SysWorkflowConfig query = new SysWorkflowConfig();
        query.setFormKey(formKey());
        query.setStatus(WorkflowConfigStatus.ENABLED.getCode());
        List<SysWorkflowConfig> configs = workflowConfigService.selectWorkflowConfigList(query);
        return configs == null || configs.isEmpty() ? new JSONArray() : readNodes(configs.getFirst().getConfigJson());
    }

    /** 五阶段标准名只作展示兜底，实例或启用配置的有效节点名称优先。 */
    private Map<Integer, String> stageLabels(JSONArray nodes)
    {
        Map<Integer, String> labels = new LinkedHashMap<>();
        for (SfWitnessNoticeStage stage : SfWitnessNoticeStage.values())
        {
            labels.put(stage.getCode(), stage.getLabel());
        }
        if (nodes != null)
        {
            for (int i = 0; i < nodes.size(); i++)
            {
                JSONObject node = nodes.getJSONObject(i);
                Integer stage = stageForNode(node, i);
                String name = trim(node.getString("name"));
                if (labels.containsKey(stage) && !StringUtils.isEmpty(name))
                {
                    labels.put(stage, name);
                }
            }
        }
        return labels;
    }

    private JSONArray workflowNodes(JSONArray nodes)
    {
        JSONArray values = new JSONArray();
        for (int i = 0; i < nodes.size(); i++)
        {
            JSONObject source = nodes.getJSONObject(i);
            JSONObject node = new JSONObject();
            // 未启动草稿读取原配置时也沿用运行时的默认编码，保持步骤锚点和节点身份稳定。
            String nodeCode = trim(source.getString("nodeCode")).toUpperCase();
            node.put("nodeCode", StringUtils.isEmpty(nodeCode) ? "NODE_" + (i + 1) : nodeCode);
            node.put("name", trim(source.getString("name")));
            node.put("type", source.get("type"));
            node.put("role", trim(source.getString("role")));
            node.put("note", trim(source.getString("note")));
            node.put("submitButtonText", trim(source.getString("submitButtonText")));
            node.put("stage", stageForNode(source, i));
            node.put("sectionKeys", source.get("sectionKeys"));
            node.put("actions", source.get("actions"));
            node.put("allowReject", WorkflowNodeActions.canReject(nodes, i));
            node.put("rollbackRule", source.get("rollbackRule"));
            node.put("signMode", source.get("signMode"));
            values.add(node);
        }
        return values;
    }

    private Integer stageForNode(JSONObject node, int index)
    {
        // 旧快照可能把结束节点标为阶段4；只修正响应映射，不改写冻结快照。
        if (WorkflowNodeType.END == WorkflowNodeType.fromValue(node.get("type")))
        {
            return STAGE_COMPLETED;
        }
        if (node.getInteger("stage") != null)
        {
            return node.getInteger("stage");
        }
        return Math.max(STAGE_ENTRY, Math.min(STAGE_CLOSE, index));
    }

    private int nodeIndexByStage(Integer stage)
    {
        return stage == null ? 0 : Math.max(0, Math.min(STAGE_COMPLETED, stage));
    }

    private String submitButtonText(JSONArray nodes, int nodeIndex)
    {
        if (nodeIndex + 1 >= nodes.size())
        {
            return "提交";
        }
        JSONObject next = nodes.getJSONObject(nodeIndex + 1);
        if (WorkflowNodeType.END == WorkflowNodeType.fromValue(next.get("type")))
        {
            return "提交";
        }
        String nextName = trim(next.getString("name"));
        return StringUtils.isEmpty(nextName) ? "提交" : "提交至" + nextName;
    }

    private JSONObject workflowRound(SysWorkflowTask task)
    {
        JSONObject round = new JSONObject();
        round.put("nodeRound", task.getNodeRound());
        round.put("nodeIndex", task.getNodeIndex());
        round.put("nodeCode", task.getNodeCode());
        round.put("nodeName", task.getNodeName());
        round.put("signMode", task.getSignMode());
        round.put("tasks", new JSONArray());
        return round;
    }

    private JSONObject workflowTask(SysWorkflowTask task)
    {
        JSONObject item = new JSONObject();
        item.put("taskId", task.getTaskId());
        item.put("recordType", task.getRecordType());
        item.put("assigneeUserId", task.getAssigneeUserId());
        item.put("assigneeUserName", task.getAssigneeUserName());
        item.put("taskStatus", task.getTaskStatus());
        item.put("actionCode", task.getActionCode());
        item.put("opinion", task.getOpinion());
        item.put("toNodeCode", task.getToNodeCode());
        item.put("toNodeName", task.getToNodeName());
        item.put("operateTime", task.getOperateTime());
        item.put("remark", task.getRemark());
        return item;
    }

    private JSONArray options(Object[][] rows)
    {
        JSONArray options = new JSONArray();
        for (Object[] row : rows)
        {
            JSONObject option = new JSONObject();
            option.put("label", row[0]);
            option.put("value", row[1]);
            options.add(option);
        }
        return options;
    }

    private JSONArray dictOptions(String dictType)
    {
        JSONArray options = new JSONArray();
        if (dictDataService == null)
        {
            return options;
        }
        List<SfDictData> rows = dictDataService.selectDictDataByDictType(dictType);
        if (rows == null)
        {
            return options;
        }
        for (SfDictData row : rows)
        {
            JSONObject option = new JSONObject();
            option.put("label", row.getDictLabel());
            option.put("value", row.getDictValue());
            options.add(option);
        }
        return options;
    }

    private String supplierWitnessPointCode(String sourceValue)
    {
        String value = trim(sourceValue);
        if (value.isEmpty()) return null;
        Map<String, String> labels = dictLabelMap(WITNESS_POINT_DICT);
        if (labels.containsKey(value)) return value;
        List<String> matches = labels.entrySet().stream()
                .filter(entry -> value.equals(entry.getValue()) && StringUtils.isNotBlank(entry.getKey()))
                .map(Map.Entry::getKey).toList();
        return matches.size() == 1 ? matches.get(0) : null;
    }

    private Map<String, String> dictLabelMap(String dictType)
    {
        Map<String, String> labels = new LinkedHashMap<>();
        if (dictDataService == null)
        {
            return labels;
        }
        List<SfDictData> rows = dictDataService.selectDictDataByDictType(dictType);
        if (rows == null)
        {
            return labels;
        }
        for (SfDictData row : rows)
        {
            labels.put(row.getDictValue(), row.getDictLabel());
        }
        return labels;
    }

    private String dictLabel(Map<String, String> labels, String value)
    {
        return labels.getOrDefault(value, value);
    }

    private String firstNotBlank(String... values)
    {
        for (String value : values)
        {
            if (StringUtils.isNotBlank(value))
            {
                return value;
            }
        }
        return null;
    }

    private String defaultJsonObject(String value)
    {
        return StringUtils.defaultIfEmpty(trim(value), "{}");
    }

    private String defaultJsonArray(String value)
    {
        return StringUtils.defaultIfEmpty(trim(value), "[]");
    }

    private JSONObject parseJsonObject(String value, String label)
    {
        try
        {
            JSONObject object = JSON.parseObject(defaultJsonObject(value));
            if (object == null)
            {
                throw new ServiceException(label + "格式不正确");
            }
            return object;
        }
        catch (ServiceException exception)
        {
            throw exception;
        }
        catch (Exception exception)
        {
            throw new ServiceException(label + "格式不正确");
        }
    }

    /** JSON 字段在写入边界统一校验，格式错误转换为可读业务异常而不是 500。 */
    private String normalizeJsonObject(String value, String label)
    {
        return parseJsonObject(value, label).toJSONString();
    }

    /** 出席节点页面默认显示参与；保存和校验时补齐该值，避免展示默认值未落入 JSON。 */
    private JSONObject parseAttendJsonObject(String value, String label)
    {
        JSONObject data = parseJsonObject(value, label);
        Object participate = data.get("participate");
        if (participate == null || StringUtils.isEmpty(trim(String.valueOf(participate))))
        {
            data.put("participate", SfWitnessNoticeParticipation.PARTICIPATE.getCode());
        }
        return data;
    }

    /** JSON 联系号码必须保持字符串，避免数值转换丢失前导零；不限制号码格式。 */
    private void validateContactPhone(Object value, String label)
    {
        if (value == null)
        {
            return;
        }
        if (!(value instanceof String))
        {
            throw new ServiceException(label + "必须为文本");
        }
        if (((String) value).length() > 50)
        {
            throw new ServiceException(label + "长度不能超过50个字符");
        }
    }

    private String normalizeAttendJsonObject(String value, String label)
    {
        return parseAttendJsonObject(value, label).toJSONString();
    }

    private String normalizeJsonArray(String value, String label)
    {
        try
        {
            JSONArray array = JSON.parseArray(defaultJsonArray(value));
            if (array == null)
            {
                throw new ServiceException(label + "格式不正确");
            }
            return array.toJSONString();
        }
        catch (ServiceException exception)
        {
            throw exception;
        }
        catch (Exception exception)
        {
            throw new ServiceException(label + "格式不正确");
        }
    }

    private void checkBody(SfWitnessNotice notice)
    {
        if (notice == null)
        {
            throw new ServiceException("见证通知不能为空");
        }
    }

    /** 将可选文本筛选去除首尾空格，空白值归一化为null。 */
    private String trimToNull(String value)
    {
        if (value == null || value.trim().isEmpty())
        {
            return null;
        }
        return value.trim();
    }

    private String trim(String value)
    {
        return value == null ? "" : value.trim();
    }

    /** 在业务保存与流程推进之间追加差异；外层事务失败时业务和审计一起回滚，日志归属原节点。 */
    private void recordFormChange(JSONObject before, SfWitnessNotice current, Long userId, String operName, String source)
    {
        if (current.getWorkflowInstanceId() == null || before == null) return;
        JSONObject after = WorkflowBusinessFormAudit.capture(current);
        JSONObject previousAttend = before.getJSONObject("customerAttend");
        JSONObject nextAttend = after.getJSONObject("customerAttend");
        if (!Objects.equals(previousAttend == null ? null : previousAttend.getString(WitnessNoticeSupplementSupport.OPINION),
                    nextAttend == null ? null : nextAttend.getString(WitnessNoticeSupplementSupport.OPINION))
                || !Objects.equals(supplementAttachments(before.getJSONArray("attachments")), supplementAttachments(after.getJSONArray("attachments"))))
            source += WitnessNoticeSupplementSupport.containsUser(requireWorkflowInstance(current), userId)
                    ? "（项目经理本人补充）" : "（节点办理人代填）";
        workflowInstanceService.recordFormSave(current.getWorkflowInstanceId(), userId, operName, source,
                WorkflowBusinessFormAudit.diff(BusinessFormKey.WITNESS_NOTICE, before, after));
    }

    private JSONArray supplementAttachments(JSONArray files)
    {
        JSONArray result = new JSONArray();
        if (files != null) for (Object value : files)
            if (value instanceof JSONObject file && WitnessNoticeSupplementSupport.SECTION.equals(file.getString("sectionKey"))) result.add(file);
        return result;
    }
}

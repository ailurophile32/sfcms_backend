package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.WorkflowOperatorStrategy;
import com.liangyu.system.enums.WorkflowSignMode;
import com.liangyu.system.mapper.SfQualityMonitorReleaseMapper;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.mapper.SysUserMapper;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** 放行实例保存原负责人顺序，运行时只在原名单与当前有效台账人员的交集中替补。 */
@Component
public class QualityReleaseOwnerPolicy
{
    public static final String SNAPSHOT_KEY = "qualityReleaseOwners";
    public static final String SOURCE_LABEL = "监造协议台账负责人";
    public static final String REMOVED_ACTION = "ownerUnavailable";
    private static final Set<String> NODES = Set.of("RELEASE_PREPARATION", "APPROVAL_RELEASE",
            "APPROVAL_CONFIRM", "MONITOR_APPROVAL_RELEASE", "MONITOR_APPROVAL_CONFIRM");
    private final SfSupervisionAgreementMapper agreements;
    private final SfQualityMonitorReleaseMapper releases;
    private final SysUserMapper users;

    /** 复用台账、放行和用户的现有数据访问层，不引入跨请求名单缓存。 */
    public QualityReleaseOwnerPolicy(SfSupervisionAgreementMapper agreements,
            SfQualityMonitorReleaseMapper releases, SysUserMapper users)
    {
        this.agreements = agreements;
        this.releases = releases;
        this.users = users;
    }

    /** 仅带版本标识的新放行实例启用规则，其他模块和历史实例不受影响。 */
    public JSONObject snapshot(SysWorkflowInstance instance)
    {
        if (instance == null || !BusinessFormKey.QUALITY_RELEASE.code().equals(instance.getFormKey())) return null;
        JSONObject root = JSON.parseObject(instance.getConfigSnapshot());
        JSONObject policy = root == null ? null : root.getJSONObject(SNAPSHOT_KEY);
        return policy != null && Integer.valueOf(1).equals(policy.getInteger("version")) ? policy : null;
    }

    /** 工号使用首节点已保存的数据，不根据项目名称或最近更新时间猜测关联。 */
    public static String jobNo(String formJson)
    {
        JSONObject root = formJson == null || formJson.isBlank() ? null : JSON.parseObject(formJson);
        JSONObject data = root == null ? null : root.getJSONObject("data");
        String value = data == null ? null : data.getString("jobNo");
        return value == null ? "" : value.trim();
    }

    /** 发起前先锁台账，再由业务服务锁业务单和流程实例。草稿保存不要求台账完整。 */
    public String lockBeforeSubmit(SfQualityMonitorRelease release, SfQualityMonitorRelease incoming)
    {
        if (release.getWorkflowInstanceId() != null)
        {
            lockBoundAgreement(release);
            return null;
        }
        String form = incoming != null && incoming.getFormJson() != null ? incoming.getFormJson() : release.getFormJson();
        SfSupervisionAgreement agreement = findAgreement(jobNo(form));
        SfSupervisionAgreement locked = agreements.selectOwnerAgreementForUpdate(agreement.getAgreementId());
        if (locked == null || !"0".equals(locked.getDelFlag())
                || !Objects.equals(locked.getFactoryJobNoCapacity(), jobNo(form)))
            throw new ServiceException("监造协议台账已变更，请刷新后重新发起");
        return jobNo(form);
    }

    /** 已绑定单据始终通过稳定台账ID加锁，包括台账被逻辑删除后的阻断和恢复。 */
    public void lockBoundAgreement(SfQualityMonitorRelease release)
    {
        if (release != null && release.getSupervisionAgreementId() != null)
            agreements.selectOwnerAgreementForUpdate(release.getSupervisionAgreementId());
    }

    /** 初次发起和只读预览共用校验；绑定ID由真正发起事务单独写入。 */
    public JSONObject initialSnapshot(SfQualityMonitorRelease release)
    {
        String jobNo = jobNo(release.getFormJson());
        SfSupervisionAgreement agreement = findAgreement(jobNo);
        List<Long> ids = parseOwnerIds(agreement.getOwnerNames());
        if (ids.isEmpty()) throw new ServiceException("工号「" + jobNo + "」的监造协议台账未配置负责人，不能发起流程");
        Map<Long, SysUser> available = availableUsers(ids);
        List<Long> invalid = ids.stream().filter(id -> !available.containsKey(id)).toList();
        if (!invalid.isEmpty()) throw new ServiceException("工号「" + jobNo + "」的台账负责人不存在、停用、未激活或已删除：" + invalid);
        JSONObject result = new JSONObject();
        result.put("version", 1);
        result.put("agreementId", agreement.getAgreementId());
        result.put("jobNo", jobNo);
        result.put("ownerUserIds", ids);
        return result;
    }

    /** 工号必须命中唯一有效台账，不能取最新一条掩盖重复关联。 */
    private SfSupervisionAgreement findAgreement(String jobNo)
    {
        if (jobNo.isBlank()) throw new ServiceException("请填写工号，并在监造协议台账配置负责人后发起流程");
        List<SfSupervisionAgreement> matches = agreements.selectSupervisionAgreementsByJobNo(jobNo);
        if (matches.isEmpty()) throw new ServiceException("工号「" + jobNo + "」未关联有效监造协议台账，不能发起流程");
        if (matches.size() != 1) throw new ServiceException("工号「" + jobNo + "」匹配到多条监造协议台账，请先修正台账");
        return matches.get(0);
    }

    /** 台账保存的是有序稳定用户ID；不得过滤无效值后把B误当成发起时的A。 */
    static List<Long> parseOwnerIds(String value)
    {
        if (value == null || value.isBlank()) return List.of();
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (String token : value.split("/", -1))
        {
            try
            {
                long id = Long.parseLong(token.trim());
                if (id <= 0) throw new NumberFormatException();
                ids.add(id);
            }
            catch (NumberFormatException e)
            {
                throw new ServiceException("监造协议台账负责人ID无效，请重新选择负责人");
            }
        }
        return new ArrayList<>(ids);
    }

    /** 按原顺序返回仍在台账且账号有效的人；不把新增或重新排序的人纳入原名单。 */
    public JSONArray effectiveAssignees(JSONObject policy)
    {
        SfSupervisionAgreement agreement = agreements.selectSupervisionAgreementById(policy.getLong("agreementId"));
        Set<Long> current = agreement == null ? Set.of() : new LinkedHashSet<>(parseOwnerIds(agreement.getOwnerNames()));
        List<Long> original = policy.getJSONArray("ownerUserIds").toJavaList(Long.class);
        List<Long> candidates = original.stream().filter(current::contains).toList();
        Map<Long, SysUser> available = availableUsers(candidates);
        JSONArray result = new JSONArray();
        for (Long id : candidates)
        {
            SysUser user = available.get(id);
            if (user == null) continue;
            JSONObject item = new JSONObject();
            item.put("userId", id);
            item.put("userName", user.getUserName());
            item.put("nickName", user.getNickName());
            item.put("roleName", SOURCE_LABEL);
            result.add(item);
        }
        return result;
    }

    private Map<Long, SysUser> availableUsers(List<Long> ids)
    {
        return ids.isEmpty() ? Map.of() : users.selectWorkflowAssignees(ids).stream()
                .collect(Collectors.toMap(SysUser::getUserId, Function.identity(), (a, b) -> a));
    }

    /** 标记只改变人员来源和或签，原按钮、回退规则、抄送等配置保持。 */
    public void applyNode(JSONObject node, JSONArray assignees)
    {
        node.put("assignees", assignees);
        node.put("signMode", WorkflowSignMode.OR_SIGN.getCode());
        node.put("assigneesOverridden", true);
        node.put("operatorStrategy", WorkflowOperatorStrategy.ROLE.getCode());
        node.put("assigneeSourceLabel", SOURCE_LABEL);
        node.put("ownerNoticeUserId", assignees.isEmpty() ? null : assignees.getJSONObject(0).getLong("userId"));
        node.put("ownerDefaultUserIds", assignees.stream().map(item -> ((JSONObject) item).getLong("userId")).toList());
    }

    /** 查询当前真实业务单，不从客户端取得关联或负责人快照。 */
    public SfQualityMonitorRelease release(Long releaseId)
    {
        return releases.selectQualityMonitorReleaseById(releaseId);
    }

    /** 台账锁之后锁业务单，与普通流程动作和同步入口共用顺序。 */
    public void lockRelease(Long releaseId)
    {
        releases.selectQualityMonitorReleaseByIdForUpdate(releaseId);
    }

    /** 绑定发生在初次发起事务中，草稿预览不写库。 */
    public void bind(SfQualityMonitorRelease release, JSONObject policy)
    {
        release.setSupervisionAgreementId(policy.getLong("agreementId"));
        if (releases.bindSupervisionAgreement(release) != 1)
            throw new ServiceException("流程关联台账失败，请刷新后重试");
    }

    /** 台账关系有索引，多个单据按ID顺序返回。 */
    public List<SfQualityMonitorRelease> affectedReleases(Long agreementId)
    {
        return releases.selectOwnerPolicyReleases(agreementId);
    }

    /** 原名单包含用户时才同步，恢复账号也能定位已取消的原负责人。 */
    public List<Long> affectedAgreements(Long userId)
    {
        return releases.selectOwnerPolicyAgreementIds(userId);
    }

    /** 锁定台账记录，包含逻辑删除记录。 */
    public void lockAgreement(Long agreementId)
    {
        agreements.selectOwnerAgreementForUpdate(agreementId);
    }

    /** 使用稳定业务节点编码，流程配置调整展示顺序不会改变特殊节点范围。 */
    public static boolean specialNode(JSONObject node)
    {
        return node != null && NODES.contains(node.getString("nodeCode"));
    }

    /** 缺人错误同时供详情提示、预览和真实进入节点时使用。 */
    public String emptyReason(JSONObject policy)
    {
        return "工号「" + policy.getString("jobNo") + "」原台账负责人已无有效替补，不能进入台账负责人办理节点，请恢复原负责人";
    }
}

package com.liangyu.system.service;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.constant.HttpStatus;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUploadUtils;
import com.liangyu.system.domain.SfNuclearQualityPlan;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.enums.NuclearQualityPlanStatus;
import com.liangyu.system.enums.NuclearTemplateType;
import com.liangyu.system.enums.WorkflowInstanceStatus;
import com.liangyu.system.mapper.SfNuclearQualityPlanMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord.Revision;
import com.liangyu.system.utils.NuclearQualityPlanCoverWord.Signer;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignatures;
import com.liangyu.system.utils.NuclearQualityPlanRevision;
import com.liangyu.system.utils.NuclearQualityPlanWorkflowSignatures.Fact;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import javax.imageio.ImageIO;
import org.apache.poi.poifs.filesystem.FileMagic;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 核电封面只读导出：从已保存单据、版本链及流程审计读取数据，不修改原件或流程。 */
@Service
public class SfNuclearQualityPlanDocumentService
{
    private static final String INCOMPLETE_COVER = "封面信息不完整，无法导出，请处理以下问题后重试";
    private static final Map<String, String> NODE_NAMES = Map.of(
            NuclearQualityPlanWorkflowSignatures.PREPARATION, "工艺编制",
            NuclearQualityPlanWorkflowSignatures.REVIEW, "工艺内部编审核",
            NuclearQualityPlanWorkflowSignatures.APPROVAL, "工艺内部编批准",
            NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, "质控会签");
    private final ISfNuclearQualityPlanService planService;
    private final SfNuclearQualityPlanMapper planMapper;
    private final ISysWorkflowInstanceService workflowService;
    private final SysUserMapper userMapper;
    private final SysUserSignatureService signatureService;

    public SfNuclearQualityPlanDocumentService(ISfNuclearQualityPlanService planService,
            SfNuclearQualityPlanMapper planMapper, ISysWorkflowInstanceService workflowService,
            SysUserMapper userMapper, SysUserSignatureService signatureService)
    {
        this.planService = planService;
        this.planMapper = planMapper;
        this.workflowService = workflowService;
        this.userMapper = userMapper;
        this.signatureService = signatureService;
    }

    public record CoverCheck(boolean allowed, String reason, List<String> warnings) { }
    private record Prepared(SfNuclearQualityPlan plan, byte[] source, boolean cnnc, JSONObject data,
            List<Revision> revisions, List<Signer> countersigners, List<String> warnings) { }

    /** 权限在 Controller 及原详情边界检查，业务不可导出原因由页面直接展示。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CoverCheck check(Long planId, Long userId, String username)
    {
        planService.checkNuclearQualityPlanReadAccess(planId, userId, username);
        try
        {
            Prepared prepared = prepare(planId);
            return new CoverCheck(prepared.warnings().isEmpty(),
                    prepared.warnings().isEmpty() ? "" : INCOMPLETE_COVER, prepared.warnings());
        }
        catch (ServiceException error) { return new CoverCheck(false, error.getMessage(), List.of()); }
    }

    /** 下载独立复验，不信任先前预检结果；完整生成成功后才写入文件响应。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void exportDocument(Long planId, Long userId, String username, HttpServletResponse response)
    {
        planService.checkNuclearQualityPlanReadAccess(planId, userId, username);
        Prepared prepared = prepare(planId);
        // 下载独立阻断全部预检问题，且在生成文件及写入下载响应之前失败。
        if (!prepared.warnings().isEmpty())
            throw invalid(INCOMPLETE_COVER + "\n" + String.join("\n", prepared.warnings()));
        byte[] bytes = NuclearQualityPlanCoverWord.generate(prepared.source(), prepared.cnnc(), prepared.data(),
                prepared.revisions(), prepared.countersigners());
        String name = "核电质量计划封面_" + text(prepared.plan().getPlanNo()).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_")
                + "_" + text(prepared.plan().getRevision()).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_") + ".docx";
        response.setContentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        response.setContentLength(bytes.length);
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''"
                + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20"));
        try { response.getOutputStream().write(bytes); }
        catch (IOException error) { throw invalid("封面 Word 文件输出失败"); }
    }

    private Prepared prepare(Long planId)
    {
        SfNuclearQualityPlan plan = planMapper.selectNuclearQualityPlanById(planId);
        if (plan == null) throw invalid("质量计划不存在或已删除");
        NuclearQualityPlanRevision.apply(plan);
        if (Integer.valueOf(1).equals(plan.getPlanScope())) return prepareSupplier(plan);
        SysWorkflowInstance instance = plan.getWorkflowInstanceId() == null ? null
                : workflowService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
        if (!Objects.equals(plan.getStatus(), NuclearQualityPlanStatus.COMPLETED.getCode()) || instance == null
                || !Objects.equals(instance.getInstanceStatus(), WorkflowInstanceStatus.COMPLETED.getCode()))
            throw invalid("质量计划流程完成后才可以打印");
        if (!Objects.equals(instance.getBusinessId(), planId)
                || !Objects.equals(instance.getFormKey(), BusinessFormKey.NUCLEAR_QUALITY_PLAN.code()))
            throw invalid("质量计划与流程实例不匹配，不能打印");
        boolean cnnc = Objects.equals(plan.getTemplateType(), NuclearTemplateType.CNNC.getCode());
        if (!cnnc && !Objects.equals(plan.getTemplateType(), NuclearTemplateType.CGN.getCode())) throw invalid("质量计划模板类型无效");
        byte[] source = sourceBytes(plan);
        NuclearQualityPlanCoverWord.validate(source, cnnc);
        Set<String> warnings = new LinkedHashSet<>();
        JSONObject form = form(plan);
        JSONObject data = form.getJSONObject("data");
        if (data == null) data = new JSONObject();
        Map<String, SfNuclearQualityPlan> versions = versions(plan, warnings);
        Map<Long, Map<String, List<Signer>>> signatureCache = new HashMap<>();
        Map<Long, SysUser> users = new HashMap<>();
        Map<Path, byte[]> images = new HashMap<>();
        JSONArray rows = form.getJSONArray(cnnc ? "revisionRows" : "modRows");
        if (rows == null || rows.isEmpty())
        {
            rows = new JSONArray();
            JSONObject current = new JSONObject(); current.put("rev", plan.getRevision()); rows.add(current);
            warnings.add("未找到升版记录");
        }
        List<Revision> revisions = new ArrayList<>();
        // 升版服务在表末追加新记录；逆序输出，绝不按版本号字符串排序。
        for (int i = rows.size() - 1; i >= 0; i--)
        {
            JSONObject row = rows.getJSONObject(i);
            String revision = text(row.getString("rev"));
            if (revision.isBlank()) continue;
            SfNuclearQualityPlan version = versions.get(revision);
            JSONObject versionData = version == null ? null : form(version).getJSONObject("data");
            if (versionData == null) versionData = new JSONObject();
            if (version == null) warnings.add("版本 " + revision + "：未找到对应历史版本，无法确认签名和日期");
            Map<String, List<Signer>> signatures = version == null ? Map.of() : signatureCache.computeIfAbsent(version.getPlanId(),
                    id -> signers(version, users, images, warnings));
            revisions.add(new Revision(revision, text(versionData.getString("state")),
                    version == null ? text(row.getString("scope")) : text(versionData.getString("modificationObservation")), signatures));
        }
        Map<String, List<Signer>> currentSignatures = signatureCache.computeIfAbsent(plan.getPlanId(),
                id -> signers(plan, users, images, warnings));
        return new Prepared(plan, source, cnnc, data, revisions,
                currentSignatures.getOrDefault(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, List.of()), List.copyOf(warnings));
    }

    private Prepared prepareSupplier(SfNuclearQualityPlan plan)
    {
        if (!Integer.valueOf(3).equals(plan.getStatus())) throw invalid("供方质量计划入库后才可以打印");
        boolean cnnc = Integer.valueOf(1).equals(plan.getTemplateType());
        byte[] source = sourceBytes(plan);
        NuclearQualityPlanCoverWord.validate(source, cnnc);
        JSONObject data = form(plan).getJSONObject("data");
        if (data == null) data = new JSONObject();
        List<Revision> revisions = new ArrayList<>();
        Set<String> knownRevisions = new LinkedHashSet<>();
        List<JSONObject> importedSignatures = new ArrayList<>();
        for (SfNuclearQualityPlan version : versions(plan, new LinkedHashSet<>()).values())
        {
            JSONObject values = form(version).getJSONObject("data");
            if (values == null) values = new JSONObject();
            knownRevisions.add(text(version.getRevision()));
            revisions.add(new Revision(text(version.getRevision()), text(values.getString("state")),
                    text(values.getString("modificationObservation")), supplierSignatures(values)));
            JSONArray external = values.getJSONArray("externalSignatureRows");
            if (cnnc && external != null)
                for (int i = 0; i < external.size(); i++) importedSignatures.add(external.getJSONObject(i));
        }
        // 首次入库前的供方签批历史没有系统版本ID，仍按导入事实保留；系统升版记录优先。
        for (JSONObject values : importedSignatures)
        {
            if (values == null) continue;
            String revision = text(values.getString("rev"));
            if (!revision.isBlank() && knownRevisions.add(revision))
                revisions.add(new Revision(revision, text(values.getString("state")), "", supplierSignatures(values)));
        }
        return new Prepared(plan, source, cnnc, data, revisions, List.of(), List.of());
    }

    private Map<String, List<Signer>> supplierSignatures(JSONObject values)
    {
        Map<String, List<Signer>> signatures = new LinkedHashMap<>();
        String[] fields = {"drafted", "checked", "reviewed", "approved"};
        String[] nodes = {NuclearQualityPlanWorkflowSignatures.PREPARATION, NuclearQualityPlanWorkflowSignatures.REVIEW,
            NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, NuclearQualityPlanWorkflowSignatures.APPROVAL};
        for (int i = 0; i < fields.length; i++)
            signatures.put(nodes[i], List.of(new Signer(text(values.getString(fields[i] + "By")), "",
                    text(values.getString(fields[i] + "Date") == null ? values.getString("coverDate") : values.getString(fields[i] + "Date")), null)));
        return signatures;
    }

    /** 只沿当前版本的前驱链读取，避免查看历史单据时混入后续版本。 */
    private Map<String, SfNuclearQualityPlan> versions(SfNuclearQualityPlan current, Set<String> warnings)
    {
        Map<String, SfNuclearQualityPlan> result = new LinkedHashMap<>();
        Set<Long> visited = new HashSet<>();
        Set<String> ambiguous = new HashSet<>();
        SfNuclearQualityPlan version = current;
        while (version != null && visited.add(version.getPlanId()))
        {
            NuclearQualityPlanRevision.apply(version);
            if (!Objects.equals(root(version), root(current)) || !Objects.equals(version.getTemplateType(), current.getTemplateType()))
                throw invalid("历史版本关联异常，不能打印");
            String revision = NuclearQualityPlanRevision.resolve(version);
            if (result.putIfAbsent(revision, version) != null) ambiguous.add(revision);
            Long previous = version.getPreviousPlanId();
            if (previous == null) break;
            version = planMapper.selectNuclearQualityPlanById(previous);
            if (version == null) warnings.add("历史版本链存在缺失，无法确认关联人员与日期");
            else if (visited.contains(version.getPlanId())) throw invalid("历史版本链存在循环，不能打印");
        }
        for (String revision : ambiguous)
        {
            result.remove(revision);
            warnings.add("版本 " + revision + "：历史版次重复，无法确定人员与日期");
        }
        return result;
    }

    private Map<String, List<Signer>> signers(SfNuclearQualityPlan version, Map<Long, SysUser> users,
            Map<Path, byte[]> images, Set<String> warnings)
    {
        SysWorkflowInstance instance = version.getWorkflowInstanceId() == null ? null
                : workflowService.selectWorkflowInstanceById(version.getWorkflowInstanceId());
        if (instance != null && (!Objects.equals(instance.getBusinessId(), version.getPlanId())
                || !Objects.equals(instance.getFormKey(), BusinessFormKey.NUCLEAR_QUALITY_PLAN.code())))
        {
            warnings.add("版本 " + text(version.getRevision()) + "：历史流程关联不匹配，无法确认签名和日期");
            instance = null;
        }
        Map<String, List<Fact>> facts = instance == null ? Map.of() : NuclearQualityPlanWorkflowSignatures.resolve(instance,
                workflowService.selectWorkflowTaskHistory(instance.getInstanceId()),
                workflowService.selectWorkflowLogsByInstanceId(instance.getInstanceId()));
        Map<String, List<Signer>> result = new LinkedHashMap<>();
        for (var node : NODE_NAMES.entrySet())
        {
            String context = "版本 " + text(version.getRevision()) + " / " + node.getValue();
            List<Fact> nodeFacts = facts.getOrDefault(node.getKey(), List.of());
            if (nodeFacts.isEmpty()) warnings.add(context + "：没有可确认的办理记录，无法确认签名和日期");
            List<Signer> signers = new ArrayList<>();
            for (Fact fact : nodeFacts)
            {
                if (!users.containsKey(fact.userId())) users.put(fact.userId(), userMapper.selectUserById(fact.userId()));
                SysUser user = users.get(fact.userId());
                String name = user == null ? text(fact.name())
                        : text(user.getNickName()).isBlank() ? text(user.getUserName()) : user.getNickName();
                String department = user == null || user.getDept() == null ? "" : text(user.getDept().getDeptName());
                byte[] image = null;
                Path path = user == null ? null : signatureService.resolveStoredSignature(user.getSignatureFileName());
                try
                {
                    if (path != null)
                    {
                        if (!images.containsKey(path))
                        {
                            byte[] candidate = Files.readAllBytes(path);
                            if (candidate.length <= 500 * 1024 && ImageIO.read(new ByteArrayInputStream(candidate)) != null) images.put(path, candidate);
                        }
                        image = images.get(path);
                    }
                }
                catch (IOException ignored) { /* 汇总文件读取问题，预检和下载统一阻断并返回完整明细。 */ }
                if (image == null) warnings.add(context + " / " + (name.isBlank() ? "未知人员" : name) + "：电子签名缺失或文件无效");
                signers.add(new Signer(name, department, NuclearQualityPlanWorkflowSignatures.date(fact.completedAt()), image));
            }
            result.put(node.getKey(), signers);
        }
        return result;
    }

    private byte[] sourceBytes(SfNuclearQualityPlan plan)
    {
        try
        {
            JSONArray attachments = JSON.parseArray(text(plan.getAttachmentJson()).isBlank() ? "[]" : plan.getAttachmentJson());
            JSONObject source = null;
            for (int i = 0; i < attachments.size(); i++)
            {
                JSONObject item = attachments.getJSONObject(i);
                if ("import".equals(item.getString("kind"))) source = item;
            }
            if (source == null) throw invalid("未保存导入源文件，无法生成封面；历史已完成计划暂不支持补传");
            if (source.getInteger("templateType") != null && !Objects.equals(source.getInteger("templateType"), plan.getTemplateType()))
                throw invalid("导入源文件与质量计划模板类型不一致");
            String fileName = text(source.getString("fileName"));
            String prefix = "/profile/upload/";
            if (!fileName.startsWith(prefix) || fileName.contains("\\")) throw invalid("导入源文件路径无效");
            Path root = Path.of(LiangYuConfig.getUploadPath()).toAbsolutePath().normalize().toRealPath();
            Path path = root.resolve(fileName.substring(prefix.length())).normalize();
            if (!path.startsWith(root) || !Files.isRegularFile(path)) throw invalid("导入源文件不存在或已被移除");
            path = path.toRealPath();
            if (!path.startsWith(root)) throw invalid("导入源文件路径无效");
            if (Files.size(path) > FileUploadUtils.DEFAULT_MAX_SIZE) throw invalid("导入源文件超过允许大小");
            byte[] bytes = Files.readAllBytes(path);
            if (FileMagic.valueOf(bytes) == FileMagic.OLE2)
                throw invalid("旧版二进制 DOC 暂不支持封面打印，请另存为 DOCX 后重新导入");
            if (FileMagic.valueOf(bytes) != FileMagic.OOXML) throw invalid("导入源文件不是有效的 DOCX 文档");
            return bytes;
        }
        catch (ServiceException error) { throw error; }
        catch (Exception error) { throw invalid("导入源文件无法读取，请检查附件是否存在且格式有效"); }
    }

    private static Long root(SfNuclearQualityPlan plan) { return plan.getVersionRootId() == null ? plan.getPlanId() : plan.getVersionRootId(); }
    private static String text(String value) { return value == null ? "" : value.strip(); }
    private static JSONObject form(SfNuclearQualityPlan plan)
    {
        try { return JSON.parseObject(text(plan.getFormJson()).isBlank() ? "{}" : plan.getFormJson()); }
        catch (Exception error) { throw invalid("质量计划表单数据格式异常"); }
    }
    private static ServiceException invalid(String message) { return new ServiceException(message, HttpStatus.BAD_REQUEST); }
}

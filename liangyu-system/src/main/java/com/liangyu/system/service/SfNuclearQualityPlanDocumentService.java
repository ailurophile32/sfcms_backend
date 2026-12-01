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
import com.liangyu.system.utils.NuclearQualityPlanDocumentWord;
import com.liangyu.system.utils.NuclearQualityPlanFlowImage;
import com.liangyu.system.utils.SupplierNuclearWordSource;
import com.liangyu.system.utils.NuclearQualityPlanDocumentFields;
import com.liangyu.system.utils.SupplierNuclearWordRows;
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

/** 核电完整文档及兼容封面只读导出：签批取已保存JSON，不在读取时补写审批事实。 */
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
    private final NuclearQualityPlanDocumentConverter converter;

    public SfNuclearQualityPlanDocumentService(ISfNuclearQualityPlanService planService,
            SfNuclearQualityPlanMapper planMapper, ISysWorkflowInstanceService workflowService,
            SysUserMapper userMapper, SysUserSignatureService signatureService)
    {
        this(planService, planMapper, workflowService, userMapper, signatureService, new NuclearQualityPlanDocumentConverter());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public SfNuclearQualityPlanDocumentService(ISfNuclearQualityPlanService planService,
            SfNuclearQualityPlanMapper planMapper, ISysWorkflowInstanceService workflowService,
            SysUserMapper userMapper, SysUserSignatureService signatureService, NuclearQualityPlanDocumentConverter converter)
    {
        this.planService = planService;
        this.planMapper = planMapper;
        this.workflowService = workflowService;
        this.userMapper = userMapper;
        this.signatureService = signatureService;
        this.converter = converter;
    }

    /** warnings阻断下载，notices仅说明中核当前版的姓名替代或留空，不影响allowed。 */
    public record CoverCheck(boolean allowed, String reason, List<String> warnings, List<String> notices)
    {
        /** 保留旧的阻断预检构造方式，未降级时没有非阻断提示。 */
        public CoverCheck(boolean allowed, String reason, List<String> warnings) { this(allowed, reason, warnings, List.of()); }
    }
    private record Prepared(SfNuclearQualityPlan plan, byte[] source, boolean cnnc, JSONObject data,
            List<Revision> revisions, List<Signer> countersigners, List<String> warnings, List<String> notices, JSONObject form, boolean manual, Set<String> manualRevisions) { }
    private record Source(byte[] bytes, boolean manual) { }

    /** 只读预检返回可定位的问题清单，权限异常沿用原查看边界。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CoverCheck checkComplete(Long planId, Long userId, String username, String format)
    {
        planService.checkNuclearQualityPlanReadAccess(planId, userId, username);
        try
        {
            format(format);
            Prepared prepared = prepare(planId, true);
            List<String> warnings = completeWarnings(prepared);
            return new CoverCheck(warnings.isEmpty(), warnings.isEmpty() ? "" : "质量计划信息不完整，无法导出", warnings, prepared.notices());
        }
        catch (ServiceException error) { return new CoverCheck(false, error.getMessage(), List.of()); }
    }

    /** 下载独立复验权限、审批与缺项；Word 直接交付，PDF 由 Java 独立排版，完整生成后才写入响应。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public void exportComplete(Long planId, Long userId, String username, String requestedFormat, HttpServletResponse response)
    {
        planService.checkNuclearQualityPlanReadAccess(planId, userId, username);
        String format = format(requestedFormat);
        Prepared prepared = prepare(planId, true);
        List<String> warnings = completeWarnings(prepared);
        if (!warnings.isEmpty()) throw invalid("质量计划信息不完整，无法导出\n" + String.join("\n", warnings));
        byte[] word = NuclearQualityPlanDocumentWord.generate(prepared.source(), prepared.cnnc(), prepared.form(),
                prepared.manual(), prepared.revisions(), prepared.countersigners());
        byte[] bytes = converter.convert(word, format);
        String extension = format.equals("pdf") ? ".pdf" : ".docx";
        String name = (prepared.cnnc() ? "中核" : "广核") + "质量计划_" + text(prepared.plan().getPlanNo())
                .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_") + "_" + text(prepared.plan().getRevision()).replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_") + extension;
        response.setContentType(format.equals("pdf") ? "application/pdf" : "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        response.setContentLength(bytes.length);
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20"));
        try { response.getOutputStream().write(bytes); }
        catch (IOException error) { throw invalid("完整质量计划文件输出失败"); }
    }

    private static String format(String value)
    {
        if (!"word".equals(value) && !"pdf".equals(value)) throw invalid("导出格式仅支持Word或PDF");
        return value;
    }

    private List<String> completeWarnings(Prepared prepared)
    {
        NuclearQualityPlanFlowImage.read(prepared.form());
        List<String> warnings = new ArrayList<>(prepared.warnings());
        warnings.addAll(NuclearQualityPlanDocumentWord.missing(prepared.form(), prepared.cnnc(), prepared.manual()));
        // 外部历史和供方也必须具备编制审批姓名/日期；实际执行栏不在此校验范围。
        for (Revision revision : prepared.revisions()) for (var node : NODE_NAMES.entrySet())
        {
            if (lenientCurrent(prepared.plan()) && Objects.equals(revision.revision(), prepared.plan().getRevision())) continue;
            if (prepared.manualRevisions().contains(revision.revision())) continue;
            List<Signer> people = revision.signatures().getOrDefault(node.getKey(), List.of());
            String context = "版本 " + revision.revision() + " / " + node.getValue();
            // 中核原件的会签是整张封面共享的一张表，没有按历史版次保存；不能为历史A1伪造会签，
            // 也不能要求原模板不存在的历史会签槽位。当前系统版会签仍由signers严格校验。
            if (prepared.cnnc() && !Objects.equals(revision.revision(), prepared.plan().getRevision())
                    && node.getKey().equals(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN) && people.isEmpty()) continue;
            if (people.isEmpty()) warnings.add(context + "：缺少办理人和日期");
            for (Signer person : people) if (text(person.name()).isBlank() || !text(person.date()).matches("\\d{4}-\\d{2}-\\d{2}"))
                warnings.add(context + "：办理人或日期不完整");
        }
        return List.copyOf(new LinkedHashSet<>(warnings));
    }

    /** 权限在 Controller 及原详情边界检查，业务不可导出原因由页面直接展示。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CoverCheck check(Long planId, Long userId, String username)
    {
        planService.checkNuclearQualityPlanReadAccess(planId, userId, username);
        try
        {
            Prepared prepared = prepare(planId);
            return new CoverCheck(prepared.warnings().isEmpty(),
                    prepared.warnings().isEmpty() ? "" : INCOMPLETE_COVER, prepared.warnings(), prepared.notices());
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
        return prepare(planId, false);
    }

    private Prepared prepare(Long planId, boolean complete)
    {
        SfNuclearQualityPlan plan = planMapper.selectNuclearQualityPlanById(planId);
        if (plan == null) throw invalid("质量计划不存在或已删除");
        NuclearQualityPlanRevision.apply(plan);
        if (Integer.valueOf(1).equals(plan.getPlanScope())) return prepareSupplier(plan, complete);
        SysWorkflowInstance instance = plan.getWorkflowInstanceId() == null ? null
                : workflowService.selectWorkflowInstanceById(plan.getWorkflowInstanceId());
        if (!Objects.equals(plan.getStatus(), NuclearQualityPlanStatus.COMPLETED.getCode())
                || (!plan.isManuallyCompleted() && (instance == null
                || !Objects.equals(instance.getInstanceStatus(), WorkflowInstanceStatus.COMPLETED.getCode()))))
            throw invalid("质量计划流程完成后才可以打印");
        if (instance != null && (!Objects.equals(instance.getBusinessId(), planId)
                || !Objects.equals(instance.getFormKey(), BusinessFormKey.NUCLEAR_QUALITY_PLAN.code())))
            throw invalid("质量计划与流程实例不匹配，不能打印");
        boolean cnnc = Objects.equals(plan.getTemplateType(), NuclearTemplateType.CNNC.getCode());
        if (!cnnc && !Objects.equals(plan.getTemplateType(), NuclearTemplateType.CGN.getCode())) throw invalid("质量计划模板类型无效");
        Source selected = complete ? completeSource(plan) : new Source(sourceBytes(plan), false);
        byte[] source = selected.bytes();
        NuclearQualityPlanCoverWord.validate(source, cnnc);
        Set<String> warnings = new LinkedHashSet<>();
        Set<String> notices = new LinkedHashSet<>();
        JSONObject form = form(plan);
        JSONObject data = form.getJSONObject("data");
        if (data == null) data = new JSONObject();
        if (!cnnc) data.put("coverRev", plan.getRevision());
        else if (complete) data.put("rev", plan.getRevision());
        if (complete && !selected.manual()) supplementSourceFields(data, source, cnnc);
        form.put("data", data);
        NuclearQualityPlanCoverWord.validateData(source, cnnc, data);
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
        Map<String, JSONObject> importedHistory = new LinkedHashMap<>();
        if (complete)
        {
            JSONArray external = data.getJSONArray("externalSignatureRows");
            if (external != null) for (int i = 0; i < external.size(); i++)
            {
                JSONObject snapshot = external.getJSONObject(i);
                if (snapshot != null && !text(snapshot.getString("rev")).isBlank())
                    if (importedHistory.putIfAbsent(text(snapshot.getString("rev")), snapshot) != null)
                        warnings.add("导入历史版本 " + snapshot.getString("rev") + "：存在多条签批快照，无法唯一确认");
            }
        }
        // 升版服务在表末追加新记录；逆序输出，绝不按版本号字符串排序。
        for (int i = rows.size() - 1; i >= 0; i--)
        {
            JSONObject row = rows.getJSONObject(i);
            String revision = text(row.getString("rev"));
            if (revision.isBlank()) continue;
            SfNuclearQualityPlan version = versions.get(revision);
            JSONObject snapshot = version == null ? importedHistory.get(revision) : null;
            JSONObject versionData = version == null ? snapshot : Objects.equals(version.getPlanId(), plan.getPlanId()) ? data : form(version).getJSONObject("data");
            if (versionData == null) versionData = new JSONObject();
            if (version == null && snapshot == null) warnings.add("版本 " + revision + "：未找到对应历史版本，无法确认签名和日期");
            Map<String, List<Signer>> signatures = version == null ? snapshot == null ? Map.of() : supplierSignatures(snapshot, cnnc) : signatureCache.computeIfAbsent(version.getPlanId(),
                    id -> signers(version, users, images, warnings, notices, Objects.equals(version.getPlanId(), plan.getPlanId()) && lenientCurrent(plan)));
            revisions.add(new Revision(revision, text(versionData.getString("state")),
                    version == null ? text(row.getString("scope")) : text(versionData.getString("modificationObservation")), signatures));
        }
        Map<String, List<Signer>> currentSignatures = signatureCache.computeIfAbsent(plan.getPlanId(),
                id -> signers(plan, users, images, warnings, notices, lenientCurrent(plan)));
        if (complete && revisions.stream().noneMatch(revision -> Objects.equals(revision.revision(),plan.getRevision())))
            revisions.add(0,new Revision(plan.getRevision(),text(data.getString("state")),text(data.getString("modificationObservation")),currentSignatures));
        return new Prepared(plan, source, cnnc, data, revisions,
                currentSignatures.getOrDefault(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, List.of()), List.copyOf(warnings), List.copyOf(notices), form, selected.manual(),
                versions.entrySet().stream().filter(entry -> entry.getValue().isManuallyCompleted())
                        .map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet()));
    }

    private Prepared prepareSupplier(SfNuclearQualityPlan plan, boolean complete)
    {
        if (!Integer.valueOf(3).equals(plan.getStatus())) throw invalid("供方质量计划入库后才可以打印");
        boolean cnnc = Integer.valueOf(1).equals(plan.getTemplateType());
        Source selected = complete ? completeSource(plan) : new Source(sourceBytes(plan), false);
        byte[] source = selected.bytes();
        NuclearQualityPlanCoverWord.validate(source, cnnc);
        JSONObject form = form(plan);
        JSONObject data = form.getJSONObject("data");
        if (data == null) data = new JSONObject();
        if (!cnnc) data.put("coverRev", plan.getRevision());
        else if (complete) data.put("rev", plan.getRevision());
        if (complete && !selected.manual()) supplementSourceFields(data, source, cnnc);
        form.put("data", data);
        NuclearQualityPlanCoverWord.validateData(source, cnnc, data);
        List<Revision> revisions = new ArrayList<>();
        Set<String> knownRevisions = new LinkedHashSet<>();
        List<JSONObject> importedSignatures = new ArrayList<>();
        for (SfNuclearQualityPlan version : versions(plan, new LinkedHashSet<>()).values())
        {
            JSONObject values = form(version).getJSONObject("data");
            if (values == null) values = new JSONObject();
            knownRevisions.add(text(version.getRevision()));
            revisions.add(new Revision(text(version.getRevision()), text(values.getString("state")),
                    text(values.getString("modificationObservation")), supplierSignatures(values, cnnc)));
            JSONArray external = values.getJSONArray("externalSignatureRows");
            if (external != null)
                for (int i = 0; i < external.size(); i++) importedSignatures.add(external.getJSONObject(i));
        }
        // 首次入库前的供方签批历史没有系统版本ID，仍按导入事实保留；系统升版记录优先。
        for (JSONObject values : importedSignatures)
        {
            if (values == null) continue;
            String revision = text(values.getString("rev"));
            if (!revision.isBlank() && knownRevisions.add(revision))
                revisions.add(new Revision(revision, text(values.getString("state")), text(values.getString("modificationObservation")), supplierSignatures(values, cnnc)));
        }
        return new Prepared(plan, source, cnnc, data, revisions,
                supplierSignatures(data, cnnc).getOrDefault(NuclearQualityPlanWorkflowSignatures.COUNTERSIGN, List.of()), List.of(), List.of(), form, selected.manual(), Set.of());
    }

    private Map<String, List<Signer>> supplierSignatures(JSONObject values, boolean cnnc)
    {
        Map<String, List<Signer>> signatures = new LinkedHashMap<>();
        JSONObject records = NuclearQualityPlanWorkflowSignatures.supplierRecords(values, cnnc);
        for (String node : NODE_NAMES.keySet())
        {
            List<Signer> signers = new ArrayList<>();
            JSONArray rows = records.getJSONArray(node);
            if (rows != null) for (int i = 0; i < rows.size(); i++)
            {
                JSONObject row = rows.getJSONObject(i);
                signers.add(new Signer(text(row.getString("userName")), text(row.getString("deptName")),
                        text(row.getString("handledDate")), null));
            }
            signatures.put(node, signers);
        }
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
            Map<Path, byte[]> images, Set<String> warnings, Set<String> notices, boolean lenient)
    {
        if (version.isManuallyCompleted() && !Integer.valueOf(1).equals(version.getPlanScope()) && !lenient)
        {
            Map<String, List<Signer>> empty = new LinkedHashMap<>();
            NODE_NAMES.keySet().forEach(node -> empty.put(node, List.of()));
            return empty;
        }
        JSONObject data = form(version).getJSONObject("data");
        JSONObject records = data == null ? null : data.getJSONObject(NuclearQualityPlanWorkflowSignatures.RECORDS);
        Map<String, List<Signer>> result = new LinkedHashMap<>();
        for (var node : NODE_NAMES.entrySet())
        {
            String context = "版本 " + text(version.getRevision()) + " / " + node.getValue();
            JSONArray nodeFacts = records == null ? null : records.getJSONArray(node.getKey());
            if (nodeFacts == null || nodeFacts.isEmpty())
            {
                if (lenient) notices.add(context + "：未提供姓名，签字位置留空");
                else warnings.add(context + "：表单缺少签批信息，无法确认签名和日期");
            }
            List<Signer> signers = new ArrayList<>();
            for (int i = 0; nodeFacts != null && i < nodeFacts.size(); i++)
            {
                JSONObject fact = nodeFacts.getJSONObject(i);
                Long id = fact.getLong("userId");
                if (id != null && !users.containsKey(id)) users.put(id, userMapper.selectUserById(id));
                SysUser user = users.get(id);
                if (lenient && user != null && user.getDelFlag() != null && !"0".equals(user.getDelFlag())) user = null;
                String name = text(fact.getString("userName"));
                String department = text(fact.getString("deptName"));
                String date = text(fact.getString("handledDate"));
                if (!lenient && (name.isBlank() || !date.matches("\\d{4}-\\d{2}-\\d{2}"))) warnings.add(context + "：表单办理人或日期缺失");
                byte[] image = null;
                try
                {
                    Path path = user == null ? null : signatureService.resolveStoredSignature(user.getSignatureFileName());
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
                catch (IOException | ServiceException ignored) { /* 签名读取失败统一进入预检与下载的同一降级或阻断路径。 */ }
                if (lenient && name.isBlank())
                {
                    image = null;
                    notices.add(context + "：未提供姓名，签字位置留空");
                }
                else if (image == null)
                {
                    if (!lenient) warnings.add(context + " / " + (name.isBlank() ? "未知人员" : name) + "：电子签名缺失或文件无效");
                    else
                    {
                        String reason = "AMBIGUOUS".equals(fact.getString("matchIssue")) ? "因重名无法定位电子签名"
                                : id == null || user == null || !"0".equals(user.getDelFlag()) ? "因用户不存在无法获取电子签名"
                                : "的电子签名缺失或无效";
                        notices.add(context + " / " + name + reason + "，已使用姓名导出");
                    }
                }
                signers.add(new Signer(name, department, date, image));
            }
            result.put(node.getKey(), signers);
        }
        return result;
    }

    /** 仅厂内中核当前版允许姓名/空值降级；历史版、广核及供方保持原校验。 */
    private static boolean lenientCurrent(SfNuclearQualityPlan plan)
    {
        return Integer.valueOf(1).equals(plan.getTemplateType()) && !Integer.valueOf(1).equals(plan.getPlanScope());
    }

    /** 旧单据缺少新JSON键时读取该单原件；显式空值仍保持空值并由预检阻断。 */
    private void supplementSourceFields(JSONObject data, byte[] source, boolean cnnc)
    {
        try (var document = new org.apache.poi.xwpf.usermodel.XWPFDocument(new ByteArrayInputStream(source)))
        {
            List<List<List<String>>> tables = document.getTables().stream().map(table -> table.getRows().stream()
                    .map(row -> row.getTableCells().stream().map(cell -> cell.getText()).toList()).toList()).toList();
            JSONObject fields = NuclearQualityPlanDocumentFields.read(tables, cnnc);
            fields.forEach((key, value) -> { if (!data.containsKey(key)) data.put(key, value); });
            if (!data.containsKey("externalSignatureRows"))
            {
                JSONObject imported = SupplierNuclearWordRows.read(tables, cnnc).getJSONObject("data");
                if (imported != null && imported.getJSONArray("externalSignatureRows") != null)
                    data.put("externalSignatureRows", imported.getJSONArray("externalSignatureRows"));
            }
        }
        catch (ServiceException error) { throw error; }
        catch (Exception error) { throw invalid("无法读取原导入文件的字段位置，请核对文档结构"); }
    }

    private Source completeSource(SfNuclearQualityPlan plan)
    {
        try
        {
            if (!Integer.valueOf(0).equals(plan.getTemplateType()) && !Integer.valueOf(1).equals(plan.getTemplateType()))
                throw invalid("质量计划模板类型无效");
            JSONArray attachments = JSON.parseArray(text(plan.getAttachmentJson()).isBlank() ? "[]" : plan.getAttachmentJson());
            List<JSONObject> imports = new ArrayList<>(), legacy = new ArrayList<>();
            for (int i = 0; i < attachments.size(); i++)
            {
                JSONObject item = attachments.getJSONObject(i);
                if (item == null) continue;
                if ("import".equals(item.getString("kind"))) imports.add(item);
                else if (Integer.valueOf(1).equals(plan.getPlanScope()) && !text(item.getString("originalFilename")).isBlank()
                        && text(item.getString("originalFilename")).toLowerCase(java.util.Locale.ROOT).matches(".*\\.docx?")) legacy.add(item);
            }
            List<JSONObject> candidates = imports.isEmpty() ? legacy : imports;
            if (candidates.size() > 1) throw invalid("存在多个导入源文件，无法唯一确认本版原件，请核对源附件");
            if (!candidates.isEmpty()) return new Source(SupplierNuclearWordSource.clean(readStoredSource(plan, candidates.get(0))), false);
            String resource = "templates/" + (Integer.valueOf(1).equals(plan.getTemplateType()) ? "cnnc" : "cgn") + "-quality-plan-full.docx";
            try (var input = new org.springframework.core.io.ClassPathResource(resource).getInputStream())
            { return new Source(input.readAllBytes(), true); }
        }
        catch (ServiceException error) { throw error; }
        catch (Exception error) { throw invalid("完整质量计划模板或源附件无法读取，请检查文件是否存在且格式有效"); }
    }

    private byte[] readStoredSource(SfNuclearQualityPlan plan, JSONObject source) throws Exception
    {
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
            throw invalid("旧版二进制DOC暂不支持完整导出，请另存为DOCX后重新导入");
        if (FileMagic.valueOf(bytes) != FileMagic.OOXML) throw invalid("导入源文件不是有效的DOCX文档");
        return bytes;
    }

    private byte[] sourceBytes(SfNuclearQualityPlan plan)
    {
        try
        {
            if (Integer.valueOf(NuclearTemplateType.CGN.getCode()).equals(plan.getTemplateType()))
            {
                try (var input = new org.springframework.core.io.ClassPathResource("templates/cgn-quality-plan-cover.docx").getInputStream())
                { return input.readAllBytes(); }
            }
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

package com.liangyu.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.text.BusinessTextNormalizer;
import com.liangyu.system.domain.SfComponentPlanDetail;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.mapper.SfPlanImportSyncMapper;
import com.liangyu.system.service.ISfSupervisionAgreementService;
import com.liangyu.system.service.ISysNotificationService;
import com.liangyu.system.utils.ImportConfirmationMac;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** 两类计划的只读差异预览与文件绑定确认；业务写入成功后才切换最新比较基准。 */
@Service
public class SfPlanImportSyncService
{
    private static final long TTL = 10 * 60 * 1000L;
    private static final List<String> ACTIONS = List.of("create", "modify", "delete");
    private final Map<String, Pending> pending = new ConcurrentHashMap<>();
    private final ImportConfirmationMac confirmationMac = new ImportConfirmationMac();
    @Autowired private SfPlanImportSyncMapper mapper;
    @Autowired private SfDispatchPlanServiceImpl dispatchService;
    @Autowired private SfComponentPlanServiceImpl componentService;
    @Autowired private ISfSupervisionAgreementService agreementService;
    @Autowired private ISysNotificationService notificationService;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private SfImportTemplateService importTemplateService;

    /** 返回候选及服务端确认令牌；原始行只留在本次请求，不作为跨请求业务缓存。 */
    public Map<String, Object> preview(String menu, MultipartFile file, String period, String title)
    {
        try { return buildPreview(menu, file, period, title); }
        catch (ServiceException error) { return validationFailure(file, error.getMessage()); }
    }

    /** 业务校验失败统一保留原工作簿及错误说明，绝不创建业务记录。 */
    public Map<String, Object> validationFailure(MultipartFile file, String reason)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("failed", true); result.put("success", 0); result.put("errorCount", 1);
        result.put("message", reason); result.put("errors", List.of(Map.of("rowNumber", 0, "reason", reason)));
        try
        {
            String errorFile = com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.markAndSave(file.getBytes(), file.getOriginalFilename(), List.of(),
                new com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ImportSummary(0, 0, 0, 0, null),
                List.of(new com.liangyu.common.utils.poi.ExcelImportErrorFileUtils.ErrorDetail(null, null, null, reason)));
            result.put("errorFileName", errorFile); result.put("errorWorkbookMode", "file_summary");
        }
        catch (Exception ignored) { result.put("errorWorkbookMode", "unavailable"); }
        return result;
    }

    private Map<String, Object> buildPreview(String menu, MultipartFile file, String period, String title)
    {
        Prepared prepared = prepare(menu, file, period, title);
        if (prepared.failure != null) return prepared.failure;
        State state = readState(menu, prepared.rows);
        List<Map<String, Object>> changes = changes(menu, prepared.rows, state);
        List<String> warnings = warnings(prepared.rows, state);
        pending.entrySet().removeIf(entry -> entry.getValue().expiresAt < System.currentTimeMillis());
        if (pending.size() >= 1000) throw new ServiceException("待确认导入较多，请稍后重试");
        String token = UUID.randomUUID().toString();
        pending.put(token, new Pending(SecurityUtils.getUserId(), binding(menu, file, period, title), fingerprint(state)));
        List<Map<String, Object>> groups = new ArrayList<>();
        for (int i = 0; i < ACTIONS.size(); i++)
        {
            String action = ACTIONS.get(i);
            long count = changes.stream().filter(row -> action.equals(row.get("action")) && Boolean.TRUE.equals(row.get("executable"))).count();
            groups.add(Map.of("key", action, "label", List.of("新增", "修改", "删除").get(i),
                "executableCount", count, "defaultValue", true));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "sync_preview");
        result.put("previewToken", token);
        result.put("total", prepared.rows.size());
        result.put("baselinePlanIds", state.latest);
        result.put("changes", changes);
        result.put("groups", groups);
        result.put("warnings", warnings);
        result.put("notice", "每次导入新建完整计划，旧计划及明细保持原样。三组选项仅控制关联协议和见证计划，新协议不会自动生成厂内见证计划；已启动、已下达、已完成、手工关闭的见证计划及通知单不会同步修改或删除。");
        return result;
    }

    /** 复核用户、文件、基准和当前状态；重复确认返回同一结果，不重复创建计划。 */
    public Map<String, Object> confirm(String menu, MultipartFile file, String period, String title,
        String token, Map<String, Boolean> choices, Set<String> confirmed)
    {
        Pending item = token == null ? null : pending.get(token);
        if (item == null || item.expiresAt < System.currentTimeMillis()
            || !Objects.equals(item.userId, SecurityUtils.getUserId())
            || !ImportConfirmationMac.matches(item.binding, binding(menu, file, period, title)))
            throw new ServiceException("导入预览已失效或文件、参数已变化，请重新预览");
        synchronized (item)
        {
            if (item.result != null) return item.result;
            Prepared prepared = prepare(menu, file, period, title);
            if (prepared.failure != null) return prepared.failure;
            // 两类导入共享事务锁；每条业务记录仍由行锁及写入条件二次保护。
            Map<String, Object> result = new TransactionTemplate(transactionManager).execute(status -> {
                mapper.lockImports();
                State current = readState(menu, prepared.rows);
                mapper.lockRows("dispatch", number(current.latest.get("dispatchPlanId")));
                mapper.lockRows("component", number(current.latest.get("componentPlanId")));
                if (!current.jobs.isEmpty())
                {
                    mapper.lockAgreements(current.jobs);
                    mapper.lockWitnessPlans(current.jobs);
                    current = readState(menu, prepared.rows);
                }
                if (!ImportConfirmationMac.matches(item.fingerprint, fingerprint(current)))
                    throw new ServiceException("比较基准、协议、见证计划或权限已变化，请重新预览后确认");
                List<Map<String, Object>> changes = changes(menu, prepared.rows, current);
                for (String action : ACTIONS)
                {
                    boolean required = changes.stream().anyMatch(row -> action.equals(row.get("action")) && Boolean.TRUE.equals(row.get("executable")));
                    if (required && (!confirmed.contains(action) || choices.get(action) == null))
                        throw new ServiceException("请逐组手动选择新增、修改、删除的“是/否”后确认");
                }
                Map<String, Object> saved = "dispatch".equals(menu)
                    ? dispatchService.saveConfirmedImport(prepared.dispatchRows, period, title, file.getOriginalFilename(), SecurityUtils.getUsername())
                    : componentService.saveConfirmedImport(prepared.componentRows, period, file.getOriginalFilename(), SecurityUtils.getUsername());
                Long planId = number(saved.get("planId"));
                List<PlanRow> newRows = rows(mapper.selectRows(menu, planId));
                apply(menu, changes, choices, newRows, current, file.getOriginalFilename());
                List<String> notes = new ArrayList<>(warnings(prepared.rows, current));
                for (String action : ACTIONS)
                    if (!Boolean.TRUE.equals(choices.get(action)) && changes.stream().anyMatch(row -> action.equals(row.get("action"))))
                        notes.add("本次已跳过“" + actionLabel(action) + "”关联同步；新计划已保存，原关联业务继续保留。");
                long createdDrafts = changes.stream().filter(change -> "create".equals(change.get("action"))
                    && "agreement".equals(change.get("targetType")) && Boolean.TRUE.equals(change.get("executable"))
                    && Boolean.TRUE.equals(choices.get("create"))).count();
                if (createdDrafts > 0) notes.add("已新增" + createdDrafts + "条监造协议草稿，请到协议台账补齐项目信息并完成维护。");
                changes.stream().filter(change -> !Boolean.TRUE.equals(change.get("executable")))
                    .forEach(change -> notes.add(change.get("jobNo") + "工号：" + change.get("reason")));
                saved.put("warnings", new ArrayList<>(new LinkedHashSet<>(notes)));
                saved.put("message", "计划已保存；关联同步已按本次选择完成");
                return saved;
            });
            // TransactionTemplate 返回代表事务已提交，异常时不缓存成功结果。
            item.result = result;
            return result;
        }
    }

    /** 重用两类既有 Excel 解析器，并保留真实行号；不在协调层重复解析表头。 */
    private Prepared prepare(String menu, MultipartFile file, String period, String title)
    {
        if (!Set.of("dispatch", "component").contains(menu)) throw new ServiceException("不支持的计划类型");
        Map<String, Object> data = "dispatch".equals(menu) ? dispatchService.prepareConfirmedImport(file, period, title)
            : componentService.prepareConfirmedImport(file, period);
        if (Boolean.TRUE.equals(data.get("failed"))) return new Prepared(List.of(), List.of(), List.of(), data);
        List<SfDispatchPlanDetail> dispatch = new ArrayList<>();
        List<SfComponentPlanDetail> component = new ArrayList<>();
        List<PlanRow> rows = new ArrayList<>();
        for (Object value : (List<?>) data.get("rows"))
        {
            if (value instanceof SfDispatchPlanDetail r)
            {
                dispatch.add(r);
                rows.add(new PlanRow(r.getJobNo(), text(r.getProductType()), text(r.getProductionLine()), r.getProcessName(), text(r.getProcessValue()),
                    text(r.getWorkArea()), r.getPlanStartDate(), r.getPlanFinishDate(), "", null, null, number(r.getParams().get("importRowNumber")).intValue()));
            }
            else if (value instanceof SfComponentPlanDetail r)
            {
                component.add(r);
                rows.add(new PlanRow(r.getJobNo(), text(r.getProductType()), r.getComponentName(), r.getProcessName(), text(r.getProcessValue()),
                    text(r.getWorkArea()), r.getStartDate(), r.getFinishDate(), text(r.getRefDrawingNo()), null, null, number(r.getParams().get("importRowNumber")).intValue()));
            }
        }
        return new Prepared(rows, dispatch, component, null);
    }

    /** 读取两类当前基准及本轮相关业务，每次确认均重读，禁止复用预览业务数据。 */
    private State readState(String menu, List<PlanRow> incoming)
    {
        Map<String, Object> latest = mapper.selectLatestPlanIds();
        List<Map<String, Object>> oldFacts = mapper.selectRows(menu, number(latest.get(menu + "PlanId")));
        String other = "dispatch".equals(menu) ? "component" : "dispatch";
        List<Map<String, Object>> otherFacts = mapper.selectRows(other, number(latest.get(other + "PlanId")));
        Set<String> jobs = new TreeSet<>();
        incoming.forEach(r -> jobs.add(r.jobNo));
        rows(oldFacts).forEach(r -> jobs.add(r.jobNo));
        List<String> jobList = new ArrayList<>(jobs);
        List<Map<String, Object>> agreements = jobs.isEmpty() ? List.of() : mapper.selectAgreements(jobList);
        List<Map<String, Object>> witnesses = jobs.isEmpty() ? List.of() : mapper.selectWitnessPlans(jobList);
        Map<String, String> workAreas = new TreeMap<>();
        importTemplateService.importDictionaryItems(menu, "work_area").forEach(item -> workAreas.put(item.getDictValue(), item.getDictLabel()));
        return new State(latest, oldFacts, otherFacts, agreements, witnesses, mapper.selectTemplateProductTypes(), jobList, permissions(), workAreas);
    }

    /** 差异只在本轮新文件、上一份同类计划和相关业务间计算，范围外协议永不成为删除候选。 */
    private List<Map<String, Object>> changes(String menu, List<PlanRow> incoming, State state)
    {
        Map<String, Map<String, Object>> agreements = agreements(state);
        Map<String, String> suppliedTypes = suppliedTypes(incoming);
        Map<String, PlanRow> newByKey = index(menu, incoming, agreements, suppliedTypes, true);
        Map<String, PlanRow> oldByKey = index(menu, rows(state.oldFacts), agreements, Map.of(), false);
        Map<String, PlanRow> examples = new LinkedHashMap<>(); incoming.forEach(row -> examples.putIfAbsent(row.jobNo, row));
        Set<String> newJobs = examples.keySet();
        Set<String> otherJobs = new HashSet<>(); rows(state.otherFacts).forEach(r -> otherJobs.add(r.jobNo));
        List<Map<String, Object>> result = new ArrayList<>();
        for (String job : new TreeSet<>(newJobs))
        {
            Map<String, Object> agreement = agreements.get(job);
            String supplied = suppliedTypes.getOrDefault(job, "");
            PlanRow example = examples.get(job);
            if (agreement == null)
                result.add(change("create", "agreement", null, example, "无协议", "新增待完善协议草稿" + (supplied.isEmpty() ? "，缺少产品类型" : "，产品类型：" + supplied),
                    state.permissions.get("agreement:add"), "缺少监造协议新增权限"));
            else if (!supplied.isEmpty() && !supplied.equals(text(agreement.get("product_type"))))
                result.add(change("modify", "agreement", number(agreement.get("agreement_id")), example,
                    text(agreement.get("product_type")), supplied,
                    state.templateTypes.contains(supplied) && state.permissions.get("agreement:edit"),
                    !state.templateTypes.contains(supplied) ? "文件产品类型没有有效见证点模板，已有协议不覆盖，请人工维护" : "缺少监造协议修改权限"));
        }
        Set<String> oldJobs = new TreeSet<>(); oldByKey.values().forEach(row -> oldJobs.add(row.jobNo));
        for (String job : oldJobs)
        {
            if (newJobs.contains(job) || otherJobs.contains(job)) continue;
            Map<String, Object> agreement = agreements.get(job);
            if (agreement == null) continue;
            boolean protectedPlan = state.witnesses.stream().anyMatch(w -> job.equals(text(w.get("job_no"))) && !writable(w));
            PlanRow example = oldByKey.values().stream().filter(row -> job.equals(row.jobNo)).findFirst().orElseThrow();
            result.add(change("delete", "agreement", number(agreement.get("agreement_id")), example, "监造协议台账", "逻辑删除协议",
                !protectedPlan && state.permissions.get("agreement:remove"), protectedPlan ? "存在已启动、已下达、已完成或有关联通知单的见证计划，协议保留" : "缺少监造协议删除权限"));
        }
        for (Map<String, Object> witness : state.witnesses)
        {
            if (!relatedSource(menu, witness)) continue;
            PlanRow identity = witnessRow(witness);
            String key = key(menu, identity, effectiveType(identity, agreements, Map.of()));
            PlanRow before = oldByKey.get(key);
            if (before == null) continue;
            PlanRow after = newByKey.get(key);
            String action = after == null ? "delete" : "modify";
            if (after != null && sameContent(before, after)) continue;
            boolean canWrite = writable(witness);
            String permission = "delete".equals(action) ? "witness:remove" : "witness:edit";
            String afterText = after == null ? "逻辑删除见证计划" : "见证日期：" + date(witnessDate(menu, after, witness));
            Map<String, Object> change = change(action, "witness", number(witness.get("plan_id")), after == null ? before : after,
                "见证日期：" + date((Date) witness.get("planned_witness_date")), afterText,
                canWrite && state.permissions.get(permission), canWrite ? "缺少厂内见证计划操作权限" : "计划已启动、已下达、已完成、手工关闭或有关联通知单，不同步修改或删除");
            change.put("matchKey", key);
            result.add(change);
        }
        result.forEach(change -> change.put("workArea", state.workAreas.getOrDefault(text(change.get("workArea")), "")));
        return result;
    }

    /** 仅执行服务端重建的候选；不接受客户端传入目标 ID 或变更内容。 */
    private void apply(String menu, List<Map<String, Object>> changes, Map<String, Boolean> choices,
        List<PlanRow> newRows, State state, String fileName)
    {
        String operName = SecurityUtils.getUsername();
        Map<String, Map<String, Object>> agreements = agreements(state);
        Map<String, String> types = suppliedTypes(newRows);
        Map<String, PlanRow> newByKey = index(menu, newRows, agreements, types, false);
        Map<Long, Map<String, Object>> witnesses = new HashMap<>();
        state.witnesses.forEach(w -> witnesses.put(number(w.get("plan_id")), w));
        List<Map<String, Object>> drafts = new ArrayList<>();
        List<Long> changedWitnesses = new ArrayList<>();
        List<Long> removedAgreements = new ArrayList<>();
        List<Map<String, Object>> agreementUpdates = new ArrayList<>();
        List<Map<String, Object>> witnessUpdates = new ArrayList<>();
        List<Long> witnessDeletes = new ArrayList<>();
        Set<String> changedJobs = new TreeSet<>();
        for (Map<String, Object> change : changes)
        {
            String action = text(change.get("action"));
            if (!Boolean.TRUE.equals(change.get("executable")) || !Boolean.TRUE.equals(choices.get(action))) continue;
            Long id = number(change.get("targetId"));
            String job = text(change.get("jobNo"));
            changedJobs.add(job);
            if ("agreement".equals(change.get("targetType")))
            {
                if ("create".equals(action)) drafts.add(Map.of("jobNo", job, "productType", types.getOrDefault(job, "")));
                else if ("modify".equals(action)) agreementUpdates.add(Map.of("agreementId", id, "productType", text(change.get("afterValue"))));
                else removedAgreements.add(id);
                continue;
            }
            Map<String, Object> witness = witnesses.get(id);
            if ("delete".equals(action)) witnessDeletes.add(id);
            else
            {
                PlanRow row = newByKey.get(text(change.get("matchKey")));
                if (row == null) throw new ServiceException("最新计划明细匹配发生变化，请重新预览");
                boolean agreementSource = number(witness.get("source_type")) == 3L;
                String sourceKey = agreementSource ? "agreement:" + witness.get("source_plan_id") + ":" + menu + ":" + row.planId + ":" + row.detailId + ":template:" + witness.get("template_id")
                    : "dispatch:" + row.detailId;
                Map<String, Object> update = new HashMap<>();
                update.put("planId", id);
                update.put("sourcePlanId", agreementSource ? witness.get("source_plan_id") : row.planId);
                update.put("sourceDetailId", row.detailId);
                update.put("sourceRowKey", sourceKey);
                update.put("productType", effectiveType(row, agreements, types));
                Date planned = witnessDate(menu, row, witness);
                update.put("plannedWitnessDate", planned);
                update.put("noticeDate", addDays(planned, -Math.max(0, number(witness.get("notice_work_days")).intValue())));
                update.put("operName", operName);
                witnessUpdates.add(update);
            }
            changedWitnesses.add(id);
        }
        for (int offset = 0; offset < agreementUpdates.size(); offset += 500)
        {
            List<Map<String, Object>> batch = agreementUpdates.subList(offset, Math.min(offset + 500, agreementUpdates.size()));
            requireCount(mapper.updateAgreementTypes(batch, operName), batch.size());
        }
        for (int offset = 0; offset < witnessUpdates.size(); offset += 500)
        {
            List<Map<String, Object>> batch = witnessUpdates.subList(offset, Math.min(offset + 500, witnessUpdates.size()));
            requireCount(mapper.updateWitnesses(batch, operName), batch.size());
        }
        if (!witnessDeletes.isEmpty()) requireCount(mapper.deleteWitnesses(witnessDeletes, operName), witnessDeletes.size());
        for (int offset = 0; offset < drafts.size(); offset += 500)
        {
            List<Map<String, Object>> batch = drafts.subList(offset, Math.min(offset + 500, drafts.size()));
            requireCount(mapper.insertDrafts(batch, operName, fileName), batch.size());
        }
        if (!removedAgreements.isEmpty()) agreementService.deleteSupervisionAgreementByIds(removedAgreements.toArray(Long[]::new), operName);
        if (!changedJobs.isEmpty()) agreementService.refreshDecomposeStatusByJobNos(changedJobs);
        if (!changedWitnesses.isEmpty()) notificationService.syncInternalWitnessPlans(changedWitnesses);
        List<Long> agreementIds = (changedJobs.isEmpty() ? List.<Map<String, Object>>of() : mapper.selectAgreements(new ArrayList<>(changedJobs))).stream().map(a -> number(a.get("agreement_id"))).toList();
        if (!agreementIds.isEmpty()) notificationService.syncSupervisionAgreements(agreementIds);
    }

    private Map<String, Map<String, Object>> agreements(State state)
    {
        Map<String, Map<String, Object>> result = new LinkedHashMap<>();
        for (Map<String, Object> agreement : state.agreements)
            if (result.put(text(agreement.get("factory_job_no_capacity")), agreement) != null)
                throw new ServiceException("同一工号有多条有效协议，请先清理重复协议");
        return result;
    }

    /** 协议按工号唯一，文件中同工号的多个非空产品类型必须先由用户统一。 */
    private Map<String, String> suppliedTypes(List<PlanRow> rows)
    {
        Map<String, String> result = new HashMap<>();
        for (PlanRow row : rows)
            if (!row.productType.isEmpty())
            {
                String previous = result.putIfAbsent(row.jobNo, row.productType);
                if (previous != null && !previous.equals(row.productType))
                    throw new ServiceException("第" + row.rowNumber + "行工号“" + row.jobNo + "”存在多个非空产品类型，无法匹配唯一协议，请修正后重新导入");
            }
        return result;
    }

    /** 日期和图号不参与身份匹配；新文件重复键整批失败，旧基准歧义也禁止猜测。 */
    private Map<String, PlanRow> index(String menu, List<PlanRow> rows, Map<String, Map<String, Object>> agreements,
        Map<String, String> suppliedTypes, boolean validate)
    {
        Map<String, PlanRow> result = new LinkedHashMap<>();
        for (PlanRow row : rows)
        {
            String key = key(menu, row, effectiveType(row, agreements, suppliedTypes));
            PlanRow previous = result.putIfAbsent(key, row);
            if (previous != null)
            {
                if (validate) throw new ServiceException("第" + previous.rowNumber + "、" + row.rowNumber + "行匹配字段重复，工号：" + row.jobNo + "，请每个匹配键只保留一行");
                throw new ServiceException("系统上一份计划存在重复匹配字段，工号：" + row.jobNo + "，请先核对旧计划");
            }
        }
        return result;
    }

    /** 只补空值，文件非空类型优先；原始导入值始终保留在明细表中。 */
    private String effectiveType(PlanRow row, Map<String, Map<String, Object>> agreements, Map<String, String> suppliedTypes)
    {
        if (!row.productType.isEmpty()) return row.productType;
        if (suppliedTypes.containsKey(row.jobNo)) return suppliedTypes.get(row.jobNo);
        return text(agreements.getOrDefault(row.jobNo, Map.of()).get("product_type"));
    }

    /** 五项/四项键复用全系统业务文本规范化，使用 JSON 元组避免分隔符碰撞。 */
    private String key(String menu, PlanRow row, String type)
    {
        List<String> parts = new ArrayList<>(List.of(row.jobNo, row.componentName, row.processValue.isEmpty() ? row.processName : row.processValue, row.workArea));
        if ("dispatch".equals(menu)) parts.add(type);
        return JSON.toJSONString(parts.stream().map(part -> BusinessTextNormalizer.normalize(part, com.liangyu.common.enums.BusinessTextMode.COMPACT)).toList());
    }

    private List<String> warnings(List<PlanRow> rows, State state)
    {
        Set<String> result = new LinkedHashSet<>();
        Map<String, Map<String, Object>> agreements = agreements(state);
        Map<String, String> supplied = suppliedTypes(rows);
        for (PlanRow row : rows)
        {
            String type = effectiveType(row, agreements, supplied);
            if (row.productType.isEmpty()) result.add(row.jobNo + "工号缺少产品类型" + (type.isEmpty() ? "，请到监造协议台账完善" : "，当前按工号匹配类型：" + type));
            if (!type.isEmpty() && !state.templateTypes.contains(type)) result.add(row.jobNo + "工号产品类型“" + type + "”没有有效见证点模板，协议待人工维护");
        }
        return new ArrayList<>(result);
    }

    private Map<String, Object> change(String action, String targetType, Long id, PlanRow row,
        String before, String after, boolean executable, String reason)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("key", action + ":" + targetType + ":" + (id == null ? row.jobNo : id));
        result.put("action", action);
        result.put("actionLabel", actionLabel(action));
        result.put("targetType", targetType);
        result.put("targetLabel", "agreement".equals(targetType) ? "监造协议台账" : "厂内见证计划");
        result.put("targetId", id);
        result.put("jobNo", row.jobNo);
        result.put("productType", row.productType);
        result.put("componentName", row.componentName);
        result.put("processName", row.processName);
        result.put("workArea", row.workArea);
        result.put("beforeValue", before);
        result.put("afterValue", after);
        result.put("executable", executable);
        result.put("executableLabel", executable ? "可执行" : "保留");
        result.put("reason", executable ? "" : reason);
        return result;
    }

    /** 仅处理明确关联本类计划的见证来源，核电及手工建点不因文本相同被误删。 */
    private boolean relatedSource(String menu, Map<String, Object> witness)
    {
        if (number(witness.get("source_type")) == 1L) return "dispatch".equals(menu);
        return number(witness.get("source_type")) == 3L && text(witness.get("source_row_key")).matches("agreement:[0-9]+:" + menu + ":[0-9]+:[0-9]+:template:[0-9]+");
    }

    /** 与最终 SQL 条件保持一致：未下达、未启动流程、没有任何有效通知单。 */
    private boolean writable(Map<String, Object> w)
    {
        return number(w.get("plan_status")) == 0L && w.get("workflow_instance_id") == null
            && text(w.get("linked_notice_no")).isEmpty() && !Boolean.TRUE.equals(w.get("hasNotice"));
    }

    private PlanRow witnessRow(Map<String, Object> w)
    {
        return new PlanRow(text(w.get("job_no")), text(w.get("product_type")), text(w.get("component_name")),
            text(w.get("plan_process_name")), text(w.get("plan_process_value")), text(w.get("work_area_value")), null, null, "", null, null, 0);
    }

    private boolean sameContent(PlanRow a, PlanRow b)
    {
        return date(a.startDate).equals(date(b.startDate)) && date(a.finishDate).equals(date(b.finishDate)) && a.refDrawingNo.equals(b.refDrawingNo);
    }

    private Date witnessDate(String menu, PlanRow row, Map<String, Object> witness)
    {
        return addDays("dispatch".equals(menu) ? row.finishDate : row.startDate, number(witness.get("match_offset")).intValue());
    }

    private Date addDays(Date date, int days)
    {
        if (date == null) return null;
        Calendar calendar = Calendar.getInstance(); calendar.setTime(date); calendar.add(Calendar.DAY_OF_MONTH, days); return calendar.getTime();
    }

    /** 鉴别值只用于当前确认缓存的变化检测，包含权限、模板类型及字典名称，不持久化。 */
    private String fingerprint(State state)
    {
        return confirmationMac.sign("plan-import-state", JSON.toJSONString(List.of(state.latest, state.oldFacts,
            state.otherFacts, state.agreements, state.witnesses, state.templateTypes, state.permissions, state.workAreas))
            .getBytes(StandardCharsets.UTF_8));
    }

    private String binding(String menu, MultipartFile file, String period, String title)
    {
        try
        {
            byte[] parameters = JSON.toJSONString(List.of(menu, text(file.getOriginalFilename()), text(period), text(title)))
                .getBytes(StandardCharsets.UTF_8);
            return confirmationMac.sign("plan-import-file", parameters, file.getBytes());
        }
        catch (Exception e) { throw new ServiceException("文件读取失败，请重新上传"); }
    }

    private Map<String, Boolean> permissions()
    {
        Map<String, Boolean> result = new LinkedHashMap<>();
        for (String action : List.of("add", "edit", "remove"))
        {
            result.put("agreement:" + action, SecurityUtils.hasPermi("basicSettings:supervisionAgreement:" + action));
            result.put("witness:" + action, SecurityUtils.hasPermi("planManagement:internalWitnessPlan:" + action));
        }
        return result;
    }

    private List<PlanRow> rows(List<Map<String, Object>> facts)
    {
        return facts.stream().map(r -> new PlanRow(text(r.get("jobNo")), text(r.get("productType")), text(r.get("componentName")), text(r.get("processName")),
            text(r.get("processValue")), text(r.get("workArea")), (Date) r.get("startDate"), (Date) r.get("finishDate"), text(r.get("refDrawingNo")), number(r.get("planId")), number(r.get("detailId")), 0)).toList();
    }

    private static String text(Object value) { return value == null ? "" : value.toString().trim(); }
    private static Long number(Object value) { return value == null ? 0L : ((Number) value).longValue(); }
    private static String date(Date value) { return value == null ? "" : new java.text.SimpleDateFormat("yyyy-MM-dd").format(value); }
    private static String actionLabel(String action) { return switch (action) { case "create" -> "新增"; case "modify" -> "修改"; default -> "删除"; }; }
    private static void requireCount(int affected, int expected) { if (affected != expected) throw new ServiceException("业务状态已变化，本批已回滚，请重新预览"); }
    /** 每次请求从文件重建，仅保存本请求内解析结果。 */
    private record Prepared(List<PlanRow> rows, List<SfDispatchPlanDetail> dispatchRows, List<SfComponentPlanDetail> componentRows, Map<String, Object> failure) { }
    /** 规范化后的业务行，日期、图号不参与五项/四项匹配。 */
    private record PlanRow(String jobNo, String productType, String componentName, String processName, String processValue,
        String workArea, Date startDate, Date finishDate, String refDrawingNo, Long planId, Long detailId, int rowNumber) { }
    /** 真实业务状态只在当次请求内使用，确认请求必须重新读取。 */
    private record State(Map<String, Object> latest, List<Map<String, Object>> oldFacts, List<Map<String, Object>> otherFacts,
        List<Map<String, Object>> agreements, List<Map<String, Object>> witnesses, List<String> templateTypes, List<String> jobs, Map<String, Boolean> permissions, Map<String, String> workAreas) { }
    /** 令牌只保存文件及状态摘要，成功结果仅用于确认请求幂等回执。 */
    private static class Pending
    {
        final Long userId; final String binding; final String fingerprint; final long expiresAt = System.currentTimeMillis() + TTL;
        Map<String, Object> result;
        Pending(Long userId, String binding, String fingerprint) { this.userId = userId; this.binding = binding; this.fingerprint = fingerprint; }
    }
}

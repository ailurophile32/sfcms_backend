package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.alibaba.fastjson2.JSON;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfStandardProcessTemplate;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.dto.SfStandardProcessTemplateSync.*;
import com.liangyu.system.mapper.SfStandardProcessTemplateSyncMapper;

/** 四字段各自维护叫法；仅应用本次选中的名称映射，不要求补全其他名称或组成标准记录。 */
@Service
public class SfStandardProcessTemplateSyncService
{
    private static final List<String> FIELDS = List.of("productType", "componentName", "workArea", "processName");
    private static final Map<String, String> FIELD_LABELS = Map.of("productType", "产品类型", "componentName", "部件", "workArea", "工区", "processName", "工序");
    private final SfStandardProcessTemplateSyncMapper mapper;
    public SfStandardProcessTemplateSyncService(SfStandardProcessTemplateSyncMapper mapper) { this.mapper = mapper; }

    private record Snapshot(List<SfWitnessPointTemplate> sources, List<SfStandardProcessTemplate> standards,
        List<Dictionary> dictionaries, List<DictionaryUse> uses, String version, Map<List<String>, Dictionary> dictionaryIndex) { }
    private record Plan(Check check, List<RowChange> rows, List<DictionaryChange> dictionaries, List<Long> directIds) { }

    /** 各字段分别去重并统计待统一名称；选项只取标准模板相应字段，不级联或拼接。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Preview preview()
    {
        Snapshot data = snapshot();
        var allSources = allSources(data);
        List<Field> fields = new ArrayList<>();
        Set<Long> affected = new HashSet<>();
        for (String field : FIELDS)
        {
            Map<String, Option> options = new LinkedHashMap<>();
            for (var row : data.standards())
            {
                String value = value(names(row), field);
                if (!value.isBlank()) options.putIfAbsent(value, new Option(row.getTemplateId(), value));
            }
            List<Source> sources = new ArrayList<>();
            for (var entry : allSources.get(field).entrySet())
            {
                boolean staleSnapshot = entry.getValue().stream().anyMatch(row -> !value(names(row), field).equals(entry.getKey()));
                if (options.containsKey(entry.getKey()) && !staleSnapshot) continue;
                sources.add(new Source(entry.getKey(), entry.getValue().size(), blocked(data, field, entry.getValue())));
                entry.getValue().forEach(row -> affected.add(row.getTemplateId()));
            }
            fields.add(new Field(field, FIELD_LABELS.get(field), sources, new ArrayList<>(options.values())));
        }
        return new Preview(data.version(), fields, affected.size(), sharedMenus(data, null));
    }

    /** 只预检已选择的映射；其他待统一名称或不完整组合不影响本次提交。 */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Check check(Request request) { return plan(snapshot(), request).check(); }

    /** 服务端重读并在同一事务中维护选中的名称及其快照，字典value及未选字段保持不变。 */
    @Transactional(rollbackFor = Exception.class)
    public Result synchronize(Request request, Long userId, String username)
    {
        mapper.lockForSync();
        Plan plan = plan(snapshot(), request);
        if (!plan.check().conflicts().isEmpty()) throw new ServiceException("同步未执行：" + plan.check().conflicts().stream()
            .map(Conflict::message).limit(5).collect(Collectors.joining("；")));
        // 非延迟唯一索引下支持合法名称交换；事务外不可见，任何后续失败整体回滚。
        if (!plan.directIds().isEmpty()) requireCount(mapper.stageTemplateNames(plan.directIds(), "__sync_" + UUID.randomUUID().toString().replace("-", "") + "_"), plan.directIds().size());
        for (int start = 0; start < plan.dictionaries().size(); start += 500)
        {
            var batch = plan.dictionaries().subList(start, Math.min(start + 500, plan.dictionaries().size()));
            requireCount(mapper.updateDictionaryLabels(batch, userId, username), batch.size());
        }
        for (int start = 0; start < plan.rows().size(); start += 500)
        {
            var batch = plan.rows().subList(start, Math.min(start + 500, plan.rows().size()));
            requireCount(mapper.updateTemplates(batch, userId, username), batch.size());
        }
        var typeIds = plan.dictionaries().stream().map(DictionaryChange::dictId).distinct().sorted().toList();
        if (!typeIds.isEmpty()) requireCount(mapper.touchDictionaryTypes(typeIds, userId, username), typeIds.size());
        return new Result(plan.rows().size(), plan.dictionaries().size());
    }

    private static void requireCount(int actual, int expected)
    {
        if (actual != expected) throw new ServiceException("数据已变化，同步已回滚，请重新打开同步窗口");
    }

    private Snapshot snapshot()
    {
        var sources = mapper.selectSources(); var standards = mapper.selectStandards();
        var dictionaries = mapper.selectDictionaries(); var uses = mapper.selectDictionaryUses();
        String version = DigestUtils.sha256Hex(JSON.toJSONString(List.of(sources, standards, dictionaries, uses)));
        Map<List<String>, Dictionary> index = new HashMap<>();
        for (var item : dictionaries) if (item.isVisible())
        {
            var key = List.of(item.getDictType(), text(item.getDictValue()));
            // 重复value存在歧义时保留null，不让后续项覆盖成一个看似有效的字典。
            if (index.containsKey(key)) index.put(key, null); else index.put(key, item);
        }
        return new Snapshot(sources, standards, dictionaries, uses, version, index);
    }

    private static String text(String value) { return Objects.toString(value, ""); }
    private static Names names(SfStandardProcessTemplate row)
    { return new Names(text(row.getProductType()), text(row.getComponentName()), text(row.getWorkArea()), text(row.getProcessName())); }
    private static Names names(SfWitnessPointTemplate row)
    { return new Names(text(row.getProductType()), text(row.getComponentName()), text(row.getWorkAreaName()), text(row.getPlanProcessName())); }
    private static String value(Names names, String field)
    {
        return switch (field) {
            case "productType" -> names.productType(); case "componentName" -> names.componentName();
            case "workArea" -> names.workArea(); case "processName" -> names.processName();
            default -> throw new ServiceException("不支持的同步字段");
        };
    }
    private static Dictionary dictionary(Snapshot data, SfWitnessPointTemplate row, String field)
    {
        return switch (field) {
            case "workArea" -> data.dictionaryIndex().get(List.of("work_area", text(row.getWorkAreaValue())));
            case "processName" -> data.dictionaryIndex().get(List.of("plan_process", text(row.getPlanProcessValue())));
            default -> null;
        };
    }
    private static String sourceName(Snapshot data, SfWitnessPointTemplate row, String field)
    {
        var dictionary = dictionary(data, row, field);
        return dictionary == null ? value(names(row), field) : text(dictionary.getDictLabel());
    }
    private static Map<String, Map<String, List<SfWitnessPointTemplate>>> allSources(Snapshot data)
    {
        Map<String, Map<String, List<SfWitnessPointTemplate>>> sources = new LinkedHashMap<>();
        for (String field : FIELDS)
        {
            Map<String, List<SfWitnessPointTemplate>> sameNames = new LinkedHashMap<>();
            for (var row : data.sources()) sameNames.computeIfAbsent(sourceName(data, row, field), key -> new ArrayList<>()).add(row);
            sources.put(field, sameNames);
        }
        return sources;
    }
    private static String blocked(Snapshot data, String field, List<SfWitnessPointTemplate> rows)
    {
        if (sourceName(data, rows.get(0), field).isBlank()) return "来源名称为空，请先维护见证点模板";
        if ((field.equals("workArea") || field.equals("processName")) && rows.stream().anyMatch(row -> dictionary(data, row, field) == null))
            return FIELD_LABELS.get(field) + "字典不存在、无引用权限或存在歧义，请先维护字典";
        return null;
    }

    private Plan plan(Snapshot data, Request request)
    {
        if (request == null || !Objects.equals(data.version(), request.version())) throw new ServiceException("模板或字典数据已变化，请重新打开同步窗口后匹配");
        if (request.mappings() == null || request.mappings().isEmpty() || request.mappings().size() > 10000) throw new ServiceException("请至少选择一项需要同步的名称");
        var byId = data.standards().stream().collect(Collectors.toMap(SfStandardProcessTemplate::getTemplateId, Function.identity()));
        var sources = allSources(data);
        Map<String, Map<String, String>> selected = new HashMap<>();
        Map<Long, String> labels = new LinkedHashMap<>(); Map<Long, String> labelSources = new HashMap<>();
        List<Conflict> conflicts = new ArrayList<>();
        for (Mapping mapping : request.mappings())
        {
            if (mapping == null || mapping.field() == null || !FIELDS.contains(mapping.field()) || mapping.source() == null || mapping.source().isBlank()) throw new ServiceException("同步字段或来源名称无效");
            var sameNames = selected.computeIfAbsent(mapping.field(), key -> new HashMap<>());
            if (sameNames.containsKey(mapping.source())) throw new ServiceException("同一字段的来源名称重复，请重新选择");
            var rows = sources.get(mapping.field()).get(mapping.source());
            var standard = byId.get(mapping.standardTemplateId());
            if (rows == null || standard == null) throw new ServiceException("来源名称或标准模板不存在，请重新打开同步窗口");
            String target = value(names(standard), mapping.field());
            sameNames.put(mapping.source(), target);
            String reason = blocked(data, mapping.field(), rows);
            if (reason != null) { conflicts.add(new Conflict(mapping.source(), mapping.field(), reason)); continue; }
            // 工区/工序仍写既有varchar(100)字典label；不能截断长名称或顺带改value。
            if (target.isBlank() || target.codePointCount(0, target.length()) > 100)
            { conflicts.add(new Conflict(mapping.source(), mapping.field(), FIELD_LABELS.get(mapping.field()) + "目标名称为空或超过允许的100个字符，不能截断同步")); continue; }
            if (mapping.field().equals("workArea") || mapping.field().equals("processName")) for (var row : rows)
            {
                var item = dictionary(data, row, mapping.field());
                String previous = labels.putIfAbsent(item.getDictCode(), target);
                if (previous != null && !previous.equals(target)) conflicts.add(new Conflict(mapping.source(), mapping.field(), "同一字典项被对应为不同名称，请统一选择"));
                labelSources.putIfAbsent(item.getDictCode(), mapping.source());
            }
        }
        List<DictionaryChange> dictionaryChanges = new ArrayList<>();
        for (var item : data.dictionaries()) if (labels.containsKey(item.getDictCode()) && !Objects.equals(item.getDictLabel(), labels.get(item.getDictCode())))
            dictionaryChanges.add(new DictionaryChange(item.getDictCode(), item.getDictId(), labels.get(item.getDictCode())));
        Set<Long> changingCodes = dictionaryChanges.stream().map(DictionaryChange::dictCode).collect(Collectors.toSet());
        Map<List<String>, Dictionary> finalLabels = new HashMap<>();
        for (var item : data.dictionaries())
        {
            String label = labels.getOrDefault(item.getDictCode(), item.getDictLabel());
            var previous = finalLabels.putIfAbsent(List.of(item.getDictId().toString(), text(label).strip()), item);
            if (previous != null && (changingCodes.contains(item.getDictCode()) || changingCodes.contains(previous.getDictCode())))
                conflicts.add(new Conflict(labelSources.getOrDefault(item.getDictCode(), labelSources.get(previous.getDictCode())), item.getDictType(), "字典名称“" + label + "”与另一存储值重名，原编码保持不变时无法直接同步"));
        }
        List<RowChange> updates = new ArrayList<>(); List<Long> directIds = new ArrayList<>(); List<Change> changes = new ArrayList<>();
        Map<Long, Names> finalNames = new HashMap<>();
        for (var row : data.sources())
        {
            Names before = names(row); var area = dictionary(data, row, "workArea"); var process = dictionary(data, row, "processName");
            Names after = new Names(selected.getOrDefault("productType", Map.of()).getOrDefault(before.productType(), before.productType()),
                selected.getOrDefault("componentName", Map.of()).getOrDefault(before.componentName(), before.componentName()),
                area == null ? before.workArea() : labels.getOrDefault(area.getDictCode(), before.workArea()),
                process == null ? before.processName() : labels.getOrDefault(process.getDictCode(), before.processName()));
            finalNames.put(row.getTemplateId(), after);
            if (after.equals(before)) continue;
            updates.add(new RowChange(row.getTemplateId(), after));
            if (!before.productType().equals(after.productType()) || !before.componentName().equals(after.componentName())) directIds.add(row.getTemplateId());
            addChanges(changes, before, after);
        }
        // 不再校验四字段组合；仅检查本批名称变更是否造成真实模板唯一键冲突。
        Set<Long> changingRows = updates.stream().map(RowChange::templateId).collect(Collectors.toSet());
        Map<List<String>, Long> unique = new HashMap<>();
        for (var row : data.sources())
        {
            Names after = finalNames.get(row.getTemplateId());
            var key = List.of(after.productType(), text(row.getIsNuclear() == null ? null : row.getIsNuclear().toString()), text(row.getWorkAreaValue()),
                after.componentName(), text(row.getWitnessPointValue()), text(row.getPlanProcessValue()));
            Long previous = unique.putIfAbsent(key, row.getTemplateId());
            if (previous != null && (changingRows.contains(previous) || changingRows.contains(row.getTemplateId()))) conflicts.add(new Conflict(null, "template", "模板 " + row.getTemplateId() + " 与模板 " + previous + " 同步后唯一字段重复，请调整名称对应"));
        }
        if (updates.isEmpty() && dictionaryChanges.isEmpty() && conflicts.isEmpty()) throw new ServiceException("本次未选择需要修改的名称");
        Map<List<String>, Integer> counts = new LinkedHashMap<>();
        for (Change change : changes) counts.merge(List.of(change.field(), change.from(), change.to()), 1, Integer::sum);
        var summary = counts.entrySet().stream().map(e -> new Change(e.getKey().get(0), e.getKey().get(1), e.getKey().get(2), e.getValue())).toList();
        var typeIds = dictionaryChanges.stream().map(DictionaryChange::dictId).collect(Collectors.toSet());
        return new Plan(new Check(updates.size(), dictionaryChanges.size(), summary, conflicts, sharedMenus(data, typeIds)), updates, dictionaryChanges, directIds);
    }

    private static List<String> sharedMenus(Snapshot data, Set<Long> changedTypes)
    {
        return data.uses().stream().filter(use -> !Long.valueOf(144).equals(use.getMenuId()) && (changedTypes == null || changedTypes.contains(use.getDictId())))
            .map(DictionaryUse::getMenuName).distinct().sorted().toList();
    }
    private static void addChanges(List<Change> changes, Names before, Names after)
    {
        for (String field : FIELDS) if (!value(before, field).equals(value(after, field))) changes.add(new Change(FIELD_LABELS.get(field), value(before, field), value(after, field), 1));
    }
}

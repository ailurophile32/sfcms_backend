package com.liangyu.system.service.impl;

import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.utils.SfImportDictResolver;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/** 为使用业务字典的标准导入提供文件绑定的预检、逐项确认和幂等重试。 */
@Service
public class SfImportDictionaryConfirmationService
{
    private static final long TOKEN_TTL_MILLIS = 10 * 60 * 1000L;
    private static final Map<String, List<Field>> FIELDS = Map.of(
        "agreement", List.of(new Field("监造协议/ITP/MQCP签订情况", "agreement_status", List.of("监造协议/ITP/MQCP签订情况")),
            new Field("监理方", "supervisor_party", List.of("监理方"))),
        "component", List.of(new Field("工序名称", "plan_process", List.of("工序名称", "工序简述", "工序", "作业计划工序")),
            new Field("工区", "work_area", List.of("工区", "生产工区"))),
        "dispatch", List.of(new Field("工序名称", "plan_process", List.of("工序名称", "工序", "作业计划工序")),
            new Field("工区", "work_area", List.of("工区", "执行工区"))),
        "supplier", List.of(new Field("工序名称", "customer_witness_process", List.of("工序名称", "工序", "作业计划工序", "作业工序")),
            new Field("见证点", "customer_witness_point", List.of("见证点"))));

    @Autowired
    private SfImportTemplateService importTemplateService;

    @Autowired
    private SfDispatchPlanServiceImpl dispatchPlanService;

    @Autowired
    private SfDictTypeMapper dictTypeMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final Map<String, Confirmation> confirmations = new ConcurrentHashMap<>();

    /** 首次请求只预检字典；确认请求核对文件、用户和附加参数后新增字典并执行原导入。 */
    public AjaxResult execute(String menu, MultipartFile file, String confirmationToken, String context,
        String operName, Long userId, Supplier<AjaxResult> importer)
    {
        if (!FIELDS.containsKey(menu)) throw new ServiceException("未配置字典确认的导入菜单");
        String digest = digest(file);
        confirmations.entrySet().removeIf(entry -> entry.getValue().expiresAt < System.currentTimeMillis());
        if (StringUtils.isNotBlank(confirmationToken))
        {
            Confirmation confirmation = confirmations.get(confirmationToken);
            if (confirmation == null || !Objects.equals(userId, confirmation.userId)
                || !menu.equals(confirmation.menu) || !digest.equals(confirmation.digest)
                || !Objects.equals(context, confirmation.context))
                throw new ServiceException("导入确认已失效或文件、导入参数已更换，请重新预检完整文件");
            synchronized (confirmation)
            {
                if (confirmation.result != null) return confirmation.result;
                List<Pending> current = scan(menu, file);
                if (current.stream().anyMatch(item -> !confirmation.pendingKeys.contains(item.key())))
                    throw new ServiceException("字典状态已变化，出现尚未确认的新项，请重新预检完整文件");
                List<Map<String, Object>> created = new TransactionTemplate(transactionManager)
                    .execute(status -> {
                        List<Map<String, Object>> additions = createAll(current, operName);
                        importTemplateService.clearImportDictionaryCache(menu);
                        if (!scan(menu, file).isEmpty())
                            throw new ServiceException("字典状态已变化，请重新预检完整文件");
                        return additions;
                    });
                AjaxResult result;
                try
                {
                    result = importer.get();
                }
                catch (Exception e)
                {
                    String reason = e.getMessage() == null ? "业务数据导入失败" : e.getMessage();
                    result = AjaxResult.error(reason, Map.of("status", "failed", "message", reason));
                }
                attachCreated(result, created == null ? List.of() : created);
                confirmation.result = result;
                return result;
            }
        }
        List<Pending> pending = scan(menu, file);
        if (pending.isEmpty()) return importer.get();
        if (confirmations.size() >= 1000) throw new ServiceException("待确认导入较多，请稍后重新预检");
        String token = UUID.randomUUID().toString();
        Set<String> keys = new HashSet<>();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Pending item : pending)
        {
            keys.add(item.key());
            items.add(Map.of("dictType", item.field.dictType, "dictName", item.field.name,
                "dictLabel", item.label, "occurrenceCount", item.rowNumbers.size(),
                "rowNumbers", item.rowNumbers));
        }
        confirmations.put(token, new Confirmation(menu, digest, context, userId, keys));
        return AjaxResult.success(Map.of("status", "confirmation_required", "confirmationToken", token,
            "pendingDictItems", items));
    }

    private List<Pending> scan(String menu, MultipartFile file)
    {
        List<Field> fields = FIELDS.get(menu);
        Map<String, List<SfDictData>> candidates = new HashMap<>();
        Long menuId = importTemplateService.dictionaryMenuId(menu);
        if (menuId == null) throw new ServiceException("导入菜单未配置，无法校验字典");
        for (Field field : fields)
        {
            SfDictType scope = new SfDictType();
            scope.setMenuId(menuId);
            scope.setDictType(field.dictType);
            SfDictType authorized = dictTypeMapper.selectDictTypeByMenuIdAndType(scope);
            if (authorized == null || !UserConstants.DICT_NORMAL.equals(authorized.getStatus()))
                throw new ServiceException(field.name + "字典未配置、未启用或未授权给当前菜单");
            candidates.computeIfAbsent(field.dictType,
                type -> importTemplateService.importDictionaryItems(menu, type));
        }
        Map<String, Pending> pending = new LinkedHashMap<>();
        try (var source = SfImportTemplateService.openImportWorkbook(file.getBytes()))
        {
            Workbook workbook = source.workbook();
            DataFormatter formatter = new DataFormatter();
            // 生产调度文件可能把旧月份数据放在第一张隐藏表，预检必须与正式导入选择同一张表。
            Sheet sheet = "dispatch".equals(menu)
                ? dispatchPlanService.locateManufacturingSheet(workbook)
                : "component".equals(menu) ? workbook.getSheet("部套件计划") : workbook.getSheetAt(0);
            if (sheet == null) return List.of();
            for (int headerIndex = 0; headerIndex <= Math.min(sheet.getLastRowNum(), 10); headerIndex++)
            {
                Row header = sheet.getRow(headerIndex);
                if (header == null) continue;
                Map<Field, Integer> columns = columns(header, fields, formatter);
                if (columns.isEmpty()) continue;
                for (int rowIndex = headerIndex + 1; rowIndex <= sheet.getLastRowNum(); rowIndex++)
                {
                    Row row = sheet.getRow(rowIndex);
                    if (row == null) continue;
                    for (Map.Entry<Field, Integer> entry : columns.entrySet())
                    {
                        Field field = entry.getKey();
                        String label = StringUtils.trimToEmpty(formatter.formatCellValue(row.getCell(entry.getValue())));
                        String normalizedLabel = SfImportDictResolver.normalizeLabel(label, field.name);
                        if (normalizedLabel.isEmpty()) continue;
                        List<SfDictData> options = candidates.get(field.dictType);
                        if (SfImportDictResolver.findActiveItemByLabel(label, options, field.name) != null) continue;
                        if (SfImportDictResolver.isExistingStoredValue(label, options))
                            throw new ServiceException("第" + (rowIndex + 1) + "行" + field.name + "[" + label
                                + "]是存储编码，请填写显示名称");
                        String key = field.dictType + ":" + normalizedLabel;
                        pending.computeIfAbsent(key, ignored -> new Pending(field, normalizedLabel))
                            .rowNumbers.add(rowIndex + 1);
                    }
                }
                break;
            }
        }
        catch (ServiceException e)
        {
            throw e;
        }
        catch (Exception e)
        {
            throw new ServiceException("读取导入文件失败，请重新选择完整 Excel 文件");
        }
        return new ArrayList<>(pending.values());
    }

    private Map<Field, Integer> columns(Row row, List<Field> fields, DataFormatter formatter)
    {
        Map<Field, Integer> columns = new LinkedHashMap<>();
        for (int i = 0; i < row.getLastCellNum(); i++)
        {
            String header = StringUtils.trimToEmpty(formatter.formatCellValue(row.getCell(i)))
                .replace("*", "").replace("＊", "").replaceAll("\\s+", "");
            for (Field field : fields)
                if (field.aliases.contains(header) && columns.putIfAbsent(field, i) != null)
                    throw new ServiceException("导入表头重复：" + header + "（统一名称：" + field.name + "）");
        }
        return columns;
    }

    private List<Map<String, Object>> createAll(List<Pending> pending, String operName)
    {
        List<Map<String, Object>> created = new ArrayList<>();
        for (Pending item : pending)
        {
            SfDictType type = dictTypeMapper.selectDictTypeByTypeForUpdate(item.field.dictType);
            if (type == null || !UserConstants.DICT_NORMAL.equals(type.getStatus()))
                throw new ServiceException(item.field.name + "字典类型已停用或不存在");
            SfDictData query = new SfDictData();
            query.setDictId(type.getDictId());
            List<SfDictData> all = dictDataService.selectDictDataList(query);
            if (all == null) all = List.of();
            if (SfImportDictResolver.findActiveItemByLabel(item.label, all, item.field.name) != null)
                continue;
            SfDictData data = new SfDictData();
            data.setDictId(type.getDictId());
            data.setDictLabel(item.label);
            data.setDictValue(nextValue(all, "agreement_status".equals(item.field.dictType) ? 6 : 0));
            data.setDictSort(all.stream().map(SfDictData::getDictSort).filter(Objects::nonNull)
                .mapToLong(Long::longValue).max().orElse(0) + 1);
            data.setStatus(UserConstants.DICT_NORMAL);
            data.setIsDefault(0);
            data.setCreateBy(operName);
            if (dictDataService.insertDictData(data) <= 0)
                throw new ServiceException("新增" + item.field.name + "[" + item.label + "]失败");
            created.add(Map.of("dictType", item.field.dictType, "dictLabel", item.label,
                "dictValue", data.getDictValue()));
        }
        return created;
    }

    private String nextValue(List<SfDictData> items, long reservedMax)
    {
        long max = reservedMax;
        for (SfDictData item : items)
        {
            String value = StringUtils.trimToEmpty(item.getDictValue());
            if (value.matches("\\d+"))
                try { max = Math.max(max, Long.parseLong(value)); }
                catch (NumberFormatException ignored) { /* 超范围的旧编码不会用于分配新数字编码。 */ }
        }
        return String.valueOf(max + 1);
    }

    @SuppressWarnings("unchecked")
    private void attachCreated(AjaxResult result, List<Map<String, Object>> created)
    {
        if (result.get(AjaxResult.DATA_TAG) instanceof Map<?, ?> data)
        {
            Map<String, Object> values = new HashMap<>((Map<String, Object>) data);
            values.put("createdDicts", created.size());
            values.put("createdDictItems", created);
            result.put(AjaxResult.DATA_TAG, values);
        }
    }

    private String digest(MultipartFile file)
    {
        try
        {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.getBytes()));
        }
        catch (Exception e)
        {
            throw new ServiceException("读取导入文件失败，请重新选择完整文件");
        }
    }

    private record Field(String name, String dictType, List<String> aliases) {}

    private static class Pending
    {
        private final Field field;
        private final String label;
        private final List<Integer> rowNumbers = new ArrayList<>();

        private Pending(Field field, String label)
        {
            this.field = field;
            this.label = label;
        }

        private String key() { return field.dictType + ":" + label; }
    }

    private static class Confirmation
    {
        private final String menu;
        private final String digest;
        private final String context;
        private final Long userId;
        private final Set<String> pendingKeys;
        private final long expiresAt = System.currentTimeMillis() + TOKEN_TTL_MILLIS;
        private AjaxResult result;

        private Confirmation(String menu, String digest, String context, Long userId, Set<String> pendingKeys)
        {
            this.menu = menu;
            this.digest = digest;
            this.context = context;
            this.userId = userId;
            this.pendingKeys = Set.copyOf(pendingKeys);
        }
    }
}

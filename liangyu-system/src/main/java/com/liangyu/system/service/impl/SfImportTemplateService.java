package com.liangyu.system.service.impl;

import java.util.LinkedHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import com.liangyu.common.utils.poi.ExcelImportTemplateSupport;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.enums.SfInternalWitnessResult;
import com.liangyu.system.service.ISfDictDataService;

/** 十个标准 Excel 菜单的填写提示，并为模板和导入提供同一菜单范围的有效字典。 */
@Service
public class SfImportTemplateService
{
    /** 字典预检和业务解析只读同一文件；请求结束关闭，后续预览和确认不得复用工作簿。 */
    static ImportWorkbook openImportWorkbook(byte[] bytes) throws java.io.IOException
    {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        String key = SfImportTemplateService.class.getName() + ".workbook";
        RequestWorkbook previous = request == null ? null : (RequestWorkbook) request.getAttribute(key, RequestAttributes.SCOPE_REQUEST);
        if (previous != null && java.util.Arrays.equals(previous.bytes, bytes))
            return new ImportWorkbook(previous.workbook, false);
        Workbook workbook = org.apache.poi.ss.usermodel.WorkbookFactory.create(new java.io.ByteArrayInputStream(bytes));
        if (request == null) return new ImportWorkbook(workbook, true);
        request.setAttribute(key, new RequestWorkbook(bytes.clone(), workbook), RequestAttributes.SCOPE_REQUEST);
        request.registerDestructionCallback(key + java.util.UUID.randomUUID(), () -> {
            try { workbook.close(); }
            catch (java.io.IOException error)
            { org.slf4j.LoggerFactory.getLogger(SfImportTemplateService.class).warn("关闭导入工作簿失败", error); }
        }, RequestAttributes.SCOPE_REQUEST);
        return new ImportWorkbook(workbook, false);
    }

    /** 无 HTTP 请求的调用仍由原 try-with-resources 关闭；HTTP 共享实例由请求销毁回调关闭。 */
    record ImportWorkbook(Workbook workbook, boolean owned) implements AutoCloseable
    {
        @Override
        public void close() throws java.io.IOException { if (owned) workbook.close(); }
    }

    private record RequestWorkbook(byte[] bytes, Workbook workbook) { }

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private com.liangyu.system.mapper.SysMenuMapper menuMapper;

    public void decorate(Workbook workbook, String menu)
    {
        Map<String, String> rules = new LinkedHashMap<>();
        Map<String, List<String>> options = new LinkedHashMap<>();
        Set<String> allowNew = Set.of();
        Long menuId = dictionaryMenuId(menu);
        String note;
        switch (menu)
        {
            case "witness" -> {
                note = "产品类型、是否核电、工区、部件名称、见证点、工序名称共同判重。工区、工序名称必须填写已有有效字典名称，任一错误整批不导入；缺少名称时先维护数据字典。";
                rules.put("产品类型", "必填，填写产品类型名称，例如 1000MW水氢冷。");
                rules.put("部件名称", "必填，填写部件名称，例如 转子装配。");
                rules.put("见证点", "必填，填写见证点名称。");
                rules.put("工序名称", "必填，填写工序名称。");
                rules.put("匹配修正天数", "必填，填写 -30 至 30 的整数；无需修正时填 0。");
                options.put("是否核电", List.of("是", "否"));
                businessOptions(options, menuId, "工区", "work_area");
                businessOptions(options, menuId, "见证点", "witness_point");
                businessOptions(options, menuId, "工序名称", "plan_process");
                allowNew = Set.of("见证点");
            }
            case "agreement" -> {
                note = "按厂内工号及容量匹配已有台账；默认不覆盖已有记录，只有导入请求明确开启覆盖才更新；工号为空的行一律新增。";
                rules.put("厂内工号及容量", "可填，最多100字符；有值时全局唯一，作为覆盖匹配依据。示例：A123 1000MW。");
                rules.put("项目名称", "必填，最多200字符。");
                rules.put("需重点关注内容", "可填，最多1000字符。");
                businessOptions(options, menuId, "监造协议/ITP/MQCP签订情况", "agreement_status");
                businessOptions(options, menuId, "监理方", "supervisor_party");
                allowNew = Set.of("监造协议/ITP/MQCP签订情况", "监理方");
                options.put("含A、B类见证点", List.of("是", "否"));
                options.put("是否核电", List.of("是", "否"));
                rules.put("是否核电", "可填，只能填写是或否；不填按否。厂内见证计划从监造协议选取时按此带出。");
            }
            case "component" -> {
                note = "读取“部套件计划”工作表；每次导入新建完整计划，同年月允许重复导入，旧计划及明细保留。计划年月与表内日期无关。";
                rules.put("产品类型", "选填，可省略该列；系统按工号从监造协议补齐，缺失时可导入并提示维护。");
                rules.put("部件名称", "必填，填写部件名称。");
                businessOptions(options, menuId, "工区", "work_area");
                businessOptions(options, menuId, "工序名称", "plan_process");
                allowNew = Set.of("工区", "工序名称");
                rules.put("项目工号", "必填，填写真实项目工号，例如 A123；按文本保留前导零。");
            }
            case "dispatch" -> {
                note = "读取第一张月份工作表（如11月）。调度日期仅作记录，与表内日期无关。工号、部件名称、工序、工区及开工完工日期必填；产品类型可空。";
                rules.put("产品类型", "可填，填写产品类型名称。");
                rules.put("部件名称", "必填，填写部件名称；兼容原表“条线”表头。");
                businessOptions(options, menuId, "工序名称", "plan_process");
                businessOptions(options, menuId, "工区", "work_area");
                allowNew = Set.of("工序名称", "工区");
            }
            case "contact" -> {
                note = "仅创建厂内工作联系单草稿，不自动发起流程。项目工号来自有效厂内见证计划；同工号多项目时填写项目名称消歧。多个事业部用顿号分隔。";
                options.put("联系单范围", List.of("厂内"));
                options.put("问题分类", List.of("质量", "技术", "管理", "其他"));
            }
            case "rca" -> {
                note = "仅创建意见整改单草稿，不发起流程。意见整改单编号空白时自动生成，已有或文件内重复编号不导入；编制人使用当前操作人。";
                rules.put("意见整改单编号", "可填；空白自动生成，填写时须唯一。");
                rules.put("项目名称", "必填，最多200字符，填写真实项目名称。");
                rules.put("问题归类", "必填，从质量、技术、管理、其他中选择。");
                rules.put("问题等级", "必填，从一般、重要中选择。");
                rules.put("问题描述", "必填，最多500字符。");
                rules.put("编制人", "无需填写，导入后使用当前操作人；此列不分配其他编制人。");
                rules.put("编制日期", "可填，日期格式 yyyy-MM-dd，例如 2026-09-08；空白使用当前日期。");
                options.put("问题归类", List.of("质量", "技术", "管理", "其他"));
                options.put("问题等级", List.of("一般", "重要"));
            }
            case "release" -> {
                note = "仅创建质量监装放行草稿，不发起流程。保留现有表头兼容旧模板；放行结论、状态、更新时间列不参与草稿导入。";
                for (String field : List.of("项目名称", "合同号", "采购包号", "箱号", "供应商", "制造商", "发起人"))
                    rules.put(field, "必填，填写" + field + "。");
                rules.put("单据编号", "可填，空白自动生成；填写时须唯一，不能覆盖已有单据。");
                for (String field : List.of("放行结论", "状态", "更新时间")) rules.put(field, "无需填写，本列不参与草稿导入。");
                rules.put("监装放行", "可填，是或否；空白按否处理。");
                options.put("监装放行", List.of("是", "否"));
            }
            case "supplier" -> {
                note = "按工号、部件名称和见证点匹配。字典和枚举列只填写显示名称，后端保存稳定编码。";
                rules.put("计划见证日期", "可填，日期格式 yyyy-MM-dd，例如 2026-09-08。");
                rules.put("提前通知日期", "可填，日期格式 yyyy-MM-dd，例如 2026-09-08。");
                rules.put("产品入库日期", "可填，日期格式 yyyy-MM-dd，例如 2026-09-08。");
                List<String> planBasisOptions = new java.util.ArrayList<>(List.of("监造协议已签订", "监造协议待签订",
                    "监造协议洽谈中", "无监造", "核电MQCP", "项目MPP，由服务事业部负责", "预投工号，事业部负责"));
                List<SfDictData> agreementStatuses = dictDataService.selectDictDataByDictType("agreement_status");
                if (agreementStatuses != null) for (SfDictData status : agreementStatuses)
                {
                    String code = status.getDictValue();
                    if (code == null || !code.matches("\\d+")) continue;
                    try
                    {
                        if (Integer.parseInt(code) >= 7 && !planBasisOptions.contains(status.getDictLabel()))
                            planBasisOptions.add(status.getDictLabel());
                    }
                    catch (NumberFormatException ignored) { /* 超出计划依据编码范围的旧数据不参与选项。 */ }
                }
                options.put("计划依据类型", planBasisOptions);
                businessOptions(options, menuId, "工序名称", "plan_process");
                businessOptions(options, menuId, "见证点", "witness_point");
                allowNew = Set.of("工序名称", "见证点");
                options.put("见证结果", java.util.Arrays.stream(SfInternalWitnessResult.values())
                    .map(SfInternalWitnessResult::getLabel).toList());
                options.put("是否已上MQCP平台", List.of("是", "否"));
            }
            case "role" -> {
                note = "角色标识由角色名称补齐；默认不更新已存在角色。仅导入基本信息，不自动分配菜单权限。";
                rules.put("描述", "可填，填写角色职责描述。");
                options.put("状态", List.of("启用", "停用"));
            }
            case "user" -> {
                note = "按登录账号匹配账号，默认不覆盖已有账号。部门必须为系统唯一启用部门；部门候选请在有权查看的部门管理中核对。";
                rules.put("角色", "无需填写，当前导入不分配角色；导入后在用户管理中授权。");
                rules.put("公司", "可填公司名称；不据此创建公司字典或分配角色。");
                options.put("性别", List.of("男", "女", "未知"));
                options.put("用户类型", List.of("内部", "外部"));
                options.put("激活状态", List.of("是", "否"));
            }
            default -> throw new IllegalArgumentException("未注册的导入模板：" + menu);
        }
        if (!allowNew.isEmpty())
            note += " 新字典项须逐项确认；确认后先新增字典，若业务明细校验失败，字典项仍保留。";
        ExcelImportTemplateSupport.decorate(workbook, note, rules, options, allowNew);
    }

    /** 复用各菜单引用的字典范围，菜单缺失时不回退到全局字典。 */
    Long dictionaryMenuId(String menu)
    {
        if ("witness".equals(menu)) return 144L;
        Map<String, Object> cache = requestDictionaryCache();
        String key = "menu:" + menu;
        if (cache.containsKey(key)) return (Long) cache.get(key);
        String permission = switch (menu) {
            case "agreement" -> "basicSettings:supervisionAgreement:list";
            case "component" -> "planManagement:componentPlan:list";
            case "dispatch" -> "planManagement:productionSchedule:list";
            case "supplier" -> "planManagement:supplierWitnessPlan:list";
            default -> null;
        };
        if (permission == null) return null;
        Long menuId = menuMapper.selectMenuList(new com.liangyu.common.core.domain.entity.SysMenu()).stream()
            .filter(item -> "C".equals(item.getMenuType()) && permission.equals(item.getPerms()))
            .map(com.liangyu.common.core.domain.entity.SysMenu::getMenuId).findFirst().orElse(null);
        cache.put(key, menuId);
        return menuId;
    }
    /**
     * 返回当前菜单授权范围内可供 Excel 导入匹配的启用字典项。
     *
     * @param menu 标准导入菜单标识
     * @param dictType 业务字典类型
     * @return 当前菜单可用字典项；菜单或字典未配置时返回空集合
     */
    @SuppressWarnings("unchecked")
    List<SfDictData> importDictionaryItems(String menu, String dictType)
    {
        Long menuId = dictionaryMenuId(menu);
        return (List<SfDictData>) requestDictionaryCache().computeIfAbsent("dict:" + menu + ":" + dictType, ignored -> {
            List<SfDictData> data = menuId == null ? List.of() : dictDataService.selectDictDataByType(menuId, dictType);
            return com.liangyu.system.utils.SfImportDictResolver.indexCandidates(data,
                com.liangyu.system.utils.SfImportDictResolver.importFieldName(dictType));
        });
    }

    /** 同一次请求新增字典后必须重读，不能把预检候选当作新增后的有效状态。 */
    void clearImportDictionaryCache(String menu)
    {
        requestDictionaryCache().keySet().removeIf(key -> key.startsWith("dict:" + menu + ":"));
    }

    /** 预检、解析和差异展示共享当次请求的字典；请求结束即销毁，最终确认及后续请求重新校验。 */
    @SuppressWarnings("unchecked")
    private Map<String, Object> requestDictionaryCache()
    {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        if (request == null) return new HashMap<>();
        String key = SfImportTemplateService.class.getName() + ".dictionaries";
        Map<String, Object> cache = (Map<String, Object>) request.getAttribute(key, RequestAttributes.SCOPE_REQUEST);
        if (cache == null)
        {
            cache = new HashMap<>();
            request.setAttribute(key, cache, RequestAttributes.SCOPE_REQUEST);
        }
        return cache;
    }

    private void businessOptions(Map<String, List<String>> options, Long menuId, String field, String dictType)
    {
        List<SfDictData> data = menuId == null ? List.of() : dictDataService.selectDictDataByType(menuId, dictType);
        options.put(field, data == null ? List.of() : data.stream().filter(item -> "0".equals(item.getStatus()))
            .map(SfDictData::getDictLabel).distinct().toList());
    }
}

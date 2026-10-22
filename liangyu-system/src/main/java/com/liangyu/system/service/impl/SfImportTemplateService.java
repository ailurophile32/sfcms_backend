package com.liangyu.system.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.liangyu.common.utils.poi.ExcelImportTemplateSupport;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.enums.SfInternalWitnessResult;
import com.liangyu.system.service.ISfDictDataService;

/** 十个标准 Excel 菜单的填写提示，并为模板和导入提供同一菜单范围的有效字典。 */
@Service
public class SfImportTemplateService
{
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
                note = "产品类型、是否核电、工区、部件名称、见证点、作业计划工序共同判重。";
                rules.put("产品类型", "必填，填写产品类型名称，例如 1000MW水氢冷。");
                rules.put("部件名称", "必填，填写部件名称，例如 转子装配。");
                rules.put("见证点", "必填，填写见证点名称。");
                rules.put("作业计划工序", "必填，填写作业计划工序名称。");
                rules.put("匹配修正", "必填，填写 -30 至 30 的整数；无需修正时填 0。");
                options.put("是否核电", List.of("是", "否"));
                businessOptions(options, menuId, "工区", "work_area");
                businessOptions(options, menuId, "见证点", "witness_point");
                businessOptions(options, menuId, "作业计划工序", "plan_process");
                allowNew = Set.of("工区", "见证点", "作业计划工序");
            }
            case "agreement" -> {
                note = "按厂内工号及容量 + 项目名称匹配；默认不覆盖已有记录，只有导入请求明确开启覆盖才更新。";
                rules.put("厂内工号及容量", "必填，最多100字符；与项目名称共同判重。示例：A123 1000MW。");
                rules.put("项目名称", "必填，最多200字符，与厂内工号及容量共同判重。");
                rules.put("需重点关注内容", "可填，最多1000字符。");
                businessOptions(options, menuId, "监造协议/ITP/MQCP签订情况", "agreement_status");
                businessOptions(options, menuId, "监理方", "supervisor_party");
                allowNew = Set.of("监造协议/ITP/MQCP签订情况", "监理方");
                options.put("见证计划分解情况", List.of("未分解", "部分分解", "已分解"));
                options.put("含A、B类见证点", List.of("是", "否"));
                options.put("是否核电", List.of("是", "否"));
                rules.put("是否核电", "可填，只能填写是或否；不填按否。厂内见证计划从监造协议选取时按此带出。");
            }
            case "component" -> {
                note = "弹窗选择归入计划年月（yyyy-MM），文件日期不会改变归属年月。默认不覆盖同月已有明细；清空后导入须具备删除权限，整批失败保留原计划。";
                rules.put("产品类型", "必填，填写产品类型，最长100个字符。");
                rules.put("部件", "必填，填写部件名称。");
                businessOptions(options, menuId, "工区", "work_area");
                businessOptions(options, menuId, "工序简述", "plan_process");
                allowNew = Set.of("工区", "工序简述");
                rules.put("工号", "必填，填写真实工号，例如 A123；按文本保留前导零。");
            }
            case "dispatch" -> {
                note = "弹窗调度日期、纪要标题是本批归属。制造作业计划填写固定七列。日期示例：2026-09-08。";
                rules.put("产品类型", "可填，填写产品类型名称。");
                rules.put("部件", "可填，填写部件名称。");
                businessOptions(options, menuId, "工序", "plan_process");
                businessOptions(options, menuId, "执行工区", "work_area");
                allowNew = Set.of("工序", "执行工区");
            }
            case "contact" -> {
                note = "仅创建厂内工作联系单草稿，不自动发起流程。项目工号来自有效厂内见证计划；同工号多项目时填写项目名称消歧。多个事业部用顿号分隔。";
                options.put("联系单范围", List.of("厂内"));
                options.put("问题分类", List.of("质量", "技术", "管理", "其他"));
                options.put("是否涉及厂内NCR", List.of("是", "否"));
            }
            case "rca" -> {
                note = "仅创建RCA草稿，不发起流程。报告编号空白时自动生成，已有或文件内重复编号不导入；编制人使用当前操作人。";
                rules.put("报告编号", "可填；空白自动生成，填写时须唯一。");
                rules.put("项目名称", "必填，最多200字符，填写真实项目名称。");
                rules.put("问题归类", "必填，从质量、技术、管理、其他中选择。");
                rules.put("问题等级", "必填，从一般、重要中选择。");
                rules.put("问题描述", "必填，最多500字符。");
                rules.put("NCR编号", "是否有NCR为是时必填。");
                rules.put("编制人", "无需填写，导入后使用当前操作人；此列不分配其他编制人。");
                rules.put("编制日期", "可填，日期格式 yyyy-MM-dd，例如 2026-09-08；空白使用当前日期。");
                rules.put("是否有NCR", "必填，是或否；是时填写NCR编号。");
                options.put("问题归类", List.of("质量", "技术", "管理", "其他"));
                options.put("问题等级", List.of("一般", "重要"));
                options.put("是否有NCR", List.of("是", "否"));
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
                rules.put("产品入库期", "可填，日期格式 yyyy-MM-dd，例如 2026-09-08。");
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
                businessOptions(options, menuId, "工序", "customer_witness_process");
                businessOptions(options, menuId, "见证点", "customer_witness_point");
                allowNew = Set.of("工序", "见证点");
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
                note = "按工号匹配账号，默认不覆盖已有账号。部门必须为系统唯一启用部门；部门候选请在有权查看的部门管理中核对。";
                rules.put("角色", "无需填写，当前导入不分配角色；导入后在用户管理中授权。");
                rules.put("公司", "可填公司名称；不据此创建公司字典或分配角色。");
                options.put("性别", List.of("男", "女", "未知"));
                options.put("用户类型", List.of("内部", "外部"));
                options.put("激活", List.of("是", "否"));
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
        String permission = switch (menu) {
            case "agreement" -> "basicSettings:supervisionAgreement:list";
            case "component" -> "planManagement:componentPlan:list";
            case "dispatch" -> "planManagement:productionSchedule:list";
            case "supplier" -> "planManagement:supplierWitnessPlan:list";
            default -> null;
        };
        if (permission == null) return null;
        return menuMapper.selectMenuList(new com.liangyu.common.core.domain.entity.SysMenu()).stream()
            .filter(item -> "C".equals(item.getMenuType()) && permission.equals(item.getPerms()))
            .map(com.liangyu.common.core.domain.entity.SysMenu::getMenuId).findFirst().orElse(null);
    }
    /**
     * 返回当前菜单授权范围内可供 Excel 导入匹配的启用字典项。
     *
     * @param menu 标准导入菜单标识
     * @param dictType 业务字典类型
     * @return 当前菜单可用字典项；菜单或字典未配置时返回空集合
     */
    List<SfDictData> importDictionaryItems(String menu, String dictType)
    {
        Long menuId = dictionaryMenuId(menu);
        List<SfDictData> data = menuId == null ? List.of() : dictDataService.selectDictDataByType(menuId, dictType);
        return data == null ? List.of() : data;
    }

    private void businessOptions(Map<String, List<String>> options, Long menuId, String field, String dictType)
    {
        List<SfDictData> data = menuId == null ? List.of() : dictDataService.selectDictDataByType(menuId, dictType);
        options.put(field, data == null ? List.of() : data.stream().filter(item -> "0".equals(item.getStatus()))
            .map(SfDictData::getDictLabel).distinct().toList());
    }
}

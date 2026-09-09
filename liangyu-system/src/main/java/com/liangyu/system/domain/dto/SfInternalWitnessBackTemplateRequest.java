package com.liangyu.system.domain.dto;

import lombok.Data;

/**
 * 厂内见证计划反存见证点模板请求。
 *
 * 功能职责：承载预检和确认反存共用的计划ID、产品类型、工区展开和冲突处理策略。
 * 输入：前端弹窗选择的计划ID集合、见证点模板产品类型、核电工区展开标记和 skip/overwrite 策略。
 * 输出：Service 用于预检分类和写入模板明细的稳定请求对象。
 * 约束：产品类型优先使用用户选择；核电来源未选择时由服务端从来源计划快照解析。
 */
@Data
public class SfInternalWitnessBackTemplateRequest
{
    /** 厂内见证计划ID集合。 */
    private Long[] planIds;

    /** 目标见证点模板产品类型；核电来源可留空，由来源计划解析。 */
    private String productType;

    /** 冲突处理策略：skip=跳过重复，overwrite=覆盖已存在。 */
    private String conflictMode;

    /** 核电来源工区为空时，是否按启用 work_area 字典展开生成模板。 */
    private Boolean expandWorkAreasFromDict;
}

package com.liangyu.system.domain;

import java.util.Date;
import java.util.List;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.annotation.Excel.ColumnType;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 生产调度计划台账对象 sf_dispatch_plan。
 *
 * 功能职责：承载调度周期、纪要标题、来源文件、导入统计和软删除状态等台账字段。
 * 输入：页面查询条件、导入建账信息、复制草稿和编辑表单。
 * 输出：生产调度计划列表、详情、导出数据和复制草稿。
 * 约束：同一调度周期和纪要标题仅允许一条未删除记录，唯一性由 Service 层按 del_flag='0' 校验。
 *
 * @author codex
 */
@Data
public class SfDispatchPlan extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 生产调度计划ID */
    @Excel(name = "生产调度计划ID", cellType = ColumnType.NUMERIC)
    private Long planId;

    /** 调度周期 */
    @Excel(name = "调度周期")
    @NotBlank(message = "调度周期不能为空")
    @Size(max = 20, message = "调度周期长度不能超过20个字符")
    private String planCycle;

    /** 纪要标题 */
    @Excel(name = "纪要标题")
    @NotBlank(message = "纪要标题不能为空")
    @Size(max = 255, message = "纪要标题长度不能超过255个字符")
    private String meetingTitle;

    /** 会议日期，导入时默认取导入日期。 */
    @Excel(name = "会议日期", dateFormat = "yyyy-MM-dd")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date meetingDate;

    /** 来源文件名称 */
    @Excel(name = "来源文件名称")
    @Size(max = 255, message = "来源文件名称长度不能超过255个字符")
    private String sourceFileName;

    /** 制造作业计划数量 */
    @Excel(name = "制造作业计划数量", cellType = ColumnType.NUMERIC)
    private Integer manufacturingPlanCount;

    /** 行动项数量 */
    @Excel(name = "行动项数量", cellType = ColumnType.NUMERIC)
    private Integer actionItemCount;

    /** 外部服务数量 */
    @Excel(name = "外部服务数量", cellType = ColumnType.NUMERIC)
    private Integer externalServiceCount;

    /** 设备修理数量 */
    @Excel(name = "设备修理数量", cellType = ColumnType.NUMERIC)
    private Integer equipmentRepairCount;

    /** 人员能力数量 */
    @Excel(name = "人员能力数量", cellType = ColumnType.NUMERIC)
    private Integer staffCapabilityCount;

    /** 删除标记：0未删除，删除后写入本行计划ID */
    private String delFlag;

    /** 复制或新增时携带的制造作业计划明细 */
    @Valid
    private List<SfDispatchPlanDetail> details;

    /** 编辑保存时需要软删除的明细ID集合。 */
    private List<Long> deletedDetailIds;

    /** 列表通用搜索 */
    private String filter;
}

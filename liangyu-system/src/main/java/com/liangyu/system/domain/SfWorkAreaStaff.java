package com.liangyu.system.domain;

import java.util.List;
import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 工区人员配置对象 sf_work_area_staff。
 *
 * 功能职责：承载工区、关联人员、排序、状态和备注等配置字段。
 * 输入：工区设置列表筛选条件、抽屉表单数据和批量状态参数。
 * 输出：列表行、详情表单和保存时的主表数据。
 * 约束：同一工区只能维护一套人员配置，关联人员至少一名。
 *
 * @author codex
 */
@Data
public class SfWorkAreaStaff extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 工区人员配置ID */
    private Long configId;

    /** 工区，取业务数据字典work_area */
    @NotBlank(message = "工区不能为空")
    private String workArea;

    /** 工区显示名称，取业务数据字典work_area的dict_label */
    private String workAreaLabel;

    /** 排序号，数字越小越靠前 */
    private Integer sortOrder;

    /** 状态（0启用 1停用） */
    @NotBlank(message = "状态不能为空")
    private String status;

    /** 删除标记：0未删除，删除后写入本行工区人员配置ID */
    private String delFlag;

    /** 质控人员系统用户ID列表，可为空，与关联人员独立维护。 */
    private List<Long> qualityUserIds;

    /** 质控人员明细，姓名和部门由系统用户查询。 */
    private List<SfWorkAreaStaffUser> qualityUsers;

    /** 质控人员姓名汇总。 */
    private String qualityNames;

    /** 关联人员ID列表 */
    private List<Long> staffUserIds;

    /** 关联人员明细列表 */
    private List<SfWorkAreaStaffUser> staffUsers;

    /** 关联人员姓名汇总 */
    private String staffNames;

    /** 关联人员数量 */
    private Integer staffCount;

    /** 列表通用搜索关键字 */
    private String filter;

    /** 关联人员姓名或工号关键字 */
    private String staffKeyword;

    /** 质控人员姓名或工号关键字。 */
    private String qualityKeyword;

    /** 批量操作配置ID数组 */
    private Long[] configIds;
}

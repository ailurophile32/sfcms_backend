package com.liangyu.system.domain.vo;

import lombok.Data;

/**
 * 当前用户全部列表配置应用系统默认结果。
 *
 * 功能职责：汇总本次原子发布处理的菜单数量和实际改变的字段数量。
 * 输入：当前用户全部可发布个人列配置的事务执行结果。
 * 输出：供客户管理员页面展示批量发布反馈。
 * 约束：不返回个人配置明细、其他用户数据或系统默认具体值。
 */
@Data
public class SysTableColumnApplyAllDefaultResultVo
{
    /** 本次处理的有个人配置菜单数量。 */
    private Integer affectedMenuCount;

    /** 本次实际改变系统默认列表属性的字段数量。 */
    private Integer affectedColumnCount;

    /** 实际改变的表格级滚动配置数量，不计入业务字段数。 */
    private Integer affectedScrollModeCount;
}

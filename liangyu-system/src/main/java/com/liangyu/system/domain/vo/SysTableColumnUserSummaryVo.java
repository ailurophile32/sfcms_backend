package com.liangyu.system.domain.vo;

import java.util.Date;
import lombok.Data;

/**
 * 当前用户列表视图配置摘要。
 *
 * 功能职责：汇总当前登录用户在单个已注册表格中的明确个人列覆盖。
 * 输入：当前用户个人覆盖、系统默认更新时间和代码注册菜单名称。
 * 输出：供客户管理员列表视图配置页面展示的安全摘要。
 * 约束：不暴露用户 ID、数据库主键或具体列配置内容。
 */
@Data
public class SysTableColumnUserSummaryVo
{
    /** 代码注册菜单名称。 */
    private String menuName;

    /** 稳定表格标识。 */
    private String tableName;

    /** 存在明确个人覆盖的字段数量。 */
    private Integer preferenceCount;

    /** 当前用户最近一次调整时间。 */
    private Date preferenceUpdateTime;

    /** 当前系统默认最近更新时间。 */
    private Date defaultUpdateTime;

    /** 发布状态：PENDING 待应用，APPLIED 已应用。 */
    private String status;
}

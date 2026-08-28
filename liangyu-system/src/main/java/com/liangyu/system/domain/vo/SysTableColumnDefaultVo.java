package com.liangyu.system.domain.vo;

import lombok.Data;

/**
 * 表格系统默认稀疏覆盖响应。
 *
 * 功能职责：向实施人员返回指定已注册列的系统默认覆盖。
 * 输入：系统默认覆盖持久化记录。
 * 输出：不包含数据库主键和审计字段的安全列配置。
 * 约束：空属性继续继承代码默认，不能作为用户个人偏好写入模型。
 */
@Data
public class SysTableColumnDefaultVo
{
    private String columnKey;
    private String displayName;
    private Integer columnWidth;
    private String columnVisible;
    private String columnPosition;
    private Integer columnOrder;
    private String userCustomizable;
}

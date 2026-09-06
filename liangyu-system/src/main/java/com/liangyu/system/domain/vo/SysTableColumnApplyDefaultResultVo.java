package com.liangyu.system.domain.vo;

import java.util.Date;
import lombok.Data;

/**
 * 当前用户列表配置应用系统默认结果。
 *
 * 功能职责：返回本次发布实际改变的字段数量及数据库系统默认更新时间。
 * 输入：事务性替换系统默认后的持久化结果。
 * 输出：供页面成功反馈和摘要刷新使用。
 * 约束：不返回发布人的个人偏好或其他用户数据。
 */
@Data
public class SysTableColumnApplyDefaultResultVo
{
    /** 实际改变系统默认列表属性的字段数量。 */
    private Integer affectedColumnCount;

    /** 实际改变的表格级滚动配置数量，不计入业务字段数。 */
    private Integer affectedScrollModeCount;

    /** 本次发布后的系统默认更新时间。 */
    private Date defaultUpdateTime;
}

package com.liangyu.system.domain.vo;

import java.util.Date;
import java.util.List;
import lombok.Data;

/**
 * 表格系统默认配置摘要。
 *
 * 功能职责：按 tableName 汇总管理员系统默认稀疏覆盖及最后更新信息。
 * 输入：系统默认覆盖表中的原始记录。
 * 输出：供管理员配置列表与抽屉加载使用的安全响应。
 * 约束：不暴露数据库主键，也不承载前端代码注册清单中的列元数据。
 */
@Data
public class SysTableColumnDefaultSummaryVo
{
    private String tableName;
    /** 表格级默认滚动，未配置为 null，不计入业务列集合。 */
    private Integer scrollMode;
    private List<SysTableColumnDefaultVo> columns;
    private String updateBy;
    private Date updateTime;
}

package com.liangyu.system.domain;

import java.io.Serializable;
import java.util.Date;
import java.util.List;
import lombok.Data;

/**
 * 生产调度计划导入日志对象 sf_dispatch_import_log。
 *
 * 功能职责：记录一次 Excel 导入的文件、计划口径、成功/跳过/错误数量和导入状态。
 * 输入：导入请求参数、解析结果、文件级失败原因和当前操作人。
 * 输出：导入结果弹窗、审计追溯和行级错误关联。
 * 约束：文件级失败时 planId 为空，但仍需保留文件名、调度周期、纪要标题和错误原因。
 *
 * @author codex
 */
@Data
public class SfDispatchImportLog implements Serializable
{
    private static final long serialVersionUID = 1L;

    /** 导入日志ID */
    private Long logId;

    /** 生产调度计划ID */
    private Long planId;

    /** 调度周期 */
    private String planCycle;

    /** 纪要标题 */
    private String meetingTitle;

    /** 导入文件名称 */
    private String fileName;

    /** 总行数 */
    private Integer totalRows;

    /** 成功行数 */
    private Integer successRows;

    /** 跳过行数 */
    private Integer skippedRows;

    /** 错误数量 */
    private Integer errorCount;

    /** 导入状态（0成功 1部分成功 2失败） */
    private String importStatus;

    /** 操作人 */
    private String operName;

    /** 导入时间 */
    private Date importTime;

    /** 删除标记：0未删除，删除后写入本行日志ID */
    private String delFlag;

    /** 备注 */
    private String remark;

    /** 行级错误 */
    private List<SfDispatchImportLogError> errors;
}

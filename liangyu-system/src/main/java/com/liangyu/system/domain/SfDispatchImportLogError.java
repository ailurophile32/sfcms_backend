package com.liangyu.system.domain;

import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 生产调度计划导入行级错误对象 sf_dispatch_import_log_error。
 *
 * 功能职责：记录 Excel 导入过程中每条失败业务行的行号、工号和可修正原因。
 * 输入：Excel 行号、解析出的工号和校验失败原因。
 * 输出：导入结果弹窗和导入日志追溯数据。
 * 约束：行级错误随导入日志保留，不单独做软删除。
 *
 * @author codex
 */
@Data
public class SfDispatchImportLogError implements Serializable
{
    private static final long serialVersionUID = 1L;

    /** 导入错误ID */
    private Long errorId;

    /** 导入日志ID */
    private Long logId;

    /** Excel行号 */
    private Integer rowNumber;

    /** 工号 */
    private String jobNo;

    /** 错误原因 */
    private String reason;

    /** 创建时间 */
    private Date createTime;
}

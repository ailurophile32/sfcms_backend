package com.liangyu.system.domain.vo;

import lombok.Data;

/**
 * 已注册表格深度配置摘要。
 *
 * 功能职责：向一期实施人员展示代码显式注册表格及其真实配置能力和覆盖状态。
 * 输入：静态注册定义、列表系统默认摘要和表单系统默认表格标识。
 * 输出：不包含数据库字段名、实体信息或自动扫描结果的安全摘要。
 * 约束：只返回代码显式登记的正式表格。
 */
@Data
public class SysTableRegistrationSummaryVo
{
    private String tableName;
    private String menuName;
    private int listColumnCount;
    private boolean listMetadataComplete;
    private boolean supportsAddForm;
    private boolean supportsEditForm;
    private boolean listConfigured;
    private boolean formConfigured;
}

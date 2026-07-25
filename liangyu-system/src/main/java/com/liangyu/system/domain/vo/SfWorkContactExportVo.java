package com.liangyu.system.domain.vo;

import java.util.Date;
import com.liangyu.common.annotation.Excel;
import lombok.Data;

/**
 * 工作联系单台账导出行。
 *
 * 功能职责：承载台账归档所需的稳定展示字段。
 * 输入：由工作联系单服务转换的未删除台账记录。
 * 输出：Excel 导出列。
 * 约束：流程状态和当前节点均由草稿及流程实例推导，不写回业务表。
 */
@Data
public class SfWorkContactExportVo
{
    @Excel(name = "联系单编号")
    private String contactNo;

    @Excel(name = "主题")
    private String subject;

    @Excel(name = "联系单范围")
    private String contactScope;

    @Excel(name = "项目工号")
    private String jobNo;

    @Excel(name = "项目名称")
    private String projectName;

    @Excel(name = "问题分类")
    private String problemCategory;

    @Excel(name = "当前节点")
    private String currentNode;

    @Excel(name = "流程状态")
    private String workflowStatus;

    @Excel(name = "发起人")
    private String createBy;

    @Excel(name = "发起时间", dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date createTime;
}

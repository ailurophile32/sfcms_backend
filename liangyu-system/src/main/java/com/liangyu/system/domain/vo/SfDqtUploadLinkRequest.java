package com.liangyu.system.domain.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 电气通上传记录关联既有工作联系单请求。
 *
 * 功能职责：承载专员人工选定的联系单范围、项目工号与候选联系单主键。
 * 输入：页面选择的范围、工号和联系单ID。
 * 输出：供服务层验证候选范围后建立来源关系。
 * 约束：不携带或复制工作联系单业务字段，范围和工号必须与被关联单一致。
 */
@Data
public class SfDqtUploadLinkRequest
{
    /** 联系单范围：1厂内，0供方。 */
    @NotNull(message = "联系单范围不能为空")
    private Integer contactScope;

    /** 人工筛选所用的项目工号。 */
    @NotBlank(message = "项目工号不能为空")
    @Size(max = 100, message = "项目工号长度不能超过100个字符")
    private String jobNo;

    /** 专员从候选列表中选择的工作联系单ID。 */
    @NotNull(message = "请选择要关联的工作联系单")
    private Long contactId;
}

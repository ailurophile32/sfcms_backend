package com.liangyu.system.domain.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 电气通上传记录忽略请求。
 *
 * 功能职责：承载专员忽略待处理上传记录时必须填写的原因。
 * 输入：忽略原因。
 * 输出：供服务层持久化处理结论。
 * 约束：原因不能为空，且不覆盖原始上传备注。
 */
@Data
public class SfDqtUploadIgnoreRequest
{
    /** 忽略原因。 */
    @NotBlank(message = "请填写忽略原因")
    @Size(max = 500, message = "忽略原因长度不能超过500个字符")
    private String ignoreReason;
}

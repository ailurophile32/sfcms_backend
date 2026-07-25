package com.liangyu.system.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 工作联系单流程终止请求。
 *
 * 功能职责：承载管理员终止运行中联系单时的并发版本和终止原因。
 * 输入：详情页读取的联系单版本及终止原因。
 * 输出：供服务层调用通用流程终止能力。
 * 约束：不接收流程节点、动作或办理人，终止权限由服务端流程管理员校验。
 */
@Data
public class SfWorkContactTerminateRequest
{
    /** 读取详情时的联系单版本。 */
    @NotNull(message = "工作联系单版本不能为空")
    private Integer expectedRevision;

    /** 管理员填写的终止原因。 */
    @NotBlank(message = "终止原因不能为空")
    @Size(max = 1000, message = "终止原因不能超过1000字")
    private String reason;
}

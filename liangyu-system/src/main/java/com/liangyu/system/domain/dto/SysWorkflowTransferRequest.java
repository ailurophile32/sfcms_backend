package com.liangyu.system.domain.dto;

import lombok.Data;

/** 通用流程当前待办转办请求，目标身份只接受稳定用户 ID。 */
@Data
public class SysWorkflowTransferRequest
{
    private Integer expectedNodeIndex;
    private Long targetUserId;
    private String opinion;
}

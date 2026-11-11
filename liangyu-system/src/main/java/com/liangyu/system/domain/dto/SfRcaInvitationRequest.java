package com.liangyu.system.domain.dto;

import lombok.Data;

/** 撤回协填邀请时回传当前批次，防止旧页面撤回新一轮邀请。 */
@Data
public class SfRcaInvitationRequest
{
    private Long invitationVersion;

    /** 分析业务批次 ID；历史批次兼容缺省为 0。 */
    private Long invitationBatchId;
}

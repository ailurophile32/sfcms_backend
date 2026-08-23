package com.liangyu.system.domain.dto;

import java.util.List;
import lombok.Data;

/** Request body for workflow communication. */
@Data
public class SysWorkflowCommunicateRequest
{
    private Integer expectedNodeIndex;
    private Long replyToMessageId;
    private List<Long> recipientUserIds;
    private String content;
    private String attachmentJson;
}

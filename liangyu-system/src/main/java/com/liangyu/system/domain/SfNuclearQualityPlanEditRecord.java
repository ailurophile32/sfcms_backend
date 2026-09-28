package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 质量计划正文与附件的不可变修改快照，身份和节点均由服务端生成。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfNuclearQualityPlanEditRecord extends BaseEntity
{
    private Long recordId;
    private Long planId;
    private Long workflowInstanceId;
    private String nodeCode;
    private String nodeName;
    private Long operatorUserId;
    private String operatorUserName;
    private String beforeSnapshotJson;
    private String afterSnapshotJson;
}

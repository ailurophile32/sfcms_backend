package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class SfNuclearQualityPlan extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long planId;

    private String templateType;

    private String projectName;

    private String planTitle;

    private String planNo;

    private String subject;

    private String revision;

    private String status;

    private Integer stage;

    private Long workflowInstanceId;

    private String currentNodeName;

    private String currentAssigneeName;

    private String formJson;

    private String attachmentJson;

    private String delFlag;

    private String filter;
}

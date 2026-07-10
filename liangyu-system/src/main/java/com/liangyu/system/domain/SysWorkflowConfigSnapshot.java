package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class SysWorkflowConfigSnapshot extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long snapshotId;

    private Long configId;

    private String flowCode;

    private String flowName;

    private Long formType;

    private String formKey;

    private String formTypeName;

    private String version;

    private Integer flowMode;

    private String configFingerprint;

    private String configSnapshot;

    private String delFlag;
}

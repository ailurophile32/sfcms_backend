package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 流程发布快照；已启动实例只读取冻结内容，不受后续配置修改影响。 */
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

    private Integer formKey;

    private String formTypeName;

    private String version;

    /** 发布时的流程管理员快照，仅用于版本追溯。 */
    private Long managerUserId;

    private String managerUserName;

    private String configFingerprint;

    /** 已解析并冻结办理人用户ID的运行配置。 */
    private String configSnapshot;

    private String delFlag;
}

package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 可编辑的流程配置主记录，发布后由快照隔离运行中的流程实例。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysWorkflowConfig extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long configId;

    @NotBlank(message = "流程编码不能为空")
    @Size(max = 32, message = "流程编码长度不能超过32个字符")
    private String flowCode;

    @NotBlank(message = "流程名称不能为空")
    @Size(max = 100, message = "流程名称长度不能超过100个字符")
    private String flowName;

    /** 关联菜单ID，仅用于菜单展示和兼容既有数据。 */
    private Long formType;

    /** 稳定业务表单编码，运行时以此匹配流程。 */
    private Integer formKey;

    private String formTypeName;

    @NotBlank(message = "版本号不能为空")
    @Size(max = 32, message = "版本号长度不能超过32个字符")
    private String version;

    /** 流程管理员用户ID，仅作为配置负责人元数据，不参与运行时办理人解析。 */
    private Long managerUserId;

    private String managerUserName;

    private String status;

    /** 节点、办理人、动作和抄送规则的可编辑配置。 */
    private String configJson;

    /** 发布版本内容指纹，用于判断配置是否真实发生变化。 */
    private String configFingerprint;

    private String delFlag;

    private String filter;
}

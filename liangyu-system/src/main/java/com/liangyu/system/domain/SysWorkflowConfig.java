package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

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

    private Long formType;

    @Size(max = 64, message = "业务表单编码长度不能超过64个字符")
    private String formKey;

    private String formTypeName;

    @NotBlank(message = "版本号不能为空")
    @Size(max = 32, message = "版本号长度不能超过32个字符")
    private String version;

    private Integer flowMode;

    private String status;

    private String configJson;

    private String configFingerprint;

    private String delFlag;

    private String filter;
}

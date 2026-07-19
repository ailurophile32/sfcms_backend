package com.liangyu.system.domain;

import lombok.Data;
import lombok.EqualsAndHashCode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.liangyu.common.core.domain.BaseEntity;

@Data
@EqualsAndHashCode(callSuper = true)
public class SysFormCode extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long ruleId;

    @NotBlank(message = "规则编码不能为空")
    @Size(max = 32, message = "规则编码长度不能超过32个字符")
    private String ruleCode;

    @NotBlank(message = "规则名称不能为空")
    @Size(max = 100, message = "规则名称长度不能超过100个字符")
    private String ruleName;

    @NotNull(message = "表单类型不能为空")
    private Integer formType;

    private String formTypeName;

    @NotBlank(message = "编码模板不能为空")
    @Size(max = 255, message = "编码模板长度不能超过255个字符")
    private String template;

    private String prefix;

    private Integer seqLength;

    private String resetCycle;

    private Long startSeq;

    private Long currentSeq;

    private String currentPeriod;

    private String legacyEnabled;

    private String legacyTemplate;

    private String status;

    private String delFlag;

    private String filter;

    private String nextCodePreview;
}

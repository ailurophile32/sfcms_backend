package com.liangyu.system.domain.vo;

import lombok.Data;

/** 升版输入；编号、来源关系、操作人与时间由服务端生成。 */
@Data
public class SfNuclearQualityPlanUpgradeRequest
{
    private String revision;
    private String changeContent;
    private String changeReason;
}

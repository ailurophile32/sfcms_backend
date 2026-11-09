package com.liangyu.system.domain.vo;

import lombok.Data;
import com.liangyu.system.domain.SfNuclearQualityPlan;

/** 升版输入；编号、来源关系、操作人与时间由服务端生成。 */
@Data
public class SfNuclearQualityPlanUpgradeRequest
{
    private String revision;
    private String changeReason;

    /** 编辑后的未落库内容；省略时兼容原有基于来源快照直接升版的请求。 */
    private SfNuclearQualityPlan draft;
}

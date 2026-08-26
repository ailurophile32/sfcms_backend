package com.liangyu.system.domain.vo;

import com.alibaba.fastjson2.JSONObject;
import lombok.Data;

/** RCA 来源厂内见证计划远程下拉项。 */
@Data
public class SfRcaSourcePlanOptionVo
{
    private Long value;
    private String label;
    private String projectName;
    private String jobNo;
    private JSONObject meta;
}

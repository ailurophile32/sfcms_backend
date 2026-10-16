package com.liangyu.system.domain.vo;

import com.alibaba.fastjson2.JSONObject;
import lombok.Data;

/** RCA 来源计划及工作联系单远程下拉项，快照字段仅用于展示。 */
@Data
public class SfRcaSourcePlanOptionVo
{
    private Long value;
    private String label;
    private String projectName;
    private String jobNo;
    private String workContactNo;
    private JSONObject meta;
}

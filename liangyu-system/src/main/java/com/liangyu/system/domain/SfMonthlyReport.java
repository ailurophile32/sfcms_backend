package com.liangyu.system.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import java.util.List;
import java.util.Map;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 监造管理月报（sf_monthly_report）：一个月份一份，可随时修改。
 * 人工数字字段为空表示“未填写”，不按 0 统计；系统指标冻结在快照中，只有“刷新系统数据”才重算。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfMonthlyReport extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long reportId;
    private Integer reportYear;
    private Integer reportMonth;
    private Integer receivedMonth;
    private Integer receivedYtd;
    private Integer bidMonth;
    private Integer bidYtd;
    private Integer newProjects;
    private Integer signedYtd;
    /** 待签项目数：补充信息，不计入本月新签项目数。 */
    private Integer pendingProjects;
    private String summaryText;
    private String issueText;
    private String nextPlanText;
    private String notes;
    /** 来源附件元数据 JSON 数组（通用附件上传返回的 fileName/originalFilename/size 等）。 */
    private String attachmentJson;
    /** 系统统计快照 JSON，只在服务端读写；接口通过 snapshot 返回解析后的对象。 */
    @JsonIgnore
    private String snapshotJson;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date snapshotTime;
    /** 乐观并发版本号，保存与刷新时校验，防止两人同时编辑互相覆盖。 */
    private Integer revision;
    private String delFlag;

    /** 分单位驻厂人员行。 */
    private List<SfMonthlyReportStaff> staff;
    /** 解析后的系统统计快照，仅用于响应。 */
    private Object snapshot;
    /** 合同与协议指标定义（名称、单位、来源），仅用于响应，页面与导出共用同一来源。 */
    private List<Map<String, Object>> contractFields;
}

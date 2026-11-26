package com.liangyu.system.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 资料包见证点归档目录。
 *
 * 功能职责：保存从厂内见证计划抽取出的单个见证点目录及上传完成状态。
 * 输入：来源厂内见证计划行、资料包ID和附件重新计算结果。
 * 输出：详情目录、缺失项定位和清单导出。
 * 约束：目录必须隶属于一个有效资料包，删除随资料包逻辑删除。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfDocumentArchivePoint extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long pointId;
    private Long packageId;
    private Long internalPlanId;
    private String witnessPointCode;
    @Excel(name = "见证点")
    private String witnessPointName;
    @Excel(name = "控制点")
    private String witnessPointType;
    @Excel(name = "客户来源")
    private String sourcePointName;
    @Excel(name = "工序名称", importAliases = {"工序"})
    private String planProcess;
    @Excel(name = "计划日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date plannedWitnessDate;
    @Excel(name = "应上传资料数")
    private Integer expectedFileCount;
    @Excel(name = "已上传资料数")
    private Integer uploadedFileCount;
    @Excel(name = "缺失项")
    private String missingItemsNote;
    private Integer sortOrder;
    private Integer status;
    @Excel(name = "目录状态")
    private String statusLabel;
    private String delFlag;
    private List<SfDocumentArchiveAttachment> attachmentList;
}

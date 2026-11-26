package com.liangyu.system.domain;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.liangyu.common.annotation.Excel;
import com.liangyu.common.config.serializer.FlexibleDateDeserializer;
import com.liangyu.common.core.domain.BaseEntity;
import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * 资料归档包当前态。
 *
 * 功能职责：保存一个厂内见证计划工号对应的唯一当前资料包及交付追踪字段。
 * 输入：厂内见证计划骨架、列表查询条件、编辑字段和批量导出范围。
 * 输出：资料归档列表、详情、完成度、下载包和归档清单。
 * 约束：同一未删除工号和来源计划只能存在一个当前资料包，逻辑删除时 del_flag 写本行主键。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfDocumentArchivePackage extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long packageId;
    private Long internalPlanId;
    @Excel(name = "项目工号", importAliases = {"工号"})
    private String jobNo;
    @Excel(name = "项目名称")
    private String projectName;
    private Integer projectType;
    @Excel(name = "项目类型")
    private String projectTypeLabel;
    @Excel(name = "设备类型")
    private String equipmentType;
    @Excel(name = "部件名称")
    private String componentName;
    @Excel(name = "计划开始日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date planStartDate;
    @Excel(name = "计划结束日期", dateFormat = "yyyy-MM-dd")
    @JsonFormat(pattern = "yyyy-MM-dd", timezone = "GMT+8")
    @JsonDeserialize(using = FlexibleDateDeserializer.class)
    private Date planEndDate;
    @Excel(name = "见证点数")
    private Integer witnessPointCount;
    private Integer hPointCount;
    private Integer wPointCount;
    private Integer rPointCount;
    @Excel(name = "应上传资料数")
    private Integer expectedFileCount;
    @Excel(name = "已上传资料数")
    private Integer uploadedFileCount;
    @Excel(name = "完成度")
    private BigDecimal completionRate;
    @Excel(name = "缺失项数")
    private Integer missingItemCount;
    private Integer status;
    @Excel(name = "归档状态")
    private String statusLabel;
    @Excel(name = "最近上传时间", dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date lastUploadTime;
    @Excel(name = "最近打包时间", dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date lastPackageTime;
    @Excel(name = "最近导出时间", dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date lastExportTime;
    @Excel(name = "交付时间", dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date deliveredTime;
    private Long deliveredById;
    @Excel(name = "交付人")
    private String deliveredByName;
    private String delFlag;

    /** 列表普通搜索关键字，仅用于查询。 */
    private String filter;
    /** year/recent30/recent90，仅用于查询。 */
    private String timeRange;
    /** week，仅用于快捷筛选本周新增。 */
    private String quickFilter;
    /** 查询起始创建时间，由服务层按 timeRange/quickFilter 计算。 */
    private Date createTimeStart;
    /** 查询结束创建时间，半开区间上界，仅用于本周等快捷筛选。 */
    private Date createTimeEnd;
    /** 批量导出或下载的资料包ID集合。 */
    private Long[] packageIds;
    /** 前端展示用的计划日期范围。 */
    private String planDateRange;
    /** 前端展示用的 H/W/R 见证点摘要。 */
    private String witnessPointSummary;
    /** 前端展示用的已上传/应上传资料数。 */
    private String fileCountText;
    /** 详情页见证点目录。 */
    private List<SfDocumentArchivePoint> pointList;
    /** 详情页其他资料附件。 */
    private List<SfDocumentArchiveAttachment> otherAttachments;
}

package com.liangyu.system.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.liangyu.common.annotation.BusinessText;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.common.enums.BusinessTextMode;
import java.time.LocalDate;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 知识文档当前态。
 *
 * 功能职责：承载知识库列表、详情和当前可编辑状态；不可变历史由修订表单独保存。
 * 输入：页面查询条件或服务层规范化后的文档字段。
 * 输出：列表、详情及修订快照的稳定业务数据。
 * 约束：RCA 案例永久绑定一条已关闭 RCA，并保留来源编号和主字段快照。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfKnowledgeDocument extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long documentId;
    private String documentNo;
    private String title;
    private String documentTypeValue;
    private String documentTypeLabel;
    private String businessVersion;
    private Long deptId;
    private String deptName;
    private LocalDate publishDate;
    private String summary;
    @BusinessText(BusinessTextMode.RAW)
    private String content;
    private String productType;
    private String planProcess;
    private String jobNo;
    private String witnessPoint;
    /** 见证通知产品分类，仅用于关联知识库查询，不覆盖知识文档自身的具体产品类型。 */
    private Integer witnessProductClass;
    private String witnessProductClassLabel;
    private String planProcessLabel;
    private String witnessPointLabel;
    private String workArea;
    private String componentName;
    private Long rcaReportId;
    private String rcaNo;
    private String ncrNo;
    private String rcaStatus;
    private Integer currentRevisionNo;
    private Long viewCount;
    private Long authorId;
    private String authorName;
    private Long lastModifiedById;
    private String lastModifiedByName;
    private String delFlag;
    private Long deletedById;
    private String deletedByName;
    private String deleteReason;
    private List<String> tags;
    private List<SfKnowledgeAttachment> attachments;

    /** 列表查询聚合标签 JSON，仅用于避免分页结果逐行查询标签。 */
    @JsonIgnore
    private String tagsJson;

    /** 列表普通搜索关键字，仅参与查询。 */
    private String filter;
    /** full/title/attachment，仅参与查询。 */
    private String searchScope;
    /** updated/latest/hot，仅参与卡片查询默认排序。 */
    private String sortMode;
    /** 列表表头排序字段，仅允许服务层白名单值。 */
    private String sortField;
    /** ascend/descend，仅在 sortField 有效时参与查询。 */
    private String sortOrder;
    /** 7d/30d/1y，仅参与查询。 */
    private String timeRange;
    /** 单标签筛选，仅参与查询。 */
    private String tag;
}

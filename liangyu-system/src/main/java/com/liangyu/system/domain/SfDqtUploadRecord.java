package com.liangyu.system.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.liangyu.common.core.domain.BaseEntity;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 电气通上传记录对象 sf_dqt_upload_record。
 *
 * 功能职责：承载 CMS 手工登记的电气通来源文本、唯一主文档和处理状态。
 * 输入：外部监理名、来源项目名称、问题说明、备注和主文档元数据。
 * 输出：待处理记录列表与详情。
 * 约束：来源项目名称只留痕，不绑定正式项目；处理状态独立于工作联系单流程状态。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfDqtUploadRecord extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    /** 上传记录ID。 */
    private Long uploadId;

    /** 外部监理名。 */
    @NotBlank(message = "外部监理名不能为空")
    @Size(max = 100, message = "外部监理名长度不能超过100个字符")
    private String externalSupervisorName;

    /** 电气通来源资料中的原始项目文本。 */
    @NotBlank(message = "来源项目名称不能为空")
    @Size(max = 200, message = "来源项目名称长度不能超过200个字符")
    private String sourceProjectName;

    /** 本次保存同步后是否存在有效提醒，用于保存反馈。 */
    @JsonIgnore
    private boolean notificationAvailable;

    /** 来源问题说明。 */
    @NotBlank(message = "问题说明不能为空")
    @Size(max = 4000, message = "问题说明长度不能超过4000个字符")
    private String problemDescription;

    /** 唯一联系单主文档元数据 JSON。 */
    private String mainDocumentJson;

    /** 处理状态：0待处理，1已创建内部单，2已关联已有单，3已忽略。 */
    private Integer processStatus;

    /** 只读展示及筛选状态：0待处理，1处理中，4已关闭，3确认无需转开；不参与落库。 */
    private Integer displayStatus;

    /** 上传人用户ID。 */
    private Long uploaderUserId;

    /** 上传人名称快照。 */
    private String uploaderName;

    /** 乐观并发版本号。 */
    private Integer revision;

    /** 软删除标记；当前模块不提供删除入口。 */
    private String delFlag;

    /** 普通搜索关键字。 */
    private String filter;

    /** 当前用户是否可编辑待处理记录。 */
    private Boolean canEdit;

    /** 已创建草稿后的关联联系单编号；来源关系表为唯一事实来源。 */
    private String linkedContactNo;

    /** 专员忽略待处理上传记录时填写的原因；与来源备注分别保存。 */
    private String ignoreReason;
}

package com.liangyu.system.domain;

import com.liangyu.common.annotation.Excel;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.liangyu.common.core.domain.BaseEntity;
import java.util.Date;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 资料归档附件元数据。
 *
 * 功能职责：记录通用文件服务上传成功后的原名、服务端文件名、预览副本和上传人快照。
 * 输入：资料包、见证点目录和文件服务返回信息。
 * 输出：详情上传表格、下载/预览动作和归档清单追溯字段。
 * 约束：只保存成功上传后的元数据，不在本表执行物理文件写入。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfDocumentArchiveAttachment extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long attachmentId;
    private Long packageId;
    private Long pointId;
    private Integer attachmentCategory;
    @Excel(name = "附件原名")
    private String originalName;
    private String storageName;
    /** 后端维护的来源计划附件资源路径；历史及手工归档附件为空，不对外传输。 */
    @JsonIgnore
    private String sourceStorageName;
    private String previewFileName;
    @Excel(name = "扩展名")
    private String extension;
    private String mimeType;
    @Excel(name = "文件大小")
    private Long fileSize;
    private Long uploadUserId;
    @Excel(name = "上传人")
    private String uploadUserName;
    @Excel(name = "上传时间", dateFormat = "yyyy-MM-dd HH:mm:ss")
    private Date uploadTime;
    private Integer uploadStatus;
    private String delFlag;
}

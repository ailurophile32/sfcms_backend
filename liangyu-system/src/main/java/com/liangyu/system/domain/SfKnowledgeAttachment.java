package com.liangyu.system.domain;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 知识库私有附件物理对象及当前引用状态。
 *
 * 功能职责：记录可信服务器文件元数据、临时上传归属和当前文档绑定关系。
 * 输入：知识库专用上传接口写入的服务器校验结果。
 * 输出：当前附件列表、历史修订附件引用和私有文件流定位信息。
 * 约束：physicalPath 只在后端使用，任何接口不得向前端返回该字段。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfKnowledgeAttachment extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long attachmentId;
    private Long documentId;
    private String originalName;
    @JsonIgnore
    private String storageName;
    @JsonIgnore
    private String physicalPath;
    private String extension;
    private String mimeType;
    private Long fileSize;
    private String description;
    /** 0=未绑定临时文件，1=已绑定业务附件。 */
    private Integer bindStatus;
    private Long uploadedById;
    private String uploadedByName;
    private String delFlag;
}

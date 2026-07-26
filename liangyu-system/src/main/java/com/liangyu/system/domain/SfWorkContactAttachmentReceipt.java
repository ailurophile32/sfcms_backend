package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 工作联系单附件上传回执。
 *
 * 功能职责：记录服务器文件与上传用户的不可伪造归属快照。
 * 输入：专用上传接口写入的文件元数据和当前登录用户。
 * 输出：保存或办理时可校验的附件回执。
 * 约束：附件 JSON 只能引用当前用户拥有的未删除回执。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfWorkContactAttachmentReceipt extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long receiptId;

    private String fileName;

    private String originalName;

    private Long fileSize;

    private Long uploaderUserId;

    private String uploaderName;

    private String delFlag;
}

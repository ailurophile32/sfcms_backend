package com.liangyu.system.service;

import com.liangyu.system.domain.SfKnowledgeAttachment;
import com.liangyu.system.domain.dto.SfKnowledgeActor;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/** 知识库私有附件上传、绑定、读取和临时清理服务。 */
public interface ISfKnowledgeAttachmentService
{
    /** 上传并登记当前用户拥有的未绑定临时附件。 */
    SfKnowledgeAttachment uploadTemporary(MultipartFile file, String description, SfKnowledgeActor actor);

    /** 校验并把请求附件集合切换为文档当前有效附件，返回最终当前附件。 */
    List<SfKnowledgeAttachment> replaceCurrentAttachments(Long documentId, List<Long> attachmentIds,
            SfKnowledgeActor actor);

    /** 查询文档当前有效附件。 */
    List<SfKnowledgeAttachment> selectCurrentAttachments(Long documentId);

    /** 取消本人尚未绑定的临时附件；物理文件由当前操作或定时补偿清理。 */
    void cancelTemporary(Long attachmentId, SfKnowledgeActor actor);

    /** 读取当前或指定历史修订中的附件内容，并执行逐次归属校验和审计。 */
    AttachmentContent loadContent(Long documentId, Long attachmentId, Integer revisionNo,
            boolean preview, SfKnowledgeActor actor);

    /** 清理超过保留期且仍未绑定的临时文件。 */
    int cleanupExpiredTemporaryAttachments();

    /** 私有附件的安全流式响应内容。 */
    record AttachmentContent(byte[] bytes, String originalName, String mimeType, boolean pdf)
    {
    }
}

package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfKnowledgeAttachment;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 知识库私有附件及访问审计持久化接口。 */
public interface SfKnowledgeAttachmentMapper
{
    int insertKnowledgeAttachment(SfKnowledgeAttachment attachment);

    SfKnowledgeAttachment selectKnowledgeAttachmentById(Long attachmentId);

    List<SfKnowledgeAttachment> selectCurrentAttachments(Long documentId);

    List<SfKnowledgeAttachment> selectAttachmentsByIds(@Param("attachmentIds") List<Long> attachmentIds);

    int bindAttachment(@Param("attachmentId") Long attachmentId,
            @Param("documentId") Long documentId, @Param("username") String username);

    int retireCurrentAttachments(@Param("documentId") Long documentId,
            @Param("keepAttachmentIds") List<Long> keepAttachmentIds,
            @Param("username") String username);

    List<SfKnowledgeAttachment> selectExpiredTemporaryAttachments(@Param("hours") int hours);

    int retireTemporaryAttachment(@Param("attachmentId") Long attachmentId,
            @Param("uploadedById") Long uploadedById, @Param("username") String username);

    int deleteTemporaryAttachment(@Param("attachmentId") Long attachmentId);

    int insertAccessAudit(@Param("documentId") Long documentId,
            @Param("revisionNo") Integer revisionNo, @Param("attachmentId") Long attachmentId,
            @Param("operatorId") Long operatorId, @Param("operatorName") String operatorName,
            @Param("operationType") Integer operationType, @Param("resultCode") Integer resultCode,
            @Param("resultMessage") String resultMessage);
}

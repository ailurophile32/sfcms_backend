package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfKnowledgeDocument;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 知识文档当前态、标签和浏览量持久化接口。 */
public interface SfKnowledgeDocumentMapper
{
    List<SfKnowledgeDocument> selectKnowledgeDocumentList(SfKnowledgeDocument query);

    SfKnowledgeDocument selectKnowledgeDocumentById(Long documentId);

    SfKnowledgeDocument selectKnowledgeDocumentByIdForUpdate(Long documentId);

    int insertKnowledgeDocument(SfKnowledgeDocument document);

    int updateKnowledgeDocument(@Param("document") SfKnowledgeDocument document,
            @Param("expectedRevisionNo") Integer expectedRevisionNo);

    int incrementViewCount(Long documentId);

    int softDeleteKnowledgeDocuments(@Param("documentIds") Long[] documentIds,
            @Param("actorId") Long actorId, @Param("actorName") String actorName,
            @Param("username") String username, @Param("reason") String reason);

    List<String> selectDocumentTags(Long documentId);

    int retireDocumentTags(@Param("documentId") Long documentId,
            @Param("username") String username);

    int insertDocumentTag(@Param("documentId") Long documentId,
            @Param("tagName") String tagName, @Param("username") String username);

    List<String> selectProductTypeOptions();
}

package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfKnowledgeDocument;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 知识文档当前态、标签和浏览量持久化接口。 */
public interface SfKnowledgeDocumentMapper
{
    List<SfKnowledgeDocument> selectKnowledgeDocumentList(SfKnowledgeDocument query);

    /** 按文档批量聚合标签，避免列表查询为每一行执行相关子查询。 */
    List<SfKnowledgeDocument> selectDocumentTagsByDocumentIds(@Param("documentIds") Long[] documentIds);

    SfKnowledgeDocument selectKnowledgeDocumentById(Long documentId);

    SfKnowledgeDocument selectKnowledgeDocumentByIdForUpdate(Long documentId);

    SfKnowledgeDocument selectKnowledgeDocumentByRcaReportIdForUpdate(Long rcaReportId);

    /** 查询 RCA 删除会影响的有效知识库文档，用于提示和级联软删除。 */
    List<SfKnowledgeDocument> selectKnowledgeDocumentsByRcaReportIds(@Param("rcaReportIds") Long[] rcaReportIds);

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

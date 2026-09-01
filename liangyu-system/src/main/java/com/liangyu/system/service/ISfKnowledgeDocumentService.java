package com.liangyu.system.service;

import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfKnowledgeDocument;
import com.liangyu.system.domain.SfKnowledgeRevision;
import com.liangyu.system.domain.SfRcaReport;
import com.liangyu.system.domain.dto.SfKnowledgeActor;
import com.liangyu.system.domain.dto.SfKnowledgeDocumentSaveRequest;
import com.liangyu.system.domain.dto.SfKnowledgeRcaArchiveRequest;
import java.util.List;
import java.util.Map;

/** 知识文档创建、查询、统一修订和软删除服务。 */
public interface ISfKnowledgeDocumentService
{
    List<SfKnowledgeDocument> selectKnowledgeDocumentList(SfKnowledgeDocument query);

    SfKnowledgeDocument selectKnowledgeDocumentById(Long documentId, boolean countView);

    SfKnowledgeDocument createKnowledgeDocument(SfKnowledgeDocumentSaveRequest request, SfKnowledgeActor actor);

    SfKnowledgeDocument updateKnowledgeDocument(SfKnowledgeDocumentSaveRequest request, SfKnowledgeActor actor);

    SfKnowledgeDocument archiveRcaDocument(SfKnowledgeRcaArchiveRequest request, SfKnowledgeActor actor);

    int softDeleteKnowledgeDocuments(Long[] documentIds, SfKnowledgeActor actor);

    List<SfKnowledgeRevision> selectRevisionList(Long documentId);

    JSONObject selectRevisionSnapshot(Long documentId, Integer revisionNo);

    Map<String, Object> compareRevisions(Long documentId, Integer leftRevisionNo, Integer rightRevisionNo);

    Map<String, Object> selectKnowledgeMeta();

    List<SfDictData> selectDocumentTypeOptions();

    List<SfRcaReport> selectRcaCandidates(String keyword, Long selectedValue, int pageNum, int pageSize);
}

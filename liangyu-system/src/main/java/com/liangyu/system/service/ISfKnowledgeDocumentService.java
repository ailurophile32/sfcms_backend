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

    /** 通过知识文档绑定关系读取完整只读 RCA 表单、选项和流程历史。 */
    JSONObject selectLinkedRcaDetail(Long documentId);

    /** 通过知识文档绑定关系读取 RCA 附件，禁止任意文件路径查询。 */
    RcaAttachmentContent loadLinkedRcaAttachment(Long documentId, int attachmentIndex);

    /** 在文档绑定权限内读取 RCA 原件下载或预览副本。 */
    RcaAttachmentContent loadLinkedRcaAttachment(Long documentId, int attachmentIndex, boolean download);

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

    /** 知识库专用 RCA 附件响应内容。 */
    record RcaAttachmentContent(byte[] bytes, String originalName, String mimeType) {}
}

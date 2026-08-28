package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfKnowledgeRevision;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 知识文档不可变修订持久化接口。 */
public interface SfKnowledgeRevisionMapper
{
    int insertKnowledgeRevision(SfKnowledgeRevision revision);

    List<SfKnowledgeRevision> selectKnowledgeRevisionList(Long documentId);

    SfKnowledgeRevision selectKnowledgeRevision(@Param("documentId") Long documentId,
            @Param("revisionNo") Integer revisionNo);
}

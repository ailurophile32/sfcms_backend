package com.liangyu.system.domain;

import com.liangyu.common.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 知识文档不可变修订。
 *
 * 功能职责：保存一次统一保存后的完整逻辑快照和审计说明。
 * 输入：服务层生成的规范化 JSON 快照。
 * 输出：修订列表、历史查看和差异比较数据。
 * 约束：业务接口只允许新增和查询，不提供更新或删除入口。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SfKnowledgeRevision extends BaseEntity
{
    private static final long serialVersionUID = 1L;

    private Long revisionId;
    private Long documentId;
    private Integer revisionNo;
    private String businessVersion;
    private String snapshotJson;
    private String diffSummary;
    private String changeNote;
    private Long revisedById;
    private String revisedByName;
}

package com.liangyu.system.domain.dto;

/**
 * 知识库操作人快照。
 *
 * @param userId 当前登录用户稳定 ID
 * @param username 当前登录账号，用于通用操作审计字段
 * @param displayName 当前展示姓名快照
 */
public record SfKnowledgeActor(Long userId, String username, String displayName)
{
}

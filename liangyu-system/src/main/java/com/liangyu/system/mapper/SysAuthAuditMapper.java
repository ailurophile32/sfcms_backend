package com.liangyu.system.mapper;

import java.util.List;
import com.liangyu.system.domain.SysAuthAudit;
import com.liangyu.system.domain.vo.AuthAuditQuery;

/** 认证审计持久化边界，仅暴露追加、查询及详情。 */
public interface SysAuthAuditMapper
{
    /** 追加一次认证事件。 */
    int insert(SysAuthAudit record);
    /** 按经过校验的条件查询记录。 */
    List<SysAuthAudit> selectList(AuthAuditQuery query);
    /** 按相同条件查询导出摘要，详情文本不进入导出内存。 */
    List<SysAuthAudit> selectExportList(AuthAuditQuery query);
    /** 按真实主键读取不可变详情。 */
    SysAuthAudit selectById(Long auditId);
}

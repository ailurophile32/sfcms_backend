package com.liangyu.system.mapper;

import java.util.List;
import com.liangyu.system.domain.SfDispatchImportLog;
import com.liangyu.system.domain.SfDispatchImportLogError;

/**
 * 生产调度计划导入日志 Mapper。
 *
 * 功能职责：持久化文件级导入日志和行级错误明细。
 * 输入：导入日志对象和错误行集合。
 * 输出：数据库影响行数和回填后的日志ID。
 * 约束：日志用于导入追溯，不参与生产计划业务流转。
 *
 * @author codex
 */
public interface SfDispatchImportLogMapper
{
    int insertDispatchImportLog(SfDispatchImportLog log);

    int batchInsertDispatchImportLogError(List<SfDispatchImportLogError> errors);
}

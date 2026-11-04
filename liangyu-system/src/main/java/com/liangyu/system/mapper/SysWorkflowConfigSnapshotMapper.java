package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 流程发布快照的数据访问接口。 */
public interface SysWorkflowConfigSnapshotMapper
{
    /** 查询历史发布快照。 */
    List<SysWorkflowConfigSnapshot> selectWorkflowConfigSnapshotList(SysWorkflowConfigSnapshot snapshot);

    /** 当前读检查全部历史快照，包括已逻辑删除记录，避免并发发布读取旧事务快照。 */
    Long selectWorkflowConfigSnapshotIdByVersionForUpdate(@Param("configId") Long configId, @Param("version") String version);

    /** 兼容旧菜单ID查询最新快照。 */
    SysWorkflowConfigSnapshot selectLatestWorkflowConfigSnapshotByFormType(@Param("formType") Long formType);

    /** 按稳定业务表单编码查询当前启用配置的最新快照，停用配置发布不参与运行时读取。 */
    SysWorkflowConfigSnapshot selectLatestWorkflowConfigSnapshotByFormKey(@Param("formKey") Integer formKey);

    /** 批量查询每个业务表单当前启用配置的最新快照，供登录和动态菜单复用且不触发发布。 */
    List<SysWorkflowConfigSnapshot> selectLatestWorkflowConfigSnapshots();

    /** 追加发布快照。 */
    int insertWorkflowConfigSnapshot(SysWorkflowConfigSnapshot snapshot);
}

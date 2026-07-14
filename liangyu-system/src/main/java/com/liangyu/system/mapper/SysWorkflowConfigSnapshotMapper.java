package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 流程发布快照的数据访问接口。 */
public interface SysWorkflowConfigSnapshotMapper
{
    /** 查询历史发布快照。 */
    List<SysWorkflowConfigSnapshot> selectWorkflowConfigSnapshotList(SysWorkflowConfigSnapshot snapshot);

    /** 兼容旧菜单ID查询最新快照。 */
    SysWorkflowConfigSnapshot selectLatestWorkflowConfigSnapshotByFormType(@Param("formType") Long formType);

    /** 按稳定业务表单编码查询最新快照。 */
    SysWorkflowConfigSnapshot selectLatestWorkflowConfigSnapshotByFormKey(@Param("formKey") Integer formKey);

    /** 追加发布快照。 */
    int insertWorkflowConfigSnapshot(SysWorkflowConfigSnapshot snapshot);
}

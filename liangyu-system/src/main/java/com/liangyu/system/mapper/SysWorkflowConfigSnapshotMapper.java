package com.liangyu.system.mapper;

import com.liangyu.system.domain.SysWorkflowConfigSnapshot;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface SysWorkflowConfigSnapshotMapper
{
    List<SysWorkflowConfigSnapshot> selectWorkflowConfigSnapshotList(SysWorkflowConfigSnapshot snapshot);

    SysWorkflowConfigSnapshot selectLatestWorkflowConfigSnapshotByFormType(@Param("formType") Long formType);

    SysWorkflowConfigSnapshot selectLatestWorkflowConfigSnapshotByFormKey(@Param("formKey") Integer formKey);

    int insertWorkflowConfigSnapshot(SysWorkflowConfigSnapshot snapshot);
}

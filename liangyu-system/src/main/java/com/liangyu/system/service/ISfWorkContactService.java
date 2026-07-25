package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SysWorkflowInstance;

/**
 * 工作联系单草稿 Service。
 *
 * 功能职责：封装厂内联系单的查询、草稿保存、流程发起、项目候选和部门元数据。
 * 输入：草稿、当前操作人和项目候选搜索词。
 * 输出：草稿列表、详情、元数据或数据库影响行数。
 * 约束：仅创建人可以修改草稿，且草稿必须引用有效厂内见证计划项目。
 */
public interface ISfWorkContactService
{
    /** 获取信息录入页面元数据；输入无，输出分类和启用部门候选，约束为不返回供方数据源。 */
    Map<String, Object> selectWorkContactMeta();

    /** 查询草稿列表；输入查询条件和当前用户，输出推导状态后的未删除草稿，约束为不启动流程。 */
    List<SfWorkContact> selectWorkContactList(SfWorkContact contact, String currentUsername, Long currentUserId);

    /** 查询草稿详情；输入主键和当前用户，输出详情及编辑权限，约束为已删除记录不可读取。 */
    SfWorkContact selectWorkContactById(Long contactId, String currentUsername, Long currentUserId);

    /** 新增草稿；输入信息录入字段和操作人，输出受影响行数，约束为不接受既有联系单ID。 */
    int addDraft(SfWorkContact contact, String operName);

    /** 修改草稿；输入携带联系单ID的字段和操作人，输出受影响行数，约束为仅创建人可修改。 */
    int updateDraft(SfWorkContact contact, String operName);

    /**
     * 发起草稿流程；输入联系单ID、预期版本和当前用户，输出已进入项目经理节点的实例，
     * 约束为预期版本必须与锁定草稿一致，且创建人必须是实例快照首节点办理人。
     */
    SysWorkflowInstance startWorkflow(Long contactId, Integer expectedRevision, String operName, Long currentUserId);

    /** 查询厂内项目候选；输入过滤词，输出有效见证计划项目，约束为排除删除和撤回记录。 */
    List<SfWorkContact> selectInternalProjectOptions(String filter);
}

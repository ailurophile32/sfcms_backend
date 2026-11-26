package com.liangyu.system.service;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import com.alibaba.fastjson2.JSONObject;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.vo.SfStatisticsCategoryCount;
import com.liangyu.system.domain.dto.SfWorkContactProcessRequest;
import com.liangyu.system.domain.dto.SfWorkContactTerminateRequest;
import com.liangyu.system.domain.vo.SfWorkContactCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfWorkContactExportVo;
import com.liangyu.system.domain.vo.WorkContactDeptHeadPreview;

/**
 * 工作联系单草稿 Service。
 *
 * 功能职责：封装厂内联系单草稿的查询、保存、流程发起、原子导入、项目候选和部门元数据。
 * 输入：草稿、Excel 文件、当前操作人和项目候选搜索词。
 * 输出：草稿列表、详情、元数据、导入结果或数据库影响行数。
 * 约束：仅创建人可以修改草稿，且草稿必须引用有效厂内见证计划项目。
 */
public interface ISfWorkContactService
{
    /** 获取信息录入页面元数据；输入无，输出分类和启用部门候选，约束为不返回供方数据源。 */
    Map<String, Object> selectWorkContactMeta();

    /** 预览所选涉及事业部下匹配到的部长通知人员及未激活人员，仅用于页面提示，不阻断提交。 */
    WorkContactDeptHeadPreview previewDeptHeadNotification(Long deptId);

    /** 查询草稿列表；输入查询条件和当前用户，输出推导状态后的未删除草稿，约束为不启动流程。 */
    List<SfWorkContact> selectWorkContactList(SfWorkContact contact, String currentUsername, Long currentUserId);

    /**
     * 统计看板按年份汇总当前用户可见、已发起的联系单。
     * 输出：主体、问题分类、发起月份三维计数；行级可见性与台账一致。
     */
    List<SfStatisticsCategoryCount> selectSubmitCounts(int year, String currentUsername, Long currentUserId);

    /**
     * 月报快照按年份汇总全部已发起联系单，不受编制人台账可见范围影响。
     * 只返回聚合数字，入口由月报管理菜单权限控制；明细下钻仍走台账行级可见性。
     */
    List<SfStatisticsCategoryCount> selectReportSubmitCounts(int year);

    /** 导出当前筛选条件下的工作联系单台账；输入查询条件，输出归档展示字段，约束为不分页且不维护独立状态。 */
    List<SfWorkContactExportVo> selectWorkContactExportList(SfWorkContact contact,
            String currentUsername, Long currentUserId);

    /** 按当前最终可见业务列导出全部匹配或所选工作联系单，并复用列表数据边界。 */
    void exportCurrentView(HttpServletResponse response, SfWorkContactCurrentViewExportRequest request,
            String currentUsername, Long currentUserId);

    /** 查询草稿详情；输入主键和当前用户，输出详情及编辑权限，约束为已删除记录不可读取。 */
    SfWorkContact selectWorkContactById(Long contactId, String currentUsername, Long currentUserId);

    /** 查询只读流程日志；输入联系单主键，输出通用流程的日志和任务历史投影，约束为草稿返回空记录。 */
    JSONObject selectWorkflowHistory(Long contactId, String currentUsername, Long currentUserId);

    /** 新增草稿；输入信息录入字段和操作人，输出受影响行数，约束为不接受既有联系单ID。 */
    int addDraft(SfWorkContact contact, String operName);

    /** 新增草稿并校验附件回执归属；用户 ID 必须来自登录态。 */
    int addDraft(SfWorkContact contact, String operName, Long currentUserId);

    /** 修改草稿；输入携带联系单ID的字段和操作人，输出受影响行数，约束为仅创建人可修改。 */
    int updateDraft(SfWorkContact contact, String operName);

    /** 更新草稿并校验附件回执归属；用户 ID 必须来自登录态。 */
    int updateDraft(SfWorkContact contact, String operName, Long currentUserId);

    /** 软删除当前创建人的未发起草稿或已结束单据；保留流程审计，且不回退电气通上传记录状态。 */
    int removeDraft(Long contactId, String operName);

    int removeDraft(Long contactId, String operName, Long currentUserId);

    /** 原子软删除所选草稿或可删除终态单据；任一记录校验失败时整批不删除。 */
    int removeDraftByIds(Long[] contactIds, String operName);

    int removeDraftByIds(Long[] contactIds, String operName, Long currentUserId);

    /**
     * 发起草稿流程；输入联系单ID、预期版本和当前用户，输出已进入项目经理节点的实例，
     * 约束为预期版本必须与锁定草稿一致，且创建人必须是实例快照首节点办理人；指定人员由通用流程校验。
     */
    SysWorkflowInstance startWorkflow(Long contactId, Integer expectedRevision, String operName, Long currentUserId,
            boolean hasDraftSubmitPermission, boolean hasDqtHandlePermission, List<Long> additionalTargetAssigneeIds);

    /**
     * 办理项目经理协调或业务部门处理节点；输入版本、节点和当前节点表单，输出推进后的流程实例，
     * 约束为办理人、部门和动作均由冻结快照及当前任务决定。
     */
    SysWorkflowInstance processCurrentNode(Long contactId, SfWorkContactProcessRequest request,
            String operName, Long currentUserId);

    /** 只读预览草稿或当前节点的提交目标；草稿须校验创建人、来源权限与首节点资格。 */
    JSONObject previewWorkContactSubmit(Long contactId, String operName, Long currentUserId,
            boolean hasDraftSubmitPermission, boolean hasDqtHandlePermission);

    /**
     * 退回当前联系单节点；输入版本、节点与退回意见，输出退回后的流程实例。
     * 约束：目标节点仅由冻结快照中的上一节点确定，客户端不得指定目标人员或部门。
     */
    SysWorkflowInstance rejectCurrentNode(Long contactId, SfWorkContactProcessRequest request,
            String operName, Long currentUserId);

    /** 按流程配置回退当前联系单节点到指定历史节点。 */
    SysWorkflowInstance rollbackCurrentNode(Long contactId, SfWorkContactProcessRequest request,
            String operName, Long currentUserId);

    /** Withdraws the running workflow to the previous node; permission comes from the previous submit log. */
    SysWorkflowInstance withdrawCurrentNode(Long contactId, SfWorkContactProcessRequest request,
            String operName, Long currentUserId);

    /**
     * 终止运行中联系单流程；输入版本和终止原因，输出终止后的流程实例。
     * 约束：仅通用流程确认的流程管理员可以终止，终止后实例不可继续办理。
     */
    SysWorkflowInstance terminateWorkflow(Long contactId, SfWorkContactTerminateRequest request,
            String operName, Long currentUserId);

    /** 查询厂内项目候选；输入过滤词，输出有效见证计划项目，约束为排除删除和撤回记录。 */
    List<SfWorkContact> selectInternalProjectOptions(String filter);

    /** 查询项目远程下拉候选，支持分页搜索并优先补回当前选中项。 */
    List<SfWorkContact> selectInternalProjectOptions(String filter, String keyword, String selectedValue,
            Integer pageNum, Integer pageSize);

    /** 按联系单范围查询项目候选；未传范围时兼容原厂内接口。 */
    List<SfWorkContact> selectProjectOptions(Integer contactScope, String filter, String keyword,
            String selectedValue, Integer pageNum, Integer pageSize);

    /** 按工号精确查询可关联厂内计划；工号为空时返回空候选，已选项也受工号限制。 */
    List<SfInternalWitnessPlan> selectInternalPlanOptions(String jobNo, String keyword, Long selectedValue,
            Integer pageNum, Integer pageSize);

    /** 上传工作联系单附件并返回记录真实上传人的回执。 */
    Map<String, Object> uploadAttachment(MultipartFile file, String operName, Long userId);

    /** 导入厂内草稿；输入整份 Excel 和操作人，输出原子导入统计及错误文件引用。 */
    Map<String, Object> importDrafts(MultipartFile file, String operName);

    /** 下载草稿导入模板；输入 HTTP 响应，输出标准 Excel 文件。 */
    void writeImportTemplate(HttpServletResponse response) throws IOException;
}

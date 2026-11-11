package com.liangyu.system.service;

import com.liangyu.system.domain.vo.SfQualityMonitorReleaseCurrentViewExportRequest;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.domain.vo.SfQualityMonitorReleaseExportVo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/** 质量监装放行业务服务，负责节点校验、导入导出及通用流程衔接。 */
public interface ISfQualityMonitorReleaseService
{
    /** 按工号精确读取有效台账的项目、合同和采购包；未匹配返回空字段。 */
    JSONObject selectAgreementFields(String jobNo);

    /** 校验装箱单并保存原件，不创建业务单。 */
    JSONObject parsePackingList(MultipartFile file);

    /** 仅当前质量放行办理人可幂等初始化明细。 */
    SfQualityMonitorRelease initializePackingList(Long releaseId, String operName, Long userId);

    /** 从已保存的行照片关联导出，客户端只传稳定行标识及照片 UID。 */
    void exportPackingRowPhotos(Long releaseId, String rowId, List<String> uids, HttpServletResponse response);

    /** 校验当前节点办理权限后上传，不保存行关联；rowSequence 为原行序号，sequence 为照片编号。 */
    JSONObject uploadPackingPhoto(Long releaseId, String rowId, String rowSequence, String drawing, String description,
            int sequence, MultipartFile file, Long userId);

    /** 按已保存明细顺序导出全部照片，包含无照片的明细目录。 */
    void exportPackingPhotos(Long releaseId, HttpServletResponse response);

    /** 仅按已保存的单据/行/照片关联下载，不接受客户端指定资源路径。 */
    void downloadPackingPhoto(Long releaseId, String rowId, String uid, HttpServletResponse response);

    /** 按当前页或勾选ID导出可见业务列，任一记录不可用时整次失败。 */
    void exportCurrentView(HttpServletResponse response, SfQualityMonitorReleaseCurrentViewExportRequest request);

    /** 查询质量监装放行列表并补充当前流程摘要。 */
    List<SfQualityMonitorRelease> selectQualityMonitorReleaseList(SfQualityMonitorRelease release);

    /** 查询质量监装放行导出列表。 */
    List<SfQualityMonitorReleaseExportVo> selectQualityMonitorReleaseExportList(SfQualityMonitorRelease release);

    /** 查询详情并计算当前用户是否可办理。 */
    SfQualityMonitorRelease selectQualityMonitorReleaseById(Long releaseId, Long userId);

    /** 查询任务历史和只追加流程日志。 */
    JSONObject selectWorkflowHistory(Long releaseId);

    /** 返回状态、阶段、结论和流程节点选项。 */
    JSONObject selectQualityMonitorReleaseOptions(Long userId);

    /** 新增草稿，发起人使用当前创建人的展示快照，不能由请求体覆盖。 */
    SfQualityMonitorRelease insertQualityMonitorRelease(SfQualityMonitorRelease release, String operName,
            String initiatorName, Long userId);

    /** 更新当前用户有权编辑的质量监装放行单。 */
    int updateQualityMonitorRelease(SfQualityMonitorRelease release, String operName, Long userId, boolean hasDraftSavePermission);

    /** 当前节点上传人或办理人原子关联一份附件，上传人成功后完成本人待办。 */
    SfQualityMonitorRelease addNodeAttachment(Long releaseId, JSONObject attachment, String operName, Long userId);

    /** 仅当前节点办理人可移除已关联附件。 */
    SfQualityMonitorRelease removeNodeAttachment(Long releaseId, String uid, String operName, Long userId);

    /** 准备未落库复制草稿；清除主键、编号、流程和审计信息，发起人使用复制操作人。 */
    SfQualityMonitorRelease copyQualityMonitorRelease(Long releaseId, String operName, String initiatorName,
            Long userId);

    /** 保存本阶段内容并发起或推进通用流程。 */
    SfQualityMonitorRelease submitQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease release,
            String operName, String operatorDisplayName, Long userId, boolean hasDraftSubmitPermission);

    /** 预览提交后将到达的待办节点和办理人。 */
    JSONObject previewQualityMonitorReleaseSubmit(Long releaseId, Long userId, boolean hasDraftSubmitPermission,
            Integer enableMonitor);

    /** 保存退回意见并将流程退回上一节点。 */
    SfQualityMonitorRelease rejectQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease release,
            String operName, Long userId);

    /** 按当前节点回退配置回退到指定历史节点。 */
    SfQualityMonitorRelease rollbackQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease release,
            String operName, Long userId);

    /** 当前用户作为上一节点实际办理人时撤回运行中流程。 */
    SfQualityMonitorRelease withdrawQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease release,
            String operName, Long userId);

    /** 流程管理员填写原因后终止运行中的质量监装放行流程。 */
    SfQualityMonitorRelease terminateQualityMonitorRelease(Long releaseId, SfQualityMonitorRelease release,
            String operName, Long userId);

    /** 导入基础单据并保存为草稿。 */
    JSONObject importQualityMonitorReleaseDrafts(MultipartFile file, String operName, Long userId);

    /** 输出质量监装放行导入模板。 */
    void writeImportTemplate(HttpServletResponse response);

    /** 仅允许逻辑删除草稿或已正常关闭的质量监装放行单。 */
    int deleteQualityMonitorReleaseByIds(Long[] releaseIds);
}

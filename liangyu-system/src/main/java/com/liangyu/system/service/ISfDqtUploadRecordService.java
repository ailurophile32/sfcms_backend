package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import com.liangyu.system.domain.SfDqtUploadRecord;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.domain.vo.SfDqtUploadIgnoreRequest;
import com.liangyu.system.domain.vo.SfDqtUploadLinkRequest;
import com.liangyu.system.domain.vo.SfWorkContactCandidate;

/**
 * 电气通上传记录服务。
 *
 * 功能职责：登记、查询和维护 CMS 手工上传的待处理来源记录，并据此创建内部联系单草稿。
 * 输入：来源表单、当前用户身份与查询条件。
 * 输出：上传记录、保存结果和待处理数量。
 * 约束：来源项目名称不参与正式项目匹配；据此创建不启动流程。
 */
public interface ISfDqtUploadRecordService
{
    /** 查询记录列表并计算当前用户编辑能力。 */
    List<SfDqtUploadRecord> selectUploadRecordList(SfDqtUploadRecord record, Long currentUserId,
            boolean handler);

    /** 查询记录详情并计算当前用户编辑能力。 */
    SfDqtUploadRecord selectUploadRecordById(Long uploadId, Long currentUserId, boolean handler);

    /** 登记新的待处理上传记录。 */
    int addPending(SfDqtUploadRecord record, Long currentUserId, String username, String uploaderName);

    /** 由上传人或处理专员修改待处理记录。 */
    int updatePending(SfDqtUploadRecord record, Long currentUserId, String username, boolean handler);

    /**
     * 从待处理上传记录创建内部联系单草稿。
     * 输入：上传记录、读取时版本、由专员重新选择正式项目后的草稿和当前操作人。
     * 输出：已生成编号和主键的草稿。
     * 约束：来源关系、草稿和上传记录处理结果在同一事务中写入，不启动流程。
     */
    SfWorkContact createInternalDraft(Long uploadId, Integer expectedRevision,
            SfWorkContact draft, String username, Long currentUserId);

    /** 按人工选定的联系单范围和项目工号查询可关联的既有联系单。 */
    List<SfWorkContactCandidate> selectContactCandidates(Integer contactScope, String jobNo);

    /** 按人工选定范围分页查询可关联联系单候选，并补回当前选中联系单。 */
    List<SfWorkContactCandidate> selectContactCandidates(Integer contactScope, String jobNo, String keyword,
            String selectedValue, Integer pageNum, Integer pageSize);

    /** 查询人工关联既有联系单可选择的厂内项目工号。 */
    List<SfWorkContact> selectLinkJobOptions(String filter);

    /** 分页查询人工关联既有联系单可选择的厂内项目工号。 */
    List<SfWorkContact> selectLinkJobOptions(String filter, String keyword, String selectedValue, Integer pageNum,
            Integer pageSize);

    /**
     * 查询来源项目名称候选。
     * 输入：当前用户ID与显示姓名、处理权限、可选上传记录ID、搜索词和分页参数。
     * 输出：监理在监造协议台账中关联的项目名称及工号。
     * 约束：仅处理专员编辑他人记录时按原上传人取候选；候选仅作输入提示，来源项目名称仍允许自由填写。
     */
    List<Map<String, Object>> selectSupervisorProjectOptions(Long currentUserId, String currentDisplayName,
            boolean handler, Long uploadId, String keyword, Integer pageNum, Integer pageSize);

    /** 将待处理上传记录关联到既有工作联系单，不复制字段且不推进流程。 */
    void linkExistingContact(Long uploadId, Integer expectedRevision,
            SfDqtUploadLinkRequest request, String username);

    /** 忽略待处理上传记录并保存专员填写的原因。 */
    void ignoreUploadRecord(Long uploadId, Integer expectedRevision,
            SfDqtUploadIgnoreRequest request, String username);

    /** 实时统计待处理记录，用于页签和全局提醒。 */
    int countPendingUploadRecords();
}

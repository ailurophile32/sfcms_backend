package com.liangyu.system.service;

import java.util.List;
import com.liangyu.system.domain.SfDqtUploadRecord;

/**
 * 电气通上传记录服务。
 *
 * 功能职责：登记、查询和维护 CMS 手工上传的待处理来源记录。
 * 输入：来源表单、当前用户身份与查询条件。
 * 输出：上传记录、保存结果和待处理数量。
 * 约束：不创建工作联系单、不匹配项目、不启动流程。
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

    /** 实时统计待处理记录，用于页签和全局提醒。 */
    int countPendingUploadRecords();
}

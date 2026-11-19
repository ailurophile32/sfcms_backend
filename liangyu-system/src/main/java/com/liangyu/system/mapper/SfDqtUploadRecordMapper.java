package com.liangyu.system.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfDqtUploadRecord;

/**
 * 电气通上传记录 Mapper。
 *
 * 功能职责：提供待处理上传记录的分页查询、详情、写入和实时计数。
 * 输入：上传记录查询条件、主键或已校验实体。
 * 输出：上传记录、影响行数或待处理数量。
 * 约束：所有业务查询排除软删除数据。
 */
public interface SfDqtUploadRecordMapper
{
    /** 查询上传记录列表；输入搜索和状态条件，输出未删除记录。 */
    List<SfDqtUploadRecord> selectUploadRecordList(SfDqtUploadRecord record);

    /** 查询上传记录详情；输入主键，输出未删除记录。 */
    SfDqtUploadRecord selectUploadRecordById(Long uploadId);

    /** 锁定上传记录；输入主键，输出未删除记录，调用方须处于事务中。 */
    SfDqtUploadRecord selectUploadRecordByIdForUpdate(Long uploadId);

    /** 新增待处理记录；输入已校验实体，输出影响行数并回填主键。 */
    int insertUploadRecord(SfDqtUploadRecord record);

    /** 更新待处理记录；输入已锁定实体，输出影响行数。 */
    int updateUploadRecord(SfDqtUploadRecord record);

    /** 建立上传记录与草稿的来源关系；同一上传记录仅允许一条有效关系。 */
    int insertContactSource(@Param("uploadId") Long uploadId, @Param("contactId") Long contactId,
            @Param("relationType") Integer relationType, @Param("createBy") String createBy,
            @Param("attachmentAction") String attachmentAction,
            @Param("originalAttachmentJson") String originalAttachmentJson,
            @Param("resultAttachmentJson") String resultAttachmentJson,
            @Param("operatorUserId") Long operatorUserId);

    /** 锁定并查询联系单关联的所有有效“据此新建”来源记录。 */
    List<Long> selectCreatedUploadIdsByContactIdForUpdate(@Param("contactId") Long contactId);

    /** 软删除联系单的有效“据此新建”来源关系，保留历史审计字段。 */
    int softDeleteCreatedContactSources(@Param("contactId") Long contactId, @Param("updateBy") String updateBy);

    /** 将已据此新建的上传记录恢复为待处理，并递增版本。 */
    int restorePendingUploadById(@Param("uploadId") Long uploadId, @Param("pendingStatus") Integer pendingStatus,
            @Param("createdStatus") Integer createdStatus, @Param("updateBy") String updateBy);

    /** 统计由电气通创建的有效联系单来源关系；仅用于电气通处理权限发起流程时的服务端鉴权。 */
    int countCreatedContactSource(@Param("contactId") Long contactId);

    /** 将仍处于预期版本的待处理记录标记为已创建内部单。 */
    int markCreatedInternalDraft(@Param("uploadId") Long uploadId, @Param("expectedRevision") Integer expectedRevision,
            @Param("processStatus") Integer processStatus, @Param("pendingStatus") Integer pendingStatus,
            @Param("updateBy") String updateBy);

    /** 将仍处于预期版本的待处理上传记录标记为已关联已有单。 */
    int markLinkedExistingContact(@Param("uploadId") Long uploadId, @Param("expectedRevision") Integer expectedRevision,
            @Param("processStatus") Integer processStatus, @Param("pendingStatus") Integer pendingStatus,
            @Param("updateBy") String updateBy);

    /** 将仍处于预期版本的待处理上传记录标记为已忽略，并留存原因。 */
    int markIgnored(@Param("uploadId") Long uploadId, @Param("expectedRevision") Integer expectedRevision,
            @Param("ignoreReason") String ignoreReason, @Param("processStatus") Integer processStatus,
            @Param("pendingStatus") Integer pendingStatus, @Param("updateBy") String updateBy);

    /** 实时统计待处理记录；输出未删除且状态为待处理的数量。 */
    int countPendingUploadRecords(@Param("pendingStatus") Integer pendingStatus);

    /** 按监理用户ID或显示姓名查询关联项目候选；同名项目合并，输出 projectName 和 jobNos。 */
    List<Map<String, Object>> selectSupervisorProjectOptions(@Param("supervisorUserId") Long supervisorUserId,
            @Param("supervisorName") String supervisorName, @Param("keyword") String keyword,
            @Param("offset") long offset, @Param("pageSize") int pageSize);
}

package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfDocumentArchiveAttachment;
import com.liangyu.system.domain.SfDocumentArchivePackage;
import com.liangyu.system.domain.SfDocumentArchivePoint;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.vo.SfDocumentArchiveCandidatePlan;
import java.util.Date;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/**
 * 资料归档管理持久化接口。
 *
 * 功能职责：维护资料包、见证点目录和附件元数据三张表，并查询厂内见证计划候选来源。
 * 约束：所有有效数据查询必须显式使用 del_flag='0'，逻辑删除写入各自主键字符串。
 */
public interface SfDocumentArchiveMapper
{
    List<SfDocumentArchivePackage> selectPackageList(SfDocumentArchivePackage query);

    /** 按资料包批量聚合控制点数量，避免列表分页前扫描整张见证点目录表。 */
    List<SfDocumentArchivePackage> selectPointTypeCountsByPackageIds(@Param("packageIds") Long[] packageIds);

    SfDocumentArchivePackage selectPackageById(Long packageId);

    SfDocumentArchivePackage selectPackageByIdForUpdate(Long packageId);

    SfDocumentArchivePoint selectPointByInternalPlanId(Long planId);

    Long selectPackageIdByJobNo(String jobNo);

    int refreshPackagePlanDates(Long packageId);

    int countActivePackageByJobNo(@Param("jobNo") String jobNo);

    int countActivePackageByInternalPlanId(@Param("internalPlanId") Long internalPlanId);

    int insertPackage(SfDocumentArchivePackage archivePackage);

    int updatePackage(SfDocumentArchivePackage archivePackage);

    int updatePackageExportTime(@Param("packageIds") Long[] packageIds, @Param("updateBy") String updateBy,
            @Param("lastExportTime") Date lastExportTime);

    int updatePackageDownloadTime(@Param("packageIds") Long[] packageIds, @Param("updateBy") String updateBy,
            @Param("lastPackageTime") Date lastPackageTime);

    int softDeletePackages(@Param("packageIds") Long[] packageIds, @Param("updateBy") String updateBy);

    int softDeletePointsByPackageIds(@Param("packageIds") Long[] packageIds, @Param("updateBy") String updateBy);

    int softDeleteAttachmentsByPackageIds(@Param("packageIds") Long[] packageIds, @Param("updateBy") String updateBy);

    List<SfDocumentArchivePoint> selectPointsByPackageId(Long packageId);

    int insertPoint(SfDocumentArchivePoint point);

    int recalculatePoint(Long pointId);

    int recalculatePackage(Long packageId);

    List<SfDocumentArchiveAttachment> selectAttachmentsByPackageId(Long packageId);

    List<SfDocumentArchiveAttachment> selectAttachmentsByPackageIds(@Param("packageIds") Long[] packageIds);

    SfDocumentArchiveAttachment selectAttachmentById(Long attachmentId);

    int insertAttachment(SfDocumentArchiveAttachment attachment);

    int softDeleteAttachment(@Param("attachmentId") Long attachmentId, @Param("updateBy") String updateBy);

    long countCandidatePlans(@Param("filter") String filter);

    /** 非分页调用保留原有默认排序；分页入口使用下方服务端白名单排序重载。 */
    default List<SfDocumentArchiveCandidatePlan> selectCandidatePlans(String filter)
    {
        return selectCandidatePlans(filter, null);
    }

    /** orderBy 只能由 SfDocumentArchiveOrderBy 生成，禁止传入客户端 SQL。 */
    List<SfDocumentArchiveCandidatePlan> selectCandidatePlans(@Param("filter") String filter,
            @Param("orderBy") String orderBy);

    SfInternalWitnessPlan selectInternalPlanSnapshot(Long planId);

    List<SfInternalWitnessPlan> selectInternalPlansByJobNo(String jobNo);

    List<String> selectEquipmentTypeOptions();
}

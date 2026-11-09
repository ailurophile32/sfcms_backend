package com.liangyu.system.service;

import com.liangyu.system.domain.vo.SfDocumentArchiveCurrentViewExportRequest;
import com.liangyu.system.domain.SfDocumentArchiveAttachment;
import com.liangyu.system.domain.SfDocumentArchivePackage;
import com.liangyu.system.domain.vo.SfDocumentArchiveCandidatePlan;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;

/** 资料归档管理服务，提供资料包、目录、附件、导出和下载的业务闭环。 */
public interface ISfDocumentArchiveService
{
    /** 按当前页或勾选ID导出可见业务列，任一记录不可用时整次失败。 */
    void exportCurrentView(HttpServletResponse response, SfDocumentArchiveCurrentViewExportRequest request, String username);

    Map<String, Object> selectMeta();

    List<SfDocumentArchivePackage> selectPackageList(SfDocumentArchivePackage query);

    SfDocumentArchivePackage selectPackageById(Long packageId);

    long countCandidatePlans(String filter);

    /** 分页候选查询接受列键和方向，由服务端白名单生成 SQL 排序。 */
    List<SfDocumentArchiveCandidatePlan> selectCandidatePlans(String filter, String orderByColumn, String isAsc);

    SfDocumentArchivePackage createFromInternalPlan(Long planId, Long actorId, String username, String displayName);

    /** 计划事务提交后尽力联动附件差异；归档失败只记日志，不影响计划保存。 */
    void afterInternalPlanSaved(Long planId, String beforeJson, String afterJson, boolean created, String username);

    int updatePackage(Long packageId, SfDocumentArchivePackage request, String username);

    int deletePackages(Long[] packageIds, String username);

    /** 上传并登记见证点资料附件。 */
    SfDocumentArchiveAttachment uploadPointAttachment(Long packageId, Long pointId, MultipartFile file,
            Long actorId, String username, String displayName);

    /** 上传并登记其他资料附件。 */
    SfDocumentArchiveAttachment uploadOtherAttachment(Long packageId, MultipartFile file, Long actorId,
            String username, String displayName);

    SfDocumentArchiveAttachment addPointAttachment(Long packageId, Long pointId, SfDocumentArchiveAttachment request,
            Long actorId, String username, String displayName);

    SfDocumentArchiveAttachment addOtherAttachment(Long packageId, SfDocumentArchiveAttachment request,
            Long actorId, String username, String displayName);

    int deleteAttachment(Long attachmentId, String username);

    void exportPackages(HttpServletResponse response, SfDocumentArchivePackage query, Long[] ids, String username);

    void downloadPackages(HttpServletResponse response, Long[] packageIds, String username);
}

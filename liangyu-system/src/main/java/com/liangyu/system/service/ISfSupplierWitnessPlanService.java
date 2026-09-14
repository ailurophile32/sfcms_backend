package com.liangyu.system.service;

import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlanLog;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.dto.SfSupplierWitnessPlanActionRequest;
import com.liangyu.system.domain.vo.SfSupplierWitnessPlanCurrentViewExportRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;

/** 供方见证计划台账、轻量状态机和见证通知协同服务。 */
public interface ISfSupplierWitnessPlanService
{
    Map<String, Object> selectMeta();

    List<SfSupplierWitnessPlan> selectList(SfSupplierWitnessPlan query);

    SfSupplierWitnessPlan selectById(Long planId);

    List<SfSupplierWitnessPlanLog> selectLogs(Long planId);

    int insert(SfSupplierWitnessPlan plan, String operName, Long userId);

    int copy(SfSupplierWitnessPlan plan, String operName, Long userId);

    int update(SfSupplierWitnessPlan plan, String operName, Long userId);

    int delete(Long[] planIds, String operName, Long userId);

    int issue(SfSupplierWitnessPlanActionRequest request, String operName, Long userId);

    int confirm(SfSupplierWitnessPlanActionRequest request, String operName, Long userId);

    int reject(SfSupplierWitnessPlanActionRequest request, String operName, Long userId);

    List<Map<String, Object>> selectComponentOptions(String keyword, String selectedValue, Integer pageNum,
            Integer pageSize);

    List<Map<String, Object>> selectProcessOptions(String componentName, String keyword, String selectedValue,
            Integer pageNum, Integer pageSize);

    List<Map<String, Object>> selectWitnessPointOptions(String componentName, String planProcess, String keyword,
            String selectedValue, Integer pageNum, Integer pageSize);

    void writeImportTemplate(HttpServletResponse response);

    Map<String, Object> importData(MultipartFile file, String operName, Long userId);

    void exportCurrentView(HttpServletResponse response, SfSupplierWitnessPlanCurrentViewExportRequest request);

    /** 锁定并验证待发通知单计划，供通知服务建立来源快照。 */
    SfSupplierWitnessPlan requireNoticeReadyForCreate(Long planId);

    /** 通知草稿插入后绑定当前通知并推进到待执行。 */
    void bindCreatedNotice(Long planId, Long noticeId, String noticeNo, String operName, Long userId);

    /** 通知首次提交后推进计划到执行中。 */
    void markNoticeSubmitted(SfWitnessNotice notice, String operName, Long userId);

    /** 通知完成后写回执行结果。 */
    void markNoticeCompleted(SfWitnessNotice notice, String operName, Long userId);

    /** 当前有效通知终止、作废或删除后释放编辑锁并回到待发通知单。 */
    void invalidateNotice(SfWitnessNotice notice, String reason, String operName, Long userId);
}

package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.system.domain.SfComponentPlan;
import com.liangyu.system.domain.SfComponentPlanDetail;
import com.liangyu.system.domain.vo.SfComponentPlanCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfComponentPlanExportRequest;

/**
 * 部套件计划 Service。
 *
 * 功能职责：封装月计划台账、工序明细、Excel 导入导出数据和字典校验业务。
 * 输入：页面查询条件、计划备注、明细表单、Excel 文件和当前操作人。
 * 输出：月计划、明细、导入结果或数据库影响行数。
 * 约束：计划年月每月唯一，明细唯一口径和工区字典校验在本层统一执行。
 *
 * @author codex
 */
public interface ISfComponentPlanService
{
    /**
     * 查询部套件计划元数据。
     *
     * @return 年月格式、Excel schema 和字典类型
     */
    Map<String, Object> selectComponentPlanMeta();

    List<SfComponentPlan> selectComponentPlanList(SfComponentPlan plan);

    SfComponentPlan selectComponentPlanById(Long planId);

    int updateComponentPlan(SfComponentPlan plan);

    int deleteComponentPlanByIds(Long[] planIds, String operName);

    List<SfComponentPlanDetail> selectComponentPlanDetailList(SfComponentPlanDetail detail);

    SfComponentPlanDetail selectComponentPlanDetailById(Long detailId);

    int updateComponentPlanDetail(SfComponentPlanDetail detail, String operName);

    int deleteComponentPlanDetailByIds(Long[] detailIds, String operName);

    Map<String, Object> importComponentPlan(MultipartFile file, String planMonth, boolean replace, String operName);

    /**
     * 下载部套件计划导入模板。
     *
     * @param response HTTP 响应
     */
    void writeImportTemplate(HttpServletResponse response);

    void exportComponentPlan(HttpServletResponse response, SfComponentPlanExportRequest request);

    /**
     * 按当前主列表或工序明细视图导出 Excel。
     *
     * @param response HTTP 响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    void exportCurrentView(HttpServletResponse response, SfComponentPlanCurrentViewExportRequest request);
}

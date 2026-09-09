package com.liangyu.system.service;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.system.domain.SfDispatchPlan;
import com.liangyu.system.domain.SfDispatchPlanDetail;
import com.liangyu.system.domain.vo.SfDispatchPlanCurrentViewExportRequest;
import com.liangyu.system.domain.vo.SfDispatchPlanExportRequest;

/**
 * 生产调度计划 Service。
 *
 * 功能职责：封装生产调度计划台账、制造作业计划明细、Excel 导入、复制草稿和软删除业务。
 * 输入：页面查询条件、台账/明细表单、Excel 文件、调度周期、纪要标题和当前操作人。
 * 输出：台账列表、明细列表、复制草稿、导入结果或数据库影响行数。
 * 约束：M-03 只维护前序计划数据，不创建见证计划、通知或现场执行记录。
 *
 * @author codex
 */
public interface ISfDispatchPlanService
{
    /**
     * 查询生产调度计划元数据。
     *
     * @return 状态选项、Excel schema 和字典类型
     */
    Map<String, Object> selectDispatchPlanMeta();

    /**
     * 下载包含制造作业计划及填写说明的导入模板。
     *
     * @param response HTTP 响应
     * @throws IOException 文件写出异常
     */
    void writeImportTemplate(HttpServletResponse response) throws IOException;

    List<SfDispatchPlan> selectDispatchPlanList(SfDispatchPlan plan);

    SfDispatchPlan selectDispatchPlanById(Long planId);

    int insertDispatchPlan(SfDispatchPlan plan, String operName);

    int updateDispatchPlan(SfDispatchPlan plan, String operName);

    SfDispatchPlan copyDispatchPlan(Long planId);

    int deleteDispatchPlanByIds(Long[] planIds, String operName);

    List<SfDispatchPlanDetail> selectDispatchPlanDetailList(SfDispatchPlanDetail detail);

    SfDispatchPlanDetail selectDispatchPlanDetailById(Long detailId);

    int updateDispatchPlanDetail(SfDispatchPlanDetail detail, String operName);

    int deleteDispatchPlanDetailByIds(Long[] detailIds, String operName);

    /**
     * 将单计划、多选计划或当前主表筛选结果导出为单个明细 Sheet。
     *
     * @param response HTTP 响应
     * @param request 导出参数
     */
    void exportDispatchPlan(HttpServletResponse response, SfDispatchPlanExportRequest request);

    /**
     * 按当前主列表或制造作业计划明细视图导出 Excel。
     *
     * @param response HTTP 响应
     * @param request 强类型当前视图请求
     */
    void exportCurrentView(HttpServletResponse response, SfDispatchPlanCurrentViewExportRequest request);

    Map<String, Object> importDispatchPlan(MultipartFile file, String planCycle, String meetingTitle, String operName);
}

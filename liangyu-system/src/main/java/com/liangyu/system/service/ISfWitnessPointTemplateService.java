package com.liangyu.system.service;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.vo.SfWitnessPointTemplateCurrentViewExportRequest;

/**
 * 见证点模板明细 Service。
 *
 * 功能职责：封装见证点模板明细的查询、保存、批量删除和导入校验。
 * 输入：页面表单、筛选条件、Excel 解析结果和当前操作人。
 * 输出：模板明细数据、数据库影响行数或导入结果提示。
 * 约束：产品类型、是否核电、工区、部件名称、见证点和作业计划工序必须保持唯一。
 *
 * @author codex
 */
public interface ISfWitnessPointTemplateService
{
    /**
     * 查询见证点模板模块元数据。
     *
     * @return Excel、唯一口径、字典和数值范围元数据
     */
    Map<String, Object> selectWitnessPointTemplateMeta();

    /** 按产品类型远程分页查询当前菜单全部启用工序，产品已有模板关联工序优先，支持按名称或编码搜索。 */
    List<Map<String, Object>> selectProductProcessOptions(String productType, String keyword, Integer pageNum,
            Integer pageSize, String selectedValue);

    /**
     * 下载与导入解析共用 schema 的 Excel 模板。
     *
     * @param response HTTP 响应
     * @throws IOException 文件写出异常
     */
    void writeImportTemplate(HttpServletResponse response) throws IOException;

    /**
     * 查询见证点模板明细列表。
     *
     * @param template 查询条件
     * @return 见证点模板明细列表
     */
    List<SfWitnessPointTemplate> selectWitnessPointTemplateList(SfWitnessPointTemplate template);

    /**
     * 按当前最终可见列导出全部匹配或所选见证点模板。
     *
     * @param query 数据库筛选载体
     * @param response HTTP响应
     * @param request 当前视图、范围、筛选和排序参数
     */
    void exportCurrentView(SfWitnessPointTemplate query, HttpServletResponse response,
            SfWitnessPointTemplateCurrentViewExportRequest request);

    /**
     * 根据ID查询见证点模板明细。
     *
     * @param templateId 模板明细ID
     * @return 见证点模板明细
     */
    SfWitnessPointTemplate selectWitnessPointTemplateById(Long templateId);

    /**
     * 新增见证点模板明细。
     *
     * @param template 见证点模板明细
     * @return 数据库影响行数
     */
    int insertWitnessPointTemplate(SfWitnessPointTemplate template);

    /**
     * 修改见证点模板明细。
     *
     * @param template 见证点模板明细
     * @return 数据库影响行数
     */
    int updateWitnessPointTemplate(SfWitnessPointTemplate template);

    /**
     * 批量删除见证点模板明细。
     *
     * @param templateIds 模板明细ID数组
     * @return 数据库影响行数
     */
    int deleteWitnessPointTemplateByIds(Long[] templateIds);

    /**
     * 导入见证点模板明细。
     *
     * @param file Excel 文件
     * @param operName 操作人
     * @return 导入结果统计和错误明细
     */
    Map<String, Object> importWitnessPointTemplate(MultipartFile file, String operName);

    /** 预校验或确认同一文件；令牌只授权本批已展示的见证点、作业计划工序。 */
    Map<String, Object> importWitnessPointTemplate(MultipartFile file, String operName, String confirmationToken);

    /**
     * 检查唯一口径是否未被占用。
     *
     * @param template 待检查模板明细
     * @return true 表示唯一，false 表示重复
     */
    boolean checkMatchKeyUnique(SfWitnessPointTemplate template);
}

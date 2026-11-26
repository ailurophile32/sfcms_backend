package com.liangyu.system.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfWitnessPointTemplate;

/**
 * 见证点模板明细 Mapper。
 *
 * 功能职责：提供见证点模板明细的查询、新增、修改、删除和唯一口径检查。
 * 输入：模板明细实体、模板明细ID或ID数组。
 * 输出：模板明细实体、模板明细列表或数据库影响行数。
 * 约束：不在 Mapper 层组装业务错误信息，唯一口径解释由 Service 层处理。
 *
 * @author codex
 */
public interface SfWitnessPointTemplateMapper
{
    /**
     * 查询见证点模板页面可用的业务字典选项。
     *
     * 输入：页面菜单 ID 和固定的业务字典类型集合。
     * 输出：按字典类型标识的启用字典项，供页面元数据接口分组。
     * 约束：仅返回当前菜单直接关联或通过字典引用关联的字典项。
     */
    List<Map<String, Object>> selectWitnessPointTemplateMetaOptions(@Param("menuId") Long menuId,
            @Param("dictTypes") List<String> dictTypes);

    /** 按关键词限量查询见证点模板已有产品类型去重选项，并优先返回当前选中项。 */
    List<Map<String, Object>> selectTemplateProductTypeOptions(@Param("keyword") String keyword,
            @Param("selectedValue") String selectedValue, @Param("pageSize") Integer pageSize,
            @Param("offset") Long offset);

    /** 精确检查产品类型是否仍存在于有效见证点模板中。 */
    int countActiveTemplatesByProductType(@Param("productType") String productType);

    /** 按产品类型查询全部有效模板，供监造协议来源选择独立见证点。 */
    List<SfWitnessPointTemplate> selectTemplatesByProductType(@Param("productType") String productType);

    /** 查询有效模板中的产品类型原始值，供监造协议候选按业务文本归一化后定位模板。 */
    List<String> selectActiveTemplateProductTypes();

    /** 来源产品、部件和原始工序必须完整匹配有效核电模板，不放宽缺失条件。 */
    List<SfWitnessPointTemplate> selectNuclearTemplatesByProductTypeAndProcess(
            @Param("productType") String productType, @Param("componentName") String componentName,
            @Param("process") String process);

    /**
     * 查询见证点模板明细列表。
     *
     * @param template 查询条件
     * @return 见证点模板明细列表
     */
    List<SfWitnessPointTemplate> selectWitnessPointTemplateList(SfWitnessPointTemplate template);

    /**
     * 根据ID查询见证点模板明细。
     *
     * @param templateId 模板明细ID
     * @return 见证点模板明细
     */
    SfWitnessPointTemplate selectWitnessPointTemplateById(Long templateId);

    /**
     * 根据唯一口径查询见证点模板明细。
     *
     * @param template 唯一口径字段
     * @return 见证点模板明细
     */
    SfWitnessPointTemplate selectWitnessPointTemplateByMatchKey(SfWitnessPointTemplate template);

    /** 按部件和工序查询模板见证点候选，用于质量计划来源创建时唯一命中后回填见证点。 */
    List<SfWitnessPointTemplate> selectTemplateWitnessPointCandidatesByComponentProcess(
            @Param("componentName") String componentName, @Param("planProcessValue") String planProcessValue,
            @Param("planProcessName") String planProcessName);

    /** 查询启用模板中的工区去重选项。 */
    List<SfWitnessPointTemplate> selectTemplateWorkAreaOptions();

    /** 按关键词限量查询启用模板中的部件去重数据，并优先返回当前选中项。 */
    List<SfWitnessPointTemplate> selectTemplateComponentOptions(@Param("keyword") String keyword,
            @Param("selectedValue") String selectedValue, @Param("pageSize") Integer pageSize,
            @Param("offset") Long offset);

    /** 按工区和部件查询启用模板中的工序去重选项。 */
    List<SfWitnessPointTemplate> selectTemplateProcessOptions(@Param("workArea") String workArea,
            @Param("componentName") String componentName);

    /** 按部件、字典值和当前选中项限量查询启用模板中的工区-工序组合。 */
    List<SfWitnessPointTemplate> selectTemplateProcessOptionsByComponent(@Param("componentName") String componentName,
            @Param("workArea") String workArea, @Param("optionValues") List<String> optionValues,
            @Param("selectedValue") String selectedValue, @Param("pageSize") Integer pageSize,
            @Param("offset") Long offset);

    /** 按部件、工序、字典值和当前选中项限量查询启用模板中的见证点候选。 */
    List<SfWitnessPointTemplate> selectTemplateWitnessPointOptions(@Param("workArea") String workArea,
            @Param("componentName") String componentName, @Param("planProcess") String planProcess,
            @Param("optionValues") List<String> optionValues, @Param("selectedValue") String selectedValue,
            @Param("pageSize") Integer pageSize, @Param("offset") Long offset);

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
}

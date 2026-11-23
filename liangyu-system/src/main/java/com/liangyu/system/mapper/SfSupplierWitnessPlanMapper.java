package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlanLog;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;

/** 供方见证计划台账、状态及不可变日志的数据访问接口。 */
public interface SfSupplierWitnessPlanMapper
{
    List<SfSupplierWitnessPlan> selectSupplierWitnessPlanList(SfSupplierWitnessPlan plan);

    List<Map<String, Object>> selectLinkedWorkContacts(@Param("planId") Long planId);

    SfSupplierWitnessPlan selectSupplierWitnessPlanById(Long planId);

    SfSupplierWitnessPlan selectSupplierWitnessPlanByIdForUpdate(Long planId);

    SfSupplierWitnessPlan selectSupplierWitnessPlanByActiveKey(String activeKey);

    /** 复用有效记录工号索引，四字段规范化比较由服务层完成。 */
    List<SfSupplierWitnessPlan> selectActiveSupplierWitnessPlansByJobNo(String jobNo);

    int insertSupplierWitnessPlan(SfSupplierWitnessPlan plan);

    /** 使用 version 条件更新全部可编辑业务字段。 */
    int updateSupplierWitnessPlan(SfSupplierWitnessPlan plan);

    int updateSupplierWitnessPlanState(SfSupplierWitnessPlan plan);

    int softDeleteSupplierWitnessPlan(@Param("planId") Long planId, @Param("version") Integer version,
            @Param("updateBy") String updateBy);

    int insertSupplierWitnessPlanLog(SfSupplierWitnessPlanLog log);

    List<SfSupplierWitnessPlanLog> selectSupplierWitnessPlanLogs(Long planId);

    int countTemplateMatch(@Param("componentName") String componentName,
            @Param("planProcess") String planProcess, @Param("witnessPoint") String witnessPoint);

    List<Map<String, Object>> selectComponentOptions(@Param("keyword") String keyword,
            @Param("selectedValue") String selectedValue, @Param("pageSize") Integer pageSize,
            @Param("offset") Long offset);

    List<Map<String, Object>> selectProcessOptions(@Param("componentName") String componentName,
            @Param("keyword") String keyword, @Param("selectedValue") String selectedValue,
            @Param("pageSize") Integer pageSize, @Param("offset") Long offset);

    List<Map<String, Object>> selectWitnessPointOptions(@Param("componentName") String componentName,
            @Param("planProcess") String planProcess, @Param("keyword") String keyword,
            @Param("selectedValue") String selectedValue, @Param("pageSize") Integer pageSize,
            @Param("offset") Long offset);
}

package com.liangyu.system.mapper;

import com.liangyu.system.domain.SfWitnessNoticeExportAliasConfig;
import java.util.List;
import org.apache.ibatis.annotations.Param;

/** 固定三类全局导出配置的数据访问；只在弹窗的专用保存入口写入。 */
public interface SfWitnessNoticeExportAliasConfigMapper
{
    List<SfWitnessNoticeExportAliasConfig> selectAll();

    SfWitnessNoticeExportAliasConfig selectByType(@Param("templateType") int templateType);

    int insertIfAbsent(@Param("templateType") int templateType, @Param("userId") Long userId);

    int updateAliases(@Param("templateType") int templateType, @Param("aliasesJson") String aliasesJson,
            @Param("expectedVersion") int expectedVersion, @Param("userId") Long userId);
}

package com.liangyu.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfStandardProcessTemplate;

/** 标准工序模板持久化，所有业务读取和更改限定有效记录。 */
public interface SfStandardProcessTemplateMapper
{
    List<SfStandardProcessTemplate> selectList(SfStandardProcessTemplate query);
    SfStandardProcessTemplate selectById(Long id);
    Long selectDuplicateId(SfStandardProcessTemplate record);
    int insert(SfStandardProcessTemplate record);
    int insertIncremental(@Param("rows") List<SfStandardProcessTemplate> rows);
    int update(SfStandardProcessTemplate record);
    int deleteByIds(@Param("ids") Long[] ids, @Param("userId") Long userId, @Param("username") String username);
}

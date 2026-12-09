package com.liangyu.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SfStandardProcessTemplate;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.dto.SfStandardProcessTemplateSync.*;

/** 固定来源、字典及快照更新；不修改字典value，不更新标准库。 */
public interface SfStandardProcessTemplateSyncMapper
{
    List<SfWitnessPointTemplate> selectSources();
    List<SfStandardProcessTemplate> selectStandards();
    List<Dictionary> selectDictionaries();
    List<DictionaryUse> selectDictionaryUses();
    void lockForSync();
    int stageTemplateNames(@Param("ids") List<Long> ids, @Param("prefix") String prefix);
    int updateTemplates(@Param("rows") List<RowChange> rows, @Param("userId") Long userId, @Param("username") String username);
    int updateDictionaryLabels(@Param("rows") List<DictionaryChange> rows, @Param("userId") Long userId, @Param("username") String username);
    int touchDictionaryTypes(@Param("ids") List<Long> ids, @Param("userId") Long userId, @Param("username") String username);
}

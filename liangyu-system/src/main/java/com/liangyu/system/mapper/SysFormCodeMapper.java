package com.liangyu.system.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import com.liangyu.system.domain.SysFormCode;

public interface SysFormCodeMapper
{
    List<SysFormCode> selectFormCodeList(SysFormCode formCode);

    SysFormCode selectFormCodeById(Long ruleId);

    SysFormCode selectFormCodeByRuleCode(String ruleCode);

    SysFormCode selectEnabledFormCodeByFormType(@Param("formType") Integer formType, @Param("excludeRuleId") Long excludeRuleId);

    SysFormCode selectEnabledFormCodeByFormTypeForUpdate(@Param("formType") Integer formType);

    int insertFormCode(SysFormCode formCode);

    int updateFormCode(SysFormCode formCode);

    int updateFormCodeStatus(@Param("ruleIds") Long[] ruleIds, @Param("status") String status, @Param("updateBy") String updateBy);

    int deleteFormCodeByIds(Long[] ruleIds);
}

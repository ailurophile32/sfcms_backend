package com.liangyu.system.service;

import java.util.List;
import java.util.Map;
import com.liangyu.system.domain.SysFormCode;

public interface ISysFormCodeService
{
    List<SysFormCode> selectFormCodeList(SysFormCode formCode);

    SysFormCode selectFormCodeById(Long ruleId);

    List<Map<String, Object>> selectFormTypeOptions();

    int insertFormCode(SysFormCode formCode);

    int updateFormCode(SysFormCode formCode);

    int updateFormCodeStatus(Long[] ruleIds, String status, String updateBy);

    int deleteFormCodeByIds(Long[] ruleIds);

    String preview(SysFormCode formCode);

    String nextCode(Integer formType, String updateBy);
}

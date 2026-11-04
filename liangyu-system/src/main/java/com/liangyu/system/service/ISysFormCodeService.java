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

    /** 在当前事务内锁定最新规则，一次分配整批连续编号；失败时与业务写入一起回滚。 */
    List<String> nextCodes(Integer formType, int count, String updateBy);
}

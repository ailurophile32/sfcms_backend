package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.mapper.SfSupervisionAgreementMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 监造协议台账软删除恢复回归测试。
 *
 * 功能职责：验证手工新增和 Excel 导入恢复原台账ID，并保留独立维护的附件引用。
 * 输入：模拟台账 Mapper、分解状态字典和业务数据。
 * 输出：恢复调用、附件和导入统计断言。
 * 约束：不连接数据库、不调用文件服务。
 */
class SfSupervisionAgreementServiceImplTest
{
    private SfSupervisionAgreementServiceImpl service;

    private SfSupervisionAgreementMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfSupervisionAgreementServiceImpl();
        mapper = mock(SfSupervisionAgreementMapper.class);
        ISfDictDataService dictService = mock(ISfDictDataService.class);
        setField("agreementMapper", mapper);
        setField("dictDataService", dictService);
        when(dictService.selectDictDataByType(anyLong(), eq("sf_decompose_status")))
            .thenReturn(List.of(dict("未分解", "0")));
    }

    @Test
    void manualAddRestoresDeletedRecordAndPreservesAttachments()
    {
        when(mapper.selectSupervisionAgreementByFactoryJobNoCapacityForRestore("GJ-001"))
            .thenReturn(deletedAgreement());
        when(mapper.restoreSupervisionAgreement(org.mockito.ArgumentMatchers.any())).thenReturn(1);

        SfSupervisionAgreement input = inputAgreement();
        input.setCreateBy("tester");
        assertEquals(1, service.insertSupervisionAgreement(input));

        ArgumentCaptor<SfSupervisionAgreement> captor = ArgumentCaptor.forClass(SfSupervisionAgreement.class);
        verify(mapper).restoreSupervisionAgreement(captor.capture());
        assertEquals(9L, captor.getValue().getAgreementId());
        assertEquals("tester", captor.getValue().getUpdateBy());
        assertEquals("[{\"name\":\"协议.pdf\"}]", captor.getValue().getAttachmentJson());
    }

    @Test
    void importRestoresDeletedRecordAsUpdate()
    {
        when(mapper.selectSupervisionAgreementByFactoryJobNoCapacityForRestore("GJ-001"))
            .thenReturn(deletedAgreement());

        Map<String, Object> result = service.importSupervisionAgreement(List.of(inputAgreement()), "tester");

        assertEquals(1, result.get("success"));
        assertEquals(1, result.get("updated"));
        verify(mapper).restoreSupervisionAgreement(org.mockito.ArgumentMatchers.any());
    }

    private SfSupervisionAgreement inputAgreement()
    {
        SfSupervisionAgreement agreement = new SfSupervisionAgreement();
        agreement.setFactoryJobNoCapacity("GJ-001");
        agreement.setProjectName("项目A");
        agreement.setDecomposeStatus("0");
        agreement.setHasAbWitness("N");
        agreement.setRemindStatus("0");
        return agreement;
    }

    private SfSupervisionAgreement deletedAgreement()
    {
        SfSupervisionAgreement agreement = inputAgreement();
        agreement.setAgreementId(9L);
        agreement.setDelFlag("2");
        agreement.setAttachmentJson("[{\"name\":\"协议.pdf\"}]");
        return agreement;
    }

    private SfDictData dict(String label, String value)
    {
        SfDictData dict = new SfDictData();
        dict.setDictLabel(label);
        dict.setDictValue(value);
        dict.setStatus("0");
        return dict;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfSupervisionAgreementServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}

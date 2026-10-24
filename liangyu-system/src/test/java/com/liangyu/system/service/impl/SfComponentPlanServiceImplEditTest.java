package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Proxy;
import java.sql.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.system.domain.SfComponentPlanDetail;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.mapper.SfComponentPlanMapper;
import com.liangyu.system.service.ISfDictDataService;

/** 部套件计划明细编辑服务测试。 */
class SfComponentPlanServiceImplEditTest
{
    @Test
    void unchangedHistoricalProcessDoesNotRequireActiveDictionaryEntry()
    {
        SfComponentPlanDetail oldDetail = detail("TEST-WITNESS-MATCH-20261021");
        oldDetail.setPlanId(12L);
        oldDetail.setProcessValue("historical-process");
        AtomicReference<SfComponentPlanDetail> updatedDetail = new AtomicReference<>();

        SfComponentPlanMapper mapper = (SfComponentPlanMapper) Proxy.newProxyInstance(
            SfComponentPlanMapper.class.getClassLoader(),
            new Class<?>[] { SfComponentPlanMapper.class },
            (proxy, method, args) -> switch (method.getName())
            {
                case "selectComponentPlanDetailById", "selectComponentPlanDetailByUniqueKeyForRestore" -> oldDetail;
                case "updateComponentPlanDetail" -> {
                    updatedDetail.set((SfComponentPlanDetail) args[0]);
                    yield 1;
                }
                case "refreshComponentPlanStats" -> 1;
                default -> throw new UnsupportedOperationException(method.getName());
            });

        ISfDictDataService dictService = (ISfDictDataService) Proxy.newProxyInstance(
            ISfDictDataService.class.getClassLoader(),
            new Class<?>[] { ISfDictDataService.class },
            (proxy, method, args) -> {
                if (!"selectDictDataByDictType".equals(method.getName()))
                {
                    throw new UnsupportedOperationException(method.getName());
                }
                assertEquals("work_area", args[0]);
                SfDictData workArea = new SfDictData();
                workArea.setDictLabel("电装");
                workArea.setDictValue("3");
                workArea.setStatus("0");
                return List.of(workArea);
            });

        SfComponentPlanServiceImpl service = new SfComponentPlanServiceImpl();
        ReflectionTestUtils.setField(service, "componentPlanMapper", mapper);
        ReflectionTestUtils.setField(service, "dictDataService", dictService);

        SfComponentPlanDetail request = detail("验收图号-20261022-1534");
        assertEquals(1, service.updateComponentPlanDetail(request, "tester"));
        assertEquals("historical-process", updatedDetail.get().getProcessValue());
        assertEquals("转子嵌线烘压敲中间槽锲", updatedDetail.get().getProcessName());
        assertEquals("验收图号-20261022-1534", updatedDetail.get().getRefDrawingNo());
    }

    private SfComponentPlanDetail detail(String refDrawingNo)
    {
        SfComponentPlanDetail detail = new SfComponentPlanDetail();
        detail.setDetailId(168L);
        detail.setJobNo("QA20261020IMP01");
        detail.setProductType("100万(临港)滑环轴");
        detail.setRefDrawingNo(refDrawingNo);
        detail.setComponentName("转子装配");
        detail.setProcessName("转子嵌线烘压敲中间槽锲");
        detail.setStartDate(Date.valueOf("2026-10-26"));
        detail.setFinishDate(Date.valueOf("2026-11-08"));
        detail.setWorkArea("3");
        detail.setRemark("WITNESS_MATCH_DEMO_20261021");
        return detail;
    }
}

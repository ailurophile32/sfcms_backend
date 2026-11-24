package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 核电来源序号只读快照，历史读取不产生补写。 */
class NuclearWitnessSnapshotTest
{
    @Test void legacyFactoryAndSupplierSourcesPopulateOnlyTheNewNotice()
    {
        var service=new SfWitnessNoticeServiceImpl();var mapper=mock(SfWitnessNoticeMapper.class);
        ReflectionTestUtils.setField(service,"witnessNoticeMapper",mapper);
        var factory=new SfInternalWitnessPlan();factory.setSourceType(0);factory.setSourcePlanId(5L);
        factory.setSourceRowKey("5:qualityRows:stable:B:unmatched:W");
        when(mapper.selectNuclearPlanFormJson(5L)).thenReturn("{\"qualityRows\":[{\"id\":\"stable\",\"no\":\"1.10.2\"}]}");
        var notice=new SfWitnessNotice();ReflectionTestUtils.invokeMethod(service,"applySource",notice,factory);
        assertEquals("1.10.2",notice.getSerialNo());assertNull(factory.getSerialNo());
        factory.setSerialNo("old-handwritten");
        ReflectionTestUtils.invokeMethod(service,"applySource",notice,factory);
        assertEquals("1.10.2",notice.getSerialNo());assertEquals("old-handwritten",factory.getSerialNo());
        factory.setSourceType(2);
        ReflectionTestUtils.invokeMethod(service,"applySource",notice,factory);
        assertNull(notice.getSerialNo());assertEquals("old-handwritten",factory.getSerialNo());
        var supplier=new SfSupplierWitnessPlan();supplier.setSourcePlanId(6L);
        supplier.setSourceSnapshotJson("{\"sourceRow\":{\"no\":\"1.2.3\"}}");
        SfWitnessNotice supplied=ReflectionTestUtils.invokeMethod(service,"inheritSupplierSource",supplier);
        assertEquals("1.2.3",supplied.getSerialNo());assertNull(supplier.getSerialNo());
        verify(mapper,never()).updateWitnessNotice(any());
    }

    @Test void ordinaryNoticeSaveIgnoresForgedOrMissingSerialNumber()
    {
        var service=new SfWitnessNoticeServiceImpl();var old=new SfWitnessNotice();old.setNoticeId(1L);old.setSerialNo("1.2");old.setStage(0);
        for(String forged:new String[]{"999",null})
        {
            var incoming=new SfWitnessNotice();incoming.setSerialNo(forged);
            ReflectionTestUtils.invokeMethod(service,"mergeStableFields",incoming,old);
            assertEquals("1.2",incoming.getSerialNo());
        }
    }

    @Test void supplierCopyClearsTheSourceAndItsSequenceInTheServiceBoundary()
    {
        var source=new SfSupplierWitnessPlan();source.setJobNo("JOB");source.setSourcePlanId(5L);
        source.setSourceRowKey("row");source.setSourceSnapshotJson("{}");source.setSerialNo("1.2");
        ReflectionTestUtils.invokeMethod(new SfSupplierWitnessPlanServiceImpl(),"prepareCopyFields",source);
        assertNull(source.getSourcePlanId());assertNull(source.getSourceRowKey());
        assertNull(source.getSourceSnapshotJson());assertNull(source.getSerialNo());
    }
}

package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.liangyu.system.domain.SfSupplierWitnessPlan;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISysFormCodeService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 新供方通知固定核电，旧通知分类不借保存动作迁移。 */
class SupplierWitnessNoticeProductTypeTest
{
    @ParameterizedTest @NullSource @ValueSource(ints = {0, 1})
    void supplierSourceAlwaysInitializesNuclearNotice(Integer sourceNuclear)
    {
        var source = new SfSupplierWitnessPlan();
        source.setIsNuclear(sourceNuclear); source.setProductType("实际产品型号");
        SfWitnessNotice notice = ReflectionTestUtils.invokeMethod(new SfWitnessNoticeServiceImpl(), "inheritSupplierSource", source);
        assertEquals(1, notice.getProductType());
        assertEquals(1, notice.getIsNuclear());
        assertEquals("实际产品型号", notice.getSourceProductType());
    }

    @Test void copyOfHistoricalRegularSupplierNoticeIsNuclearWithoutChangingOriginal()
    {
        var service = spy(new SfWitnessNoticeServiceImpl());
        var mapper = mock(SfWitnessNoticeMapper.class);
        var codes = mock(ISysFormCodeService.class);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", mapper);
        ReflectionTestUtils.setField(service, "formCodeService", codes);
        var old = new SfWitnessNotice(); old.setNoticeId(10L); old.setCategoryType(1); old.setProductType(0);
        old.setPlanProcess("历史工序");
        when(mapper.selectWitnessNoticeById(10L)).thenReturn(old);
        when(codes.nextCode(any(), anyString())).thenReturn("SUP-NEW");
        var inserted = new java.util.concurrent.atomic.AtomicReference<SfWitnessNotice>();
        when(mapper.insertWitnessNotice(any())).thenAnswer(call -> {
            SfWitnessNotice copy = call.getArgument(0); copy.setNoticeId(20L); inserted.set(copy); return 1;
        });
        doAnswer(call -> inserted.get()).when(service).selectWitnessNoticeById(20L, 1L);
        var copy = service.copyWitnessNotice(10L, "operator", 1L);
        assertEquals(1, copy.getProductType()); assertEquals(1, copy.getIsNuclear());
        assertEquals(0, old.getProductType());
        assertEquals("", copy.getPlanProcess());
        assertEquals("历史工序", old.getPlanProcess());
    }

    @ParameterizedTest @NullSource @ValueSource(ints = {0, 1})
    void savedSupplierClassificationCannotBeOverwrittenIncludingLegacyNull(Integer previous)
    {
        var old = new SfWitnessNotice(); old.setCategoryType(1); old.setProductType(previous);
        var incoming = new SfWitnessNotice(); incoming.setProductType(previous == null ? 1 : 1 - previous);
        ReflectionTestUtils.invokeMethod(new SfWitnessNoticeServiceImpl(), "mergeStableFields", incoming, old);
        assertEquals(previous, incoming.getProductType());
    }
}

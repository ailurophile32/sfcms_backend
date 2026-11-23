package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.enums.SfWitnessNoticeStatus;
import com.liangyu.system.mapper.SfWitnessNoticeMapper;
import com.liangyu.system.service.ISysWorkflowInstanceService;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

/** 第一行分类为唯一依据，覆盖冲突旧值、来源身份及复制后再次保存的兼容派生。 */
class SfWitnessNoticeClassificationTest
{
    private final SfWitnessNoticeServiceImpl service = new SfWitnessNoticeServiceImpl();

    @ParameterizedTest
    @CsvSource({"0,0", "0,1", "1,0", "1,1"})
    void normalizeAndReadIgnoreConflictingFlagsAndSource(int category, int product)
    {
        SfWitnessNotice notice = conflictingNotice(category, product);
        // 真实来源与选定分类可以不同，派生不能更换或覆盖来源身份。
        notice.setInternalPlanId(category == 1 ? 8L : null);
        notice.setSupplierPlanId(category == 0 ? 9L : null);
        ReflectionTestUtils.invokeMethod(service, "normalize", notice);
        assertFlags(notice, category, product);
        assertEquals(category == 1 ? 8L : null, notice.getInternalPlanId());
        assertEquals(category == 0 ? 9L : null, notice.getSupplierPlanId());

        notice.setIsNuclear(1 - product);
        notice.setSupplierWitness(1 - category);
        ReflectionTestUtils.invokeMethod(service, "fillLabels", notice, Map.of());
        assertFlags(notice, category, product);
        assertEquals(product == 1 ? "是" : "否", notice.getIsNuclearLabel());
    }

    @ParameterizedTest
    @CsvSource({"0,0", "0,1", "1,0", "1,1"})
    void copyPreservesClassificationAndSavedNoticeCannotSwitchScope(int category, int product)
    {
        SfWitnessNotice copy = new SfWitnessNotice();
        ReflectionTestUtils.invokeMethod(service, "copyEditableFields", copy, conflictingNotice(category, product));
        ReflectionTestUtils.invokeMethod(service, "normalize", copy);
        assertFlags(copy, category, product);

        SfWitnessNoticeMapper mapper = mock(SfWitnessNoticeMapper.class);
        ReflectionTestUtils.setField(service, "witnessNoticeMapper", mapper);
        SfWitnessNotice stored = conflictingNotice(category, product);
        stored.setNoticeId(5L);
        copy.setNoticeId(5L);
        when(mapper.selectWitnessNoticeById(5L)).thenReturn(stored);
        when(mapper.selectWitnessNoticeByIdForUpdate(5L)).thenReturn(stored);
        when(mapper.updateWitnessNotice(copy)).thenReturn(1);
        copy.setCategoryType(1 - category);
        copy.setProductType(1 - product);
        assertEquals(1, service.updateWitnessNotice(copy, "tester", 1L, true));
        verify(mapper).updateWitnessNotice(copy);
        assertFlags(copy, category, category == 1 ? product : 1 - product);
    }

    @Test
    void incompleteDraftCannotRecoverFlagsFromOldValues()
    {
        SfWitnessNotice draft = new SfWitnessNotice();
        draft.setIsNuclear(1);
        draft.setSupplierWitness(1);
        ReflectionTestUtils.invokeMethod(service, "normalize", draft);
        assertEquals(0, draft.getIsNuclear());
        assertEquals(0, draft.getSupplierWitness());
    }

    @ParameterizedTest
    @CsvSource({"0,0", "0,1", "1,0", "1,1"})
    void batchEntryPreservesStoredScopeAndAcceptsProductType(int category, int product)
    {
        SfWitnessNotice stored = conflictingNotice(1 - category, 1 - product);
        stored.setWorkflowInstanceId(1L);
        ReflectionTestUtils.setField(service, "workflowInstanceService", mock(ISysWorkflowInstanceService.class));
        SfWitnessNotice common = conflictingNotice(category, product);
        SfWitnessNotice result = ReflectionTestUtils.invokeMethod(service, "batchPayload",
                stored, common, common, stored, 1L);
        ReflectionTestUtils.invokeMethod(service, "normalize", result);
        assertFlags(result, 1 - category, product);
        assertFalse(result.getInternalPlanId() != null || result.getSupplierPlanId() != null);
    }

    private SfWitnessNotice conflictingNotice(int category, int product)
    {
        SfWitnessNotice notice = new SfWitnessNotice();
        notice.setCategoryType(category);
        notice.setProductType(product);
        notice.setIsNuclear(1 - product);
        notice.setSupplierWitness(1 - category);
        notice.setStatus(SfWitnessNoticeStatus.DRAFT.getCode());
        return notice;
    }

    private void assertFlags(SfWitnessNotice notice, int category, int product)
    {
        assertEquals(category, notice.getCategoryType());
        assertEquals(product, notice.getProductType());
        assertEquals(product, notice.getIsNuclear());
        assertEquals(category, notice.getSupplierWitness());
    }
}

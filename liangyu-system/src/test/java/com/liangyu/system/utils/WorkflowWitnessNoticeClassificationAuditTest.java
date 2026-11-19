package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alibaba.fastjson2.JSON;
import com.liangyu.system.domain.SfWitnessNotice;
import com.liangyu.system.domain.vo.WorkflowFormFieldChange;
import com.liangyu.system.enums.BusinessFormKey;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** 通知分类审计只记录第一行，旧派生值冲突不能产生虚假的人工变更。 */
class WorkflowWitnessNoticeClassificationAuditTest
{
    @Test
    void captureExcludesDerivedFlags()
    {
        var notice = new SfWitnessNotice();
        notice.setProductType(1);
        notice.setCategoryType(1);
        notice.setIsNuclear(0);
        notice.setSupplierWitness(0);
        var snapshot = WorkflowBusinessFormAudit.capture(notice);
        assertEquals(1, snapshot.getInteger("productType"));
        assertEquals(1, snapshot.getInteger("categoryType"));
        assertFalse(snapshot.containsKey("isNuclear"));
        assertFalse(snapshot.containsKey("supplierWitness"));
    }

    @Test
    void historicalSnapshotsOnlyReportFirstRowChanges()
    {
        var before = JSON.parseObject("{\"productType\":0,\"categoryType\":0,\"isNuclear\":1,\"supplierWitness\":1}");
        var after = JSON.parseObject("{\"productType\":1,\"categoryType\":1,\"isNuclear\":0,\"supplierWitness\":0}");
        var changes = WorkflowBusinessFormAudit.diff(BusinessFormKey.WITNESS_NOTICE, before, after);
        assertEquals(Set.of("productType", "categoryType"), changes.stream()
                .map(WorkflowFormFieldChange::getField).collect(Collectors.toSet()));
        after.put("productType", 0);
        after.put("categoryType", 0);
        assertTrue(WorkflowBusinessFormAudit.diff(BusinessFormKey.WITNESS_NOTICE, before, after).isEmpty());
    }
    @Test
    void sameNameProjectManagerReselectionStillRecordsStableUserIdChange()
    {
        for (var form : new BusinessFormKey[]{BusinessFormKey.WITNESS_NOTICE, BusinessFormKey.SUPPLIER_WITNESS_NOTICE})
        {
            var before = JSON.parseObject("{\"form\":{\"projectManagerUserId\":7,\"projectManagerUserName\":\"同名经理\"}}");
            var after = JSON.parseObject("{\"form\":{\"projectManagerUserId\":8,\"projectManagerUserName\":\"同名经理\"}}");
            var changes = WorkflowBusinessFormAudit.diff(form, before, after);
            assertTrue(changes.stream().anyMatch(change -> "form.projectManagerUserId".equals(change.getField())));
        }
    }

}

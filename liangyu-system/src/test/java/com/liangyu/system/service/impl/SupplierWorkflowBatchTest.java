package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.mapper.SysWorkflowInstanceMapper;
import com.liangyu.system.mapper.SysWorkflowLogMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.mapper.SysWorkflowConfigMapper;
import com.liangyu.system.mapper.SysWorkflowConfigSnapshotMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.mapper.SysNotificationMapper;
import com.liangyu.system.mapper.SysWorkflowMessageMapper;
import com.liangyu.system.utils.WitnessNoticeBatchContext;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class SupplierWorkflowBatchTest
{
    @ParameterizedTest @ValueSource(ints = {4, 8, 1})
    void noticeWriteContextAcceptsBothNoticeFormsAndRejectsOtherBusiness(int formKey)
    {
        var instances = mock(SysWorkflowInstanceMapper.class);
        var service = new SysWorkflowInstanceServiceImpl(mock(SysWorkflowConfigMapper.class), instances,
                mock(SysWorkflowConfigSnapshotMapper.class), mock(SysUserMapper.class), mock(SysDeptMapper.class),
                mock(SysWorkflowTaskMapper.class), mock(SysWorkflowLogMapper.class),
                mock(SysNotificationMapper.class), mock(SysWorkflowMessageMapper.class));
        var instance = new SysWorkflowInstance(); instance.setInstanceId(100L); instance.setFormKey(formKey);
        instance.setConfigSnapshot("{\"nodes\":[{\"nodeCode\":\"ENTRY\",\"type\":0}]}");
        when(instances.selectWorkflowInstancesByIdsForUpdate(anyList())).thenReturn(List.of(instance));
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try
        {
            java.util.function.Supplier<String> operation = () -> WitnessNoticeBatchContext.run(() ->
                    service.withWorkflowWriteBatch(List.of(100L), () -> "saved"));
            if (formKey == 1) assertThrows(ServiceException.class, operation::get);
            else assertEquals("saved", operation.get());
        }
        finally { TransactionSynchronizationManager.clear(); }
    }
}

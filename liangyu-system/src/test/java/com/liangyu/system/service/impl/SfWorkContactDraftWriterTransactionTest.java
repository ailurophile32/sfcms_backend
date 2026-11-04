package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.service.ISysFormCodeService;

/**
 * 工作联系单草稿事务写入器代理测试。
 *
 * 功能职责：验证 Spring 事务代理在批量写入回执不完整时执行回滚而非提交。
 * 输入：两条已校验草稿、不完整写入回执和模拟事务管理器。
 * 输出：事务管理器回滚调用。
 * 约束：不连接外部数据库，仅验证真实 Spring 事务拦截边界。
 */
class SfWorkContactDraftWriterTransactionTest
{
    @Test
    void incompleteBatchInsertRollsBackSpringTransaction()
    {
        SfWorkContactMapper mapper = mock(SfWorkContactMapper.class);
        ISysFormCodeService formCodeService = mock(ISysFormCodeService.class);
        RecordingTransactionManager transactionManager = new RecordingTransactionManager();
        when(formCodeService.nextCodes(any(), anyInt(), any())).thenReturn(List.of("GZLX-001", "GZLX-002"));
        when(mapper.insertWorkContacts(any())).thenReturn(List.of(new SfWorkContact()));

        SfWorkContactDraftWriter target = new SfWorkContactDraftWriter(mapper, formCodeService);
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(transactionManager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        ProxyFactory proxyFactory = new ProxyFactory(target);
        proxyFactory.addAdvice(interceptor);
        SfWorkContactDraftWriter writer = (SfWorkContactDraftWriter) proxyFactory.getProxy();

        assertThrows(ServiceException.class,
            () -> writer.insertDrafts(List.of(new SfWorkContact(), new SfWorkContact()), "tester"));

        assertTrue(transactionManager.rolledBack);
        assertFalse(transactionManager.committed);
    }

    /**
     * 记录 Spring 事务模板实际触发的提交或回滚阶段。
     */
    private static class RecordingTransactionManager extends AbstractPlatformTransactionManager
    {
        private boolean committed;

        private boolean rolledBack;

        @Override
        protected Object doGetTransaction()
        {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition)
        {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status)
        {
            committed = true;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status)
        {
            rolledBack = true;
        }
    }
}

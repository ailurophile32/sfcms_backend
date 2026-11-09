package com.liangyu.system.utils;

import com.liangyu.common.utils.DictUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 只在事务提交后失效系统字典缓存，回滚不发布未提交数据，下次读取加载最新值。 */
public final class DictionaryCache
{
    private DictionaryCache() { }

    /** 同一事务、同一字典只注册一次失效，批量保存不逐项刷新缓存。 */
    public static void invalidateAfterCommit(String dictType)
    {
        if (!TransactionSynchronizationManager.isSynchronizationActive())
        {
            DictUtils.removeDictCache(dictType);
            return;
        }
        for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations())
        {
            if (synchronization instanceof Invalidation existing && existing.dictType.equals(dictType)) return;
        }
        TransactionSynchronizationManager.registerSynchronization(new Invalidation(dictType));
    }

    private static final class Invalidation implements TransactionSynchronization
    {
        private final String dictType;

        private Invalidation(String dictType) { this.dictType = dictType; }

        @Override
        public void afterCommit() { DictUtils.removeDictCache(dictType); }
    }
}

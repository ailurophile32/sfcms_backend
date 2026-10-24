package com.liangyu.system.domain.vo;

/** 批量操作结果：状态不符合的记录直接跳过，不让整批失败。 */
public record MailBatchResult(int success, int skipped)
{
}

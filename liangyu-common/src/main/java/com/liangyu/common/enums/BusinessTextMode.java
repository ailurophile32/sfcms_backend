package com.liangyu.common.enums;

/**
 * 业务文本规范化模式。
 *
 * <p>TEXT 统一全半角和常见中英文标点并保留正文空白；COMPACT 在 TEXT 基础上移除全部
 * Unicode 空白，用于匹配键和编号；RAW 保留安全、技术及外部原始数据。</p>
 */
public enum BusinessTextMode
{
    TEXT,
    COMPACT,
    RAW
}

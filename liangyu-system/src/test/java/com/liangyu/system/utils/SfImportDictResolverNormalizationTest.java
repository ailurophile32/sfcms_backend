package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import java.util.List;
import org.junit.jupiter.api.Test;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.system.domain.SfDictData;

/** 验证自定义 POI 导入按字段语义兼容中英文符号和匹配字段空白。 */
class SfImportDictResolverNormalizationTest
{
    @Test
    void compactBusinessDictionaryLabelsMatchAcrossPunctuationAndWhitespace()
    {
        SfDictData item = new SfDictData();
        item.setDictLabel("转 子（总装）、检查");
        item.setDictValue("P001");
        item.setStatus(UserConstants.DICT_NORMAL);
        item.setDelFlag("0");

        assertEquals("P001", SfImportDictResolver.resolveValueByLabel(
                "转子(总装)，检查", List.of(item), "作业计划工序", false));
        assertEquals("P001", SfImportDictResolver.resolveValueByLabel(
                "转子(总装)，检查", SfImportDictResolver.indexCandidates(List.of(item), "作业计划工序"), "作业计划工序", false));
    }

    /** 索引不得任取首项，也不得把同名停用项当作未匹配新字典。 */
    @Test
    void indexedCandidatesStillRejectDisabledAndAmbiguousLabels()
    {
        SfDictData first = new SfDictData(); first.setDictLabel("转 子"); first.setDictValue("P1"); first.setStatus("0");
        SfDictData second = new SfDictData(); second.setDictLabel("转子"); second.setDictValue("P2"); second.setStatus("0");
        List<SfDictData> ambiguous = SfImportDictResolver.indexCandidates(List.of(first, second), "工序名称");
        org.junit.jupiter.api.Assertions.assertTrue(assertThrows(com.liangyu.common.exception.ServiceException.class,
            () -> SfImportDictResolver.findActiveItemByLabel("转子", ambiguous, "工序名称")).getMessage().contains("多个启用"));
        second.setStatus("1");
        List<SfDictData> disabled = SfImportDictResolver.indexCandidates(List.of(second), "工序名称");
        org.junit.jupiter.api.Assertions.assertTrue(assertThrows(com.liangyu.common.exception.ServiceException.class,
            () -> SfImportDictResolver.findActiveItemByLabel("转子", disabled, "工序名称")).getMessage().contains("已停用"));
    }
}

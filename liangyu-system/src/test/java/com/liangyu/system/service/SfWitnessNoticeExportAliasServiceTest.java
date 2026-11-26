package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWitnessNoticeExportAliasConfig;
import com.liangyu.system.domain.vo.SfWitnessNoticeAliasConfigPatch;
import com.liangyu.system.enums.WitnessNoticeTemplateType;
import com.liangyu.system.mapper.SfWitnessNoticeExportAliasConfigMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** 全局三类配置、只读准备、稳定键、增量清空及并发覆盖保护，不连接业务库。 */
class SfWitnessNoticeExportAliasServiceTest
{
    private final SfWitnessNoticeExportAliasConfigMapper mapper = mock(SfWitnessNoticeExportAliasConfigMapper.class);
    private final SfWitnessNoticeExportAliasService service = new SfWitnessNoticeExportAliasService(mapper);

    private static SfWitnessNoticeExportAliasConfig row(int type, int version, Map<String, String> aliases)
    {
        var row = new SfWitnessNoticeExportAliasConfig();
        row.setTemplateType(type);
        row.setVersion(version);
        row.setAliasesJson(JSON.toJSONString(aliases));
        return row;
    }

    @Test
    void openingReturnsThreeIndependentEmptyConfigsWithoutCreatingData()
    {
        when(mapper.selectAll()).thenReturn(List.of());
        var configs = service.configurations();
        assertEquals(List.of(0, 1, 2), configs.stream().map(SfWitnessNoticeExportAliasService.Config::templateType).toList());
        assertTrue(configs.stream().allMatch(c -> c.version() == 0 && c.aliases().isEmpty()));
        assertTrue(configs.get(1).fields().stream().anyMatch(f -> f.key().equals("notice_entry.noticeNo")));
        assertTrue(configs.get(0).fields().stream().noneMatch(f -> f.key().equals("notice_entry.noticeNo")));
        assertTrue(configs.get(2).fields().stream().noneMatch(f -> f.key().equals("notice_entry.noticeNo")));
        verify(mapper).selectAll();
        verifyNoMoreInteractions(mapper);
    }

    @Test
    void prepareAndDownloadReturnSavedAliasesGloballyWithoutUserOrNoticeKeys()
    {
        var saved = row(1, 3, Map.of("notice_entry.serialNo", "55"));
        when(mapper.selectAll()).thenReturn(List.of(saved));
        when(mapper.selectByType(1)).thenReturn(saved);
        var configs = service.configurations();
        assertTrue(configs.get(0).aliases().isEmpty());
        assertEquals(Map.of("notice_entry.serialNo", "55"), configs.get(1).aliases());
        assertEquals(configs.get(1), service.configuration(WitnessNoticeTemplateType.CGN, 3));
        assertEquals(configs.get(1), service.configuration(WitnessNoticeTemplateType.CGN, null));
        verify(mapper, never()).insertIfAbsent(anyInt(), any());
        verify(mapper, never()).updateAliases(anyInt(), anyString(), anyInt(), any());
    }

    @Test
    void saveChangesOnlySelectedTemplateAndExplicitFieldsAndPreservesRetiredKeys()
    {
        var saved = row(1, 7, Map.of("notice_entry.serialNo", "55", "notice_entry.componentName", "旧部件",
                "notice_entry.witnessDate", "待确认", "notice_entry.retired", "旧模板值"));
        when(mapper.selectByType(1)).thenReturn(saved);
        when(mapper.updateAliases(eq(1), anyString(), eq(7), eq(8L))).thenReturn(1);
        var result = service.save(1, new SfWitnessNoticeAliasConfigPatch(7,
                Map.of("notice_entry.componentName", "新部件"), List.of("notice_entry.witnessDate")), 8L);
        assertEquals(Map.of("notice_entry.serialNo", "55", "notice_entry.componentName", "新部件"), result.aliases());
        assertEquals(8, result.version());
        var json = ArgumentCaptor.forClass(String.class);
        verify(mapper).updateAliases(eq(1), json.capture(), eq(7), eq(8L));
        var data = JSON.parseObject(json.getValue());
        assertEquals("旧模板值", data.getString("notice_entry.retired"));
        assertFalse(data.containsKey("notice_entry.witnessDate"));
        verify(mapper, never()).selectByType(0);
        verify(mapper, never()).selectByType(2);
    }

    @Test
    void firstExplicitSaveCreatesConfigAndWhitespaceRestoresOriginal()
    {
        when(mapper.selectByType(0)).thenReturn(row(0, 0, Map.of("notice_entry.serialNo", "55")));
        when(mapper.updateAliases(eq(0), anyString(), eq(0), eq(7L))).thenReturn(1);
        var result = service.save(0, new SfWitnessNoticeAliasConfigPatch(0,
                Map.of("notice_entry.serialNo", " \t "), List.of()), 7L);
        assertTrue(result.aliases().isEmpty());
        assertEquals(1, result.version());
        verify(mapper).insertIfAbsent(0, 7L);
        verify(mapper).updateAliases(0, "{}", 0, 7L);
    }

    @Test
    void unchangedSaveDoesNotIncrementVersionOrUpdateAudit()
    {
        when(mapper.selectByType(2)).thenReturn(row(2, 4, Map.of("notice_entry.serialNo", "55")));
        assertEquals(4, service.save(2, new SfWitnessNoticeAliasConfigPatch(4,
                Map.of("notice_entry.serialNo", "55"), List.of()), 7L).version());
        verify(mapper, never()).updateAliases(anyInt(), anyString(), anyInt(), any());
    }

    @Test
    void staleOpenAndConcurrentSaveRejectOverwriteAndStaleDownload()
    {
        when(mapper.selectByType(1)).thenReturn(row(1, 4, Map.of("notice_entry.serialNo", "55")));
        assertThrows(ServiceException.class, () -> service.save(1,
                new SfWitnessNoticeAliasConfigPatch(3, Map.of("notice_entry.serialNo", "66"), List.of()), 7L));
        verify(mapper, never()).updateAliases(anyInt(), anyString(), anyInt(), any());
        assertThrows(ServiceException.class, () -> service.configuration(WitnessNoticeTemplateType.CGN, 3));
        when(mapper.updateAliases(eq(1), anyString(), eq(4), eq(7L))).thenReturn(0);
        assertThrows(ServiceException.class, () -> service.save(1,
                new SfWitnessNoticeAliasConfigPatch(4, Map.of("notice_entry.serialNo", "66"), List.of()), 7L));
    }

    @Test
    void invalidPatchIsRejectedBeforeAnyWrite()
    {
        assertThrows(ServiceException.class, () -> service.save(9, new SfWitnessNoticeAliasConfigPatch(0, Map.of(), List.of()), 7L));
        assertThrows(ServiceException.class, () -> service.save(0, null, 7L));
        assertThrows(ServiceException.class, () -> service.save(0, new SfWitnessNoticeAliasConfigPatch(null, Map.of(), List.of()), 7L));
        assertThrows(ServiceException.class, () -> service.save(0, new SfWitnessNoticeAliasConfigPatch(0, Map.of(), List.of()), null));
        for (var patch : List.of(
                new SfWitnessNoticeAliasConfigPatch(0, Map.of("notice_entry.noticeNo", "广核专属"), List.of()),
                new SfWitnessNoticeAliasConfigPatch(0, Map.of("notice_entry.serialNo", "a".repeat(501)), List.of()),
                new SfWitnessNoticeAliasConfigPatch(0, Map.of("notice_entry.serialNo", "a\u0007b"), List.of()),
                new SfWitnessNoticeAliasConfigPatch(0, Map.of(), List.of("notice_entry.batchItems.0.serialNo")),
                new SfWitnessNoticeAliasConfigPatch(0, Map.of("notice_entry.serialNo", "55"), List.of("notice_entry.serialNo"))))
            assertThrows(ServiceException.class, () -> service.save(0, patch, 7L));
        verifyNoInteractions(mapper);
    }
}

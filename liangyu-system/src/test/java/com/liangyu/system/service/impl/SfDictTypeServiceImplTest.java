package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import com.liangyu.common.core.domain.model.LoginUser;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfDictType;
import com.liangyu.system.domain.dto.SfBusinessDictSaveRequest;
import com.liangyu.system.domain.dto.SfBusinessDictDataBatchRequest;
import com.liangyu.system.mapper.SfDictTypeMapper;
import com.liangyu.system.mapper.SfDictDataMapper;
import static org.mockito.ArgumentMatchers.anyLong;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 业务字典类型与聚合保存回归测试。
 *
 * 功能职责：验证稳定 dictType 唯一性，以及类型、引用页面和字典项的聚合保存规则。
 * 输入：模拟字典类型、最终字典项集合和状态更新请求。
 * 输出：非法请求在写入前被拒绝，有效请求只写入最终集合差异。
 * 约束：不连接数据库，仅验证 Service 层保护逻辑。
 */
class SfDictTypeServiceImplTest
{
    private SfDictTypeServiceImpl service;

    private SfDictTypeMapper mapper;

    private ISfDictDataService dictDataService;
    private SfDictDataMapper dataMapper;

    /**
     * 初始化待测服务及 Mapper 模拟对象。
     *
     * @throws Exception 反射注入失败
     */
    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfDictTypeServiceImpl();
        mapper = mock(SfDictTypeMapper.class);
        Field field = SfDictTypeServiceImpl.class.getDeclaredField("dictTypeMapper");
        field.setAccessible(true);
        field.set(service, mapper);
        dictDataService = mock(ISfDictDataService.class);
        Field dataServiceField = SfDictTypeServiceImpl.class.getDeclaredField("dictDataService");
        dataServiceField.setAccessible(true);
        dataServiceField.set(service, dictDataService);
        dataMapper = mock(SfDictDataMapper.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "dictDataMapper", dataMapper);
        when(mapper.selectDictTypeById(anyLong())).thenAnswer(call -> dictType(call.getArgument(0), "test"));
        when(mapper.selectDictTypeByIdForUpdate(anyLong())).thenAnswer(call -> mapper.selectDictTypeById(call.getArgument(0)));
        when(mapper.updateDictTypeAudit(anyLong(), any())).thenReturn(1);
    }

    /**
     * 同一 dictType 已存在其他记录时禁止重新启用。
     */
    @Test
    void duplicateTypeCannotBeEnabled()
    {
        SfDictType candidate = dictType(2L, "agreement_status");
        when(mapper.selectDictTypeById(2L)).thenReturn(candidate);
        when(mapper.checkDictTypeUnique(candidate)).thenReturn(dictType(1L, "agreement_status"));

        assertThrows(ServiceException.class,
            () -> service.updateDictTypeStatus(new Long[] {2L}, "0", "tester"));

        verify(mapper, never()).updateDictTypeStatus(any(Long[].class), eq("0"), eq("tester"));
    }

    /**
     * dictType 唯一时允许启用并返回更新行数。
     */
    @Test
    void uniqueTypeCanBeEnabled()
    {
        SfDictType candidate = dictType(2L, "agreement_status");
        Long[] dictIds = {2L};
        when(mapper.selectDictTypeById(2L)).thenReturn(candidate);
        when(mapper.checkDictTypeUnique(candidate)).thenReturn(null);
        when(mapper.updateDictTypeStatus(dictIds, "0", "tester")).thenReturn(1);

        assertEquals(1, service.updateDictTypeStatus(dictIds, "0", "tester"));
    }

    /**
     * 聚合新增会先生成字典编号，再用同一编号保存全部字典项并返回保存结果。
     */
    @Test
    void aggregateInsertUsesGeneratedDictIdForEveryItem()
    {
        SfDictType dict = dictType(null, "agreement_status");
        dict.setDictName("协议状态");
        dict.setMenuId(10L);
        SfDictData first = dictData(null, null, "待执行", "0", 1L);
        SfDictData second = dictData(null, null, "执行中", "1", 2L);
        SfBusinessDictSaveRequest request = saveRequest(dict, Arrays.asList(first, second));
        when(mapper.insertDictType(dict)).thenAnswer(invocation -> {
            dict.setDictId(21L);
            return 1;
        });
        when(dictDataService.checkDictDataUnique(any(SfDictData.class))).thenReturn(true);

        SfDictType saved = service.insertDictWithItems(request, "tester");

        assertEquals(21L, saved.getDictId());
        verify(dataMapper).insertDictDataBatch(argThat(items -> items.size() == 2
            && items.stream().allMatch(item -> Long.valueOf(21L).equals(item.getDictId()))));
        verify(dictDataService, never()).updateDictData(any(SfDictData.class));
        verify(dictDataService, never()).deleteDictDataByIds(any(Long[].class));
    }

    /**
     * 聚合修改只写入实际变化项，并根据最终集合新增和删除字典项。
     */
    @Test
    void aggregateUpdateAppliesMixedDiffAndSkipsUnchangedItems()
    {
        SfDictType dict = dictType(7L, "agreement_status");
        dict.setDictName("协议状态");
        dict.setMenuId(10L);
        SfDictData unchanged = dictData(1L, 7L, "待执行", "0", 1L);
        SfDictData changed = dictData(2L, 7L, "执行中", "1", 2L);
        SfDictData deleted = dictData(3L, 7L, "已完成", "2", 3L);
        SfDictData changedPayload = dictData(2L, 7L, "执行进行中", "1", 2L);
        SfDictData added = dictData(null, null, "已暂停", "3", 4L);
        when(mapper.selectDictTypeById(7L)).thenReturn(dict);
        when(mapper.updateDictType(dict)).thenReturn(1);
        when(dictDataService.selectDictDataList(any(SfDictData.class)))
            .thenReturn(Arrays.asList(unchanged, changed, deleted));
        when(dictDataService.checkDictDataUnique(any(SfDictData.class))).thenReturn(true);

        service.updateDictWithItems(saveRequest(dict, Arrays.asList(unchanged, changedPayload, added)), "tester");

        verify(dataMapper).updateDictDataBatch(argThat(items -> items.size() == 1
            && Long.valueOf(2L).equals(items.get(0).getDictCode())
            && "执行进行中".equals(items.get(0).getDictLabel())));
        verify(dictDataService, never()).updateDictData(argThat(item -> Long.valueOf(1L).equals(item.getDictCode())));
        verify(dataMapper).insertDictDataBatch(argThat(items -> items.size() == 1
            && Long.valueOf(7L).equals(items.get(0).getDictId()) && "3".equals(items.get(0).getDictValue())));
        verify(dataMapper).deleteDictDataByIds(argThat(ids -> ids.length == 1 && Long.valueOf(3L).equals(ids[0])));
    }

    /**
     * 空字典项数组代表清空，现有字典项全部进入删除校验和删除流程。
     */
    @Test
    void emptyItemsClearAllExistingItems()
    {
        SfDictType dict = dictType(7L, "agreement_status");
        dict.setDictName("协议状态");
        dict.setMenuId(10L);
        when(mapper.selectDictTypeById(7L)).thenReturn(dict);
        when(mapper.updateDictType(dict)).thenReturn(1);
        when(dictDataService.selectDictDataList(any(SfDictData.class)))
            .thenReturn(Arrays.asList(
                dictData(1L, 7L, "待执行", "0", 1L),
                dictData(2L, 7L, "执行中", "1", 2L)));

        service.updateDictWithItems(saveRequest(dict, Collections.emptyList()), "tester");

        verify(dataMapper).deleteDictDataByIds(argThat(ids -> Arrays.equals(ids, new Long[] {1L, 2L})));
        verify(dictDataService, never()).insertDictData(any(SfDictData.class));
        verify(dictDataService, never()).updateDictData(any(SfDictData.class));
    }

    /**
     * items 缺失时拒绝请求，防止把客户端漏传误解释为清空。
     */
    @Test
    void nullItemsAreRejectedBeforeAnyWrite()
    {
        SfBusinessDictSaveRequest request = saveRequest(dictType(null, "agreement_status"), null);

        assertThrows(ServiceException.class, () -> service.insertDictWithItems(request, "tester"));

        verify(mapper, never()).insertDictType(any(SfDictType.class));
    }

    /**
     * 最终集合内存储值重复时整次保存失败，不执行任何类型或字典项写入。
     */
    @Test
    void duplicateValuesAreRejectedBeforeAnyWrite()
    {
        SfDictType dict = dictType(null, "agreement_status");
        List<SfDictData> items = Arrays.asList(
            dictData(null, null, "待执行", "same", 1L),
            dictData(null, null, "执行中", "same", 2L));

        assertThrows(ServiceException.class,
            () -> service.insertDictWithItems(saveRequest(dict, items), "tester"));

        verify(mapper, never()).insertDictType(any(SfDictType.class));
        verify(dictDataService, never()).insertDictData(any(SfDictData.class));
    }

    /**
     * 修改请求携带其他字典的 dictCode 时拒绝，不能越权改写跨字典数据。
     */
    @Test
    void foreignDictCodeIsRejected()
    {
        SfDictType dict = dictType(7L, "agreement_status");
        dict.setDictName("协议状态");
        dict.setMenuId(10L);
        when(mapper.selectDictTypeById(7L)).thenReturn(dict);
        when(dictDataService.selectDictDataList(any(SfDictData.class)))
            .thenReturn(Collections.singletonList(dictData(1L, 7L, "待执行", "0", 1L)));

        assertThrows(ServiceException.class, () -> service.updateDictWithItems(
            saveRequest(dict, Collections.singletonList(dictData(99L, 7L, "伪造", "9", 1L))), "tester"));

        verify(mapper, never()).updateDictType(any(SfDictType.class));
        verify(dictDataService, never()).updateDictData(any(SfDictData.class));
    }

    /**
     * 字典项写入异常必须向外传播，交由聚合事务整体回滚。
     */
    @Test
    void itemFailurePropagatesFromTransactionalSave() throws Exception
    {
        SfDictType dict = dictType(null, "agreement_status");
        dict.setDictName("协议状态");
        dict.setMenuId(10L);
        SfDictData item = dictData(null, null, "待执行", "0", 1L);
        when(mapper.insertDictType(dict)).thenAnswer(invocation -> {
            dict.setDictId(21L);
            return 1;
        });
        when(dictDataService.checkDictDataUnique(any(SfDictData.class))).thenReturn(true);
        when(dataMapper.insertDictDataBatch(any())).thenThrow(new ServiceException("字典项保存失败"));

        assertThrows(ServiceException.class,
            () -> service.insertDictWithItems(saveRequest(dict, Collections.singletonList(item)), "tester"));

        Method method = SfDictTypeServiceImpl.class.getMethod(
            "insertDictWithItems", SfBusinessDictSaveRequest.class, String.class);
        Transactional transactional = method.getAnnotation(Transactional.class);
        assertEquals(Exception.class, transactional.rollbackFor()[0]);
    }

    /**
     * 构造测试所需的最小字典类型对象。
     *
     * @param dictId 字典主键
     * @param dictType 稳定字典类型编码
     * @return 字典类型对象
     */
    @Test
    void pagedBatchPreservesUnsubmittedPagesAndWritesOnlyChanges() throws Exception
    {
        when(mapper.selectDictTypeById(7L)).thenReturn(dictType(7L, "test"));
        when(dictDataService.selectDictDataList(any(SfDictData.class))).thenReturn(List.of(
            dictData(1L, 7L, "其他页", "A", 1L), dictData(2L, 7L, "本页", "B", 2L)));
        SfBusinessDictDataBatchRequest request = new SfBusinessDictDataBatchRequest();
        request.setDictId(7L);
        request.setItems(List.of(dictData(2L, 99L, "本页已修改", "B", 2L)));
        service.saveDictDataBatch(request, "tester");
        verify(dataMapper).updateDictDataBatch(argThat(items -> items.size() == 1
            && items.get(0).getDictCode() == 2L && items.get(0).getDictId() == 7L
            && "本页已修改".equals(items.get(0).getDictLabel())));
        verify(dictDataService, never()).deleteDictDataByIds(any(Long[].class));
        verify(dictDataService, never()).updateDictData(argThat(item -> item.getDictCode() == 1L));
        assertEquals(Exception.class, SfDictTypeServiceImpl.class.getMethod("saveDictDataBatch",
            SfBusinessDictDataBatchRequest.class, String.class).getAnnotation(Transactional.class).rollbackFor()[0]);
    }

    @Test
    void pagedBatchRejectsDuplicateValuesAgainstOtherPagesBeforeWriting()
    {
        when(mapper.selectDictTypeById(7L)).thenReturn(dictType(7L, "test"));
        when(dictDataService.selectDictDataList(any(SfDictData.class))).thenReturn(List.of(
            dictData(1L, 7L, "其他页", "A", 1L), dictData(2L, 7L, "本页", "B", 2L)));
        SfBusinessDictDataBatchRequest request = new SfBusinessDictDataBatchRequest();
        request.setDictId(7L);
        request.setItems(List.of(dictData(2L, 7L, "重复值", "A", 2L)));
        assertThrows(ServiceException.class, () -> service.saveDictDataBatch(request, "tester"));
        verify(dictDataService, never()).updateDictData(any(SfDictData.class));
        request.setItems(Collections.emptyList());
        request.setDeletedCodes(List.of(99L));
        assertThrows(ServiceException.class, () -> service.saveDictDataBatch(request, "tester"));
        verify(dictDataService, never()).deleteDictDataByIds(any(Long[].class));
    }

    private SfDictType dictType(Long dictId, String dictType)
    {
        SfDictType type = new SfDictType();
        type.setDictId(dictId);
        type.setDictType(dictType);
        return type;
    }

    /** 合并编辑只更新同一字典的基本信息，仍在增量保存事务中保留未提交页。 */
    @Test
    void pagedBatchSavesDictionaryMetadataAndRejectsMismatchedId()
    {
        login(1L);
        when(mapper.selectDictTypeById(7L)).thenReturn(dictType(7L, "test"));
        when(dictDataService.selectDictDataList(any(SfDictData.class))).thenReturn(List.of());
        SfBusinessDictDataBatchRequest request = new SfBusinessDictDataBatchRequest();
        request.setDictId(7L);
        SfDictType dict = dictType(7L, "test");
        dict.setDictName("测试字典");
        dict.setMenuId(10L);
        request.setDict(dict);
        service.saveDictDataBatch(request, "tester");
        verify(mapper).updateDictType(dict);
        assertEquals("tester", dict.getUpdateBy());
        dict.setDictId(8L);
        assertThrows(ServiceException.class, () -> service.saveDictDataBatch(request, "tester"));
        verify(mapper, times(1)).updateDictType(any());
    }

    private void login(long userId)
    {
        LoginUser login = new LoginUser(userId, null, null, java.util.Set.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
    }

    @AfterEach
    void clearLogin()
    {
        SecurityContextHolder.clearContext();
    }

    @Test
    void ordinaryEditorCanSaveRemarkButCannotChangeNameTypeOrMenu()
    {
        login(2L);
        SfDictType original = dictType(7L, "test");
        original.setDictName("原名称");
        original.setMenuId(10L);
        when(mapper.selectDictTypeByIdForUpdate(7L)).thenReturn(original);
        SfDictType edit = dictType(7L, "test");
        edit.setDictName("原名称");
        edit.setMenuId(10L);
        edit.setRemark("新备注");
        service.updateDictType(edit);
        edit.setDictName("新名称");
        assertThrows(ServiceException.class, () -> service.updateDictType(edit));
        edit.setDictName("原名称");
        edit.setDictType("new_type");
        assertThrows(ServiceException.class, () -> service.updateDictType(edit));
        edit.setDictType("test");
        edit.setRefs(null);
        edit.setMenuId(11L);
        assertThrows(ServiceException.class, () -> service.updateDictType(edit));
        verify(mapper, times(1)).updateDictType(any());
        login(1L);
        edit.setDictName("新名称");
        edit.setDictType("new_type");
        service.updateDictType(edit);
        verify(mapper, times(2)).updateDictType(any());
    }

    /** 100项可保存，101项以及增删合计超限均在数据库访问前拒绝。 */
    @Test
    void pagedBatchAllows100ChangesAndRejects101()
    {
        SfBusinessDictDataBatchRequest request = new SfBusinessDictDataBatchRequest();
        request.setDictId(7L);
        List<SfDictData> items = java.util.stream.LongStream.rangeClosed(1, 100)
            .mapToObj(i -> dictData(null, 7L, "项" + i, String.valueOf(i), i)).toList();
        request.setItems(items);
        when(mapper.selectDictTypeById(7L)).thenReturn(dictType(7L, "test"));
        when(dictDataService.selectDictDataList(any(SfDictData.class))).thenReturn(List.of());
        when(dictDataService.checkDictDataUnique(any(SfDictData.class))).thenReturn(true);
        service.saveDictDataBatch(request, "tester");
        verify(dataMapper).insertDictDataBatch(argThat(batch -> batch.size() == 100));
        verify(dictDataService, never()).insertDictData(any(SfDictData.class));
        org.mockito.Mockito.clearInvocations(mapper, dictDataService);

        request.setItems(new java.util.ArrayList<>(items));
        request.getItems().add(dictData(null, 7L, "项101", "101", 101L));
        assertEquals("每次最多保存100个字典项变更", assertThrows(ServiceException.class,
            () -> service.saveDictDataBatch(request, "tester")).getMessage());
        request.setItems(items.subList(0, 50));
        request.setDeletedCodes(java.util.stream.LongStream.rangeClosed(1, 51).boxed().toList());
        assertEquals("每次最多保存100个字典项变更", assertThrows(ServiceException.class,
            () -> service.saveDictDataBatch(request, "tester")).getMessage());
        org.mockito.Mockito.verifyNoInteractions(mapper, dictDataService);
    }

    /** 请求字段允许100项；修改和删除两个集合均拒绝101项。 */
    @Test
    void pagedBatchRequestValidates100ItemBoundary()
    {
        try (var factory = jakarta.validation.Validation.buildDefaultValidatorFactory())
        {
            var validator = factory.getValidator();
            var request = new SfBusinessDictDataBatchRequest();
            request.setDictId(7L);
            request.setItems(Collections.nCopies(100, dictData(null, 7L, "项", "1", 1L)));
            assertEquals(0, validator.validate(request).size());
            request.setItems(Collections.nCopies(101, dictData(null, 7L, "项", "1", 1L)));
            assertEquals("每次最多保存100个字典项", validator.validate(request).iterator().next().getMessage());
            request.setItems(List.of());
            request.setDeletedCodes(java.util.stream.LongStream.rangeClosed(1, 100).boxed().toList());
            assertEquals(0, validator.validate(request).size());
            request.setDeletedCodes(java.util.stream.LongStream.rangeClosed(1, 101).boxed().toList());
            assertEquals("每次最多删除100个字典项", validator.validate(request).iterator().next().getMessage());
        }
    }

    /** 导入绕开分页编辑的100项限制，但只追加到指定字典。 */
    @Test
    void importAppendsMoreThanOnePageWithoutTouchingExistingItems()
    {
        when(mapper.selectDictTypeById(7L)).thenReturn(dictType(7L, "test"));
        SfDictData existing = dictData(1L, 7L, "原有", "200", 1L);
        when(dictDataService.selectDictDataList(any(SfDictData.class))).thenReturn(List.of(existing));
        when(dictDataService.checkDictDataUnique(any(SfDictData.class))).thenReturn(true);
        List<SfDictData> imported = java.util.stream.LongStream.rangeClosed(1, 101)
            .mapToObj(i -> dictData(null, null, "项" + i, "new" + i, i + 1)).toList();

        assertEquals(101, service.importDictItems(7L, imported, "tester"));
        assertEquals("201", imported.get(0).getDictValue());
        assertEquals(2L, imported.get(0).getDictSort());
        assertEquals(0, imported.get(0).getIsDefault());
        assertEquals("301", imported.get(100).getDictValue());
        assertEquals(102L, imported.get(100).getDictSort());
        verify(dataMapper).insertDictDataBatch(argThat(batch -> batch.size() == 101
            && batch.stream().allMatch(item -> Long.valueOf(7L).equals(item.getDictId()))));
        verify(dictDataService, never()).updateDictData(any(SfDictData.class));
        verify(dictDataService, never()).deleteDictDataByIds(any(Long[].class));
    }

    /** 数字存储值无法继续生成时，在第一次数据库写入前拒绝整批。 */
    @Test
    void importRejectsValueOverflowBeforeAnyWrite()
    {
        when(mapper.selectDictTypeById(7L)).thenReturn(dictType(7L, "test"));
        when(dictDataService.selectDictDataList(any(SfDictData.class))).thenReturn(List.of(
            dictData(1L, 7L, "原有", "9".repeat(100), 1L)));
        List<SfDictData> imported = List.of(dictData(null, null, "新增", null, null));

        assertThrows(ServiceException.class, () -> service.importDictItems(7L, imported, "tester"));
        verify(dictDataService, never()).insertDictData(any(SfDictData.class));
        verify(dictDataService, never()).updateDictData(any(SfDictData.class));
    }

    /** 当前页改名与其他停用页重名，必须在类型和字典项任何写入前阻断。 */
    @Test
    void pagedBatchRejectsDisabledLabelFromAnotherPage()
    {
        SfDictType type = dictType(7L, "test"); type.setDictName("验收字典");
        when(mapper.selectDictTypeById(7L)).thenReturn(type);
        SfDictData disabled = dictData(1L, 7L, "其他页名称", "A", 1L);
        disabled.setStatus("1");
        when(dictDataService.selectDictDataList(any())).thenReturn(List.of(disabled, dictData(2L,7L,"本页","B",2L)));
        SfBusinessDictDataBatchRequest request = new SfBusinessDictDataBatchRequest();
        request.setDictId(7L);
        request.setItems(List.of(dictData(2L,7L,"其他页名称","B",2L)));
        ServiceException failure = assertThrows(ServiceException.class, () -> service.saveDictDataBatch(request,"tester"));
        org.junit.jupiter.api.Assertions.assertTrue(failure.getMessage().contains("label"));
        org.junit.jupiter.api.Assertions.assertTrue(failure.getMessage().contains("其他页名称"));
        verify(dataMapper, never()).updateDictDataBatch(any());
        verify(mapper, never()).updateDictType(any());
    }

    private SfDictData dictData(Long dictCode, Long dictId, String label, String value, Long sort)
    {
        SfDictData data = new SfDictData();
        data.setDictCode(dictCode);
        data.setDictId(dictId);
        data.setDictLabel(label);
        data.setDictValue(value);
        data.setDictSort(sort);
        data.setIsDefault(0);
        data.setStatus("0");
        return data;
    }

    private SfBusinessDictSaveRequest saveRequest(SfDictType dict, List<SfDictData> items)
    {
        SfBusinessDictSaveRequest request = new SfBusinessDictSaveRequest();
        request.setDict(dict);
        request.setItems(items);
        return request;
    }
}

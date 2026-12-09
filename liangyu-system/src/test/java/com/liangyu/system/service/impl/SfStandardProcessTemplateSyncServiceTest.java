package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfStandardProcessTemplate;
import com.liangyu.system.domain.SfWitnessPointTemplate;
import com.liangyu.system.domain.dto.SfStandardProcessTemplateSync.*;
import com.liangyu.system.mapper.SfStandardProcessTemplateSyncMapper;

class SfStandardProcessTemplateSyncServiceTest
{
    SfStandardProcessTemplateSyncMapper mapper;
    SfStandardProcessTemplateSyncService service;
    List<SfWitnessPointTemplate> sources;
    List<SfStandardProcessTemplate> standards;
    List<Dictionary> dictionaries;

    @BeforeEach void setup()
    {
        mapper=mock(SfStandardProcessTemplateSyncMapper.class); service=new SfStandardProcessTemplateSyncService(mapper);
        sources=new ArrayList<>(List.of(source(1,"旧产品","旧部件","旧工区","旧工序"),source(2,"旧产品","旧部件","旧工区","旧工序")));
        standards=new ArrayList<>(List.of(standard(10,"产品","定子","工区","工序")));
        dictionaries=new ArrayList<>(List.of(dictionary(21,1,"work_area","a","旧工区"),dictionary(22,3,"plan_process","p","旧工序")));
        when(mapper.selectSources()).thenAnswer(i->sources); when(mapper.selectStandards()).thenAnswer(i->standards);
        when(mapper.selectDictionaries()).thenAnswer(i->dictionaries); when(mapper.selectDictionaryUses()).thenReturn(List.of());
        when(mapper.stageTemplateNames(anyList(),anyString())).thenAnswer(i->((List<?>)i.getArgument(0)).size());
        when(mapper.updateTemplates(anyList(),anyLong(),anyString())).thenAnswer(i->((List<?>)i.getArgument(0)).size());
        when(mapper.updateDictionaryLabels(anyList(),anyLong(),anyString())).thenAnswer(i->((List<?>)i.getArgument(0)).size());
        when(mapper.touchDictionaryTypes(anyList(),anyLong(),anyString())).thenAnswer(i->((List<?>)i.getArgument(0)).size());
    }

    static SfWitnessPointTemplate source(long id,String product,String component,String area,String process)
    {
        var row=new SfWitnessPointTemplate(); row.setTemplateId(id);row.setProductType(product);row.setComponentName(component);
        row.setWorkAreaValue("a");row.setWorkAreaName(area);row.setPlanProcessValue("p");row.setPlanProcessName(process);
        row.setIsNuclear(0);row.setWitnessPointValue("w"+id);row.setMatchOffset(2);return row;
    }
    static SfStandardProcessTemplate standard(long id,String product,String component,String area,String process)
    {
        var row=new SfStandardProcessTemplate();row.setTemplateId(id);row.setProductType(product);row.setComponentName(component);
        row.setWorkArea(area);row.setProcessName(process);return row;
    }
    static Dictionary dictionary(long code,long id,String type,String value,String label)
    {
        var item=new Dictionary();item.setDictCode(code);item.setDictId(id);item.setDictType(type);item.setDictValue(value);
        item.setDictLabel(label);item.setStatus("0");item.setTypeStatus("0");item.setVisible(true);return item;
    }
    Request request()
    {
        return new Request(service.preview().version(),List.of(new Mapping("productType","旧产品",10L),new Mapping("componentName","旧部件",10L),new Mapping("workArea","旧工区",10L),new Mapping("processName","旧工序",10L)));
    }
    Request only(String field,String source,long target) { return new Request(service.preview().version(),List.of(new Mapping(field,source,target))); }
    Field field(String key) { return service.preview().fields().stream().filter(f->f.key().equals(key)).findFirst().orElseThrow(); }

    @Test void previewDeduplicatesEachFieldAndUsesOnlyCorrespondingStandardColumn()
    {
        var preview=service.preview();assertEquals(4,preview.fields().size());assertEquals(2,preview.affectedTemplates());
        assertEquals(List.of(new Source("旧产品",2,null)),field("productType").sources());
        assertEquals(List.of(new Option(10L,"工区")),field("workArea").options());
        standards.add(standard(11,"另一产品","转子","工区","另一工序"));
        assertEquals(1,field("workArea").options().size());assertEquals(2,field("processName").options().size());
        verify(mapper,never()).lockForSync();verify(mapper,never()).updateTemplates(anyList(),anyLong(),anyString());
    }
    @Test void oneProductMappingUpdatesAllSameNamesAndLeavesOtherFieldsAndDirtySnapshotsAlone()
    {
        sources.get(0).setWorkAreaName("a");sources.get(1).setPlanProcessName("p");
        var request=only("productType","旧产品",10);var check=service.check(request);
        assertTrue(check.conflicts().isEmpty());assertEquals(2,check.affectedTemplates());assertEquals(0,check.dictionaryChanges());
        assertEquals(1,check.changes().size());assertEquals("产品类型",check.changes().get(0).field());
        assertEquals(2,service.synchronize(request,7L,"operator").updatedTemplates());
        verify(mapper).updateTemplates(argThat(rows->rows.get(0).names().equals(new Names("产品","旧部件","a","旧工序"))&&rows.get(1).names().equals(new Names("产品","旧部件","旧工区","p"))),eq(7L),eq("operator"));
        verify(mapper,never()).updateDictionaryLabels(anyList(),anyLong(),anyString());
        verify(mapper,never()).touchDictionaryTypes(anyList(),anyLong(),anyString());
    }
    @Test void independentNamesMayComeFromDifferentStandardsWithoutAnyValidFourFieldCombination()
    {
        standards.add(standard(11,"另一个产品","转子","装配工区","总装"));
        var request=new Request(service.preview().version(),List.of(new Mapping("productType","旧产品",10L),new Mapping("componentName","旧部件",11L),new Mapping("workArea","旧工区",10L),new Mapping("processName","旧工序",11L)));
        assertTrue(service.check(request).conflicts().isEmpty());service.synchronize(request,7L,"operator");
        verify(mapper).updateTemplates(argThat(rows->rows.get(0).names().equals(new Names("产品","转子","工区","总装"))),eq(7L),eq("operator"));
    }
    @Test void oneAreaMappingChangesLabelAndAllItsSnapshotsButNotProcessOrValues()
    {
        sources.get(0).setWorkAreaName("a");sources.get(0).setPlanProcessName("p");dictionaries.get(0).setStatus("1");
        var request=only("workArea","旧工区",10);assertEquals("旧工区",field("workArea").sources().get(0).source());
        assertEquals(1,service.check(request).dictionaryChanges());service.synchronize(request,7L,"operator");
        verify(mapper).updateDictionaryLabels(argThat(rows->rows.size()==1&&rows.get(0).dictCode()==21L&&rows.get(0).label().equals("工区")),eq(7L),eq("operator"));
        verify(mapper).updateTemplates(argThat(rows->rows.get(0).names().equals(new Names("旧产品","旧部件","工区","p"))),eq(7L),eq("operator"));
        verify(mapper,never()).stageTemplateNames(anyList(),anyString());assertEquals("a",dictionaries.get(0).getDictValue());assertEquals("1",dictionaries.get(0).getStatus());
    }
    @Test void consistentIndividualNamesDisappearEvenIfTheirFourFieldCombinationDoesNotExist()
    {
        standards.add(standard(11,"另一产品","转子","装配工区","总装"));
        for(var row:sources){row.setProductType("产品");row.setComponentName("转子");row.setWorkAreaName("工区");row.setPlanProcessName("总装");}
        dictionaries.get(0).setDictLabel("工区");dictionaries.get(1).setDictLabel("总装");
        assertEquals(0,service.preview().affectedTemplates());assertTrue(service.preview().fields().stream().allMatch(f->f.sources().isEmpty()));
        sources.get(0).setPlanProcessName("错误快照");assertEquals(1,field("processName").sources().size());
        assertTrue(field("productType").sources().isEmpty());assertEquals(1,service.check(only("processName","总装",11)).affectedTemplates());
    }
    @Test void staleSourcesStandardsDictionaryAndMenuScopeRejectOldRequests()
    {
        var first=request();sources.get(0).setProductType("其他产品");assertThrows(ServiceException.class,()->service.synchronize(first,7L,"operator"));
        var stale=request();standards.get(0).setProcessName("变更工序");assertThrows(ServiceException.class,()->service.check(stale));
        var staleDictionary=request();dictionaries.get(0).setDictLabel("另一个名称");assertThrows(ServiceException.class,()->service.check(staleDictionary));
        var staleScope=only("productType","旧产品",10);var use=new DictionaryUse();use.setDictId(1L);use.setMenuId(200L);use.setMenuName("新引用");when(mapper.selectDictionaryUses()).thenReturn(List.of(use));
        assertThrows(ServiceException.class,()->service.check(staleScope));verify(mapper,never()).updateTemplates(anyList(),anyLong(),anyString());
    }
    @Test void emptyRepeatedUnknownFieldsSourcesAndTargetsAreRejectedBeforeWriting()
    {
        String version=service.preview().version();
        assertThrows(ServiceException.class,()->service.synchronize(new Request(version,List.of()),7L,"operator"));
        assertThrows(ServiceException.class,()->service.check(new Request(version,List.of(new Mapping("productType","旧产品",10L),new Mapping("productType","旧产品",10L)))));
        for(var mapping:List.of(new Mapping(null,"旧产品",10L),new Mapping("bad","旧产品",10L),new Mapping("productType","不存在",10L),new Mapping("productType","旧产品",999L)))
            assertThrows(ServiceException.class,()->service.synchronize(new Request(version,List.of(mapping)),7L,"operator"));
        verify(mapper,never()).stageTemplateNames(anyList(),anyString());
    }
    @Test void dictionaryProblemOnlyBlocksSelectedDictionaryNotAnUnrelatedProductMapping()
    {
        dictionaries.get(0).setVisible(false);assertNotNull(field("workArea").sources().get(0).blockedReason());
        assertFalse(service.check(only("workArea","旧工区",10)).conflicts().isEmpty());
        assertTrue(service.check(only("productType","旧产品",10)).conflicts().isEmpty());
        dictionaries.get(0).setVisible(true);dictionaries.add(dictionary(23,1,"work_area","a","歧义"));
        assertNotNull(field("workArea").sources().get(0).blockedReason());
    }
    @Test void duplicateDictionaryLabelsAndOverlongSelectedLabelsRemainBlocked()
    {
        dictionaries.add(dictionary(23,1,"work_area","b","工区"));
        assertTrue(service.check(only("workArea","旧工区",10)).conflicts().stream().anyMatch(c->c.message().contains("另一存储值重名")));
        assertTrue(service.check(only("productType","旧产品",10)).conflicts().isEmpty());
        dictionaries.removeLast();standards.get(0).setProcessName("长".repeat(101));
        assertTrue(service.check(only("processName","旧工序",10)).conflicts().stream().anyMatch(c->c.message().contains("100个字符")));
    }
    @Test void selectedProductMergeCannotCreateDuplicateWitnessUniqueKey()
    {
        sources.get(1).setProductType("产品");sources.get(1).setWitnessPointValue(sources.get(0).getWitnessPointValue());
        var request=only("productType","旧产品",10);assertTrue(service.check(request).conflicts().stream().anyMatch(c->c.message().contains("唯一字段重复")));
        assertThrows(ServiceException.class,()->service.synchronize(request,7L,"operator"));verify(mapper,never()).updateDictionaryLabels(anyList(),anyLong(),anyString());
    }
    @Test void allSelectedFieldsPreserveCodesAndOtherBusinessData()
    {
        var request=request();assertTrue(service.check(request).conflicts().isEmpty());assertEquals(2,service.synchronize(request,7L,"operator").renamedDictionaryItems());
        assertEquals("a",sources.get(0).getWorkAreaValue());assertEquals("p",sources.get(0).getPlanProcessValue());assertEquals(2,sources.get(0).getMatchOffset());
        verify(mapper).updateTemplates(argThat(rows->rows.get(0).names().equals(new Names("产品","定子","工区","工序"))),eq(7L),eq("operator"));
    }
    @Test void sharedDictionaryScopeIncludesReferencesOutsidePreviouslyMatchedCombinations()
    {
        var use=new DictionaryUse();use.setDictId(1L);use.setMenuId(200L);use.setMenuName("关联计划");when(mapper.selectDictionaryUses()).thenReturn(List.of(use));
        sources.add(source(3,"其他产品","其他部件","旧工区","旧工序"));
        var check=service.check(only("workArea","旧工区",10));assertTrue(check.conflicts().isEmpty());assertEquals(3,check.affectedTemplates());assertEquals(List.of("关联计划"),check.sharedMenus());
        assertTrue(service.check(only("productType","旧产品",10)).sharedMenus().isEmpty());
    }
    @Test void countMismatchRequiresWholeTransactionRollback()
    {
        when(mapper.updateTemplates(anyList(),anyLong(),anyString())).thenReturn(1);
        assertThrows(ServiceException.class,()->service.synchronize(request(),7L,"operator"));verify(mapper,never()).touchDictionaryTypes(anyList(),anyLong(),anyString());
    }
}

package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.system.domain.SfDocumentArchiveAttachment;
import com.liangyu.system.domain.SfDocumentArchivePackage;
import com.liangyu.system.domain.SfDocumentArchivePoint;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.mapper.SfDocumentArchiveMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISfDictDataService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

/** 真实本地文件与 H2 事务生命周期；业务 Mapper 使用内存记录，不连接运行库。 */
class SfDocumentArchivePlanAttachmentSyncTest
{
    @TempDir Path profile;
    private String previousProfile;
    private SfDocumentArchiveMapper mapper;
    private SfDocumentArchiveServiceImpl service;
    private TransactionTemplate planTransaction;
    private SfInternalWitnessPlan plan;
    private SfDocumentArchivePackage archivePackage;
    private final List<SfDocumentArchivePoint> points = new ArrayList<>();
    private final Map<Long, SfDocumentArchiveAttachment> attachments = new LinkedHashMap<>();
    private long nextId;
    private Logger logger;
    private boolean previousAdditive;
    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void setUp()
    {
        previousProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
        logger = (Logger) LoggerFactory.getLogger(SfDocumentArchiveServiceImpl.class);
        previousAdditive = logger.isAdditive();
        logger.setAdditive(false);
        logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        mapper = mock(SfDocumentArchiveMapper.class);
        service = new SfDocumentArchiveServiceImpl(mapper, mock(ISfDictDataService.class));
        var tx = new DataSourceTransactionManager(new DriverManagerDataSource("jdbc:h2:mem:archive_sync"));
        planTransaction = new TransactionTemplate(tx);
        ReflectionTestUtils.setField(service, "transactionManager", tx);
        SysUserMapper users = mock(SysUserMapper.class);
        SysUser actor = new SysUser();
        actor.setUserId(7L);
        actor.setNickName("测试人员");
        when(users.selectUserByUserName("tester")).thenReturn(actor);
        ReflectionTestUtils.setField(service, "userMapper", users);
        plan = new SfInternalWitnessPlan();
        plan.setPlanId(1L);
        plan.setJobNo("JOB-1");
        plan.setWitnessPointName("见证点");
        plan.setWitnessPointType("H");
        plan.setAttachmentJson("[]");
        archivePackage = new SfDocumentArchivePackage();
        archivePackage.setPackageId(2L);
        archivePackage.setJobNo("JOB-1");
        SfDocumentArchivePoint point = new SfDocumentArchivePoint();
        point.setPointId(3L);
        point.setPackageId(2L);
        point.setInternalPlanId(1L);
        point.setSortOrder(1);
        point.setWitnessPointName("见证点");
        points.add(point);
        when(mapper.selectInternalPlanSnapshot(1L)).thenAnswer(call -> plan);
        when(mapper.selectPointByInternalPlanId(1L)).thenAnswer(call -> points.stream()
                .filter(row -> row.getInternalPlanId().equals(1L)).findFirst().orElse(null));
        when(mapper.selectPackageIdByJobNo("JOB-1")).thenReturn(2L);
        when(mapper.selectPackageByIdForUpdate(2L)).thenReturn(archivePackage);
        when(mapper.selectPackageById(2L)).thenReturn(archivePackage);
        when(mapper.selectPointsByPackageId(2L)).thenAnswer(call -> new ArrayList<>(points));
        when(mapper.selectAttachmentsByPackageId(2L)).thenAnswer(call -> active());
        when(mapper.selectAttachmentById(anyLong())).thenAnswer(call -> attachments.get(call.getArgument(0)));
        when(mapper.insertAttachment(any())).thenAnswer(call -> {
            SfDocumentArchiveAttachment value = call.getArgument(0);
            value.setAttachmentId(++nextId);
            value.setDelFlag("0");
            attachments.put(value.getAttachmentId(), value);
            return 1;
        });
        when(mapper.softDeleteAttachment(anyLong(), anyString())).thenAnswer(call -> {
            SfDocumentArchiveAttachment value = attachments.get(call.getArgument(0));
            value.setDelFlag(value.getAttachmentId().toString());
            return 1;
        });
        when(mapper.insertPoint(any())).thenAnswer(call -> {
            SfDocumentArchivePoint value = call.getArgument(0);
            value.setPointId(3L);
            points.add(value);
            return 1;
        });
    }

    @AfterEach
    void restoreConfig()
    {
        new LiangYuConfig().setProfile(previousProfile);
        logger.detachAppender(logs);
        logs.stop();
        logger.setAdditive(previousAdditive);
    }

    private List<SfDocumentArchiveAttachment> active()
    {
        return attachments.values().stream().filter(row -> "0".equals(row.getDelFlag())).toList();
    }

    private JSONObject source(String resource, String name, String content) throws Exception
    {
        Path path = local(resource);
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
        JSONObject item = new JSONObject();
        item.put("uid", resource);
        item.put("fileName", resource);
        item.put("name", name);
        item.put("originalFilename", name);
        return item;
    }

    private Path local(String resource)
    {
        return profile.resolve(resource.substring("/profile/".length()));
    }

    private void save(String before, List<JSONObject> after)
    {
        plan.setAttachmentJson(JSON.toJSONString(after));
        planTransaction.executeWithoutResult(status -> service.afterInternalPlanSaved(
                1L, before, plan.getAttachmentJson(), false, "tester"));
    }

    private SfDocumentArchiveAttachment legacy(String name, String content, Long pointId) throws Exception
    {
        SfDocumentArchiveAttachment row = new SfDocumentArchiveAttachment();
        row.setAttachmentId(++nextId);
        row.setPackageId(2L);
        row.setPointId(pointId);
        row.setOriginalName(name);
        row.setStorageName("/profile/documentArchive/legacy/" + nextId + "/" + name);
        row.setDelFlag("0");
        Path file = local(row.getStorageName());
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        attachments.put(row.getAttachmentId(), row);
        return row;
    }

    @Test
    void copiesOnlyNewFilesAndRemovesLinkedCopyWithoutDeletingOriginal() throws Exception
    {
        JSONObject a = source("/profile/upload/a.txt", "报告.txt", "a");
        save("[]", List.of(a));
        assertEquals(1, active().size());
        SfDocumentArchiveAttachment copy = active().get(0);
        assertEquals("/profile/upload/a.txt", copy.getSourceStorageName());
        assertEquals("a", Files.readString(local(copy.getStorageName())));
        save(plan.getAttachmentJson(), List.of(a));
        assertEquals(1, active().size());
        save(plan.getAttachmentJson(), List.of());
        assertTrue(active().isEmpty());
        assertFalse(Files.exists(local(copy.getStorageName())));
        assertTrue(Files.exists(local(a.getString("fileName"))));
        verify(mapper, atLeastOnce()).recalculatePoint(3L);
        verify(mapper, atLeastOnce()).recalculatePackage(2L);
    }

    @Test
    void separateArchiveDeletionStaysDeletedUntilSourceIsUploadedAgain() throws Exception
    {
        JSONObject a = source("/profile/upload/a.txt", "a.txt", "a");
        save("[]", List.of(a));
        planTransaction.executeWithoutResult(status -> service.deleteAttachment(active().get(0).getAttachmentId(), "tester"));
        JSONObject b = source("/profile/upload/b.txt", "b.txt", "b");
        save(plan.getAttachmentJson(), List.of(a, b));
        assertEquals(List.of("b.txt"), active().stream().map(SfDocumentArchiveAttachment::getOriginalName).toList());
        save(plan.getAttachmentJson(), List.of(b));
        JSONObject reuploaded = source("/profile/upload/new-a.txt", "a.txt", "a");
        save(plan.getAttachmentJson(), List.of(b, reuploaded));
        assertEquals(2, active().size());
    }

    @Test
    void legacyDeletionRequiresSamePointNameAndContent() throws Exception
    {
        JSONObject a = source("/profile/upload/a.txt", "报告.txt", "a");
        SfDocumentArchiveAttachment matched = legacy("报告.txt", "a", 3L);
        SfDocumentArchiveAttachment anotherPoint = legacy("报告.txt", "a", 9L);
        SfDocumentArchiveAttachment other = legacy("报告.txt", "a", null);
        save(JSON.toJSONString(List.of(a)), List.of());
        assertEquals(matched.getAttachmentId().toString(), matched.getDelFlag());
        assertEquals("0", anotherPoint.getDelFlag());
        assertEquals("0", other.getDelFlag());
        assertTrue(Files.exists(local(a.getString("fileName"))));
    }

    @Test
    void differentOrMissingLegacyContentIsRetainedAndSourceSaveSucceeds() throws Exception
    {
        JSONObject a = source("/profile/upload/a.txt", "a.txt", "source");
        SfDocumentArchiveAttachment different = legacy("a.txt", "different", 3L);
        assertDoesNotThrow(() -> save(JSON.toJSONString(List.of(a)), List.of()));
        assertEquals("0", different.getDelFlag());
        Files.delete(local(a.getString("fileName")));
        assertDoesNotThrow(() -> save(JSON.toJSONString(List.of(a)), List.of()));
        assertEquals("0", different.getDelFlag());
    }

    @Test
    void failureOfOneFileDoesNotPreventOtherFilesAndConflictsAreNotOverwritten() throws Exception
    {
        JSONObject missing = source("/profile/upload/missing.txt", "missing.txt", "missing");
        Files.delete(local(missing.getString("fileName")));
        JSONObject good = source("/profile/upload/good.txt", "good.txt", "good");
        JSONObject conflict = source("/profile/upload/conflict.txt", "existing.txt", "new");
        SfDocumentArchiveAttachment old = legacy("existing.txt", "old", 3L);
        assertDoesNotThrow(() -> save("[]", List.of(missing, good, conflict)));
        assertEquals(2, active().size());
        assertEquals("old", Files.readString(local(old.getStorageName())));
        assertTrue(active().stream().anyMatch(row -> "good.txt".equals(row.getOriginalName())));
        assertEquals(3, JSON.parseArray(plan.getAttachmentJson()).size());
        assertTrue(logs.list.stream().anyMatch(event -> event.getFormattedMessage()
                .contains("planId=1, packageId=2, file=missing.txt")));
    }

    @Test
    void sameNameAndContentKeepsExistingCopyWithoutRewritingHistory() throws Exception
    {
        JSONObject a = source("/profile/upload/a.txt", "a.txt", "a");
        SfDocumentArchiveAttachment existing = legacy("a.txt", "a", 3L);
        save("[]", List.of(a));
        assertEquals(1, active().size());
        assertNull(existing.getSourceStorageName());
        verify(mapper, never()).insertAttachment(any());
    }

    @Test
    void replacementWithSameNameDeletesBeforeCopying() throws Exception
    {
        JSONObject old = source("/profile/upload/old.txt", "报告.txt", "old");
        save("[]", List.of(old));
        JSONObject replacement = source("/profile/upload/new.txt", "报告.txt", "new");
        save(plan.getAttachmentJson(), List.of(replacement));
        assertEquals(1, active().size());
        assertEquals("new", Files.readString(local(active().get(0).getStorageName())));
    }

    @Test
    void newPlanBuildsDirectoryAndDatesWithoutBackfillingOldAttachments() throws Exception
    {
        points.clear();
        JSONObject old = source("/profile/upload/old.txt", "old.txt", "old");
        JSONObject added = source("/profile/upload/new.txt", "new.txt", "new");
        save(JSON.toJSONString(List.of(old)), List.of(old, added));
        assertEquals(1, points.size());
        assertEquals(List.of("new.txt"), active().stream().map(SfDocumentArchiveAttachment::getOriginalName).toList());
        verify(mapper).refreshPackagePlanDates(2L);
        verify(mapper).insertPoint(any());
    }

    @Test
    void creationWithNoAttachmentsStillBuildsDirectoryAndMissingPackageIsSkipped()
    {
        points.clear();
        planTransaction.executeWithoutResult(status -> service.afterInternalPlanSaved(1L, null, "[]", true, "tester"));
        assertEquals(1, points.size());
        points.clear();
        when(mapper.selectPackageIdByJobNo("JOB-1")).thenReturn(null);
        clearInvocations(mapper);
        planTransaction.executeWithoutResult(status -> service.afterInternalPlanSaved(1L, null, "[]", true, "tester"));
        assertTrue(points.isEmpty());
        verify(mapper, never()).insertPackage(any());
        verify(mapper, never()).insertPoint(any());
    }

    @Test
    void planRollbackAndOutsideTransactionDoNotTriggerSync() throws Exception
    {
        JSONObject a = source("/profile/upload/a.txt", "a.txt", "a");
        plan.setAttachmentJson(JSON.toJSONString(List.of(a)));
        service.afterInternalPlanSaved(1L, "[]", plan.getAttachmentJson(), false, "tester");
        verifyNoInteractions(mapper);
        planTransaction.executeWithoutResult(status -> {
            service.afterInternalPlanSaved(1L, "[]", plan.getAttachmentJson(), false, "tester");
            verifyNoInteractions(mapper);
            status.setRollbackOnly();
        });
        verifyNoInteractions(mapper);
    }

    @Test
    void metadataFailureCleansOnlyFilesCreatedByFailedCopy() throws Exception
    {
        JSONObject a = source("/profile/upload/a.txt", "a.txt", "a");
        doThrow(new IllegalStateException("模拟数据库失败")).when(mapper).insertAttachment(any());
        assertDoesNotThrow(() -> save("[]", List.of(a)));
        try (var files = Files.walk(profile))
        {
            assertEquals(List.of(local(a.getString("fileName"))), files.filter(Files::isRegularFile).toList());
        }
    }

    @Test
    void staleAddDoesNotResurrectDeletedSourceAndLinkedDeleteDoesNotNeedOriginal() throws Exception
    {
        JSONObject a = source("/profile/upload/a.txt", "a.txt", "a");
        plan.setAttachmentJson("[]");
        planTransaction.executeWithoutResult(status -> service.afterInternalPlanSaved(
                1L, "[]", JSON.toJSONString(List.of(a)), false, "tester"));
        assertTrue(active().isEmpty());
        save("[]", List.of(a));
        Files.delete(local(a.getString("fileName")));
        save(plan.getAttachmentJson(), List.of());
        assertTrue(active().isEmpty());
    }

    @Test
    void sourceAssociationCannotBeInjectedOrExposedByHttpJson()
    {
        var jsonMapper = JsonMapper.builder().build();
        SfDocumentArchiveAttachment incoming = jsonMapper.readValue(
                "{\"originalName\":\"a.txt\",\"sourceStorageName\":\"/profile/upload/forged.txt\"}",
                SfDocumentArchiveAttachment.class);
        assertNull(incoming.getSourceStorageName());
        incoming.setSourceStorageName("/profile/upload/internal.txt");
        assertFalse(jsonMapper.writeValueAsString(incoming).contains("sourceStorageName"));
    }

    @Test
    void initialPackageCopyAlsoRecordsSource() throws Exception
    {
        JSONObject a = source("/profile/upload/a.txt", "a.txt", "a");
        plan.setAttachmentJson(JSON.toJSONString(List.of(a)));
        when(mapper.selectInternalPlansByJobNo("JOB-1")).thenReturn(List.of(plan));
        when(mapper.insertPackage(any())).thenAnswer(call -> {
            SfDocumentArchivePackage value = call.getArgument(0);
            value.setPackageId(2L);
            return 1;
        });
        planTransaction.executeWithoutResult(status -> service.createFromInternalPlan(1L, 7L, "tester", "测试人员"));
        assertEquals("/profile/upload/a.txt", active().get(0).getSourceStorageName());
    }

    @Test
    void invalidResourceIsSkippedWithoutBlockingOtherFiles() throws Exception
    {
        JSONObject invalid = new JSONObject();
        invalid.put("fileName", "../outside.txt");
        invalid.put("name", "invalid.txt");
        JSONObject valid = source("/profile/upload/valid.txt", "valid.txt", "valid");
        assertDoesNotThrow(() -> save("[]", List.of(invalid, valid)));
        assertEquals(List.of("valid.txt"), active().stream().map(SfDocumentArchiveAttachment::getOriginalName).toList());
        assertTrue(logs.list.stream().anyMatch(event -> event.getFormattedMessage()
                .contains("planId=1, packageId=2, file=invalid.txt")));
    }

    @Test
    void legacyRecordReferencingPlanOriginalMustNotDeleteIt() throws Exception
    {
        SfDocumentArchiveAttachment badReference = legacy("original.txt", "original", 3L);
        JSONObject original = new JSONObject();
        original.put("fileName", badReference.getStorageName());
        original.put("name", "original.txt");
        save(JSON.toJSONString(List.of(original)), List.of());
        assertEquals("0", badReference.getDelFlag());
        assertTrue(Files.exists(local(badReference.getStorageName())));
    }
}

package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.file.FileUtils;
import com.liangyu.system.domain.SfQualityMonitorRelease;
import com.liangyu.system.mapper.SfQualityMonitorReleaseMapper;
import com.liangyu.system.service.impl.SfQualityMonitorReleaseServiceImpl;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 隔离文件系统和事务回调验证命名、历史兼容、下载与失败回滚，不连接数据库。 */
class QualityReleasePhotosTest
{
    @TempDir Path profile;
    private String originalProfile;
    private static final String DOCUMENT = "QMJZ-007";
    private static final String PREFIX = "/profile/upload/quality-release-photos/";

    @BeforeEach void setup()
    {
        originalProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(profile.toString());
        begin();
    }

    @AfterEach void cleanup()
    {
        try
        {
            if (TransactionSynchronizationManager.isSynchronizationActive()) finish(TransactionSynchronization.STATUS_ROLLED_BACK);
        }
        finally { new LiangYuConfig().setProfile(originalProfile); }
    }

    @Test void createsSequenceDirectoriesAndUniquePhotoNamesAndKeepsSavedNames() throws Exception
    {
        JSONObject row = row("row-1", "001");
        JSONObject first = upload(row, 7, false), second = upload(row, 7, false), third = upload(row, 8, true);
        assertEquals("001_14004872_钢六角螺栓_007.jpg", first.getString("name"));
        row.getJSONArray("photos").addAll(java.util.List.of(first, second, third));
        JSONArray saved = save(new JSONArray(), JSONArray.of(row));
        JSONObject persisted = saved.getJSONObject(0);
        assertEquals(DOCUMENT + "/001_14004872_钢六角螺栓", persisted.getString("photoDirectory"));
        assertEquals(java.util.List.of("001_14004872_钢六角螺栓_001.jpg", "001_14004872_钢六角螺栓_002.jpg",
                "001_14004872_钢六角螺栓_003.png"), persisted.getJSONArray("photos").toJavaList(JSONObject.class).stream()
                .map(photo -> photo.getString("name")).toList());
        assertArrayEquals(image(false), Files.readAllBytes(path(persisted, persisted.getJSONArray("photos").getJSONObject(0))));
        JSONArray requested = JSON.parseArray(saved.toJSONString());
        requested.getJSONObject(0).put("sequence", "009");
        requested.getJSONObject(0).put("partDrawingNo", "修改图号");
        requested.getJSONObject(0).put("description", "修改品名");
        JSONArray reordered = requested.getJSONObject(0).getJSONArray("photos");
        java.util.Collections.reverse(reordered);
        JSONArray again = save(saved, requested);
        assertEquals(persisted.getString("photoDirectory"), again.getJSONObject(0).getString("photoDirectory"));
        assertEquals(reordered.toJSONString(), again.getJSONObject(0).getJSONArray("photos").toJSONString());
        assertEquals(again.toJSONString(), save(again, JSON.parseArray(again.toJSONString())).toJSONString());
    }

    @Test void appendsToLegacyFolderWithoutRenamingOrOverwritingRemovedFiles() throws Exception
    {
        JSONObject legacy = legacy();
        JSONArray old = JSONArray.of(legacy);
        JSONObject requested = JSON.parseObject(legacy.toJSONString());
        requested.put("sequence", "004");
        requested.getJSONArray("photos").add(upload(requested, 2, false));
        JSONArray saved = save(old, JSONArray.of(requested));
        JSONObject row = saved.getJSONObject(0), original = row.getJSONArray("photos").getJSONObject(0);
        JSONObject added = row.getJSONArray("photos").getJSONObject(1);
        assertEquals(legacy.getString("photoDirectory"), row.getString("photoDirectory"));
        JSONObject legacyPhoto = legacy.getJSONArray("photos").getJSONObject(0);
        for (String field : java.util.List.of("uid", "name", "originalFilename", "fileName"))
            assertEquals(legacyPhoto.getString(field), original.getString(field));
        assertEquals("004_14004872_钢六角螺栓_001.jpg", added.getString("name"));
        assertEquals("legacy", Files.readString(path(row, original)));

        JSONObject removed = JSON.parseObject(row.toJSONString());
        removed.getJSONArray("photos").remove(1);
        JSONArray afterRemoval = save(saved, JSONArray.of(removed));
        assertTrue(Files.exists(path(row, added)), "移除关联仍须保留旧原件");
        JSONObject append = JSON.parseObject(afterRemoval.getJSONObject(0).toJSONString());
        append.getJSONArray("photos").add(upload(append, 2, false));
        // 人工文件也不能被覆盖或导致旧目录迁移。
        Path occupied = path(row, added).resolveSibling("004_14004872_钢六角螺栓_002.jpg");
        Files.writeString(occupied, "unowned");
        JSONObject result = save(afterRemoval, JSONArray.of(append)).getJSONObject(0);
        assertEquals(row.getString("photoDirectory"), result.getString("photoDirectory"));
        assertEquals("004_14004872_钢六角螺栓_003.jpg", result.getJSONArray("photos").getJSONObject(1).getString("name"));
        assertEquals("unowned", Files.readString(occupied));
        assertArrayEquals(image(false), Files.readAllBytes(path(row, added)));
    }

    @Test void allocatesSafeDistinctFoldersAndFallbackSequence() throws Exception
    {
        JSONObject first = row("first", ""), second = row("second", "");
        first.put("partDrawingNo", "CON"); second.put("partDrawingNo", "CON");
        first.put("description", "a/b:"); second.put("description", "a/b:");
        JSONArray saved = save(new JSONArray(), JSONArray.of(first, second));
        assertEquals(DOCUMENT + "/未填序号__CON_a_b_", saved.getJSONObject(0).getString("photoDirectory"));
        assertEquals(DOCUMENT + "/未填序号__CON_a_b_（2）", saved.getJSONObject(1).getString("photoDirectory"));
    }

    @Test void rollsBackOnlyNewFilesAndLeavesTemporaryOriginalsAndLegacyUntouched() throws Exception
    {
        JSONObject legacy = legacy(), newRow = row("new-row", "005");
        JSONObject temporary = upload(newRow, 1, true);
        Path temporaryPath = resourcePath(temporary.getString("fileName"));
        newRow.getJSONArray("photos").add(temporary);
        JSONArray result = QualityReleasePhotos.normalize(10L, DOCUMENT, JSONArray.of(legacy), JSONArray.of(legacy, newRow));
        Path installed = path(result.getJSONObject(1), result.getJSONObject(1).getJSONArray("photos").getJSONObject(0));
        assertTrue(Files.exists(installed));
        finish(TransactionSynchronization.STATUS_ROLLED_BACK);
        assertFalse(Files.exists(installed));
        assertFalse(Files.exists(installed.getParent()));
        assertTrue(Files.exists(temporaryPath));
        assertEquals("legacy", Files.readString(path(legacy, legacy.getJSONArray("photos").getJSONObject(0))));
    }

    @Test void preparationFailureRetainsAllOriginalsAndRejectsForgedPhotoReferences() throws Exception
    {
        JSONObject legacy = legacy(), requested = JSON.parseObject(legacy.toJSONString());
        JSONObject temporary = upload(requested, 2, true);
        requested.getJSONArray("photos").add(temporary);
        JSONObject forged = new JSONObject(temporary);
        forged.put("uid", UUID.randomUUID().toString().replace("-", ""));
        requested.getJSONArray("photos").add(forged);
        assertThrows(ServiceException.class, () -> QualityReleasePhotos.normalize(10L, DOCUMENT,
                JSONArray.of(legacy), JSONArray.of(requested)));
        finish(TransactionSynchronization.STATUS_ROLLED_BACK);
        assertTrue(Files.exists(resourcePath(temporary.getString("fileName"))));
        assertEquals("legacy", Files.readString(path(legacy, legacy.getJSONArray("photos").getJSONObject(0))));
        try (var files = Files.list(resourcePath(PREFIX + legacy.getString("photoDirectory"))))
        { assertEquals(1, files.count()); }
    }

    @Test void exportsMixedNamesAndBytesForWholeRowAndSelectedPhoto() throws Exception
    {
        JSONObject legacy = legacy(), requested = JSON.parseObject(legacy.toJSONString());
        requested.getJSONArray("photos").add(upload(requested, 2, true));
        JSONArray saved = save(JSONArray.of(legacy), JSONArray.of(requested));
        JSONObject row = saved.getJSONObject(0), oldPhoto = row.getJSONArray("photos").getJSONObject(0);
        JSONObject newPhoto = row.getJSONArray("photos").getJSONObject(1);
        MockHttpServletResponse all = new MockHttpServletResponse();
        QualityReleasePhotos.export(10L, DOCUMENT, saved, null, null, all);
        Map<String, byte[]> allEntries = zip(all);
        String folder = QualityReleasePhotos.folderName(row) + "/";
        assertTrue(allEntries.containsKey(folder));
        assertArrayEquals("legacy".getBytes(StandardCharsets.UTF_8), allEntries.get(folder + oldPhoto.getString("name")));
        assertArrayEquals(image(true), allEntries.get(folder + newPhoto.getString("name")));
        MockHttpServletResponse singleRow = new MockHttpServletResponse();
        QualityReleasePhotos.export(10L, DOCUMENT, saved, row.getString("rowId"), null, singleRow);
        assertEquals(java.util.Set.of(oldPhoto.getString("name"), newPhoto.getString("name")), zip(singleRow).keySet());
        MockHttpServletResponse selected = new MockHttpServletResponse();
        QualityReleasePhotos.export(10L, DOCUMENT, saved, row.getString("rowId"), java.util.List.of(newPhoto.getString("uid")), selected);
        assertArrayEquals(image(true), zip(selected).get(newPhoto.getString("name")));
        // 直接验证单张下载的业务入口、响应名与原件内容。
        SfQualityMonitorRelease release = new SfQualityMonitorRelease();
        release.setReleaseId(10L); release.setReleaseNo(DOCUMENT);
        release.setFormJson(JSONObject.of("data", JSONObject.of("packingListRows", saved)).toJSONString());
        SfQualityMonitorReleaseMapper mapper = mock(SfQualityMonitorReleaseMapper.class);
        when(mapper.selectQualityMonitorReleaseByIdForUpdate(10L)).thenReturn(release);
        SfQualityMonitorReleaseServiceImpl service = new SfQualityMonitorReleaseServiceImpl();
        ReflectionTestUtils.setField(service, "releaseMapper", mapper);
        for (JSONObject photo : java.util.List.of(oldPhoto, newPhoto))
        {
            MockHttpServletResponse download = new MockHttpServletResponse();
            service.downloadPackingPhoto(10L, row.getString("rowId"), photo.getString("uid"), download);
            assertEquals(FileUtils.percentEncode(photo.getString("name")), download.getHeader("download-filename"));
            assertArrayEquals(Files.readAllBytes(path(row, photo)), download.getContentAsByteArray());
        }
    }

    @Test void validatesUploadSequenceTextLengthBeforeWriting()
    {
        assertThrows(ServiceException.class, () -> QualityReleasePhotos.upload(10L, "row", "x".repeat(501), "图", "名", 1, null));
    }

    private JSONObject row(String rowId, String sequence)
    {
        JSONObject row = new JSONObject();
        row.put("rowId", rowId); row.put("sequence", sequence);
        row.put("partDrawingNo", "14004872"); row.put("description", "钢六角螺栓");
        row.put("photos", new JSONArray());
        return row;
    }

    private JSONObject legacy() throws Exception
    {
        JSONObject row = row("old-row", "004");
        row.put("photoDirectory", DOCUMENT + "/14004872_钢六角螺栓");
        JSONObject photo = new JSONObject();
        photo.put("uid", "a".repeat(32)); photo.put("name", "14004872_钢六角螺栓_001.jpg");
        photo.put("originalFilename", photo.getString("name"));
        photo.put("fileName", PREFIX + row.getString("photoDirectory") + "/" + photo.getString("name"));
        photo.put("size", 6L);
        Path path = resourcePath(photo.getString("fileName"));
        Files.createDirectories(path.getParent()); Files.writeString(path, "legacy");
        row.getJSONArray("photos").add(photo);
        return row;
    }

    private JSONObject upload(JSONObject row, int photoSequence, boolean png) throws Exception
    {
        return QualityReleasePhotos.upload(10L, row.getString("rowId"), row.getString("sequence"),
                row.getString("partDrawingNo"), row.getString("description"), photoSequence,
                new MockMultipartFile("file", png ? "camera.png" : "camera.jpeg", png ? "image/png" : "image/jpeg", image(png)));
    }

    private byte[] image(boolean png) throws Exception
    {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, 0x123456);
        ImageIO.write(image, png ? "png" : "jpg", bytes);
        return bytes.toByteArray();
    }

    private Path path(JSONObject row, JSONObject photo) { return QualityReleasePhotos.resolve(DOCUMENT, row, photo); }
    private Path resourcePath(String resource) { return profile.resolve(resource.substring("/profile/".length())); }

    private JSONArray save(JSONArray old, JSONArray requested)
    {
        JSONArray result = QualityReleasePhotos.normalize(10L, DOCUMENT, old, requested);
        finish(TransactionSynchronization.STATUS_COMMITTED);
        begin();
        return JSON.parseArray(result.toJSONString());
    }

    private void begin()
    {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
    }

    private void finish(int status)
    {
        try
        { for (var callback : TransactionSynchronizationManager.getSynchronizations()) callback.afterCompletion(status); }
        finally
        {
            TransactionSynchronizationManager.clearSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    private Map<String, byte[]> zip(MockHttpServletResponse response) throws Exception
    {
        Map<String, byte[]> result = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()), StandardCharsets.UTF_8))
        { for (var entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) result.put(entry.getName(), zip.readAllBytes()); }
        return result;
    }
}

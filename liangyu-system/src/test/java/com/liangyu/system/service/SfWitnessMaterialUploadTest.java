package com.liangyu.system.service;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSONArray;
import com.liangyu.common.config.LiangYuConfig;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.utils.WitnessNoticeSupplementSupport;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

/** 验证现场资料 UUID 命名及原有回执归属契约，不连接数据库。 */
class SfWitnessMaterialUploadTest
{
    @TempDir Path root;
    private String oldProfile;
    private SfWitnessMaterialService service;

    @BeforeEach void setup()
    {
        oldProfile = LiangYuConfig.getProfile();
        new LiangYuConfig().setProfile(root.toString());
        service = new SfWitnessMaterialService();
        ReflectionTestUtils.setField(service, "receiptSecret", "test-only-material-secret");
    }

    @AfterEach void restore() { new LiangYuConfig().setProfile(oldProfile); }

    @Test void sameNamePhotosHaveUniqueStoredNamesAndReceiptsRemainBoundToNoticeAndUser()
    {
        var file = new MockMultipartFile("file", "image.jpg", "image/jpeg", new byte[]{1});
        var first = service.upload(1L, 8L, "办理人", file);
        var second = service.upload(1L, 8L, "办理人", file);
        assertNotEquals(first.getString("fileName"), second.getString("fileName"));
        assertTrue(first.getString("fileName").matches(".*/[0-9a-f]{32}\\.jpg"));
        assertEquals("image.jpg", first.getString("name"));
        assertEquals("image.jpg", first.getString("originalFilename"));
        assertEquals("exec_site", first.getString("sectionKey"));
        var incoming = new JSONArray(); incoming.add(first); incoming.add(second);
        assertEquals(2, service.resolve(1L, 8L, incoming, new JSONArray()).size());
        assertThrows(ServiceException.class, () -> service.resolve(2L, 8L, incoming, new JSONArray()));
        assertThrows(ServiceException.class, () -> service.resolve(1L, 9L, incoming, new JSONArray()));
        first.put("fileName", "/profile/forged.jpg");
        var resolved = service.resolve(1L, 8L, incoming, new JSONArray());
        assertNotEquals("/profile/forged.jpg", resolved.getJSONObject(0).getString("fileName"));
    }

    @Test void supplementRetainsOriginalFileName()
    {
        var item = service.upload(1L, 8L, "办理人",
                new MockMultipartFile("file", "补充说明.txt", "text/plain", new byte[]{1}), WitnessNoticeSupplementSupport.SECTION);
        assertTrue(item.getString("fileName").endsWith("/补充说明.txt"));
    }
}

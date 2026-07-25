package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDqtUploadRecord;
import com.liangyu.system.mapper.SfDqtUploadRecordMapper;

/**
 * 电气通上传记录服务测试。
 *
 * 功能职责：验证手工登记待处理记录、主文档边界和待处理编辑权限。
 * 输入：来源文本、主文档元数据及当前 CMS 用户身份。
 * 输出：待处理记录或可修正的业务异常。
 * 约束：不连接数据库，测试仅通过公共 Service 接口观察行为。
 */
class SfDqtUploadRecordServiceImplTest
{
    private SfDqtUploadRecordServiceImpl service;

    private SfDqtUploadRecordMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfDqtUploadRecordServiceImpl();
        mapper = org.mockito.Mockito.mock(SfDqtUploadRecordMapper.class);
        Field field = SfDqtUploadRecordServiceImpl.class.getDeclaredField("uploadRecordMapper");
        field.setAccessible(true);
        field.set(service, mapper);
    }

    @Test
    void registersManualUploadAsPendingWithUploaderSnapshot()
    {
        SfDqtUploadRecord record = validRecord();
        when(mapper.insertUploadRecord(any(SfDqtUploadRecord.class))).thenReturn(1);

        assertEquals(1, service.addPending(record, 7L, "tester", "张工"));
        assertEquals(0, record.getProcessStatus());
        assertEquals(7L, record.getUploaderUserId());
        assertEquals("张工", record.getUploaderName());
        verify(mapper).insertUploadRecord(record);
    }

    @Test
    void requiresExactlyOneSupportedMainDocument()
    {
        SfDqtUploadRecord missing = validRecord();
        missing.setMainDocumentJson("");
        ServiceException missingError = assertThrows(ServiceException.class,
                () -> service.addPending(missing, 7L, "tester", "张工"));
        assertEquals("请上传联系单主文档", missingError.getMessage());

        SfDqtUploadRecord unsupported = validRecord();
        unsupported.setMainDocumentJson(
                "{\"name\":\"联系单.xlsx\",\"fileName\":\"/profile/upload/2026/07/25/a.xlsx\",\"size\":1024}");
        ServiceException typeError = assertThrows(ServiceException.class,
                () -> service.addPending(unsupported, 7L, "tester", "张工"));
        assertEquals("联系单主文档仅支持 Word、PDF 或图片", typeError.getMessage());
    }

    @Test
    void storesOnlyTrustedMainDocumentMetadata()
    {
        SfDqtUploadRecord record = validRecord();
        record.setMainDocumentJson(
                "{\"name\":\"联系单.pdf\",\"fileName\":\"/profile/upload/2026/07/25/a.pdf\",\"size\":1024,"
                        + "\"url\":\"javascript:alert(1)\",\"extra\":\"x\"}");
        when(mapper.insertUploadRecord(any(SfDqtUploadRecord.class))).thenReturn(1);

        service.addPending(record, 7L, "tester", "张工");

        JSONObject stored = JSON.parseObject(record.getMainDocumentJson());
        assertEquals("联系单.pdf", stored.getString("name"));
        assertEquals("/profile/upload/2026/07/25/a.pdf", stored.getString("fileName"));
        assertEquals(1024L, stored.getLongValue("size"));
        assertFalse(stored.containsKey("url"));
        assertFalse(stored.containsKey("extra"));
    }

    @Test
    void onlyUploaderOrHandlerCanEditPendingRecord()
    {
        SfDqtUploadRecord existing = validRecord();
        existing.setUploadId(10L);
        existing.setUploaderUserId(7L);
        existing.setUploaderName("张工");
        existing.setProcessStatus(0);
        existing.setRevision(2);
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(existing);

        SfDqtUploadRecord input = validRecord();
        input.setUploadId(10L);
        input.setRevision(2);
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updatePending(input, 8L, "other", false));
        assertEquals("仅上传人或处理专员可以编辑待处理记录", error.getMessage());

        when(mapper.updateUploadRecord(any(SfDqtUploadRecord.class))).thenReturn(1);
        assertEquals(1, service.updatePending(input, 8L, "handler", true));
        verify(mapper).updateUploadRecord(input);
    }

    @Test
    void processedRecordIsReadOnly()
    {
        SfDqtUploadRecord existing = validRecord();
        existing.setUploadId(10L);
        existing.setUploaderUserId(7L);
        existing.setProcessStatus(1);
        existing.setRevision(0);
        when(mapper.selectUploadRecordByIdForUpdate(10L)).thenReturn(existing);

        SfDqtUploadRecord input = validRecord();
        input.setUploadId(10L);
        input.setRevision(0);
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updatePending(input, 7L, "tester", false));
        assertEquals("已处理的电气通上传记录不允许修改", error.getMessage());
    }

    private SfDqtUploadRecord validRecord()
    {
        SfDqtUploadRecord record = new SfDqtUploadRecord();
        record.setExternalSupervisorName("施立梅");
        record.setSourceProjectName("阳江核电厂");
        record.setProblemDescription("现场发现质量问题，需要联系厂内协调。");
        record.setRemark("期望三日内回复");
        record.setMainDocumentJson(
                "{\"name\":\"联系单.pdf\",\"fileName\":\"/profile/upload/2026/07/25/a.pdf\",\"size\":1024}");
        return record;
    }
}

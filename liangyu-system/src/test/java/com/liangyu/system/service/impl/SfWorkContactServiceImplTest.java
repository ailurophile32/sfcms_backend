package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.exception.ServiceException;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.mapper.SysDeptMapper;
import com.liangyu.system.service.ISysFormCodeService;

/**
 * 工作联系单草稿服务测试。
 *
 * 功能职责：验证厂内联系单草稿保存的公共服务行为。
 * 输入：合法的厂内项目、信息录入字段及当前创建人。
 * 输出：生成的联系单编号和新增持久化调用。
 * 约束：不连接数据库；项目有效性与编号生成通过服务依赖模拟。
 */
class SfWorkContactServiceImplTest
{
    private SfWorkContactServiceImpl service;

    private SfWorkContactMapper mapper;

    private ISysFormCodeService formCodeService;

    private SysDeptMapper deptMapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SfWorkContactServiceImpl();
        mapper = org.mockito.Mockito.mock(SfWorkContactMapper.class);
        formCodeService = org.mockito.Mockito.mock(ISysFormCodeService.class);
        deptMapper = org.mockito.Mockito.mock(SysDeptMapper.class);
        setField("workContactMapper", mapper);
        setField("formCodeService", formCodeService);
        setField("deptMapper", deptMapper);
    }

    @Test
    void savesFactoryDraftWithGeneratedWorkContactCode() throws Exception
    {
        SfWorkContact contact = validFactoryDraft();
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(formCodeService.nextCode(BusinessFormKey.WORK_CONTACT.code(), "tester"))
            .thenReturn("GZLX-2026-0724-001");
        when(mapper.insertWorkContact(any(SfWorkContact.class))).thenReturn(1);

        assertEquals(1, service.addDraft(contact, "tester"));
        assertEquals("GZLX-2026-0724-001", contact.getContactNo());
        verify(mapper).insertWorkContact(contact);
    }

    @Test
    void rejectsDraftOutsideActiveInternalWitnessPlans()
    {
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(validFactoryDraft(), "tester"));

        assertEquals("所选项目工号不在有效厂内见证计划中", error.getMessage());
    }

    @Test
    void requiresNcrNumberWhenFactoryNcrIsInvolved()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setInvolvesFactoryNcr(1);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester"));

        assertEquals("涉及厂内NCR时必须填写厂内NCR编号", error.getMessage());
    }

    @Test
    void rejectsSupplierScopeEvenWhenItIsSubmittedDirectly()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactScope(0);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester"));

        assertEquals("当前仅支持厂内工作联系单草稿", error.getMessage());
    }

    @Test
    void snapshotsOnlyActiveSelectedDepartments()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setInvolvedDeptIds(List.of(12L));
        SysDept department = new SysDept();
        department.setDeptId(12L);
        department.setDeptName("发电机事业部");
        department.setStatus("0");
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(deptMapper.selectDeptList(any(SysDept.class))).thenReturn(List.of(department));
        when(formCodeService.nextCode(eq(BusinessFormKey.WORK_CONTACT.code()), eq("tester")))
            .thenReturn("GZLX-2026-0724-002");
        when(mapper.insertWorkContact(any(SfWorkContact.class))).thenReturn(1);

        service.addDraft(contact, "tester");

        assertEquals("[{\"deptId\":12,\"deptName\":\"发电机事业部\"}]", contact.getInvolvedDeptJson());
    }

    @Test
    void rejectsDraftEditByNonCreator()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("creator");
        SfWorkContact input = validFactoryDraft();
        input.setContactId(8L);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updateDraft(input, "tester"));

        assertEquals("仅创建人可以编辑草稿", error.getMessage());
    }

    @Test
    void rejectsEditWithoutContactId()
    {
        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updateDraft(validFactoryDraft(), "tester"));

        assertEquals("修改草稿必须提供联系单ID", error.getMessage());
    }

    @Test
    void rejectsAddWithExistingContactId()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setContactId(8L);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.addDraft(contact, "tester"));

        assertEquals("新增草稿不能携带联系单ID", error.getMessage());
    }

    @Test
    void rejectsStaleDraftEdit()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setCreateBy("tester");
        existing.setRevision(2);
        SfWorkContact input = validFactoryDraft();
        input.setContactId(8L);
        input.setRevision(1);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.updateDraft(input, "tester"));

        assertEquals("工作联系单已被更新，请刷新后重试", error.getMessage());
    }

    @Test
    void updatesCurrentDraftVersion()
    {
        SfWorkContact existing = validFactoryDraft();
        existing.setContactId(8L);
        existing.setContactNo("GZLX-2026-0725-001");
        existing.setCreateBy("tester");
        existing.setRevision(2);
        SfWorkContact input = validFactoryDraft();
        input.setContactId(8L);
        input.setRevision(2);
        when(mapper.selectWorkContactByIdForUpdate(8L)).thenReturn(existing);
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(mapper.updateWorkContact(any(SfWorkContact.class))).thenReturn(1);

        assertEquals(1, service.updateDraft(input, "tester"));
        assertEquals("GZLX-2026-0725-001", input.getContactNo());
        assertEquals(3, input.getRevision());
        verify(mapper).updateWorkContact(input);
    }

    @Test
    void storesOnlyTrustedAttachmentFields()
    {
        SfWorkContact contact = validFactoryDraft();
        contact.setFeedbackAttachmentJson("[{\"name\":\"说明.pdf\",\"fileName\":\"/profile/upload/2026/07/25/a.pdf\",\"url\":\"javascript:alert(1)\",\"extra\":\"x\"}]");
        when(mapper.countActiveInternalProject("J-001", "项目A")).thenReturn(1);
        when(formCodeService.nextCode(BusinessFormKey.WORK_CONTACT.code(), "tester"))
            .thenReturn("GZLX-2026-0725-001");
        when(mapper.insertWorkContact(any(SfWorkContact.class))).thenReturn(1);

        service.addDraft(contact, "tester");

        JSONObject stored = JSON.parseArray(contact.getFeedbackAttachmentJson()).getJSONObject(0);
        assertEquals("说明.pdf", stored.getString("name"));
        assertEquals("/profile/upload/2026/07/25/a.pdf", stored.getString("fileName"));
        assertFalse(stored.containsKey("url"));
        assertFalse(stored.containsKey("extra"));
    }

    private SfWorkContact validFactoryDraft()
    {
        SfWorkContact contact = new SfWorkContact();
        contact.setContactScope(1);
        contact.setJobNo("J-001");
        contact.setProjectName("项目A");
        contact.setSubject("关于【J-001】的工作联系单");
        contact.setProblemCategory(0);
        contact.setInvolvesFactoryNcr(0);
        contact.setSupervisionOpinion("需要协调的质量问题说明");
        return contact;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SfWorkContactServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}

package com.liangyu.system.service.impl;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.enums.BusinessFormKey;
import com.liangyu.system.mapper.SfWorkContactMapper;
import com.liangyu.system.service.ISysFormCodeService;

/**
 * 工作联系单草稿事务写入器。
 *
 * 功能职责：在独立 Spring 事务边界内生成联系单编号并写入一条或整批草稿。
 * 输入：已完成业务校验的草稿集合和当前操作人。
 * 输出：单条受影响行数，或整批写入完成。
 * 约束：不解析 Excel；整批任一写入失败时抛出异常触发全部回滚。
 */
@Service
public class SfWorkContactDraftWriter
{
    private final SfWorkContactMapper workContactMapper;

    private final ISysFormCodeService formCodeService;

    /**
     * 创建草稿事务写入器。
     * 输入：工作联系单 Mapper 和现有表单编码服务。
     * 输出：可由 Spring 代理的写入器实例。
     */
    public SfWorkContactDraftWriter(SfWorkContactMapper workContactMapper, ISysFormCodeService formCodeService)
    {
        this.workContactMapper = workContactMapper;
        this.formCodeService = formCodeService;
    }

    /**
     * 写入单条草稿。
     * 输入：已校验草稿和操作人。
     * 输出：数据库受影响行数。
     */
    @Transactional(rollbackFor = Exception.class)
    public int insertDraft(SfWorkContact contact, String operName)
    {
        return prepareAndInsert(contact, operName);
    }

    /**
     * 原子写入整批草稿。
     * 输入：全部校验通过的草稿和操作人。
     * 输出：无。
     * 约束：必须由 Spring 代理调用，任一插入失败即抛异常回滚整批。
     */
    @Transactional(rollbackFor = Exception.class)
    public void insertDrafts(List<SfWorkContact> contacts, String operName)
    {
        if (contacts.isEmpty()) return;
        List<String> codes = formCodeService.nextCodes(BusinessFormKey.WORK_CONTACT.code(), contacts.size(), operName);
        for (int index = 0; index < contacts.size(); index++)
            prepareDraft(contacts.get(index), codes.get(index), operName);
        List<SfWorkContact> inserted = workContactMapper.insertWorkContacts(contacts);
        if (inserted.size() != contacts.size()) throw new ServiceException("工作联系单草稿导入失败，请重试");
        // RETURNING 顺序不作为契约；使用稳定编号匹配真实主键，保留原有回填行为。
        java.util.Map<String, Long> ids = new java.util.HashMap<>();
        for (SfWorkContact contact : inserted) ids.put(contact.getContactNo(), contact.getContactId());
        for (SfWorkContact contact : contacts)
        {
            Long id = ids.get(contact.getContactNo());
            if (id == null)
                throw new ServiceException("工作联系单草稿导入失败，请重试");
            contact.setContactId(id);
        }
    }

    /**
     * 为已校验草稿补齐服务端字段并执行插入。
     * 输入：草稿和操作人。
     * 输出：数据库受影响行数。
     */
    private int prepareAndInsert(SfWorkContact contact, String operName)
    {
        prepareDraft(contact, formCodeService.nextCode(BusinessFormKey.WORK_CONTACT.code(), operName), operName);
        return workContactMapper.insertWorkContact(contact);
    }

    /** 单条与批量写入共用服务端字段，编号只能来自当前事务中的编码规则。 */
    private void prepareDraft(SfWorkContact contact, String code, String operName)
    {
        contact.setContactNo(code);
        contact.setCreateBy(operName);
        contact.setUpdateBy(operName);
        contact.setDelFlag("0");
        contact.setRevision(0);
    }
}

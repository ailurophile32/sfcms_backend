package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.DateUtils;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.html.EscapeUtil;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.SfWorkAreaStaff;
import com.liangyu.system.domain.SfWorkAreaStaffUser;
import com.liangyu.system.mapper.SfWorkAreaStaffMapper;
import com.liangyu.system.service.ISfDictDataService;
import com.liangyu.system.service.ISfWorkAreaStaffService;
import com.liangyu.system.service.ISysUserService;

/**
 * 工区人员配置 Service 实现。
 *
 * 功能职责：实现工区人员配置查询、保存、状态变更、引用保护删除和人员选项查询。
 * 输入：页面筛选条件、抽屉表单数据、配置ID集合和当前操作人。
 * 输出：配置列表、详情、人员选项或数据库影响行数。
 * 约束：保存时校验工区字典和人员有效性，删除时检查后续业务引用。
 *
 * @author codex
 */
@Service
public class SfWorkAreaStaffServiceImpl implements ISfWorkAreaStaffService
{
    private static final int MAX_REMARK_LENGTH = 500;

    @Autowired
    private SfWorkAreaStaffMapper workAreaStaffMapper;

    @Autowired
    private ISfDictDataService dictDataService;

    @Autowired
    private ISysUserService userService;

    @Override
    public List<SfWorkAreaStaff> selectWorkAreaStaffList(SfWorkAreaStaff workAreaStaff)
    {
        return workAreaStaffMapper.selectWorkAreaStaffList(workAreaStaff);
    }

    @Override
    public SfWorkAreaStaff selectWorkAreaStaffById(Long configId)
    {
        SfWorkAreaStaff workAreaStaff = workAreaStaffMapper.selectWorkAreaStaffById(configId);
        if (workAreaStaff == null)
        {
            return null;
        }
        List<SfWorkAreaStaffUser> staffUsers = workAreaStaffMapper.selectWorkAreaStaffUsersByConfigId(configId);
        List<SfWorkAreaStaffUser> qualityUsers = workAreaStaffMapper.selectQualityUsersByConfigId(configId);
        workAreaStaff.setQualityUsers(qualityUsers);
        workAreaStaff.setQualityUserIds(qualityUsers.stream().map(SfWorkAreaStaffUser::getUserId).toList());
        workAreaStaff.setStaffUsers(staffUsers);
        workAreaStaff.setStaffUserIds(staffUsers.stream().map(SfWorkAreaStaffUser::getUserId).collect(Collectors.toList()));
        return workAreaStaff;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int insertWorkAreaStaff(SfWorkAreaStaff workAreaStaff)
    {
        normalize(workAreaStaff);
        validateWorkAreaStaff(workAreaStaff, false);
        if (workAreaStaffMapper.selectWorkAreaStaffByWorkArea(workAreaStaff.getWorkArea()) != null)
        {
            throw new ServiceException("新增失败：该工区已存在人员配置，请编辑原记录");
        }
        workAreaStaff.setCreateTime(DateUtils.getNowDate());
        workAreaStaff.setCreateUserId(SecurityUtils.getUserId());
        int rows = workAreaStaffMapper.insertWorkAreaStaff(workAreaStaff);
        refreshStaffUsers(workAreaStaff);
        refreshQualityUsers(workAreaStaff);
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int updateWorkAreaStaff(SfWorkAreaStaff workAreaStaff)
    {
        if (workAreaStaff.getConfigId() == null)
        {
            throw new ServiceException("配置ID不能为空");
        }
        SfWorkAreaStaff existed = workAreaStaffMapper.selectWorkAreaStaffById(workAreaStaff.getConfigId());
        if (existed == null)
        {
            throw new ServiceException("工区人员配置不存在");
        }
        normalize(workAreaStaff);
        String normalizedWorkArea = normalizeWorkArea(workAreaStaff.getWorkArea());
        if (!StringUtils.equals(existed.getWorkArea(), normalizedWorkArea))
        {
            throw new ServiceException("工区保存后不可修改");
        }
        workAreaStaff.setWorkArea(normalizedWorkArea);
        validateWorkAreaStaff(workAreaStaff, true);
        workAreaStaff.setUpdateTime(DateUtils.getNowDate());
        int rows = workAreaStaffMapper.updateWorkAreaStaff(workAreaStaff);
        workAreaStaffMapper.deleteWorkAreaStaffUsersByConfigId(workAreaStaff.getConfigId());
        refreshStaffUsers(workAreaStaff);
        refreshQualityUsers(workAreaStaff);
        return rows;
    }

    @Override
    public int updateWorkAreaStaffStatus(Long[] configIds, String status, String operName)
    {
        if (configIds == null || configIds.length == 0)
        {
            throw new ServiceException("请选择要操作的工区配置");
        }
        if (!UserConstants.NORMAL.equals(status) && !UserConstants.USER_DISABLE.equals(status))
        {
            throw new ServiceException("状态只能为启用或停用");
        }
        return workAreaStaffMapper.updateWorkAreaStaffStatus(configIds, status, operName);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteWorkAreaStaffByIds(Long[] configIds)
    {
        if (configIds == null || configIds.length == 0)
        {
            throw new ServiceException("请选择要删除的工区配置");
        }
        List<SfWorkAreaStaff> configs = workAreaStaffMapper.selectWorkAreaStaffByIds(configIds);
        if (configs.isEmpty())
        {
            throw new ServiceException("工区人员配置不存在");
        }
        List<String> workAreas = configs.stream().map(SfWorkAreaStaff::getWorkArea).filter(StringUtils::isNotBlank)
                .distinct().collect(Collectors.toList());
        List<Map<String, Object>> refs = workAreaStaffMapper.selectWorkAreaReferenceSummary(workAreas);
        if (!refs.isEmpty())
        {
            String message = refs.stream().map(item -> item.get("workArea") + "被" + item.get("moduleName") + "引用"
                    + item.get("refCount") + "条").collect(Collectors.joining("；"));
            throw new ServiceException("删除失败：" + message);
        }
        workAreaStaffMapper.deleteWorkAreaStaffUsersByConfigIds(configIds);
        workAreaStaffMapper.deleteQualityUsersByConfigIds(configIds);
        return workAreaStaffMapper.deleteWorkAreaStaffByIds(configIds);
    }

    @Override
    public List<Map<String, Object>> selectUserOptions()
    {
        SysUser query = new SysUser();
        query.setStatus(UserConstants.NORMAL);
        query.setActiveFlag(UserConstants.YES);
        return userService.selectUserList(query).stream().map(this::toUserOption).collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> selectWorkAreaOptions()
    {
        return dictDataService.selectDictDataByDictType("work_area").stream().map(dict -> {
            Map<String, Object> option = new LinkedHashMap<>();
            option.put("label", dict.getDictLabel());
            option.put("value", dict.getDictValue());
            option.put("key", dict.getDictCode());
            option.put("listClass", dict.getListClass());
            return option;
        }).collect(Collectors.toList());
    }

    private void normalize(SfWorkAreaStaff workAreaStaff)
    {
        workAreaStaff.setWorkArea(StringUtils.trimToEmpty(workAreaStaff.getWorkArea()));
        workAreaStaff.setStatus(StringUtils.defaultIfBlank(workAreaStaff.getStatus(), UserConstants.NORMAL));
        workAreaStaff.setSortOrder(workAreaStaff.getSortOrder() == null ? 0 : workAreaStaff.getSortOrder());
        String remark = StringUtils.defaultString(workAreaStaff.getRemark());
        remark = EscapeUtil.clean(remark).trim();
        if (remark.length() > MAX_REMARK_LENGTH)
        {
            throw new ServiceException("备注长度不能超过500个字符");
        }
        workAreaStaff.setRemark(StringUtils.isBlank(remark) ? null : remark);
        workAreaStaff.setQualityUserIds(workAreaStaff.getQualityUserIds() == null ? List.of()
                : workAreaStaff.getQualityUserIds().stream().filter(Objects::nonNull).distinct().toList());
        workAreaStaff.setStaffUserIds(workAreaStaff.getStaffUserIds() == null ? List.of()
                : workAreaStaff.getStaffUserIds().stream().filter(Objects::nonNull).distinct().collect(Collectors.toList()));
    }

    private void validateWorkAreaStaff(SfWorkAreaStaff workAreaStaff, boolean edit)
    {
        if (StringUtils.isBlank(workAreaStaff.getWorkArea()))
        {
            throw new ServiceException("工区不能为空");
        }
        workAreaStaff.setWorkArea(normalizeWorkArea(workAreaStaff.getWorkArea()));
        if (workAreaStaff.getStaffUserIds().isEmpty())
        {
            throw new ServiceException("关联人员不能为空");
        }
        if (!UserConstants.NORMAL.equals(workAreaStaff.getStatus())
                && !UserConstants.USER_DISABLE.equals(workAreaStaff.getStatus()))
        {
            throw new ServiceException("状态只能为启用或停用");
        }
        if (!edit && workAreaStaff.getConfigId() != null)
        {
            throw new ServiceException("新增配置不能传入配置ID");
        }
    }

    private String normalizeWorkArea(String workArea)
    {
        List<SfDictData> dictList = dictDataService.selectDictDataByDictType("work_area");
        for (SfDictData dict : dictList)
        {
            if (workArea.equalsIgnoreCase(dict.getDictValue()) || workArea.equals(dict.getDictLabel()))
            {
                return dict.getDictValue();
            }
        }
        throw new ServiceException("工区[" + workArea + "]在数据字典中不存在或已停用，请先维护工区字典");
    }

    private void refreshStaffUsers(SfWorkAreaStaff workAreaStaff)
    {
        List<SfWorkAreaStaffUser> staffUsers = new ArrayList<>();
        for (Long userId : workAreaStaff.getStaffUserIds())
        {
            SysUser user = userService.selectUserById(userId);
            if (user == null || !UserConstants.NORMAL.equals(user.getStatus())
                    || !UserConstants.YES.equals(user.getActiveFlag())
                    || !UserConstants.NORMAL.equals(user.getDelFlag()))
            {
                throw new ServiceException("关联人员[" + userId + "]不存在或已停用");
            }
            SfWorkAreaStaffUser staffUser = new SfWorkAreaStaffUser();
            staffUser.setConfigId(workAreaStaff.getConfigId());
            staffUser.setUserId(user.getUserId());
            staffUser.setUserName(StringUtils.defaultString(user.getUserName()));
            staffUser.setNickName(StringUtils.defaultIfBlank(user.getNickName(), user.getUserName()));
            staffUser.setDeptName(getDeptName(user));
            staffUsers.add(staffUser);
        }
        workAreaStaffMapper.insertWorkAreaStaffUsers(staffUsers);
    }

    private void refreshQualityUsers(SfWorkAreaStaff workAreaStaff)
    {
        for (Long userId : workAreaStaff.getQualityUserIds())
        {
            SysUser user = userService.selectUserById(userId);
            if (user == null || !UserConstants.NORMAL.equals(user.getStatus())
                    || !UserConstants.YES.equals(user.getActiveFlag())
                    || !UserConstants.NORMAL.equals(user.getDelFlag()))
                throw new ServiceException("质控人员[" + userId + "]不存在或已停用");
        }
        workAreaStaffMapper.deleteQualityUsersByConfigIds(new Long[] {workAreaStaff.getConfigId()});
        if (!workAreaStaff.getQualityUserIds().isEmpty())
            workAreaStaffMapper.insertQualityUsers(workAreaStaff.getConfigId(), workAreaStaff.getQualityUserIds());
    }

    private Map<String, Object> toUserOption(SysUser user)
    {
        Map<String, Object> option = new LinkedHashMap<>();
        option.put("label", StringUtils.defaultIfBlank(user.getNickName(), user.getUserName()));
        option.put("value", user.getUserId());
        option.put("userName", user.getUserName());
        option.put("nickName", user.getNickName());
        option.put("deptName", getDeptName(user));
        return option;
    }

    private String getDeptName(SysUser user)
    {
        SysDept dept = user.getDept();
        return dept == null ? "" : StringUtils.defaultString(dept.getDeptName());
    }
}

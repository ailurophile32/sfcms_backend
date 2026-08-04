package com.liangyu.system.service.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.liangyu.common.annotation.DataScope;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.common.utils.bean.BeanValidators;
import com.liangyu.common.utils.spring.SpringUtils;
import com.liangyu.system.domain.SysRoleDept;
import com.liangyu.system.domain.SysRoleMenu;
import com.liangyu.system.domain.SysUserRole;
import com.liangyu.system.mapper.SysRoleDeptMapper;
import com.liangyu.system.mapper.SysRoleMapper;
import com.liangyu.system.mapper.SysRoleMenuMapper;
import com.liangyu.system.mapper.SysUserRoleMapper;
import com.liangyu.system.service.ISysRoleService;
import com.liangyu.system.utils.OptionSearchUtils;

/**
 * 角色 业务层处理
 * 
 * @author liangyu
 */
@Service
public class SysRoleServiceImpl implements ISysRoleService
{
    private static final Logger log = LoggerFactory.getLogger(SysRoleServiceImpl.class);

    @Autowired
    private SysRoleMapper roleMapper;

    @Autowired
    private SysRoleMenuMapper roleMenuMapper;

    @Autowired
    private SysUserRoleMapper userRoleMapper;

    @Autowired
    private SysRoleDeptMapper roleDeptMapper;

    @Autowired
    protected Validator validator;

    /**
     * 根据条件分页查询角色数据
     * 
     * @param role 角色信息
     * @return 角色数据集合信息
     */
    @Override
    @DataScope(deptAlias = "d")
    public List<SysRole> selectRoleList(SysRole role)
    {
        return roleMapper.selectRoleList(role);
    }

    /**
     * 查询远程下拉候选角色，并把已选角色补回候选池。
     */
    @Override
    @DataScope(deptAlias = "d")
    public List<SysRole> selectRoleOptions(SysRole role, String ids, Integer pageNum, Integer pageSize)
    {
        role.setFilter(OptionSearchUtils.normalizeKeyword(role.getFilter()));
        role.getParams().put("optionPageSize", OptionSearchUtils.normalizePageSize(pageSize));
        role.getParams().put("optionOffset", OptionSearchUtils.pageOffset(pageNum, pageSize));
        List<SysRole> matches = roleMapper.selectRoleOptionMatches(role);
        List<Long> roleIds = OptionSearchUtils.parseIds(ids);
        if (roleIds.isEmpty())
        {
            return matches;
        }
        return mergeRoles(matches, roleMapper.selectRoleOptionsByIds(role, roleIds));
    }

    private List<SysRole> mergeRoles(List<SysRole> matches, List<SysRole> selected)
    {
        LinkedHashMap<Long, SysRole> merged = new LinkedHashMap<>();
        for (SysRole role : matches)
        {
            merged.put(role.getRoleId(), role);
        }
        for (SysRole role : selected)
        {
            merged.putIfAbsent(role.getRoleId(), role);
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * 根据用户ID查询角色
     * 
     * @param userId 用户ID
     * @return 角色列表
     */
    @Override
    public List<SysRole> selectRolesByUserId(Long userId)
    {
        List<SysRole> userRoles = roleMapper.selectRolePermissionByUserId(userId);
        List<SysRole> roles = selectRoleAll();
        for (SysRole role : roles)
        {
            for (SysRole userRole : userRoles)
            {
                if (role.getRoleId().longValue() == userRole.getRoleId().longValue())
                {
                    role.setFlag(true);
                    break;
                }
            }
        }
        return roles;
    }

    /**
     * 根据用户ID查询权限
     * 
     * @param userId 用户ID
     * @return 权限列表
     */
    @Override
    public Set<String> selectRolePermissionByUserId(Long userId)
    {
        List<SysRole> perms = roleMapper.selectRolePermissionByUserId(userId);
        Set<String> permsSet = new HashSet<>();
        for (SysRole perm : perms)
        {
            if (StringUtils.isNotNull(perm))
            {
                permsSet.addAll(Arrays.asList(perm.getRoleKey().trim().split(",")));
            }
        }
        return permsSet;
    }

    /**
     * 查询所有角色
     * 
     * @return 角色列表
     */
    @Override
    public List<SysRole> selectRoleAll()
    {
        return SpringUtils.getAopProxy(this).selectRoleList(new SysRole());
    }

    /**
     * 根据用户ID获取角色选择框列表
     * 
     * @param userId 用户ID
     * @return 选中角色ID列表
     */
    @Override
    public List<Long> selectRoleListByUserId(Long userId)
    {
        return roleMapper.selectRoleListByUserId(userId);
    }

    /**
     * 通过角色ID查询角色
     * 
     * @param roleId 角色ID
     * @return 角色对象信息
     */
    @Override
    public SysRole selectRoleById(Long roleId)
    {
        return roleMapper.selectRoleById(roleId);
    }

    @Override
    public SysRole selectRoleByRoleKey(String roleKey)
    {
        return roleMapper.checkRoleKeyUnique(roleKey);
    }

    /**
     * 校验角色名称是否唯一
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    public boolean checkRoleNameUnique(SysRole role)
    {
        Long roleId = StringUtils.isNull(role.getRoleId()) ? -1L : role.getRoleId();
        SysRole info = roleMapper.checkRoleNameUnique(role.getRoleName());
        if (StringUtils.isNotNull(info) && info.getRoleId().longValue() != roleId.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 校验角色权限是否唯一
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    public boolean checkRoleKeyUnique(SysRole role)
    {
        Long roleId = StringUtils.isNull(role.getRoleId()) ? -1L : role.getRoleId();
        SysRole info = roleMapper.checkRoleKeyUnique(role.getRoleKey());
        if (StringUtils.isNotNull(info) && info.getRoleId().longValue() != roleId.longValue())
        {
            return UserConstants.NOT_UNIQUE;
        }
        return UserConstants.UNIQUE;
    }

    /**
     * 校验角色是否允许操作
     * 
     * @param role 角色信息
     */
    @Override
    public void checkRoleAllowed(SysRole role)
    {
        if (StringUtils.isNotNull(role.getRoleId()) && role.isAdmin())
        {
            throw new ServiceException("不允许操作超级管理员角色");
        }
    }

    /**
     * 校验角色是否有数据权限
     * 
     * @param roleIds 角色id
     */
    @Override
    public void checkRoleDataScope(Long... roleIds)
    {
        if (!SecurityUtils.isAdmin())
        {
            for (Long roleId : roleIds)
            {
                SysRole role = new SysRole();
                role.setRoleId(roleId);
                List<SysRole> roles = SpringUtils.getAopProxy(this).selectRoleList(role);
                if (StringUtils.isEmpty(roles))
                {
                    throw new ServiceException("没有权限访问角色数据！");
                }
            }
        }
    }

    /**
     * 通过角色ID查询角色使用数量
     * 
     * @param roleId 角色ID
     * @return 结果
     */
    @Override
    public int countUserRoleByRoleId(Long roleId)
    {
        return userRoleMapper.countUserRoleByRoleId(roleId);
    }

    /**
     * 新增保存角色信息
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    @Transactional
    public int insertRole(SysRole role)
    {
        if (StringUtils.isEmpty(role.getDataScope()))
        {
            role.setDataScope(Constants.Dept.DATA_SCOPE_ALL);
        }
        // 新增角色信息
        roleMapper.insertRole(role);
        return insertRoleMenu(role);
    }

    /**
     * 导入角色数据
     *
     * @param roleList 角色数据列表
     * @param isUpdateSupport 是否更新支持，如果已存在，则进行更新数据
     * @param operName 操作用户
     * @return 结果
     */
    @Override
    @Transactional
    public String importRole(List<SysRole> roleList, Boolean isUpdateSupport, String operName)
    {
        if (StringUtils.isNull(roleList) || roleList.size() == 0)
        {
            throw new ServiceException("导入角色数据不能为空！");
        }
        int successNum = 0;
        int failureNum = 0;
        StringBuilder successMsg = new StringBuilder();
        StringBuilder failureMsg = new StringBuilder();
        for (SysRole role : roleList)
        {
            try
            {
                normalizeImportRoleDefaults(role);
                BeanValidators.validateWithException(validator, role);
                SysRole existingRole = roleMapper.checkRoleKeyUnique(role.getRoleKey());
                if (StringUtils.isNull(existingRole))
                {
                    if (!checkRoleNameUnique(role))
                    {
                        throw new ServiceException("角色名称已存在");
                    }
                    role.setCreateBy(operName);
                    role.setMenuIds(new Long[0]);
                    insertRole(role);
                    successNum++;
                    successMsg.append("<br/>" + successNum + "、角色 " + role.getRoleName() + " 导入成功");
                }
                else if (isUpdateSupport)
                {
                    role.setRoleId(existingRole.getRoleId());
                    checkRoleAllowed(role);
                    checkRoleDataScope(role.getRoleId());
                    if (!checkRoleNameUnique(role))
                    {
                        throw new ServiceException("角色名称已存在");
                    }
                    role.setUpdateBy(operName);
                    role.setMenuIds(new Long[0]);
                    updateRole(role);
                    successNum++;
                    successMsg.append("<br/>" + successNum + "、角色 " + role.getRoleName() + " 更新成功");
                }
                else
                {
                    failureNum++;
                    failureMsg.append("<br/>" + failureNum + "、角色 " + role.getRoleName() + " 已存在");
                }
            }
            catch (Exception e)
            {
                failureNum++;
                String msg = "<br/>" + failureNum + "、角色 " + role.getRoleName() + " 导入失败：";
                failureMsg.append(msg + e.getMessage());
                log.error(msg, e);
            }
        }
        if (failureNum > 0)
        {
            failureMsg.insert(0, "很抱歉，导入失败！共 " + failureNum + " 条数据格式不正确，错误如下：");
            throw new ServiceException(failureMsg.toString());
        }
        successMsg.insert(0, "恭喜您，数据已全部导入成功！共 " + successNum + " 条，数据如下：");
        return successMsg.toString();
    }

    /**
     * 角色导入模板只保留页面可维护字段，入库必需字段在服务层统一补齐。
     */
    private void normalizeImportRoleDefaults(SysRole role)
    {
        if (StringUtils.isBlank(role.getRoleKey()))
        {
            role.setRoleKey(role.getRoleName());
        }
        if (role.getRoleSort() == null)
        {
            role.setRoleSort(0);
        }
        if (StringUtils.isBlank(role.getStatus()))
        {
            role.setStatus(UserConstants.ROLE_NORMAL);
        }
        if (StringUtils.isBlank(role.getDataScope()))
        {
            role.setDataScope(Constants.Dept.DATA_SCOPE_ALL);
        }
        if (role.getMenuIds() == null)
        {
            role.setMenuIds(new Long[0]);
        }
    }

    /**
     * 修改保存角色信息
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    @Transactional
    public int updateRole(SysRole role)
    {
        // 修改角色信息
        roleMapper.updateRole(role);
        // 删除角色与菜单关联
        roleMenuMapper.deleteRoleMenuByRoleId(role.getRoleId());
        return insertRoleMenu(role);
    }

    /**
     * 修改角色状态
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    public int updateRoleStatus(SysRole role)
    {
        return roleMapper.updateRole(role);
    }

    /**
     * 批量修改角色状态
     * 
     * @param roleIds 角色ID
     * @param status 角色状态
     * @param updateBy 更新人
     * @return 结果
     */
    @Override
    @Transactional
    public int batchUpdateRoleStatus(Long[] roleIds, String status, String updateBy)
    {
        if (!UserConstants.ROLE_NORMAL.equals(status) && !UserConstants.ROLE_DISABLE.equals(status))
        {
            throw new ServiceException("角色状态不正确");
        }
        if (roleIds == null || roleIds.length == 0)
        {
            return 0;
        }
        for (Long roleId : roleIds)
        {
            checkRoleAllowed(new SysRole(roleId));
            checkRoleDataScope(roleId);
        }

        int rows = 0;
        for (Long roleId : roleIds)
        {
            SysRole role = new SysRole(roleId);
            role.setStatus(status);
            role.setUpdateBy(updateBy);
            rows += updateRoleStatus(role);
        }
        return rows;
    }

    /**
     * 修改数据权限信息
     * 
     * @param role 角色信息
     * @return 结果
     */
    @Override
    @Transactional
    public int authDataScope(SysRole role)
    {
        // 修改角色信息
        roleMapper.updateRole(role);
        // 删除角色与部门关联
        roleDeptMapper.deleteRoleDeptByRoleId(role.getRoleId());
        // 新增角色和部门信息（数据权限）
        return insertRoleDept(role);
    }

    /**
     * 新增角色菜单信息
     * 
     * @param role 角色对象
     */
    public int insertRoleMenu(SysRole role)
    {
        int rows = 1;
        // 新增用户与角色管理
        List<SysRoleMenu> list = new ArrayList<SysRoleMenu>();
        if (role.getMenuIds() == null)
        {
            return rows;
        }
        for (Long menuId : role.getMenuIds())
        {
            SysRoleMenu rm = new SysRoleMenu();
            rm.setRoleId(role.getRoleId());
            rm.setMenuId(menuId);
            list.add(rm);
        }
        if (list.size() > 0)
        {
            rows = roleMenuMapper.batchRoleMenu(list);
        }
        return rows;
    }

    /**
     * 新增角色部门信息(数据权限)
     *
     * @param role 角色对象
     */
    public int insertRoleDept(SysRole role)
    {
        int rows = 1;
        // 新增角色与部门（数据权限）管理
        List<SysRoleDept> list = new ArrayList<SysRoleDept>();
        for (Long deptId : role.getDeptIds())
        {
            SysRoleDept rd = new SysRoleDept();
            rd.setRoleId(role.getRoleId());
            rd.setDeptId(deptId);
            list.add(rd);
        }
        if (list.size() > 0)
        {
            rows = roleDeptMapper.batchRoleDept(list);
        }
        return rows;
    }

    /**
     * 通过角色ID删除角色
     * 
     * @param roleId 角色ID
     * @return 结果
     */
    @Override
    @Transactional
    public int deleteRoleById(Long roleId)
    {
        // 删除角色与菜单关联
        roleMenuMapper.deleteRoleMenuByRoleId(roleId);
        // 删除角色与部门关联
        roleDeptMapper.deleteRoleDeptByRoleId(roleId);
        return roleMapper.deleteRoleById(roleId);
    }

    /**
     * 批量删除角色信息
     * 
     * @param roleIds 需要删除的角色ID
     * @return 结果
     */
    @Override
    @Transactional
    public int deleteRoleByIds(Long[] roleIds)
    {
        for (Long roleId : roleIds)
        {
            checkRoleAllowed(new SysRole(roleId));
            checkRoleDataScope(roleId);
            SysRole role = selectRoleById(roleId);
            if (countUserRoleByRoleId(roleId) > 0)
            {
                throw new ServiceException(String.format("%1$s已分配,不能删除", role.getRoleName()));
            }
        }
        // 删除角色与菜单关联
        roleMenuMapper.deleteRoleMenu(roleIds);
        // 删除角色与部门关联
        roleDeptMapper.deleteRoleDept(roleIds);
        return roleMapper.deleteRoleByIds(roleIds);
    }

    /**
     * 取消授权用户角色
     * 
     * @param userRole 用户和角色关联信息
     * @return 结果
     */
    @Override
    public int deleteAuthUser(SysUserRole userRole)
    {
        return userRoleMapper.deleteUserRoleInfo(userRole);
    }

    /**
     * 批量取消授权用户角色
     * 
     * @param roleId 角色ID
     * @param userIds 需要取消授权的用户数据ID
     * @return 结果
     */
    @Override
    public int deleteAuthUsers(Long roleId, Long[] userIds)
    {
        return userRoleMapper.deleteUserRoleInfos(roleId, userIds);
    }

    /**
     * 批量选择授权用户角色
     * 
     * @param roleId 角色ID
     * @param userIds 需要授权的用户数据ID
     * @return 结果
     */
    @Override
    public int insertAuthUsers(Long roleId, Long[] userIds)
    {
        // 新增用户与角色管理
        List<SysUserRole> list = new ArrayList<SysUserRole>();
        for (Long userId : userIds)
        {
            SysUserRole ur = new SysUserRole();
            ur.setUserId(userId);
            ur.setRoleId(roleId);
            list.add(ur);
        }
        return userRoleMapper.batchUserRole(list);
    }

}

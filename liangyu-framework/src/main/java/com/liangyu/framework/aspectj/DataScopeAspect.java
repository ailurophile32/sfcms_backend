package com.liangyu.framework.aspectj;

import java.util.ArrayList;
import java.util.List;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;
import com.liangyu.common.annotation.DataScope;
import com.liangyu.common.constant.Constants;
import com.liangyu.common.constant.UserConstants;
import com.liangyu.common.core.domain.BaseEntity;
import com.liangyu.common.core.domain.DataScopeCondition;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.common.core.text.Convert;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.common.utils.StringUtils;
import com.liangyu.framework.security.context.PermissionContextHolder;

/**
 * 数据过滤处理
 *
 * @author liangyu
 */
@Aspect
@Component
public class DataScopeAspect
{
    /**
     * 数据权限过滤关键字
     */
    public static final String DATA_SCOPE = "dataScope";

    @Before("@annotation(controllerDataScope)")
    public void doBefore(JoinPoint point, DataScope controllerDataScope) throws Throwable
    {
        clearDataScope(point);
        handleDataScope(point, controllerDataScope);
    }

    protected void handleDataScope(final JoinPoint joinPoint, DataScope controllerDataScope)
    {
        // 获取当前的用户
        LoginUser loginUser = SecurityUtils.getLoginUser();
        if (StringUtils.isNotNull(loginUser))
        {
            SysUser currentUser = loginUser.getUser();
            if (currentUser != null && currentUser.isAdmin())
            {
                setDataScope(joinPoint, DataScopeCondition.unrestricted());
            }
            // 如果是超级管理员，则不过滤数据
            if (StringUtils.isNotNull(currentUser) && !currentUser.isAdmin())
            {
                String permission = StringUtils.defaultIfEmpty(controllerDataScope.permission(), PermissionContextHolder.getContext());
                dataScopeFilter(joinPoint, currentUser, controllerDataScope.userAlias(), controllerDataScope.deptAlias(), controllerDataScope.userField(), controllerDataScope.deptField(), permission);
            }
        }
    }

    /**
     * 数据范围过滤
     *
     * @param joinPoint 切点
     * @param user 用户
     * @param deptAlias 部门别名
     * @param userAlias 用户别名
     * @param permission 权限字符
     */
    public static void dataScopeFilter(JoinPoint joinPoint, SysUser user, String userAlias, String deptAlias, String userField, String deptField, String permission)
    {
        List<Long> customRoleIds = new ArrayList<>();
        boolean all = false, department = false, departmentTree = false, self = false;
        for (SysRole role : user.getRoles())
        {
            if (StringUtils.equals(role.getStatus(), UserConstants.ROLE_DISABLE)
                    || (StringUtils.isNotEmpty(permission)
                    && !StringUtils.containsAny(role.getPermissions(), Convert.toStrArray(permission)))) continue;
            String scope = role.getDataScope();
            if (Constants.Dept.DATA_SCOPE_ALL.equals(scope)) { all = true; break; }
            if (Constants.Dept.DATA_SCOPE_CUSTOM.equals(scope) && role.getRoleId() != null)
                customRoleIds.add(role.getRoleId());
            if (Constants.Dept.DATA_SCOPE_DEPT.equals(scope)) department = true;
            if (Constants.Dept.DATA_SCOPE_DEPT_AND_CHILD.equals(scope)) departmentTree = true;
            if (Constants.Dept.DATA_SCOPE_SELF.equals(scope) && StringUtils.isNotBlank(userAlias)) self = true;
        }
        setDataScope(joinPoint, new DataScopeCondition(all, department, departmentTree, self,
                user.getDeptId(), user.getUserId(), customRoleIds));
    }

    private static void setDataScope(JoinPoint point, DataScopeCondition scope)
    {
        if (point.getArgs().length > 0 && point.getArgs()[0] instanceof BaseEntity entity)
            entity.getParams().put(DATA_SCOPE, scope);
    }

    /** 切面先拒绝全部范围，随后只能由当前登录身份覆盖。 */
    private void clearDataScope(final JoinPoint joinPoint)
    {
        setDataScope(joinPoint, DataScopeCondition.denied());
    }
}

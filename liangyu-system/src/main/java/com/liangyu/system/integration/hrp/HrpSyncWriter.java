package com.liangyu.system.integration.hrp;

import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.common.utils.SecurityUtils;
import com.liangyu.system.mapper.HrpSyncMapper;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** 每条记录独立提交，异常不污染后续记录；旧用户仅经专用白名单SQL更新。 */
@Service
public class HrpSyncWriter
{
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private final HrpSyncMapper mapper;
    private final TransactionTemplate rowTransaction;

    public HrpSyncWriter(HrpSyncMapper mapper, PlatformTransactionManager transactions)
    {
        this.mapper = mapper;
        rowTransaction = new TransactionTemplate(transactions);
        rowTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        rowTransaction.setTimeout(30);
    }

    /** 定时任务没有人工用户ID，不能把管理员ID伪装成任务操作者。 */
    public record Actor(String account, Long userId) {}
    /** 单次写入结果；部门未匹配仍可成功保存人员，但需要在结果中提示后续补齐。 */
    public record Change(boolean created, boolean departmentPending) {}
    /** 自动新增或更新完成后返回实际本地ID，供后续子部门和人员使用。 */
    public record DepartmentChange(long departmentId, boolean created) {}
    private record DepartmentSnapshot(DepartmentChange change, Map<Long, SysDept> tree) {}
    /** 岗位新增或更新后的本地ID，供人员关联使用。 */
    public record PostChange(long postId, boolean created) {}

    /** HTTP前只读核验目标公司；真正绑定时会在短事务中再次核验，防止并发变化。 */
    public void validateCompany(long companyId, String companyCode)
    {
        company(index(mapper.selectDepartments()), companyId, companyCode);
    }

    /** 仅绑定现有公司外部码，保留公司名称、状态、层级和ID；预检只改变模拟树。 */
    public void bindCompany(long companyId, String companyCode, Actor actor, boolean preview, Map<Long, SysDept> simulation)
    {
        Map<Long, SysDept> tree = rowTransaction.execute(status -> {
            if (!preview) mapper.lockDepartments();
            Map<Long, SysDept> current = preview ? copyTree(simulation) : index(mapper.selectDepartments());
            SysDept company = company(current, companyId, companyCode);
            if (!companyCode.equals(company.getHrpDeptCode()))
            {
                if (!preview && mapper.bindCompany(companyId, companyCode, actor.account()) != 1)
                    throw new ServiceException("公司绑定状态已变化，请重试");
                company.setHrpDeptCode(companyCode);
            }
            return current;
        });
        simulation.clear(); simulation.putAll(tree);
    }

    /** 按HRP码定位原部门，新部门使用本地自增ID；预检不写库、不推进序列。 */
    public DepartmentChange department(HrpClient.Department source, long parentId, long companyId, Actor actor,
                             boolean preview, Map<Long, SysDept> simulation)
    {
        DepartmentSnapshot result = rowTransaction.execute(status -> {
            if (!preview) mapper.lockDepartments();
            Map<Long, SysDept> tree = preview ? copyTree(simulation) : index(mapper.selectDepartments());
            validateText(source.code(), 64, "HRP组织编码", true);
            validateText(source.name(), 30, "组织名称", true);
            if (source.invalid() == null || (source.invalid() != 0 && source.invalid() != 1))
                throw new ServiceException("组织isDelete必须为0或1");
            SysDept existing = findByCode(tree, source.code());
            if (existing != null && (!"0".equals(existing.getDelFlag()) || existing.getDeptId() == companyId))
                throw new ServiceException("该HRP编码已绑定公司或已删除组织，不自动删除重建");
            if (existing != null && !belongsToCompany(existing, companyId))
                throw new ServiceException("已有HRP部门不属于目标公司，不自动跨公司迁移");
            Long id = existing == null ? null : existing.getDeptId();
            if (preview && id == null)
            {
                // 模拟ID只服务于本次预检树，不返回为真实ID，也不消耗数据库序列。
                long maximum = tree.keySet().stream().mapToLong(Long::longValue).max().orElse(0);
                if (maximum == Long.MAX_VALUE) throw new ServiceException("部门ID空间不足");
                id = Math.max(1L, maximum + 1);
            }
            SysDept parent = tree.get(parentId);
            if (parent == null || !"0".equals(parent.getDelFlag()) || !belongsToCompany(parent, companyId))
                throw new ServiceException("上级本地组织不存在");
            if (source.invalid() == 0 && !"0".equals(parent.getStatus()))
                throw new ServiceException("上级组织已停用，不能同步为正常子部门");
            String ancestors = parent.getAncestors() + "," + parentId;
            if (id != null && (id == parentId || Arrays.asList(ancestors.split(",")).contains(Long.toString(id))))
                throw new ServiceException("组织关系不能形成循环");
            int level = depth(ancestors) + 1;
            if (level > 5) throw new ServiceException("部门最多支持5级");
            for (SysDept sibling : tree.values())
                if ("0".equals(sibling.getDelFlag()) && !Objects.equals(sibling.getDeptId(), id)
                        && Objects.equals(sibling.getParentId(), parentId) && source.name().equals(sibling.getDeptName()))
                    throw new ServiceException("同一上级下已有同名组织，不按名称覆盖其他部门");
            SysDept target = new SysDept();
            target.setDeptId(id);
            target.setHrpDeptCode(source.code());
            target.setParentId(parentId);
            target.setAncestors(ancestors);
            target.setDeptName(source.name());
            target.setStatus(source.invalid() == 1 ? "1" : "0");
            target.setDelFlag("0");
            target.setCreateBy(actor.account());
            target.setUpdateBy(actor.account());
            String oldPrefix = existing == null ? null : existing.getAncestors() + "," + id;
            String newPrefix = ancestors + "," + id;
            if (oldPrefix != null && !oldPrefix.equals(newPrefix))
            {
                for (SysDept child : tree.values())
                {
                    if (!"0".equals(child.getDelFlag()) || child.getAncestors() == null) continue;
                    String old = child.getAncestors();
                    if (old.equals(oldPrefix) || old.startsWith(oldPrefix + ","))
                    {
                        String moved = newPrefix + old.substring(oldPrefix.length());
                        if (depth(moved) + 1 > 5) throw new ServiceException("组织调整后下级部门超过5级");
                        child.setAncestors(moved);
                    }
                }
            }
            if (!preview)
            {
                if (existing == null)
                {
                    // 现场公司可能由迁移显式导入，创建前先校正序列，不能撞上其原ID。
                    if (mapper.advanceDepartmentSequence() == null) throw new ServiceException("部门自增序列不可用，请核对数据库结构");
                    if (mapper.insertDepartment(target) != 1 || target.getDeptId() == null || target.getDeptId() <= 0)
                        throw new ServiceException("新部门ID分配失败");
                }
                else
                {
                    if (mapper.updateDepartment(target) != 1) throw new ServiceException("本地组织状态已变化，请重试");
                    if (!oldPrefix.equals(newPrefix)) mapper.updateDescendantPaths(oldPrefix, newPrefix);
                }
            }
            tree.put(target.getDeptId(), target);
            return new DepartmentSnapshot(new DepartmentChange(target.getDeptId(), existing == null), tree);
        });
        // 事务成功返回后才推进预检树，提交失败不能影响后续人员归属判断。
        simulation.clear();
        simulation.putAll(result.tree());
        return result.change();
    }

    /** 按HRP岗位编码原位更新，新岗位使用本地自增ID；isDelete=1停用保留，不删除。 */
    public PostChange post(HrpClient.Position source, Long departmentId, Actor actor, boolean preview,
                           Map<String, HrpPost> existingByCode)
    {
        HrpPost saved = rowTransaction.execute(status -> {
            validateText(source.code(), 64, "HRP岗位编码", true);
            validateText(source.name(), 100, "岗位名称", true);
            validateText(source.departmentCode(), 64, "岗位所属组织编码", false);
            if (source.invalid() == null || (source.invalid() != 0 && source.invalid() != 1))
                throw new ServiceException("岗位isDelete必须为0或1");
            HrpPost existing = existingByCode.get(source.code());
            HrpPost target = new HrpPost();
            target.setPostId(existing == null ? null : existing.getPostId());
            target.setHrpPostCode(source.code());
            target.setPostName(source.name());
            target.setHrpDeptCode(nullable(source.departmentCode()));
            target.setDeptId(departmentId);
            target.setStatus(source.invalid() == 1 ? "1" : "0");
            target.setCreateBy(actor.account());
            target.setUpdateBy(actor.account());
            if (preview)
            {
                if (existing == null)
                {
                    // 模拟ID只服务于本次预检，不消耗数据库序列。
                    long maximum = existingByCode.values().stream().mapToLong(HrpPost::getPostId).max().orElse(0);
                    target.setPostId(maximum + 1);
                }
            }
            else if (existing == null)
            {
                if (mapper.insertPost(target) != 1 || target.getPostId() == null || target.getPostId() <= 0)
                    throw new ServiceException("新岗位ID分配失败");
            }
            else if (mapper.updatePost(target) != 1) throw new ServiceException("岗位状态已变化，请重试");
            return target;
        });
        boolean created = !existingByCode.containsKey(source.code());
        existingByCode.put(source.code(), saved);
        return new PostChange(saved.getPostId(), created);
    }

    /** 部门、岗位未匹配时新增暂空、更新保留；密码、角色及账号状态不因资料同步被重置。 */
    public Change user(HrpClient.Staff source, Long departmentId, Long postId, Actor actor, boolean preview)
    {
        return rowTransaction.execute(status -> {
            Long resolvedDepartmentId = departmentId;
            if (!preview && resolvedDepartmentId != null)
            {
                mapper.lockDepartments();
                SysDept current = mapper.selectDepartment(resolvedDepartmentId);
                if (current == null || !"0".equals(current.getDelFlag()) || !"0".equals(current.getStatus()))
                    resolvedDepartmentId = null;
            }
            validateText(source.number(), 30, "工号", true);
            validateText(source.name(), 30, "姓名", false);
            validateText(source.phone(), 50, "联系电话", false);
            validateText(source.email(), 50, "邮箱", false);
            validateText(source.job(), 100, "职务", false);
            if (!source.email().isBlank() && !EMAIL.matcher(source.email()).matches()) throw new ServiceException("邮箱格式不正确");
            var existing = mapper.selectUsers(source.number());
            if (existing.size() > 1) throw new ServiceException("本系统存在重复工号，不能确定覆盖对象");
            SysUser old = existing.isEmpty() ? null : existing.get(0);
            if (old != null && !"0".equals(old.getDelFlag()))
                throw new ServiceException("该工号已有已删除账号，不自动重建或恢复，请管理员核对原ID");
            if (old == null && source.name().isBlank()) throw new ServiceException("新增用户姓名不能为空");
            String phone = nullable(source.phone());
            String email = nullable(source.email());
            if (mapper.countContactConflicts(old == null ? null : old.getUserId(), phone, email) > 0)
                throw new ServiceException("电话或邮箱与其他账号冲突");
            SysUser user = new SysUser();
            user.setUserName(source.number());
            user.setNickName(nullable(source.name()));
            // SQL在null时保留旧部门；新增显式写null，不能依赖可能存在的数据库默认部门。
            user.setDeptId(resolvedDepartmentId);
            // 与部门一致：岗位未匹配、职务为空时更新SQL保留旧值。
            user.setPostId(postId);
            user.setJobTitle(nullable(source.job()));
            user.setPhonenumber(phone);
            user.setEmail(email);
            user.setUpdateBy(actor.account());
            user.setUpdateUserId(actor.userId());
            if (old == null)
            {
                user.setUserType("00");
                user.setStatus("0");
                user.setActiveFlag("N");
                user.setDelFlag("0");
                user.setSex("男".equals(source.gender()) ? "0" : "女".equals(source.gender()) ? "1" : "2");
                user.setCreateBy(actor.account());
                user.setCreateUserId(actor.userId());
                user.setPwdUpdateDate(new Date());
                if (!preview)
                {
                    user.setPassword(SecurityUtils.encryptPassword("sfjz@123"));
                    if (mapper.insertUser(user) != 1) throw new ServiceException("人员新增失败，请检查数据库约束");
                }
            }
            else
            {
                user.setUserId(old.getUserId());
                if (!preview && mapper.updateUser(user) != 1) throw new ServiceException("用户状态已变化，请重试");
            }
            return new Change(old == null, resolvedDepartmentId == null);
        });
    }

    /** 根据数据库结果建立独立组织快照，避免预检修改共享实体。 */
    public static Map<Long, SysDept> index(Iterable<SysDept> departments)
    {
        Map<Long, SysDept> result = new LinkedHashMap<>();
        departments.forEach(dept -> result.put(dept.getDeptId(), dept));
        return result;
    }

    private static Map<Long, SysDept> copyTree(Map<Long, SysDept> source)
    {
        Map<Long, SysDept> copy = new LinkedHashMap<>();
        source.forEach((id, dept) -> {
            SysDept value = new SysDept();
            value.setDeptId(id); value.setParentId(dept.getParentId()); value.setAncestors(dept.getAncestors());
            value.setHrpDeptCode(dept.getHrpDeptCode());
            value.setDeptName(dept.getDeptName()); value.setStatus(dept.getStatus()); value.setDelFlag(dept.getDelFlag());
            copy.put(id, value);
        });
        return copy;
    }

    private static int depth(String ancestors)
    {
        if (ancestors == null || !ancestors.matches("0(,[1-9][0-9]*)*")) throw new ServiceException("本地组织祖级路径无效");
        return ancestors.split(",").length - 1;
    }

    /** 编码匹配包含逻辑删除记录，避免同一外部组织在删除后被静默重建成另一个ID。 */
    static SysDept findByCode(Map<Long, SysDept> tree, String code)
    {
        if (code == null || code.isBlank()) return null;
        SysDept result = null;
        for (SysDept department : tree.values())
        {
            if (!code.equals(department.getHrpDeptCode())) continue;
            if (result != null) throw new ServiceException("本地存在重复HRP组织编码，请核对历史关联");
            result = department;
        }
        return result;
    }

    static boolean belongsToCompany(SysDept department, long companyId)
    {
        return department.getDeptId() == companyId || (department.getAncestors() != null
                && Arrays.asList(department.getAncestors().split(",")).contains(Long.toString(companyId)));
    }

    private static SysDept company(Map<Long, SysDept> tree, long companyId, String companyCode)
    {
        SysDept company = tree.get(companyId);
        if (company == null || !"0".equals(company.getDelFlag()) || !"0".equals(company.getStatus())
                || !Long.valueOf(0).equals(company.getParentId()) || !"0".equals(company.getAncestors()))
            throw new ServiceException("目标公司不存在、已停用或不是顶层公司，请核对company-id");
        if (companyCode == null || companyCode.isBlank()) return company;
        if (company.getHrpDeptCode() != null && !companyCode.equals(company.getHrpDeptCode()))
            throw new ServiceException("目标公司已绑定其他HRP公司编码，不自动覆盖");
        SysDept bound = findByCode(tree, companyCode);
        if (bound != null && !Long.valueOf(companyId).equals(bound.getDeptId()))
            throw new ServiceException("HRP公司编码已绑定其他本地组织，不自动改换ID");
        return company;
    }

    private static void validateText(String text, int max, String name, boolean required)
    {
        if (text == null || (required && text.isBlank())) throw new ServiceException(name + "不能为空");
        if (text.length() > max || text.chars().anyMatch(Character::isISOControl)) throw new ServiceException(name + "长度或字符格式不正确");
    }

    private static String nullable(String value) { return value == null || value.isBlank() ? null : value; }
}

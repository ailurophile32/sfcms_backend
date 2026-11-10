package com.liangyu.system.integration.hrp;

import com.alibaba.fastjson2.JSON;
import com.liangyu.common.core.domain.entity.SysDept;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.mapper.HrpSyncMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 先拉取完整快照再同步；复用原有用户/部门表，配置和日志不依赖任何新增表。 */
@Slf4j
@Service
public class HrpSyncService
{
    private final HrpProperties properties;
    private final HrpClient client;
    private final HrpSyncMapper mapper;
    private final HrpSyncWriter writer;
    private final TransactionTemplate mutex;

    public HrpSyncService(HrpProperties properties, HrpClient client, HrpSyncMapper mapper,
                          HrpSyncWriter writer, PlatformTransactionManager transactions)
    {
        this.properties = properties; this.client = client; this.mapper = mapper; this.writer = writer;
        mutex = new TransactionTemplate(transactions);
    }

    /** 预检与实际执行共用校验；写入开关关闭时仍允许管理员预检。 */
    public HrpSyncResult synchronize(boolean preview, HrpSyncWriter.Actor actor)
    {
        return synchronize(preview, actor, UUID.randomUUID().toString());
    }

    /** 后台补跑传入同一执行标识，调用方可在应用日志中关联开始、失败与最终结果。 */
    public HrpSyncResult synchronize(boolean preview, HrpSyncWriter.Actor actor, String executionId)
    {
        if (executionId == null || !executionId.matches("[a-f0-9-]{36}")) throw new ServiceException("HRP执行标识无效");
        var range = properties.queryRange();
        properties.validateOrganization();
        if (!preview && !properties.isWriteEnabled()) throw new ServiceException("HRP写入尚未启用，请先完成配置并执行预检");
        if (!mapper.organizationSchemaReady()) throw new ServiceException("请先执行HRP组织编码升级SQL，确认字段及唯一索引已就绪");
        if (!mapper.postSchemaReady()) throw new ServiceException("请先执行HRP岗位升级SQL，确认岗位表、唯一索引及用户岗位/职务字段已就绪");
        writer.validateCompany(properties.getCompanyId(), properties.getCompanyCode());
        log.info("HRP同步开始，executionId={}，preview={}，操作者ID={}", executionId, preview, actor.userId());
        // 全部分页成功后才写入本地业务数据；不把远端HTTP放入数据库事务。
        var departments = client.departments(range);
        var positions = client.positions(range);
        var staff = client.staff(range);
        HrpSyncResult result = mutex.execute(status -> {
            if (!mapper.trySyncLock()) throw new ServiceException("另一次HRP同步正在执行，请稍后补跑");
            return apply(executionId, preview, actor, range, departments, positions, staff);
        });
        log.info("HRP同步结束，操作者ID={}，来源账号={}，结果={}", actor.userId(), actor.account(), JSON.toJSONString(result));
        return result;
    }

    private HrpSyncResult apply(String executionId, boolean preview, HrpSyncWriter.Actor actor, HrpProperties.QueryRange range,
                               List<HrpClient.Department> departments, List<HrpClient.Position> positions,
                               List<HrpClient.Staff> staff)
    {
        Summary summary = new Summary();
        Map<String, HrpClient.Department> sourceTree = new LinkedHashMap<>();
        Set<String> duplicateDepartments = duplicates(departments, HrpClient.Department::code);
        departments.forEach(dept -> sourceTree.put(dept.code(), dept));
        Map<Long, SysDept> local = HrpSyncWriter.index(mapper.selectDepartments());
        String companyCode = resolveCompanyCode(sourceTree, local);
        if (companyCode != null && duplicateDepartments.contains(companyCode))
            throw new ServiceException("HRP公司根编码重复，本次不写入");
        if (companyCode != null) writer.bindCompany(properties.getCompanyId(), companyCode, actor, preview, local);
        Set<String> finished = new HashSet<>();
        Map<String, Long> linked = new LinkedHashMap<>();
        if (companyCode != null) linked.put(companyCode, properties.getCompanyId());
        for (var source : departments)
        {
            if (duplicateDepartments.contains(source.code()) && finished.contains(source.code()))
            {
                summary.departmentsSkipped++;
                summary.issue("department", source.code(), "HRP返回重复组织编码");
                continue;
            }
            syncDepartment(source.code(), companyCode, sourceTree, duplicateDepartments, new HashSet<>(), finished, linked, local, actor, preview, summary);
        }
        Map<String, Long> linkedPosts = syncPosts(positions, linked, local, actor, preview, summary);
        Set<String> duplicateStaff = duplicates(staff, HrpClient.Staff::number);
        Set<String> duplicatePhones = duplicates(staff, HrpClient.Staff::phone);
        Set<String> duplicateEmails = duplicates(staff, HrpClient.Staff::email);
        for (var person : staff)
        {
            try
            {
                if (duplicateStaff.contains(person.number())) throw new ServiceException("HRP返回重复工号，未选择任何一条覆盖");
                if ((!person.phone().isBlank() && duplicatePhones.contains(person.phone()))
                        || (!person.email().isBlank() && duplicateEmails.contains(person.email())))
                    throw new ServiceException("本批次电话或邮箱重复");
                Long id = linked.get(person.departmentCode());
                if (id == null && !sourceTree.containsKey(person.departmentCode()))
                {
                    SysDept stored = HrpSyncWriter.findByCode(local, person.departmentCode());
                    if (stored != null && HrpSyncWriter.belongsToCompany(stored, properties.getCompanyId())) id = stored.getDeptId();
                }
                SysDept department = local.get(id);
                if (department == null || !"0".equals(department.getDelFlag()) || !"0".equals(department.getStatus())) id = null;
                Long postId = linkedPosts.get(person.position());
                var change = writer.user(person, id, postId, actor, preview);
                if (change.created()) summary.usersCreated++; else summary.usersUpdated++;
                if (change.departmentPending()) summary.pendingDepartment(person, change.created());
                if (postId == null) summary.pendingPost(person, change.created());
                if (!"3".equals(person.sourceStatus()) && !"激活".equals(person.sourceStatus()))
                    summary.issue("staff-state", person.number(), "HRP人员状态非激活或未知，本地账号状态仍按已确认规则保留");
            }
            catch (RuntimeException e)
            {
                summary.usersSkipped++;
                summary.issue("staff", person.number(), safeReason(e));
            }
        }
        return new HrpSyncResult(executionId, preview, range.start().toString(), range.end().toString(),
                departments.size(), staff.size(), summary.departmentsCreated, summary.departmentsUpdated,
                summary.usersCreated, summary.usersUpdated, summary.departmentsSkipped, summary.usersSkipped,
                summary.usersDepartmentPending, List.copyOf(summary.pendingDepartments),
                positions.size(), summary.postsCreated, summary.postsUpdated, summary.postsSkipped,
                summary.usersPostPending, List.copyOf(summary.pendingPosts),
                summary.issueCount, List.copyOf(summary.issues));
    }

    /** 组织写完后再同步岗位，所属部门按HRP组织编码匹配，匹配不到时岗位仍保存、部门留空。 */
    private Map<String, Long> syncPosts(List<HrpClient.Position> positions, Map<String, Long> linkedDepartments,
                                        Map<Long, SysDept> local, HrpSyncWriter.Actor actor, boolean preview, Summary summary)
    {
        Set<String> duplicatePosts = duplicates(positions, HrpClient.Position::code);
        Map<String, HrpPost> existing = new LinkedHashMap<>();
        mapper.selectPosts().forEach(post -> existing.put(post.getHrpPostCode(), post));
        Map<String, Long> linked = new LinkedHashMap<>();
        for (var source : positions)
        {
            try
            {
                if (duplicatePosts.contains(source.code())) throw new ServiceException("HRP返回重复岗位编码，未选择任何一条覆盖");
                Long departmentId = linkedDepartments.get(source.departmentCode());
                if (departmentId == null)
                {
                    SysDept stored = HrpSyncWriter.findByCode(local, source.departmentCode());
                    if (stored != null && "0".equals(stored.getDelFlag())
                            && HrpSyncWriter.belongsToCompany(stored, properties.getCompanyId())) departmentId = stored.getDeptId();
                }
                var change = writer.post(source, departmentId, actor, preview, existing);
                if (change.created()) summary.postsCreated++; else summary.postsUpdated++;
                linked.put(source.code(), change.postId());
            }
            catch (RuntimeException e)
            {
                summary.postsSkipped++;
                summary.issue("post", source.code(), safeReason(e));
            }
        }
        // 日期窗口内未返回的岗位仍可通过已保存的编码关联人员，不因增量窗口丢失岗位。
        existing.forEach((code, post) -> {
            if (!duplicatePosts.contains(code)) linked.putIfAbsent(code, post.getPostId());
        });
        return linked;
    }

    private void syncDepartment(String code, String companyCode, Map<String, HrpClient.Department> sourceTree, Set<String> duplicates,
                                Set<String> visiting, Set<String> finished, Map<String, Long> linked, Map<Long, SysDept> local,
                                HrpSyncWriter.Actor actor, boolean preview, Summary summary)
    {
        if (finished.contains(code)) return;
        try
        {
            if (!visiting.add(code)) throw new ServiceException("HRP组织关系存在循环");
            if (visiting.size() > 5) throw new ServiceException("HRP组织关系超过本系统5级限制");
            var source = sourceTree.get(code);
            if (source == null) throw new ServiceException("HRP上级组织缺失");
            if (code.isBlank() || duplicates.contains(code)) throw new ServiceException("HRP组织编码为空或重复");
            if (code.equals(companyCode))
            {
                // HRP公司根只作为归属锚点，现有公司名称、状态和主键均不覆盖。
                summary.departmentsUpdated++;
                return;
            }
            Long parentId = linked.get(source.parentCode());
            if (parentId == null && sourceTree.containsKey(source.parentCode()))
            {
                syncDepartment(source.parentCode(), companyCode, sourceTree, duplicates, visiting, finished, linked, local, actor, preview, summary);
                parentId = linked.get(source.parentCode());
            }
            else if (parentId == null)
            {
                // 日期窗口可能未再次返回旧上级；仅复用明确持久绑定的同公司上级，不按名称猜测。
                SysDept parent = HrpSyncWriter.findByCode(local, source.parentCode());
                if (parent != null && "0".equals(parent.getDelFlag())
                        && HrpSyncWriter.belongsToCompany(parent, properties.getCompanyId())) parentId = parent.getDeptId();
            }
            if (parentId == null) throw new ServiceException("上级组织缺失或同步失败，无法保留HRP层级");
            var change = writer.department(source, parentId, properties.getCompanyId(), actor, preview, local);
            if (change.created()) summary.departmentsCreated++; else summary.departmentsUpdated++;
            linked.put(code, change.departmentId());
        }
        catch (RuntimeException e)
        {
            // 循环递归返回时可能重复经过同一节点，计数仍以唯一组织记录为准。
            if (!finished.contains(code))
            {
                summary.departmentsSkipped++;
                summary.issue("department", code, safeReason(e));
            }
        }
        finally { visiting.remove(code); finished.add(code); }
    }

    // 首次从HRP父子关系或祖级路径识别根；以后沿用已保存的根，不因分页顺序或日期窗口变更重新绑定。
    private String resolveCompanyCode(Map<String, HrpClient.Department> sourceTree, Map<Long, SysDept> local)
    {
        String configured = properties.getCompanyCode();
        SysDept company = local.get(properties.getCompanyId());
        if (company == null) throw new ServiceException("目标公司在拉取期间发生变化，请核对company-id后重试");
        String stored = company.getHrpDeptCode();
        Set<String> roots = new HashSet<>();
        for (var source : sourceTree.values())
        {
            String parent = source.parentCode();
            boolean rootParent = parent.matches("0+") || (parent.isBlank() && source.ancestors().matches("0+(,0+)*"));
            if (!source.code().isBlank() && rootParent
                    && (!sourceTree.containsKey(parent) || parent.equals(source.code()))) roots.add(source.code());
        }
        if (roots.isEmpty())
        {
            for (var source : sourceTree.values())
            {
                String candidate = ancestorRoot(source);
                if (candidate != null) roots.add(candidate);
            }
        }
        // 显式配置同样必须与实际组织树一致，不能绕过多根/换根校验。
        String anchor = configured != null && !configured.isBlank() ? configured : stored;
        if (anchor != null && !anchor.isBlank())
        {
            if (!roots.isEmpty() && (roots.size() != 1 || !roots.contains(anchor)))
                throw new ServiceException("HRP组织根与配置或已保存的公司绑定不一致，本次不改换原ID");
            if ((stored == null || stored.isBlank()) && roots.isEmpty())
            {
                if (sourceTree.isEmpty()) return null;
                if (sourceTree.values().stream().noneMatch(dept -> anchor.equals(dept.parentCode())))
                    throw new ServiceException("HRP数据未证实配置的公司根编码，本次不绑定");
            }
            return anchor;
        }
        if (roots.isEmpty() && sourceTree.isEmpty()) return null;
        if (roots.size() != 1) throw new ServiceException("HRP组织树无法唯一识别根节点，请核对完整组织数据或配置company-code");
        String root = roots.iterator().next();
        if (root.length() > 64 || root.chars().anyMatch(Character::isISOControl))
            throw new ServiceException("HRP公司根编码格式无效");
        if (!sourceTree.containsKey(root) && sourceTree.values().stream().noneMatch(dept -> root.equals(dept.parentCode())))
            throw new ServiceException("HRP根编码没有直接父级引用，请核对完整组织数据，本次不绑定");
        return root;
    }

    /** 只有规范、无环且末级与parentId一致的祖级路径，才可作为缺失根记录的识别依据。 */
    private static String ancestorRoot(HrpClient.Department source)
    {
        if (source.ancestors().isBlank()) return null;
        String[] tokens = source.ancestors().split(",", -1);
        if (!tokens[0].trim().matches("0+")) throw new ServiceException("HRP组织祖级路径缺少根标记，本次不绑定");
        String root = null;
        Set<String> codes = new HashSet<>();
        for (String token : tokens)
        {
            String value = token.trim();
            if (value.isBlank() || value.length() > 64 || value.chars().anyMatch(Character::isISOControl))
                throw new ServiceException("HRP组织祖级路径格式无效，本次不绑定");
            if (value.matches("0+")) continue;
            if (!codes.add(value) || value.equals(source.code())) throw new ServiceException("HRP组织祖级路径存在循环，本次不绑定");
            if (root == null) root = value;
        }
        if (!source.parentCode().isBlank() && !source.parentCode().equals(tokens[tokens.length - 1].trim()))
            throw new ServiceException("HRP组织祖级路径与父级编码不一致，本次不绑定");
        return root;
    }

    private static <T> Set<String> duplicates(List<T> values, Function<T, String> key)
    {
        Set<String> seen = new HashSet<>();
        Set<String> duplicates = new HashSet<>();
        for (T value : values)
        {
            String text = key.apply(value);
            if (!text.isBlank() && !seen.add(text)) duplicates.add(text);
        }
        return duplicates;
    }

    private static String safeReason(RuntimeException error)
    {
        // 数据库异常可能包含SQL参数和密码哈希，不把底层原文写入日志或接口响应。
        return error instanceof ServiceException && error.getMessage() != null
                ? error.getMessage().replaceAll("[\\r\\n\\t]", " ").substring(0, Math.min(200, error.getMessage().length()))
                : "本地写入或校验失败，请按执行时间检查数据库约束及权限";
    }

    private static class Summary
    {
        long departmentsCreated, departmentsUpdated, usersCreated, usersUpdated, departmentsSkipped, usersSkipped, issueCount;
        long usersDepartmentPending;
        long postsCreated, postsUpdated, postsSkipped, usersPostPending;
        final List<HrpSyncResult.Issue> issues = new ArrayList<>();
        final List<HrpSyncResult.PendingDepartment> pendingDepartments = new ArrayList<>();
        final List<HrpSyncResult.PendingPost> pendingPosts = new ArrayList<>();

        void pendingPost(HrpClient.Staff person, boolean created)
        {
            usersPostPending++;
            if (pendingPosts.size() < 200)
                pendingPosts.add(new HrpSyncResult.PendingPost(safeCode(person.number()),
                        safeCode(person.position()), created ? "新增人员暂不关联岗位" : "已有人员保留原岗位"));
        }

        void pendingDepartment(HrpClient.Staff person, boolean created)
        {
            usersDepartmentPending++;
            if (pendingDepartments.size() < 200)
                pendingDepartments.add(new HrpSyncResult.PendingDepartment(safeCode(person.number()),
                        safeCode(person.departmentCode()), created ? "新增人员暂不分配部门" : "已有人员保留原部门"));
        }

        void issue(String kind, String code, String reason)
        {
            issueCount++;
            if (issues.size() < 200)
            {
                issues.add(new HrpSyncResult.Issue(kind, safeCode(code), reason));
            }
        }

        private static String safeCode(String code)
        {
            String safe = code == null ? "" : code.replaceAll("[\\r\\n\\t]", " ");
            return safe.substring(0, Math.min(64, safe.length()));
        }
    }
}

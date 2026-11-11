package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.util.List;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfDictData;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SysUserCurrentViewExportRequest;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.service.ISfDictDataService;

/**
 * 用户管理当前视图导出公开行为测试。
 *
 * 功能职责：验证当前列顺序、页面显示值、筛选、选择原子性和列宽。
 * 输入：强类型当前视图请求和模拟用户列表。
 * 输出：按屏幕顺序生成的 Excel 或明确失败信息。
 * 约束：不连接数据库，不修改用户导入和模板契约。
 */
class SysUserCurrentViewExportServiceTest
{
    private SysUserServiceImpl service;

    private SysUserMapper mapper;

    private ISfDictDataService dictService;

    private com.liangyu.system.service.ISysTableColumnPreferenceService preferenceService;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SysUserServiceImpl();
        preferenceService = mock(com.liangyu.system.service.ISysTableColumnPreferenceService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(preferenceService));
        mapper = mock(SysUserMapper.class);
        dictService = mock(ISfDictDataService.class);
        setField("userMapper", mapper);
        setField("dictDataService", dictService);
        when(dictService.selectDictDataByType(100L, "external_company"))
            .thenReturn(List.of(dict("C01", "外部公司甲")));
        when(dictService.selectDictDataByType(100L, "external_dept"))
            .thenReturn(List.of(dict("D01", "外部部门乙")));
    }

    @Test
    void exportsRequestedColumnsWithPageDisplayValues() throws Exception
    {
        SysUser user = user(7L, "A001", "张三");
        user.setSex("0");
        user.setRoleName("项目经理");
        user.setPhonenumber("13800000000");
        user.setEmail("zhangsan@example.com");
        user.setUserType("01");
        user.setCompanyName("C01");
        user.setDeptName("D01");
        user.setActiveFlag("Y");
        when(mapper.selectUserList(any(SysUser.class))).thenReturn(List.of(user));
        when(preferenceService.selectDefaultOverrides("system-user")).thenReturn(List.of(
            defaultColumn("nickName", "姓名"), defaultColumn("sex", "   "),
            defaultColumn("email", "电子邮箱")));

        SysUserCurrentViewExportRequest request = request(CurrentViewExportScope.ALL, List.of(
            column("nickName", 240), column("sex", 90), column("roleName", 160),
            column("userType", 110), column("companyName", 180), column("deptName", 170),
            column("activeFlag", 100)));
        request.setUserName("A001");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SysUser(), response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("用户管理当前列表");
            assertEquals("姓名", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("性别", sheet.getRow(0).getCell(1).getStringCellValue());
            assertEquals(7, sheet.getRow(0).getLastCellNum());
            assertEquals("张三", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("男", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("项目经理", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("外部", sheet.getRow(1).getCell(3).getStringCellValue());
            assertEquals("外部公司甲", sheet.getRow(1).getCell(4).getStringCellValue());
            assertEquals("外部部门乙", sheet.getRow(1).getCell(5).getStringCellValue());
            assertEquals("是", sheet.getRow(1).getCell(6).getStringCellValue());
            assertTrue(sheet.getColumnWidth(0) > sheet.getColumnWidth(1));
        }
        org.mockito.Mockito.verify(preferenceService).selectDefaultOverrides("system-user");
    }

    @Test
    void selectedExportKeepsRequestedOrderAndRejectsMissingUser() throws Exception
    {
        SysUser first = user(9L, "A009", "李四");
        SysUser second = user(7L, "A007", "王五");
        when(mapper.selectUserList(any(SysUser.class))).thenReturn(List.of(second, first));
        SysUserCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("userName", 120)));
        request.setUserIds(List.of(9L, 7L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SysUser(), response, request);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("用户管理当前列表");
            assertEquals("A009", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("A007", sheet.getRow(2).getCell(0).getStringCellValue());
        }

        when(mapper.selectUserList(any(SysUser.class))).thenReturn(List.of(first));
        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysUser(), new MockHttpServletResponse(), request));
        assertEquals("用户ID 7 不存在、已删除或无权访问", exception.getMessage());
    }

    @Test
    void exportsEmptyDisplayValuesAsPagePlaceholders() throws Exception
    {
        SysUser user = user(8L, "A008", "李四");
        when(mapper.selectUserList(any(SysUser.class))).thenReturn(List.of(user));
        SysUserCurrentViewExportRequest request = request(CurrentViewExportScope.ALL, List.of(
            column("sex", 90), column("userType", 110), column("companyName", 160),
            column("deptName", 160), column("activeFlag", 100)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SysUser(), response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("用户管理当前列表");
            for (int columnIndex = 0; columnIndex < 5; columnIndex++)
            {
                assertEquals("-", sheet.getRow(1).getCell(columnIndex).getStringCellValue());
            }
        }
    }

    @Test
    void rejectsLegacySortAliasesOutsideRegisteredKeys()
    {
        SysUserCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("nickName", 130)));
        request.setOrderByColumn("employeeName");
        request.setIsAsc("ascending");
        when(mapper.selectUserList(any(SysUser.class))).thenReturn(List.of(user(7L, "A007", "王五")));

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysUser(), new MockHttpServletResponse(), request));

        assertEquals("当前列表不支持排序字段：employeeName", exception.getMessage());
    }

    @Test
    void duplicateSelectedUserIdFailsWholeExport()
    {
        SysUserCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("userName", 120)));
        request.setUserIds(List.of(7L, 7L));

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysUser(), new MockHttpServletResponse(), request));

        assertEquals("用户ID存在重复值：7", exception.getMessage());
    }

    @Test
    void mapperAppliesAllAdvancedSearchFilters() throws Exception
    {
        String resource = "mapper/system/SysUserMapper.xml";
        Configuration configuration = new Configuration();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        MappedStatement statement = configuration.getMappedStatement(
            "com.liangyu.system.mapper.SysUserMapper.selectUserList");

        SysUser query = new SysUser();
        query.setNickName("张三");
        query.setCompanyName("公司甲");
        query.setDeptName("部门乙");
        query.setRoleName("项目经理");
        String sql = statement.getBoundSql(query).getSql().replaceAll("\\s+", " ").trim();

        assertTrue(sql.contains("u.nick_name like (CAST('%' AS text) || CAST(? AS text) || CAST('%' AS text))"));
        assertTrue(sql.contains("case when u.user_type = '01' then u.external_company else coalesce(top_dept.dept_name, d.dept_name) end like (CAST('%' AS text) || CAST(? AS text) || CAST('%' AS text))"));
        assertTrue(sql.contains("case when u.user_type = '01' then u.external_dept else d.dept_name end like (CAST('%' AS text) || CAST(? AS text) || CAST('%' AS text))"));
        assertTrue(sql.contains("role_info.role_name like (CAST('%' AS text) || CAST(? AS text) || CAST('%' AS text))"));
    }

    @Test
    void mapperKeywordFilterMatchesPostNameAndJobTitle() throws Exception
    {
        String resource = "mapper/system/SysUserMapper.xml";
        Configuration configuration = new Configuration();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        MappedStatement statement = configuration.getMappedStatement(
            "com.liangyu.system.mapper.SysUserMapper.selectUserList");

        SysUser query = new SysUser();
        query.setFilter("工程师");
        String sql = statement.getBoundSql(query).getSql().replaceAll("\\s+", " ").trim();

        assertTrue(sql.contains("OR hp.post_name like (CAST('%' AS text) || CAST(? AS text) || CAST('%' AS text))"));
        assertTrue(sql.contains("OR u.job_title like (CAST('%' AS text) || CAST(? AS text) || CAST('%' AS text))"));
    }

    @Test
    void exportSortsByPostNameAndJobTitle() throws Exception
    {
        SysUser first = user(1L, "A001", "张三");
        first.setPostName("质量岗");
        first.setJobTitle("工程师");
        SysUser second = user(2L, "A002", "李四");
        second.setPostName("监造岗");
        second.setJobTitle("高级工程师");
        when(mapper.selectUserList(any(SysUser.class))).thenReturn(List.of(first, second));

        SysUserCurrentViewExportRequest byPost = request(CurrentViewExportScope.ALL,
            List.of(column("postName", 160), column("jobTitle", 200)));
        byPost.setOrderByColumn("postName");
        byPost.setIsAsc("ascending");
        assertEquals(List.of("监造岗", "质量岗"), exportedColumn(byPost, 0));

        SysUserCurrentViewExportRequest byJob = request(CurrentViewExportScope.ALL,
            List.of(column("postName", 160), column("jobTitle", 200)));
        byJob.setOrderByColumn("jobTitle");
        byJob.setIsAsc("descending");
        assertEquals(List.of("高级工程师", "工程师"), exportedColumn(byJob, 1));
    }

    private List<String> exportedColumn(SysUserCurrentViewExportRequest request, int cell) throws Exception
    {
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.exportCurrentView(new SysUser(), response, request);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("用户管理当前列表");
            return List.of(sheet.getRow(1).getCell(cell).getStringCellValue(),
                sheet.getRow(2).getCell(cell).getStringCellValue());
        }
    }

    @Test
    void rejectsUnknownColumnAndInvalidSortDirection()
    {
        SysUserCurrentViewExportRequest unknownColumn = request(CurrentViewExportScope.ALL,
            List.of(column("password", 120)));
        ServiceException columnException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysUser(), new MockHttpServletResponse(), unknownColumn));
        assertEquals("当前视图包含未注册或不可导出的列：password", columnException.getMessage());

        SysUserCurrentViewExportRequest invalidSort = request(CurrentViewExportScope.ALL,
            List.of(column("userName", 120)));
        invalidSort.setOrderByColumn("userName");
        invalidSort.setIsAsc("sideways");
        when(mapper.selectUserList(any(SysUser.class))).thenReturn(List.of(user(7L, "A007", "王五")));
        ServiceException sortException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysUser(), new MockHttpServletResponse(), invalidSort));
        assertEquals("当前列表不支持排序方向：sideways", sortException.getMessage());
    }

    private SysUserCurrentViewExportRequest request(CurrentViewExportScope scope, List<ExportViewColumn> columns)
    {
        SysUserCurrentViewExportRequest request = new SysUserCurrentViewExportRequest();
        request.setScope(scope);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("system-user");
        view.setColumns(columns);
        request.setView(view);
        return request;
    }

    private ExportViewColumn column(String key, int width)
    {
        ExportViewColumn column = new ExportViewColumn();
        column.setColumnKey(key);
        column.setWidth(width);
        return column;
    }

    private SysUser user(Long id, String userName, String nickName)
    {
        SysUser user = new SysUser();
        user.setUserId(id);
        user.setUserName(userName);
        user.setNickName(nickName);
        return user;
    }

    private com.liangyu.system.domain.vo.SysTableColumnDefaultVo defaultColumn(String key, String displayName)
    {
        com.liangyu.system.domain.vo.SysTableColumnDefaultVo column =
            new com.liangyu.system.domain.vo.SysTableColumnDefaultVo();
        column.setColumnKey(key);
        column.setDisplayName(displayName);
        return column;
    }

    private SfDictData dict(String value, String label)
    {
        SfDictData data = new SfDictData();
        data.setDictValue(value);
        data.setDictLabel(label);
        return data;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SysUserServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}

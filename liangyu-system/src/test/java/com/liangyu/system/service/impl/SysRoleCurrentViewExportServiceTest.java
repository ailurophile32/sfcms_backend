package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.util.List;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;
import com.liangyu.common.core.domain.entity.SysRole;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SysRoleCurrentViewExportRequest;
import com.liangyu.system.mapper.SysRoleMapper;

/**
 * 角色管理当前视图导出公开行为测试。
 *
 * 功能职责：验证当前列顺序、页面显示值、筛选、选择原子性和列宽。
 * 输入：强类型当前视图请求和模拟角色列表。
 * 输出：按屏幕顺序生成的 Excel 或明确失败信息。
 * 约束：不连接数据库，不修改角色导入和模板契约。
 */
class SysRoleCurrentViewExportServiceTest
{
    private SysRoleServiceImpl service;

    private SysRoleMapper mapper;

    @BeforeEach
    void setUp() throws Exception
    {
        service = new SysRoleServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "currentViewExportColumnTitleResolver",
            new CurrentViewExportColumnTitleResolver(mock(
                com.liangyu.system.service.ISysTableColumnPreferenceService.class)));
        mapper = mock(SysRoleMapper.class);
        setField("roleMapper", mapper);
    }

    @Test
    void exportsRequestedColumnsWithPageDisplayValuesAndFilters() throws Exception
    {
        SysRole role = role(7L, "项目经理");
        role.setUserCount(3);
        role.setRemark("负责项目管理");
        role.setCreateTime(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse("2026-08-20 10:20:30"));
        role.setStatus("0");
        when(mapper.selectRoleList(any(SysRole.class))).thenReturn(List.of(role));

        SysRoleCurrentViewExportRequest request = request(CurrentViewExportScope.ALL, List.of(
            column("roleName", 240), column("userCount", 90), column("remark", 200),
            column("updateTime", 170), column("status", 120)));
        request.setRoleName("项目");
        request.setStatus("0");
        request.setFilter("经理");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SysRole(), response, request);

        ArgumentCaptor<SysRole> queryCaptor = ArgumentCaptor.forClass(SysRole.class);
        verify(mapper).selectRoleList(queryCaptor.capture());
        assertEquals("项目", queryCaptor.getValue().getRoleName());
        assertEquals("0", queryCaptor.getValue().getStatus());
        assertEquals("经理", queryCaptor.getValue().getFilter());
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("角色管理当前列表");
            assertEquals("角色名称", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("项目经理", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("3 人", sheet.getRow(1).getCell(1).getStringCellValue());
            assertEquals("负责项目管理", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("2026-08-20 10:20:30", sheet.getRow(1).getCell(3).getStringCellValue());
            assertEquals("启用", sheet.getRow(1).getCell(4).getStringCellValue());
            assertTrue(sheet.getColumnWidth(0) > sheet.getColumnWidth(1));
        }
    }

    @Test
    void exportsStatusExactlyAsPageDisplaysIt() throws Exception
    {
        SysRole nullStatus = role(8L, "观察员");
        SysRole emptyStatus = role(9L, "计划员");
        emptyStatus.setStatus("");
        SysRole unknownStatus = role(10L, "审核员");
        unknownStatus.setStatus("2");
        when(mapper.selectRoleList(any(SysRole.class)))
            .thenReturn(List.of(nullStatus, emptyStatus, unknownStatus));
        SysRoleCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("status", 120)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SysRole(), response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("角色管理当前列表");
            assertEquals("启用", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("停用", sheet.getRow(2).getCell(0).getStringCellValue());
            assertEquals("停用", sheet.getRow(3).getCell(0).getStringCellValue());
        }
    }

    @Test
    void mapperFiltersByDisplayedFallbackTime() throws Exception
    {
        String resource = "mapper/system/SysRoleMapper.xml";
        Configuration configuration = new Configuration();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        MappedStatement statement = configuration.getMappedStatement(
            "com.liangyu.system.mapper.SysRoleMapper.selectRoleList");
        SysRole query = new SysRole();
        query.setFilter("2026-08-20");

        String sql = statement.getBoundSql(query).getSql().replaceAll("\\s+", " ").trim();

        assertTrue(sql.contains("to_char(CAST(coalesce(r.update_time, r.create_time) AS timestamp), 'YYYY-MM-DD HH24:MI:SS') like (CAST('%' AS text) || CAST(? AS text) || CAST('%' AS text))"));
        assertTrue(sql.contains("case when r.status is null or r.status = '0' then '启用' else '停用' end like (CAST('%' AS text) || CAST(? AS text) || CAST('%' AS text))"));
    }

    @Test
    void selectedExportKeepsRequestedOrderAndRejectsMissingRole() throws Exception
    {
        SysRole first = role(9L, "质量经理");
        SysRole second = role(7L, "计划员");
        when(mapper.selectRoleList(any(SysRole.class))).thenReturn(List.of(second, first));
        SysRoleCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("roleName", 180)));
        request.setRoleIds(List.of(9L, 7L));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SysRole(), response, request);
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("角色管理当前列表");
            assertEquals("质量经理", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("计划员", sheet.getRow(2).getCell(0).getStringCellValue());
        }

        when(mapper.selectRoleList(any(SysRole.class))).thenReturn(List.of(first));
        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysRole(), new MockHttpServletResponse(), request));
        assertEquals("角色ID 7 不存在、已删除或无权访问", exception.getMessage());
    }

    @Test
    void duplicateSelectedRoleIdFailsWholeExport()
    {
        SysRoleCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("roleName", 180)));
        request.setRoleIds(List.of(7L, 7L));

        ServiceException exception = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysRole(), new MockHttpServletResponse(), request));

        assertEquals("角色ID存在重复值：7", exception.getMessage());
    }

    @Test
    void descendingSortKeepsEmptyValuesLast() throws Exception
    {
        SysRole emptyRemark = role(7L, "空描述角色");
        SysRole valuedRemark = role(8L, "有描述角色");
        valuedRemark.setRemark("Z");
        when(mapper.selectRoleList(any(SysRole.class))).thenReturn(List.of(emptyRemark, valuedRemark));
        SysRoleCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("roleName", 180)));
        request.setOrderByColumn("remark");
        request.setIsAsc("descending");
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(new SysRole(), response, request);

        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            Sheet sheet = workbook.getSheet("角色管理当前列表");
            assertEquals("有描述角色", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("空描述角色", sheet.getRow(2).getCell(0).getStringCellValue());
        }
    }

    @Test
    void rejectsUnknownColumnInvalidWidthAndInvalidSortDirection()
    {
        SysRoleCurrentViewExportRequest unknownColumn = request(CurrentViewExportScope.ALL,
            List.of(column("roleKey", 120)));
        ServiceException columnException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysRole(), new MockHttpServletResponse(), unknownColumn));
        assertEquals("当前视图包含未注册或不可导出的列：roleKey", columnException.getMessage());

        SysRoleCurrentViewExportRequest invalidWidth = request(CurrentViewExportScope.ALL,
            List.of(column("roleName", 40)));
        ServiceException widthException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysRole(), new MockHttpServletResponse(), invalidWidth));
        assertEquals("列宽必须在80到2000像素之间：roleName", widthException.getMessage());

        SysRoleCurrentViewExportRequest invalidSort = request(CurrentViewExportScope.ALL,
            List.of(column("roleName", 180)));
        invalidSort.setOrderByColumn("roleName");
        invalidSort.setIsAsc("sideways");
        when(mapper.selectRoleList(any(SysRole.class))).thenReturn(List.of(role(7L, "计划员")));
        ServiceException sortException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysRole(), new MockHttpServletResponse(), invalidSort));
        assertEquals("当前列表不支持排序方向：sideways", sortException.getMessage());
    }

    @Test
    void rejectsUnsupportedSortAliasesAndInvalidRequestShapes()
    {
        SysRoleCurrentViewExportRequest aliasSort = request(CurrentViewExportScope.ALL,
            List.of(column("roleName", 180)));
        aliasSort.setOrderByColumn("roleName");
        aliasSort.setIsAsc("asc");
        when(mapper.selectRoleList(any(SysRole.class))).thenReturn(List.of(role(7L, "计划员")));
        ServiceException aliasException = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysRole(), new MockHttpServletResponse(), aliasSort));
        assertEquals("当前列表不支持排序方向：asc", aliasException.getMessage());

        SysRoleCurrentViewExportRequest wrongTable = request(CurrentViewExportScope.ALL,
            List.of(column("roleName", 180)));
        wrongTable.getView().setTableName("system-user");
        assertEquals("当前接口不支持表格标识：system-user", assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysRole(), new MockHttpServletResponse(), wrongTable)).getMessage());

        SysRoleCurrentViewExportRequest duplicateColumn = request(CurrentViewExportScope.ALL,
            List.of(column("roleName", 180), column("roleName", 200)));
        assertEquals("当前视图存在重复列：roleName", assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysRole(), new MockHttpServletResponse(), duplicateColumn)).getMessage());

        SysRoleCurrentViewExportRequest invalidId = request(CurrentViewExportScope.SELECTED,
            List.of(column("roleName", 180)));
        invalidId.setRoleIds(List.of(-1L));
        assertEquals("角色ID必须为正整数", assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new SysRole(), new MockHttpServletResponse(), invalidId)).getMessage());
    }

    private SysRoleCurrentViewExportRequest request(CurrentViewExportScope scope, List<ExportViewColumn> columns)
    {
        SysRoleCurrentViewExportRequest request = new SysRoleCurrentViewExportRequest();
        request.setScope(scope);
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("system-role");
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

    private SysRole role(Long id, String name)
    {
        SysRole role = new SysRole();
        role.setRoleId(id);
        role.setRoleName(name);
        return role;
    }

    private void setField(String name, Object value) throws Exception
    {
        Field field = SysRoleServiceImpl.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(service, value);
    }
}

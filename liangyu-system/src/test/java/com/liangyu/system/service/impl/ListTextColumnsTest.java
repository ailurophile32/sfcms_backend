package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.core.domain.entity.SysDictData;
import com.liangyu.common.core.domain.entity.SysMenu;
import com.liangyu.common.utils.poi.CurrentViewExcelExporter;
import com.liangyu.system.domain.SfInternalWitnessPlan;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SysDictDataCurrentViewExportRequest;
import com.liangyu.system.mapper.SysDictDataMapper;
import com.liangyu.system.service.ISysTableColumnPreferenceService;

/** 非 JSON 列回归：验证菜单查询、编码标签及新增文本列的真实 Excel 输出，不写业务数据库。 */
@org.junit.jupiter.api.extension.ExtendWith(com.liangyu.system.utils.IntegrityTestSupport.class)
class ListTextColumnsTest
{
    @Test
    void menuLabelsPreserveZeroAndDoNotGuessMissingCodes()
    {
        SysMenu menu = new SysMenu();
        assertEquals("", menu.getIsFrameLabel());
        assertEquals("", menu.getIsCacheLabel());
        menu.setIsFrame("0");
        menu.setIsCache("0");
        assertEquals("是", menu.getIsFrameLabel());
        assertEquals("缓存", menu.getIsCacheLabel());
        menu.setIsFrame("1");
        menu.setIsCache("1");
        assertEquals("否", menu.getIsFrameLabel());
        assertEquals("不缓存", menu.getIsCacheLabel());
        menu.setIsFrame("invalid");
        menu.setIsCache("invalid");
        assertEquals("", menu.getIsFrameLabel());
        assertEquals("", menu.getIsCacheLabel());
    }

    @Test
    void bothMenuListQueriesResolveParentsOutsideFilteredRows() throws Exception
    {
        Configuration config = new Configuration();
        String resource = "mapper/system/SysMenuMapper.xml";
        try (var stream = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(stream);
            new XMLMapperBuilder(stream, config, resource, config.getSqlFragments()).parse();
        }
        SysMenu query = new SysMenu();
        query.setMenuName("子菜单");
        query.getParams().put("userId", 2L);
        for (String method : List.of("selectMenuList", "selectMenuListByUserId"))
        {
            String sql = config.getMappedStatement("com.liangyu.system.mapper.SysMenuMapper." + method)
                    .getBoundSql(query).getSql().replaceAll("\\s+", " ");
            assertTrue(sql.contains("left join sys_menu p on p.menu_id = m.parent_id and p.del_flag = '0'"));
            assertTrue(sql.contains("then '主类目' else p.menu_name end as parent_name"));
            assertTrue(sql.contains("m.menu_name like"));
            assertFalse(sql.contains("p.menu_name like"));
            if (method.endsWith("ByUserId")) assertTrue(sql.contains("ur.user_id = ?"));
        }
    }

    @Test
    void dictStyleColumnsExportInRequestedOrder() throws Exception
    {
        SysDictDataServiceImpl service = new SysDictDataServiceImpl();
        SysDictDataMapper mapper = mock(SysDictDataMapper.class);
        ReflectionTestUtils.setField(service, "dictDataMapper", mapper);
        ReflectionTestUtils.setField(service, "currentViewExport", new SelectedCurrentViewExportSupport(
                new CurrentViewExportColumnTitleResolver(mock(ISysTableColumnPreferenceService.class))));
        SysDictData row = new SysDictData();
        row.setDictCode(7L);
        row.setDictType("test");
        row.setCssClass("custom-style");
        row.setListClass("success");
        when(mapper.selectDictDataById(7L)).thenReturn(row);
        SysDictDataCurrentViewExportRequest request = new SysDictDataCurrentViewExportRequest();
        request.setDictType("test");
        request.setDictCodes(List.of(7L));
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("system-dict-data");
        view.setColumns(List.of(column("listClass"), column("cssClass")));
        request.setView(view);
        MockHttpServletResponse response = new MockHttpServletResponse();
        service.exportCurrentView(response, request);
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            var sheet = workbook.getSheetAt(0);
            assertEquals("回显样式", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("success", sheet.getRow(1).getCell(0).getStringCellValue());
            assertEquals("custom-style", sheet.getRow(1).getCell(1).getStringCellValue());
        }
    }

    @Test
    void internalPlanRemarkKeepsMultilineTextInExport() throws Exception
    {
        Map<String, CurrentViewExcelExporter.Column<SfInternalWitnessPlan>> registry =
                ReflectionTestUtils.invokeMethod(new SfInternalWitnessPlanServiceImpl(),
                        "currentViewRegistry", Map.of(), Map.of(), Map.of());
        assertNotNull(registry);
        assertNotNull(registry.get("remark"));
        SfInternalWitnessPlan row = new SfInternalWitnessPlan();
        row.setRemark("第一行\n第二行");
        MockHttpServletResponse response = new MockHttpServletResponse();
        CurrentViewExcelExporter.export(response, List.of(row), List.of(registry.get("remark")), "计划", "计划.xlsx");
        try (var workbook = WorkbookFactory.create(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals("第一行\n第二行", workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue());
        }
    }

    private static ExportViewColumn column(String key)
    {
        ExportViewColumn column = new ExportViewColumn();
        column.setColumnKey(key);
        column.setWidth(180);
        return column;
    }
}

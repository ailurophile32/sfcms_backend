package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfCnncQualityPlanChange;
import com.liangyu.system.domain.vo.CurrentViewExportScope;
import com.liangyu.system.domain.vo.ExportViewColumn;
import com.liangyu.system.domain.vo.ExportViewSnapshot;
import com.liangyu.system.domain.vo.SfCnncQualityPlanChangeCurrentViewExportRequest;
import com.liangyu.system.mapper.SfCnncQualityPlanChangeMapper;
import com.liangyu.system.mapper.SysUserMapper;
import com.liangyu.system.mapper.SysWorkflowTaskMapper;
import com.liangyu.system.mapper.SysWorkflowLogMapper;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.service.SysUserSignatureService;
import com.liangyu.common.core.domain.entity.SysUser;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.List;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * 中核质量计划变更单当前视图导出 Service 测试。
 *
 * 功能职责：验证六列快照、筛选、显示值、数据库排序和所选原子失败。
 * 输入：变更单查询结果和当前视图请求。
 * 输出：附录 5 Word 申请单 或明确 ServiceException。
 * 约束：保留原接口列校验，不连接数据库，不改变变更流程。
 */
class SfCnncQualityPlanChangeCurrentViewExportServiceTest
{
    private org.mockito.MockedStatic<com.liangyu.common.utils.SecurityUtils> security;
    private SfCnncQualityPlanChangeServiceImpl service;

    private SfCnncQualityPlanChangeMapper mapper;

    @BeforeEach
    void setUp()
    {
        // 列表权限在当前调用用户下批量判定；导出测试仍只验证已授权数据的导出契约。
        security = org.mockito.Mockito.mockStatic(com.liangyu.common.utils.SecurityUtils.class);
        security.when(com.liangyu.common.utils.SecurityUtils::getUserId).thenReturn(1L);
        service = new SfCnncQualityPlanChangeServiceImpl();
        org.springframework.test.util.ReflectionTestUtils.setField(service,
            "wordExporter", new CnncChangeWordExporter(null, null, null, null));
        mapper = mock(SfCnncQualityPlanChangeMapper.class);
        service.setChangeMapper(mapper);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "workflowInstanceService",
            mock(com.liangyu.system.service.ISysWorkflowInstanceService.class));
    }

    @AfterEach
    void clearSecurity()
    {
        security.close();
    }

    @Test
    void allExportUsesFiltersAndFixedWordForm() throws Exception
    {
        SfCnncQualityPlanChangeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL, List.of(
            column("changeNo", 260), column("qualityPlanName", 300), column("qualityPlanNo", 260),
            column("version", 120), column("status", 140), column("updateTime", 180)));
        request.setChangeNo(" CNNC-001 ");
        request.setQualityPlanName(" 主泵质量计划 ");
        request.setQualityPlanNo(" QP-001 ");
        request.setStatus(2);
        request.setFilter(" 变更 ");

        SfCnncQualityPlanChange row = change(7L, "CNNC-001");
        row.setQualityPlanName("主泵质量计划");
        row.setQualityPlanNo("QP-001");
        row.setVersion("B");
        row.setStatus(2);
        row.setCreateTime(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse("2026-08-22 09:30:00"));
        when(mapper.selectCnncQualityPlanChangeList(any(SfCnncQualityPlanChange.class))).thenReturn(List.of(row));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        ArgumentCaptor<SfCnncQualityPlanChange> captor = ArgumentCaptor.forClass(SfCnncQualityPlanChange.class);
        org.mockito.Mockito.verify(mapper).selectCnncQualityPlanChangeList(captor.capture());
        SfCnncQualityPlanChange query = captor.getValue();
        assertEquals("CNNC-001", query.getChangeNo());
        assertEquals("主泵质量计划", query.getQualityPlanName());
        assertEquals("QP-001", query.getQualityPlanNo());
        assertEquals(2, query.getStatus());
        assertEquals("变更", query.getFilter());

        try (var document = new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertTrue(document.getParagraphs().get(1).getText().contains("编号：CNNC-001"));
            assertTrue(document.getTables().get(0).getRow(0).getCell(0).getText().contains("主泵质量计划"));
            assertEquals(5, document.getTables().get(0).getNumberOfRows());
            var footer = document.getTables().get(0).getRow(4);
            assertEquals("编制人：", footer.getCell(0).getText());
            assertEquals("审核人：", footer.getCell(1).getText());
            assertEquals("批准人：", footer.getCell(2).getText());
        }
    }

    @Test
    void selectedExportKeepsMapperOrderAndMissingIdFailsWholeExport() throws Exception
    {
        SfCnncQualityPlanChangeCurrentViewExportRequest request = request(CurrentViewExportScope.SELECTED,
            List.of(column("changeNo", 260)));
        request.setChangeIds(List.of(9L, 7L));
        SfCnncQualityPlanChange first = change(7L, "CNNC-007");
        SfCnncQualityPlanChange second = change(9L, "CNNC-009");
        when(mapper.selectCnncQualityPlanChangeList(any(SfCnncQualityPlanChange.class)))
            .thenReturn(List.of(first, second));
        MockHttpServletResponse response = new MockHttpServletResponse();

        service.exportCurrentView(response, request);

        ArgumentCaptor<SfCnncQualityPlanChange> captor = ArgumentCaptor.forClass(SfCnncQualityPlanChange.class);
        org.mockito.Mockito.verify(mapper).selectCnncQualityPlanChangeList(captor.capture());
        assertEquals("9,7", captor.getValue().getChangeIds());
        try (var document = new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals(2, document.getTables().size());
            var headers = document.getParagraphs().stream().map(p -> p.getText())
                    .filter(text -> text.contains("编号：")).toList();
            assertTrue(headers.get(0).endsWith("CNNC-007"));
            assertTrue(headers.get(1).endsWith("CNNC-009"));
            assertTrue(document.getParagraphs().stream().anyMatch(p -> p.isPageBreak()));
        }

        when(mapper.selectCnncQualityPlanChangeList(any(SfCnncQualityPlanChange.class))).thenReturn(List.of(first));
        ServiceException missing = assertThrows(ServiceException.class,
            () -> service.exportCurrentView(new MockHttpServletResponse(), request));
        assertEquals("中核质量计划变更单ID 9 不存在或不可导出", missing.getMessage());
    }

    @Test
    void exportsActualAuthorAndThreePersonalSignatures(@org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception
    {
        var taskMapper = mock(SysWorkflowTaskMapper.class);
        var logMapper = mock(SysWorkflowLogMapper.class);
        var userMapper = mock(SysUserMapper.class);
        var signatures = mock(SysUserSignatureService.class);
        var exporter = new CnncChangeWordExporter(taskMapper, logMapper, userMapper, signatures);
        var row = change(7L, "NQP-DEPT-20261026-001-BG-0001");
        row.setWorkflowInstanceId(70L);
        row.setContractNo("LOT-123");
        row.setReasonDesc("第一行\n第二行");
        row.setCreateBy("其他建单人");
        var log = new SysWorkflowLog();
        log.setInstanceId(70L);
        log.setNodeCode("CHANGE_DRAFT");
        log.setEventType(1);
        log.setOperatorUserName("实际编制人");
        when(logMapper.selectWorkflowLogsByInstanceIds(List.of(70L))).thenReturn(List.of(log));
        var tasks = new java.util.ArrayList<SysWorkflowTask>();
        var nodes = List.of("SUPPLIER_REVIEW", "SUPPLIER_APPROVAL", "SUPERVISION_CONFIRM");
        for (int i = 0; i < nodes.size(); i++)
        {
            long id = 10L + i;
            var task = new SysWorkflowTask();
            task.setInstanceId(70L);
            task.setNodeRound(i + 2);
            task.setNodeCode(nodes.get(i));
            task.setTaskStatus(1);
            task.setActionCode("submit");
            task.setRecordType(0);
            task.setAssigneeUserId(id);
            tasks.add(task);
            var user = new SysUser();
            user.setNickName("人员" + id);
            user.setSignatureFileName(id + ".png");
            when(userMapper.selectUserById(id)).thenReturn(user);
            var png = new java.awt.image.BufferedImage(80 + i, 24, java.awt.image.BufferedImage.TYPE_INT_RGB);
            javax.imageio.ImageIO.write(png, "png", temp.resolve(id + ".png").toFile());
            when(signatures.resolveStoredSignature(id + ".png")).thenReturn(temp.resolve(id + ".png"));
        }
        when(taskMapper.selectWorkflowTaskHistoryByInstanceIds(List.of(70L))).thenReturn(tasks);
        var response = new MockHttpServletResponse();
        exporter.export(response, List.of(row, row));
        try (var doc = new XWPFDocument(new ByteArrayInputStream(response.getContentAsByteArray())))
        {
            assertEquals(2, doc.getTables().size());
            for (var table : doc.getTables())
            {
                assertTrue(table.getRow(1).getCell(2).getText().contains("LOT-123"));
                assertTrue(table.getRow(3).getCell(0).getText().contains("第一行\n第二行"));
                var footer = table.getRow(4);
                assertEquals("编制人：实际编制人", footer.getCell(0).getText());
                for (int i = 0; i < 3; i++)
                {
                    assertEquals(1, footer.getCell(i).getParagraphs().size());
                    assertFalse(footer.getCell(i).getText().contains("供应商"));
                }
                for (int i = 1; i <= 3; i++)
                {
                    var picture = footer.getCell(i).getParagraphs().getLast().getRuns().getLast()
                            .getEmbeddedPictures().getFirst();
                    assertTrue(java.util.Arrays.equals(java.nio.file.Files.readAllBytes(temp.resolve((9 + i) + ".png")),
                            picture.getPictureData().getData()));
                }
            }
        }
        when(signatures.resolveStoredSignature("11.png")).thenReturn(null);
        var failed = new MockHttpServletResponse();
        var missingSignature = assertThrows(ServiceException.class, () -> exporter.export(failed, List.of(row)));
        assertTrue(missingSignature.getMessage().contains("人员11缺少个人签名，请补充个人签名后重试"));
        assertEquals(com.liangyu.common.constant.HttpStatus.BAD_REQUEST, missingSignature.getCode());
        assertEquals(0, failed.getContentAsByteArray().length);
    }

    @Test
    void currentOrderingAndInvalidOrderingAreStrict()
    {
        SfCnncQualityPlanChangeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("changeNo", 260)));
        request.setOrderByColumn("changeNo");
        request.setIsAsc("descending");
        when(mapper.selectCnncQualityPlanChangeList(any(SfCnncQualityPlanChange.class)))
            .thenReturn(List.of(change(9L, "CNNC-009")));

        service.exportCurrentView(new MockHttpServletResponse(), request);

        ArgumentCaptor<SfCnncQualityPlanChange> captor = ArgumentCaptor.forClass(SfCnncQualityPlanChange.class);
        org.mockito.Mockito.verify(mapper).selectCnncQualityPlanChangeList(captor.capture());
        assertEquals("changeNo", captor.getValue().getParams().get("exportOrderByColumn"));
        assertEquals(Boolean.TRUE, captor.getValue().getParams().get("exportDescending"));

        org.mockito.Mockito.clearInvocations(mapper);
        request.setOrderByColumn("notRegistered");
        assertEquals("当前列表不支持排序字段：notRegistered",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());
        org.mockito.Mockito.verifyNoInteractions(mapper);

        request.setOrderByColumn("changeNo");
        request.setIsAsc("sideways");
        assertEquals("当前列表不支持排序方向：sideways",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());
        org.mockito.Mockito.verifyNoInteractions(mapper);
    }

    @Test
    void mapperOrderByUsesFixedWhitelistWithoutRawSubstitution() throws Exception
    {
        String resource = "mapper/system/SfCnncQualityPlanChangeMapper.xml";
        Configuration configuration = new Configuration();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        MappedStatement statement = configuration.getMappedStatement(
            "com.liangyu.system.mapper.SfCnncQualityPlanChangeMapper.selectCnncQualityPlanChangeList");

        SfCnncQualityPlanChange orderedQuery = new SfCnncQualityPlanChange();
        orderedQuery.getParams().put("exportOrderByColumn", "updateTime");
        orderedQuery.getParams().put("exportDescending", Boolean.TRUE);
        String orderedSql = statement.getBoundSql(orderedQuery).getSql().replaceAll("\\s+", " ").trim();
        assertTrue(orderedSql.endsWith("order by c.update_time desc NULLS LAST"));
        assertFalse(orderedSql.contains("${"));

        SfCnncQualityPlanChange defaultQuery = new SfCnncQualityPlanChange();
        String defaultSql = statement.getBoundSql(defaultQuery).getSql().replaceAll("\\s+", " ").trim();
        assertTrue(defaultSql.endsWith("order by c.change_id desc NULLS LAST"));
    }

    @Test
    void invalidColumnsWidthsFiltersAndSelectedIdsFailWholeExport()
    {
        SfCnncQualityPlanChangeCurrentViewExportRequest unknownColumn = request(CurrentViewExportScope.ALL,
            List.of(column("changeId", 180)));
        assertEquals("当前视图包含未注册或不可导出的列：changeId",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), unknownColumn)).getMessage());

        SfCnncQualityPlanChangeCurrentViewExportRequest invalidWidth = request(CurrentViewExportScope.ALL,
            List.of(column("changeNo", 79)));
        assertEquals("列宽必须在80到2000像素之间：changeNo",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), invalidWidth)).getMessage());

        SfCnncQualityPlanChangeCurrentViewExportRequest duplicateColumn = request(CurrentViewExportScope.ALL,
            List.of(column("changeNo", 260), column("changeNo", 280)));
        assertEquals("当前视图存在重复列：changeNo",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), duplicateColumn)).getMessage());

        SfCnncQualityPlanChangeCurrentViewExportRequest invalidStatus = request(CurrentViewExportScope.ALL,
            List.of(column("changeNo", 260)));
        invalidStatus.setStatus(9);
        assertEquals("状态筛选值不正确",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), invalidStatus)).getMessage());

        SfCnncQualityPlanChangeCurrentViewExportRequest duplicateId = request(CurrentViewExportScope.SELECTED,
            List.of(column("changeNo", 260)));
        duplicateId.setChangeIds(List.of(7L, 7L));
        assertEquals("中核质量计划变更单ID存在重复值：7",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), duplicateId)).getMessage());
    }

    @Test
    void emptyResultFailsWholeExport()
    {
        when(mapper.selectCnncQualityPlanChangeList(any(SfCnncQualityPlanChange.class))).thenReturn(List.of());
        SfCnncQualityPlanChangeCurrentViewExportRequest request = request(CurrentViewExportScope.ALL,
            List.of(column("changeNo", 260)));
        assertEquals("当前筛选条件下没有可导出的中核质量计划变更单",
            assertThrows(ServiceException.class,
                () -> service.exportCurrentView(new MockHttpServletResponse(), request)).getMessage());
    }

    private SfCnncQualityPlanChangeCurrentViewExportRequest request(CurrentViewExportScope scope,
            List<ExportViewColumn> columns)
    {
        SfCnncQualityPlanChangeCurrentViewExportRequest request =
            new SfCnncQualityPlanChangeCurrentViewExportRequest();
        request.setScope(scope);
        request.setView(view(columns));
        return request;
    }

    private ExportViewSnapshot view(List<ExportViewColumn> columns)
    {
        ExportViewSnapshot view = new ExportViewSnapshot();
        view.setTableName("plan-cnnc-quality-plan-change");
        view.setColumns(columns);
        return view;
    }

    private ExportViewColumn column(String key, int width)
    {
        ExportViewColumn column = new ExportViewColumn();
        column.setColumnKey(key);
        column.setWidth(width);
        return column;
    }

    private SfCnncQualityPlanChange change(Long id, String changeNo)
    {
        SfCnncQualityPlanChange change = new SfCnncQualityPlanChange();
        change.setChangeId(id);
        change.setChangeNo(changeNo);
        change.setStatus(0);
        return change;
    }
}

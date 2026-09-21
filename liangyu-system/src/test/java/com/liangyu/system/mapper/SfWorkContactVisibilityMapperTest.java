package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;

import java.io.InputStream;
import java.sql.PreparedStatement;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.scripting.defaults.DefaultParameterHandler;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Answers;
import org.springframework.test.util.ReflectionTestUtils;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SfWorkContact;
import com.liangyu.system.service.impl.SfWorkContactServiceImpl;

/**
 * 工作联系单可见性参数回归测试。
 * 输入详情或历史查询及用户身份，验证服务实际传参能够解析并绑定完整 Mapper XML。
 * 不连接数据库；模拟不可见结果，确认参数绑定完成后仍执行原有权限拦截。
 */
class SfWorkContactVisibilityMapperTest
{
    @Test
    void supplierCandidatesBindScopeSpecificSqlIncludingCompletedPlans() throws Exception
    {
        Configuration configuration = new Configuration();
        String resource = "mapper/system/SfWorkContactMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        var statement = configuration.getMappedStatement(
                SfWorkContactMapper.class.getName() + ".selectSupplierProjectOptionPage");
        Map<String, Object> parameters = Map.of("filter", "S-001", "selectedValue", "S-001::项目",
                "offset", 20L, "pageSize", 20);
        var sql = statement.getBoundSql(parameters);
        assertTrue(sql.getSql().contains("sf_supplier_witness_plan"));
        assertFalse(sql.getSql().contains("sf_internal_witness_plan"));
        assertFalse(sql.getSql().contains("plan_status"));
        new DefaultParameterHandler(statement, parameters, sql).setParameters(mock(PreparedStatement.class));
    }

    @Test
    void feedbackReceiptLookupKeepsDeletionStateWithoutUploaderRestriction() throws Exception
    {
        Configuration configuration = new Configuration();
        String resource = "mapper/system/SfWorkContactAttachmentReceiptMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        var statement = configuration.getMappedStatement(
                SfWorkContactAttachmentReceiptMapper.class.getName() + ".selectReceiptByFileName");
        Map<String, Object> parameters = Map.of("fileName", "/profile/upload/shared.txt");
        var sql = statement.getBoundSql(parameters);
        String where = sql.getSql().substring(sql.getSql().indexOf("where"));
        assertFalse(where.contains("uploader_user_id"));
        assertFalse(where.contains("del_flag"));
        new DefaultParameterHandler(statement, parameters, sql).setParameters(mock(PreparedStatement.class));
    }

    @ParameterizedTest
    @CsvSource({"false, 1", "false, 10", "true, 1", "true, 10"})
    void bindsVisibilityParametersBeforeRejectingInvisibleContact(boolean history, Long userId) throws Exception
    {
        Configuration configuration = new Configuration();
        String resource = "mapper/system/SfWorkContactMapper.xml";
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }
        AtomicInteger visibilityQueries = new AtomicInteger();
        SfWorkContact contact = new SfWorkContact();
        contact.setContactId(8L);
        SfWorkContactMapper mapper = mock(SfWorkContactMapper.class, invocation -> {
            if ("selectWorkContactById".equals(invocation.getMethod().getName()))
            {
                return contact;
            }
            if ("countVisibleWorkContact".equals(invocation.getMethod().getName()))
            {
                Object parameters = new ParamNameResolver(configuration, invocation.getMethod())
                        .getNamedParams(invocation.getArguments());
                var statement = configuration.getMappedStatement(
                        SfWorkContactMapper.class.getName() + ".countVisibleWorkContact");
                var boundSql = statement.getBoundSql(parameters);
                List<Object> recordTypes = boundSql.getParameterMappings().stream()
                        .filter(mapping -> mapping.getProperty().startsWith("__frch_recordType_"))
                        .map(mapping -> boundSql.getAdditionalParameter(mapping.getProperty())).toList();
                assertEquals(List.of(0, 2), recordTypes);
                new DefaultParameterHandler(statement, parameters, boundSql)
                        .setParameters(mock(PreparedStatement.class));
                visibilityQueries.incrementAndGet();
                return 0;
            }
            return Answers.RETURNS_DEFAULTS.answer(invocation);
        });
        SfWorkContactServiceImpl service = new SfWorkContactServiceImpl();
        ReflectionTestUtils.setField(service, "workContactMapper", mapper);

        ServiceException error = assertThrows(ServiceException.class, () -> {
            if (history)
            {
                service.selectWorkflowHistory(8L, "reader", userId);
            }
            else
            {
                service.selectWorkContactById(8L, "reader", userId);
            }
        });

        assertEquals("无权查看该工作联系单", error.getMessage());
        assertEquals(1, visibilityQueries.get());
    }
}

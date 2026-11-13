package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import com.liangyu.system.domain.SysWorkflowInstance;
import com.liangyu.system.domain.SysWorkflowLog;
import com.liangyu.system.domain.SysWorkflowTask;
import com.liangyu.system.utils.BatchWriteJson;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.sql.DataSource;
import org.apache.ibatis.binding.MapperMethod;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 用真实 Mapper 和 JDBC 参数绑定覆盖启动预热及共享 SQL 的两类调用方，不访问业务数据库。 */
class SysWorkflowStartupMapperTest
{
    private Configuration configuration;

    @BeforeEach
    void loadMappers() throws Exception
    {
        configuration = new Configuration();
        configuration.getTypeAliasRegistry().registerAliases("com.liangyu.common.core.domain.entity");
        for (String mapper : List.of("SfDictDataMapper", "SysUserMapper", "SysWorkflowTaskMapper",
                "SysWorkflowLogMapper", "SysWorkflowInstanceMapper", "SysWorkflowConfigMapper",
                "SysWorkflowConfigSnapshotMapper", "SfWitnessNoticeMapper", "SfWorkContactMapper",
                "SfRcaReportMapper", "SfInternalWitnessPlanMapper", "SysNotificationMapper",
                "SysWorkflowTransitionMapper"))
        {
            String resource = "mapper/system/" + mapper + ".xml";
            try (var stream = Resources.getResourceAsStream(resource))
            {
                new XMLMapperBuilder(stream, configuration, resource, configuration.getSqlFragments()).parse();
            }
        }
    }

    @Test
    void startupPreparesEveryStatementWithoutExecutingSql() throws Exception
    {
        var dataSource = mock(DataSource.class);
        var connection = mock(Connection.class);
        var prepared = mock(PreparedStatement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(prepared);
        var service = new SysWorkflowInstanceServiceImpl(null, null, null, null, null, null, null, null, null);
        ReflectionTestUtils.setField(service, "sqlSessionFactory", new SqlSessionFactoryBuilder().build(configuration));
        ReflectionTestUtils.setField(service, "dataSource", dataSource);

        assertDoesNotThrow(service::initializeBatchSerialization);

        verify(connection, times(12)).prepareStatement(anyString());
        verify(connection).close();
        verifyNoMoreInteractions(connection);
        verify(prepared, times(12)).close();
        verifyNoMoreInteractions(prepared);
    }

    @Test
    void transitionBindsDistinctPayloadsAndInsertedTasks() throws Exception
    {
        var task = new SysWorkflowTask();
        task.setTaskId(11L);
        var instance = new SysWorkflowInstance();
        instance.setInstanceId(22L);
        var insertedTask = new SysWorkflowTask();
        insertedTask.setInstanceId(33L);
        insertedTask.setOpinion("意见 '); select 1; --");
        var log = new SysWorkflowLog();
        log.setInstanceId(44L);
        var params = parameters(Map.of("tasks", List.of(task), "instances", List.of(instance),
                "insertedTasks", List.of(insertedTask), "logs", List.of(log)));

        List<Object> values = bind("SysWorkflowTransitionMapper.applyChanges", params);

        assertEquals(BatchWriteJson.rows(List.of(task)), values.get(0));
        assertEquals(BatchWriteJson.rows(List.of(instance)), values.get(1));
        assertEquals(33L, values.get(2));
        assertTrue(values.contains(insertedTask.getOpinion()));
        assertEquals(BatchWriteJson.rows(List.of(log)), values.get(values.size() - 1));
    }

    @Test
    void transitionWithoutNewTasksStillBindsAllJsonPayloads() throws Exception
    {
        var task = new SysWorkflowTask();
        task.setTaskId(11L);
        var instance = new SysWorkflowInstance();
        instance.setInstanceId(22L);
        var log = new SysWorkflowLog();
        log.setInstanceId(44L);
        var params = parameters(Map.of("tasks", List.of(task), "instances", List.of(instance),
                "insertedTasks", List.of(), "logs", List.of(log)));

        assertEquals(List.of(BatchWriteJson.rows(List.of(task)), BatchWriteJson.rows(List.of(instance)),
                BatchWriteJson.rows(List.of(log))), bind("SysWorkflowTransitionMapper.applyChanges", params));
    }

    @Test
    void standaloneWritesKeepTheirOriginalParameters() throws Exception
    {
        var task = new SysWorkflowTask();
        task.setInstanceId(55L);
        var rows = List.of(task);
        for (String statement : List.of("SysWorkflowTaskMapper.updateWorkflowTasks",
                "SysWorkflowInstanceMapper.updateWorkflowInstances", "SysWorkflowLogMapper.insertWorkflowLogs"))
        {
            assertEquals(List.of(BatchWriteJson.rows(rows)), bind(statement, parameters(Map.of("rows", rows))));
            assertEquals(List.of("[]"), bind(statement, parameters(Map.of("rows", List.of()))));
        }
        assertEquals(55L, bind("SysWorkflowTaskMapper.insertWorkflowTasks",
                parameters(Map.of("list", rows, "collection", rows))).get(0));
    }

    private MapperMethod.ParamMap<Object> parameters(Map<String, Object> values)
    {
        var parameters = new MapperMethod.ParamMap<Object>();
        parameters.putAll(values);
        return parameters;
    }

    private List<Object> bind(String statementId, Object parameters) throws Exception
    {
        var statement = configuration.getMappedStatement("com.liangyu.system.mapper." + statementId, false);
        var boundSql = statement.getBoundSql(parameters);
        assertFalse(boundSql.getSql().contains("意见"), "业务文本必须作为参数绑定，不能拼入 SQL");
        Map<Integer, Object> values = new TreeMap<>();
        PreparedStatement jdbc = (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] { PreparedStatement.class }, (proxy, method, args) -> {
                    if (method.getName().startsWith("set") && args != null && args.length >= 2)
                        values.put((Integer) args[0], method.getName().equals("setNull") ? null : args[1]);
                    return null;
                });
        configuration.newParameterHandler(statement, parameters, boundSql).setParameters(jdbc);
        assertEquals(boundSql.getParameterMappings().size(), values.size());
        return new ArrayList<>(values.values());
    }
}

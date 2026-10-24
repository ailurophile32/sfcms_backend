package com.liangyu.web.controller.plan;

import com.liangyu.common.core.domain.entity.SysUser;
import com.liangyu.common.core.domain.model.LoginUser;
import com.liangyu.framework.web.service.PermissionService;
import com.liangyu.system.domain.vo.SfStatisticsCategoryCount;
import com.liangyu.system.mapper.SfWitnessStatisticsMapper;
import com.liangyu.system.service.ISfWorkContactService;
import com.liangyu.system.service.SfStatisticsDashboardService;
import com.liangyu.system.service.SfStatisticsMonthlyReportService;
import com.liangyu.system.service.SfWitnessStatisticsService;
import java.lang.reflect.Proxy;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.transaction.SpringManagedTransactionFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** 隔离浏览器验收：真实Controller/权限/Service/Mapper与H2样本；仅回环地址，不加载业务环境配置。 */
public class StatisticsBrowserFixture
{
    @Configuration
    @EnableMethodSecurity
    @EnableTransactionManagement
    static class Config
    {
        @Bean UnpooledDataSource source()
        { return new UnpooledDataSource("org.h2.Driver", "jdbc:h2:mem:statistics_browser;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", ""); }
        @Bean DataSourceTransactionManager transactionManager(UnpooledDataSource source)
        { return new DataSourceTransactionManager(source); }
        @Bean SqlSessionFactory factory(UnpooledDataSource source) throws Exception
        {
            var config = new org.apache.ibatis.session.Configuration(new Environment("fixture", new SpringManagedTransactionFactory(), source));
            String resource = "mapper/system/SfWitnessStatisticsMapper.xml";
            try (var input = getClass().getClassLoader().getResourceAsStream(resource))
            { new XMLMapperBuilder(input, config, resource, config.getSqlFragments()).parse(); }
            return new SqlSessionFactoryBuilder().build(config);
        }
        @Bean SfWitnessStatisticsMapper mapper(SqlSessionFactory factory)
        { return new SqlSessionTemplate(factory).getMapper(SfWitnessStatisticsMapper.class); }
        @Bean SfWitnessStatisticsService service(SfWitnessStatisticsMapper mapper)
        { return new SfWitnessStatisticsService(mapper); }
        @Bean SfStatisticsDashboardService dashboard(SfWitnessStatisticsService service, SfWitnessStatisticsMapper mapper)
        { return new SfStatisticsDashboardService(service, mapper, contacts()); }
        @Bean SfStatisticsMonthlyReportService report(SfStatisticsDashboardService dashboard, SfWitnessStatisticsService service)
        { return new SfStatisticsMonthlyReportService(dashboard, service); }
        @Bean(name = "ss") PermissionService permissions() { return new PermissionService(); }
        @Bean SfWitnessStatisticsController controller(SfWitnessStatisticsService service,
                SfStatisticsDashboardService dashboard, SfStatisticsMonthlyReportService report, PermissionService permissions)
        { return new SfWitnessStatisticsController(service, dashboard, report, permissions); }

        /** 联系单统计只需发起月份计数；隔离环境不建联系单与流程表，用固定样本代替，其余方法不应被调用。 */
        private static ISfWorkContactService contacts()
        {
            return (ISfWorkContactService) Proxy.newProxyInstance(ISfWorkContactService.class.getClassLoader(),
                    new Class<?>[] { ISfWorkContactService.class }, (proxy, method, args) -> {
                        if (!method.getName().equals("selectSubmitCounts"))
                            throw new UnsupportedOperationException(method.getName());
                        return List.of(count(1, 0, 9, 12), count(1, 1, 9, 4), count(0, 0, 9, 3), count(0, 2, 8, 6));
                    });
        }

        private static SfStatisticsCategoryCount count(int scope, int category, int month, long total)
        {
            var row = new SfStatisticsCategoryCount();
            row.setScope(scope); row.setCategory(category); row.setMonth(month); row.setTotal(total);
            return row;
        }
    }

    /** 显式运行main才启动，默认测试不运行；/__qa__/stop结束进程并释放内存库。 */
    public static void main(String[] args) throws Exception
    {
        try (var context = new AnnotationConfigApplicationContext(Config.class))
        {
            seed(context.getBean(UnpooledDataSource.class));
            var mvc = MockMvcBuilders.standaloneSetup(context.getBean(SfWitnessStatisticsController.class)).build();
            var stopped = new CountDownLatch(1);
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 18791), 0);
            server.createContext("/", exchange -> {
                byte[] body;
                int status = 200;
                String contentType = "application/json; charset=utf-8";
                try
                {
                    if (exchange.getRequestURI().getPath().equals("/__qa__/stop"))
                    { stopped.countDown(); body = "stopping".getBytes(StandardCharsets.UTF_8); }
                    else
                    {
                        String role = exchange.getRequestHeaders().getFirst("X-QA-Role");
                        var permissions = new HashSet<>(List.of("statistics:list"));
                        if (!"summary".equals(role) && !"none".equals(role))
                        {
                            permissions.add("planManagement:internalWitnessPlan:query");
                            if (!"internal".equals(role)) permissions.add("planManagement:supplierWitnessPlan:query");
                        }
                        if ("full".equals(role))
                            permissions.addAll(List.of("planManagement:witnessNotice:query",
                                    "workContact:internalContact:list", "planManagement:rca:list"));
                        if ("none".equals(role)) permissions.clear();
                        var user = new SysUser(); user.setUserId(90001L); user.setUserName("statistics-fixture");
                        var login = new LoginUser(90001L, 1L, user, permissions);
                        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(login, null, List.of()));
                        var response = mvc.perform(request(HttpMethod.valueOf(exchange.getRequestMethod()),
                                exchange.getRequestURI())).andReturn().getResponse();
                        status = response.getStatus(); body = response.getContentAsByteArray();
                        if (response.getContentType() != null) contentType = response.getContentType();
                        if (response.getHeader("Content-disposition") != null)
                            exchange.getResponseHeaders().set("Content-Disposition", response.getHeader("Content-disposition"));
                    }
                }
                catch (Exception failure)
                {
                    Throwable cause = failure;
                    while (cause.getCause() != null) cause = cause.getCause();
                    status = cause instanceof org.springframework.security.access.AccessDeniedException ? 403 : 500;
                    body = ("{\"code\":" + status + ",\"msg\":\"" + (status == 403 ? "无权访问" : "验收服务异常") + "\"}").getBytes(StandardCharsets.UTF_8);
                    if (status == 500) failure.printStackTrace();
                }
                finally { SecurityContextHolder.clearContext(); }
                exchange.getResponseHeaders().set("Content-Type", contentType);
                exchange.sendResponseHeaders(status, body.length);
                try (var output = exchange.getResponseBody()) { output.write(body); }
            });
            server.start();
            System.out.println("STATISTICS_FIXTURE_READY http://127.0.0.1:18791");
            stopped.await();
            server.stop(0);
        }
    }

    private static void seed(UnpooledDataSource source) throws Exception
    {
        try (var connection = source.getConnection(); var statement = connection.createStatement())
        {
            statement.execute("create table sf_internal_witness_plan(plan_id bigint primary key, job_no varchar(100), project_name varchar(100), component_name varchar(100), witness_point_name varchar(100), witness_result int, is_over_point int default 0, del_flag varchar(20), product_type varchar(100))");
            statement.execute("create table sf_supplier_witness_plan(plan_id bigint primary key, job_no varchar(100), project_name varchar(100), component_name varchar(100), witness_point varchar(100), witness_result int, del_flag varchar(20))");
            statement.execute("create table sf_witness_notice(notice_id bigint primary key, internal_plan_id bigint, supplier_plan_id bigint, notice_no varchar(100), execution_json varchar(1000), status int, del_flag varchar(20), product_type int)");
            statement.execute("create table sf_supervision_agreement(agreement_id bigint primary key, factory_job_no_capacity varchar(100), project_name varchar(200), product_type varchar(100), del_flag varchar(20))");
            statement.execute("create table sf_rca_report(report_id bigint primary key, issue_category int, compile_date date, del_flag varchar(20))");
            statement.execute("insert into sf_rca_report values(1, 0, '2026-09-03', '0'), (2, 0, '2026-09-18', '0'), (3, 1, '2026-09-21', '0'), (4, 3, '2026-08-11', '0'), (5, 2, '2026-09-25', '9')");
            for (int id = 1; id <= 25; id++)
            {
                // 1-10 核电（发电机），其余常规（汽轮机/空白）；结果混合一次通过、非一次通过、越点以覆盖通过率口径。
                int result = id % 7 == 0 ? 2 : 1;
                int isOverPoint = id % 11 == 0 ? 1 : 0;
                String type = id <= 10 ? "发电机" : id % 2 == 0 ? "汽轮机" : "";
                statement.execute("insert into sf_internal_witness_plan values(" + id + ", 'CN-" + id + "', '示例核电项目', '转子', '尺寸见证', " + result + ", " + isOverPoint + ", '0', '" + type + "')");
                String date = id <= 22 ? "2026-09-15" : id == 23 ? "2026-08-12" : "";
                statement.execute("insert into sf_witness_notice values(" + id + "," + id + ", null, 'CN-TZ-" + id + "', '{\"executionDate\":\"" + date + "\"}', 1, '0', " + (id <= 10 ? 1 : 0) + ")");
            }
            statement.execute("insert into sf_witness_notice values(100, 25, null, '冲突通知A', '{\"executionDate\":\"2026-09-15\"}', 1, '0', 0), (101, 25, null, '冲突通知B', '{\"executionDate\":\"2026-10-15\"}', 2, '0', 0), (102, 1, null, '同日重复通知', '{\"executionDate\":\"2026-09-15\"}', 2, '0', 1)");
            statement.execute("insert into sf_supervision_agreement values(1, 'GF-1', '示例供方项目', '阀门', '0'), (2, 'GF-2', '示例供方项目', '阀门', '0'), (3, 'GF-3', '示例供方项目', '泵', '0')");
            for (int id = 1; id <= 5; id++)
            {
                statement.execute("insert into sf_supplier_witness_plan values(" + id + ", 'GF-" + id + "', '示例供方项目', '铸件', '无损检测', 2, '0')");
                String date = id <= 3 ? "2026-09-20" : id == 4 ? "2025-12-15" : "";
                statement.execute("insert into sf_witness_notice values(" + (200 + id) + ",null," + id + ", 'GF-TZ-" + id + "', '{\"executionDate\":\"" + date + "\"}', 1, '0', 0)");
            }
        }
    }
}

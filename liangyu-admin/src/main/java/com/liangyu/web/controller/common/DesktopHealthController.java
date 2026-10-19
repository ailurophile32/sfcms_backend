package com.liangyu.web.controller.common;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.liangyu.common.annotation.Anonymous;

/**
 * 桌面单机版进程健康检查。
 *
 * <p>职责：供本机启动器区分 Java 进程已监听与业务数据库已可用；仅在 desktop profile 注册。</p>
 */
@Anonymous
@Profile("desktop")
@RestController
@RequestMapping("/internal/health")
public class DesktopHealthController
{
    private static final Map<String, String> UP = Map.of("status", "UP");
    private static final Map<String, String> DOWN = Map.of("status", "DOWN");
    private final DataSource dataSource;

    /** 注入桌面版实际使用的动态主数据源。 */
    public DesktopHealthController(DataSource dataSource)
    {
        this.dataSource = dataSource;
    }

    /**
     * 报告 Web 进程是否存活，不依赖数据库，避免数据库启动阶段把进程误判为崩溃。
     *
     * @return 固定的 UP 状态
     */
    @GetMapping("/live")
    public Map<String, String> live()
    {
        return UP;
    }

    /**
     * 检查数据库连接及最小系统表是否就绪。
     *
     * @return 就绪时返回 200；数据库或基线表不可用时返回 503
     */
    @GetMapping("/ready")
    public ResponseEntity<Map<String, String>> ready()
    {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement("SELECT 1 FROM sys_user LIMIT 1"))
        {
            statement.setQueryTimeout(2);
            try (ResultSet ignored = statement.executeQuery())
            {
                return ResponseEntity.ok(UP);
            }
        }
        catch (SQLException exception)
        {
            // 启动器只需要稳定状态码；响应中不暴露本机数据库地址、账号或驱动细节。
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(DOWN);
        }
    }
}

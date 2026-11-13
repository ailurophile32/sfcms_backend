package com.liangyu.system.integration.hrp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** 用本机HTTP桩验证签名与严格分页，不访问HRP真实环境。 */
class HrpClientTest
{
    private static final String SALT = "test-salt";
    private HttpServer server;
    private final List<JSONObject> requests = new ArrayList<>();

    @AfterEach
    void stop()
    {
        if (server != null) server.stop(0);
        server = null;
    }

    @Test
    void signFollowsHrpDocumentRule()
    {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("updateStartDate", "2023-03-15");
        parameters.put("updateEndDate", "2026-03-15");
        parameters.put("timestamp", "1768471204601");
        parameters.put("pageSize", 10);
        parameters.put("pageNum", 1);
        parameters.put("sign", "ignored");
        // 期望值为“按key升序拼接key=value + 盐”后独立计算的MD5；真实签名盐属授权信息，不写入仓库。
        assertEquals("f9749d5ee20b8cbf06771041dfdc0aba", HrpClient.sign(parameters, SALT));
    }

    @Test
    void fetchesAllPagesWithFreshSignature() throws Exception
    {
        start(page -> page == 1
                ? "{\"code\":200,\"total\":\"3\",\"data\":[{\"staffNo\":\"001\"},{\"staffNo\":\"002\"}]}"
                : "{\"code\":200,\"total\":\"3\",\"data\":[{\"staffNo\":\"003\",\"deptCode\":\"D1\"}]}");

        List<HrpClient.Staff> staff = new HrpClient(properties()).staff(range());

        assertEquals(List.of("001", "002", "003"), staff.stream().map(HrpClient.Staff::number).toList());
        assertEquals(2, requests.size());
        for (JSONObject request : requests)
        {
            Map<String, Object> unsigned = new LinkedHashMap<>(request);
            assertEquals(HrpClient.sign(unsigned, SALT), request.getString("sign"));
            assertEquals("2019-01-01", request.getString("updateStartDate"));
        }
        assertEquals(2, requests.get(1).getIntValue("pageNum"));
    }

    @Test
    void fetchesPositionsAndKeepsStaffPositionAndJob() throws Exception
    {
        start(page -> "{\"code\":200,\"total\":\"1\",\"data\":[{\"postName\":\"技术服务一级工程师\","
                + "\"postCode\":\"050156552\",\"deptId\":\"50155639\",\"isDelete\":0}]}", "position_list");

        List<HrpClient.Position> positions = new HrpClient(properties()).positions(range());

        assertEquals(List.of(new HrpClient.Position("050156552", "技术服务一级工程师", "50155639", 0)), positions);

        stop();
        requests.clear();
        start(page -> "{\"code\":200,\"total\":1,\"data\":[{\"staffNo\":\"001\",\"position\":\"050156552\","
                + "\"job\":\"部长\"}]}", "staff_list");

        HrpClient.Staff person = new HrpClient(properties()).staff(range()).get(0);
        assertEquals("050156552", person.position());
        assertEquals("部长", person.job());
    }

    @Test
    void stopsWhenTotalChangesBetweenPages() throws Exception
    {
        start(page -> page == 1
                ? "{\"code\":200,\"total\":3,\"data\":[{\"staffNo\":\"001\"},{\"staffNo\":\"002\"}]}"
                : "{\"code\":200,\"total\":4,\"data\":[{\"staffNo\":\"003\"}]}");

        ServiceException error = assertThrows(ServiceException.class, () -> new HrpClient(properties()).staff(range()));
        assertTrue(error.getMessage().contains("分页总数"));
    }

    @Test
    void stopsOnBusinessFailureCode() throws Exception
    {
        start(page -> "{\"code\":500,\"msg\":\"签名错误\"}");

        ServiceException error = assertThrows(ServiceException.class, () -> new HrpClient(properties()).staff(range()));
        assertTrue(error.getMessage().contains("code=500"));
        assertEquals(1, requests.size());
    }

    @Test
    void rejectsRepeatedPageContentBeforeContinuingSync() throws Exception
    {
        start(page -> "{\"code\":200,\"total\":4,\"data\":[{\"staffNo\":\"001\"},{\"staffNo\":\"002\"}]}");
        ServiceException error = assertThrows(ServiceException.class, () -> new HrpClient(properties()).staff(range()));
        assertTrue(error.getMessage().contains("重复分页"));
        assertEquals(2, requests.size());
    }

    @Test
    void differentPagesWithEqualStringHashCodesRemainDistinct() throws Exception
    {
        String first = "[{\"staffNo\":\"Aa\"}]";
        String second = "[{\"staffNo\":\"BB\"}]";
        assertEquals(first.hashCode(), second.hashCode());
        start(page -> "{\"code\":200,\"total\":2,\"data\":" + (page == 1 ? first : second) + "}");
        assertEquals(List.of("Aa", "BB"), new HrpClient(properties()).staff(range()).stream().map(HrpClient.Staff::number).toList());
    }

    @Test
    void rejectsDifferentPagesWithOverlappingRecordIds() throws Exception
    {
        start(page -> page == 1
                ? "{\"code\":200,\"total\":4,\"data\":[{\"staffNo\":\"001\"},{\"staffNo\":\"002\"}]}"
                : "{\"code\":200,\"total\":4,\"data\":[{\"staffNo\":\"002\"},{\"staffNo\":\"003\"}]}");
        ServiceException error = assertThrows(ServiceException.class, () -> new HrpClient(properties()).staff(range()));
        assertTrue(error.getMessage().contains("分页记录重叠"));
    }

    private void start(IntFunction<String> pages) throws Exception
    {
        start(pages, "staff_list");
    }

    private void start(IntFunction<String> pages, String resource) throws Exception
    {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hrp_api/test/" + resource, exchange -> {
            JSONObject body = JSON.parseObject(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            requests.add(body);
            byte[] bytes = pages.apply(body.getIntValue("pageNum")).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    private HrpProperties properties()
    {
        HrpProperties properties = new HrpProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/hrp_api");
        properties.setChannel("test");
        properties.setSignSalt(SALT);
        properties.setPageSize(2);
        properties.setMaxRecords(100);
        properties.setMaxRetries(0);
        return properties;
    }

    private static HrpProperties.QueryRange range()
    {
        return new HrpProperties.QueryRange(LocalDate.of(2019, 1, 1), LocalDate.of(2026, 11, 10));
    }
}

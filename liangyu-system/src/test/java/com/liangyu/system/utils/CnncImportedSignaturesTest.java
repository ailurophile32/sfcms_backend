package com.liangyu.system.utils;

import static org.junit.jupiter.api.Assertions.*;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.core.domain.entity.SysUser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** 当前版导入姓名、历史隔离、多人及非唯一用户身份的回归。 */
class CnncImportedSignaturesTest
{
    private static final List<String> NODES = CnncImportedSignatures.NODES;

    @Test void readsCurrentVersionAndAllCountersignersWithoutDepartmentsOrInventedDates()
    {
        var table = List.of(
                List.of("B", "CFC", "编制甲", "", "审核乙", "2026/12/1", "批准丙", "2026-12-02"),
                List.of("A1", "PRE", "历史甲", "2025-01-01", "历史乙", "2025-01-01", "历史丙", "2025-01-01"),
                List.of("版次", "状态", "编制 Drafted", "日期", "审核 Review", "日期", "批准 Approved", "日期"),
                List.of("部门 Department", "签字 Sign", "日期", "部门 Department", "签字 Sign", "日期"),
                List.of("部门甲", "会签甲、会签乙", "", "部门乙", "会签丙", "2026-12-03"),
                List.of("部门甲", "会签甲", "", "", "", ""), List.of("*流水号：说明"));
        JSONObject raw = CnncImportedSignatures.read(List.of(table), "B");
        assertEquals("编制甲", raw.getJSONArray(NODES.get(0)).getJSONObject(0).getString("userName"));
        assertFalse(raw.toJSONString().contains("历史")); assertFalse(raw.toJSONString().contains("部门"));
        assertFalse(raw.getJSONArray(NODES.get(0)).getJSONObject(0).containsKey("handledDate"));
        assertEquals("2026-12-01", raw.getJSONArray(NODES.get(1)).getJSONObject(0).getString("handledDate"));
        assertEquals(List.of("会签甲", "会签乙", "会签丙"), raw.getJSONArray(NODES.get(3)).stream().map(value -> ((JSONObject)value).getString("userName")).toList());
        var unmatchedVersion = CnncImportedSignatures.read(List.of(table), "C");
        assertTrue(unmatchedVersion.getJSONArray(NODES.get(0)).isEmpty());
    }

    @Test void resolvesExactUniqueNamesAndDoesNotTrustClientIdsOrPickAmongDuplicates()
    {
        JSONObject raw = empty();
        raw.getJSONArray(NODES.get(0)).add(JSON.parseObject("{\"userName\":\" 唯一人员 \",\"userId\":999,\"deptName\":\"伪造\"}"));
        raw.getJSONArray(NODES.get(1)).add(JSON.parseObject("{\"userName\":\"重名人员\"}"));
        raw.getJSONArray(NODES.get(2)).add(JSON.parseObject("{\"userName\":\"不存在\"}"));
        raw.getJSONArray(NODES.get(3)).add(JSON.parseObject("{\"userName\":\"account\"}"));
        var matched = CnncImportedSignatures.resolve(raw, names -> {
            assertEquals(4, names.size());
            return List.of(user(1, "唯一人员", "u1", "0"), user(2, "重名人员", "u2", "0"), user(3, "重名人员", "u3", "0"),
                    user(4, "", "account", "0"), user(5, "唯一人员", "deleted", "5"));
        });
        assertEquals(1L, matched.getJSONArray(NODES.get(0)).getJSONObject(0).getLong("userId"));
        assertEquals("AMBIGUOUS", matched.getJSONArray(NODES.get(1)).getJSONObject(0).getString("matchIssue"));
        assertNull(matched.getJSONArray(NODES.get(1)).getJSONObject(0).getLong("userId"));
        assertEquals("NOT_FOUND", matched.getJSONArray(NODES.get(2)).getJSONObject(0).getString("matchIssue"));
        assertEquals(4L, matched.getJSONArray(NODES.get(3)).getJSONObject(0).getLong("userId"));
        assertFalse(matched.toJSONString().contains("dept"));
        JSONObject data = new JSONObject(); CnncImportedSignatures.apply(data, matched);
        assertEquals("唯一人员", data.getString("draftedBy")); assertEquals("account", data.getString("reviewedBy"));
        assertEquals(1L, data.getLong("draftedById"));
        JSONObject cleared = empty(); CnncImportedSignatures.apply(data, cleared);
        assertEquals("", data.getString("draftedBy")); assertNull(data.getLong("draftedById"));
    }

    @Test void emptyImportsDoNotQueryUsersAndCannotReplaceRealWorkflowPeople()
    {
        JSONObject matched = CnncImportedSignatures.resolve(empty(), names -> { fail("空导入不能全量查询用户"); return List.of(); });
        JSONObject data = JSON.parseObject("{\"workflowSignatures\":{\"PROCESS_PREPARATION\":[{\"userId\":7,\"userName\":\"真实办理人\"}]}}");
        CnncImportedSignatures.apply(data, matched);
        assertEquals("真实办理人", data.getString("draftedBy"));
    }

    @Test void malformedImportReturnsBusinessErrorBeforeUserLookup()
    {
        JSONObject raw = empty(); raw.getJSONArray(NODES.get(0)).add(123);
        assertThrows(com.liangyu.common.exception.ServiceException.class,
                () -> CnncImportedSignatures.resolve(raw, names -> { fail("非法人员不应查询用户"); return List.of(); }));
        raw.remove(NODES.get(0));
        assertThrows(com.liangyu.common.exception.ServiceException.class,
                () -> CnncImportedSignatures.resolve(raw, names -> List.of()));
    }

    @Test @EnabledIfSystemProperty(named = "cnncImportSample", matches = ".+")
    void suppliedDocumentDoesNotUsePicturesOrHistoryAsCurrentNames() throws Exception
    {
        byte[] source = Files.readAllBytes(Path.of(System.getProperty("cnncImportSample")));
        try (var stream = new java.io.ByteArrayInputStream(source); var document = new XWPFDocument(stream))
        {
            var tables = document.getTables().stream().map(table -> table.getRows().stream()
                    .map(row -> row.getTableCells().stream().map(cell -> cell.getText()).toList()).toList()).toList();
            var raw = CnncImportedSignatures.read(tables, "B");
            for (String node : NODES) for (Object person : raw.getJSONArray(node)) assertEquals("", ((JSONObject) person).getString("userName"));
            assertEquals(2, raw.getJSONArray(NODES.get(3)).size());
            assertFalse(raw.toJSONString().contains("汤宇"));
        }
        var service = new com.liangyu.system.service.impl.SfNuclearQualityPlanServiceImpl();
        var users = org.mockito.Mockito.mock(com.liangyu.system.mapper.SysUserMapper.class);
        org.springframework.test.util.ReflectionTestUtils.setField(service, "signatureUserMapper", users);
        var result = service.importCnncProcessRows(new org.springframework.mock.web.MockMultipartFile("file", "中核.docx", null, source));
        assertTrue(result.getIntValue("total") > 0);
        assertNotNull(result.getJSONObject("signatureImport"));
        for (String key : List.of("draftedBy", "checkedBy", "approvedBy", "reviewedBy")) assertEquals("", result.getJSONObject("data").getString(key));
        org.mockito.Mockito.verifyNoInteractions(users);
    }

    private static JSONObject empty() { JSONObject raw = new JSONObject(); NODES.forEach(node -> raw.put(node, new JSONArray())); return raw; }
    private static SysUser user(long id, String name, String account, String deleted)
    {
        SysUser user = new SysUser(); user.setUserId(id); user.setNickName(name); user.setUserName(account); user.setDelFlag(deleted); return user;
    }
}

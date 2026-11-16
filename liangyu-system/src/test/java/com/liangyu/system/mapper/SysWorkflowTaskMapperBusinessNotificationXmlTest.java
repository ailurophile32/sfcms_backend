package com.liangyu.system.mapper;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.Test;

/** 通用通知列表必须展示并检索业务单真实单号，内部去重键不能作为业务单号。 */
class SysWorkflowTaskMapperBusinessNotificationXmlTest
{
    @Test
    void witnessAreaOverdueUsesWitnessNoticeBusinessFields() throws Exception
    {
        String resource = "mapper/system/SysWorkflowTaskMapper.xml";
        String xml;
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            xml = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }

        Configuration configuration = new Configuration();
        try (InputStream input = getClass().getClassLoader().getResourceAsStream(resource))
        {
            assertNotNull(input);
            new XMLMapperBuilder(input, configuration, resource, configuration.getSqlFragments()).parse();
        }

        assertTrue(xml.contains("then wn.notice_no else n.business_key end as business_no"));
        assertTrue(xml.contains("left join sf_witness_notice wn"));
        assertTrue(xml.contains("wn.notice_id = n.business_id and wn.del_flag = '0'"));
        assertTrue(xml.contains("or wn.notice_no like"));
        assertTrue(xml.contains("coalesce(wn.project_name"));
        assertTrue(xml.contains("coalesce(wn.job_no"));
    }
}

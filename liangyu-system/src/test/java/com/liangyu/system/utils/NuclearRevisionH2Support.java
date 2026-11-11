package com.liangyu.system.utils;

import java.sql.Connection;
import java.sql.SQLException;

/** H2 不支持 PostgreSQL JSONB/IS JSON；仅适配该方言片段，其余真实 Mapper SQL 不变。 */
public final class NuclearRevisionH2Support
{
    private NuclearRevisionH2Support() { }

    public static void install(Connection connection) throws SQLException
    {
        connection.createStatement().execute("create alias if not exists NUCLEAR_BODY_REVISION for "
                + "'com.liangyu.system.utils.NuclearRevisionH2Support.resolve'");
    }

    public static String resolve(Integer template, String form, String legacy)
    {
        return NuclearQualityPlanRevision.resolve(template, form, legacy);
    }

    public static String adapt(String xml)
    {
        return xml.replaceAll("(?s)<sql id=\"effectiveRevisionExpression\">.*?</sql>",
                "<sql id=\"effectiveRevisionExpression\">NUCLEAR_BODY_REVISION(p.template_type,p.form_json,p.revision)</sql>");
    }
}

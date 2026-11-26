package com.liangyu.system.utils;

import java.util.List;
import com.alibaba.fastjson2.JSONArray;
import com.liangyu.common.exception.ServiceException;

/** 见证通知固定五节点契约；旧六节点配置须由管理员重新配置，不做转换。 */
public final class WitnessNoticeWorkflowContract
{
    private WitnessNoticeWorkflowContract() { }

    /** 验证区块、顺序、节点类型及显式阶段；不推断或迁移旧节点。 */
    public static void requireNodes(JSONArray nodes)
    {
        List<String> sections = List.of("notice_entry", "cust_attend", "exec_entry", "notice_close");
        if (nodes == null || nodes.size() != 5)
            throw new ServiceException("见证通知须配置通知录入、客户出席、内部出席安排及见证执行、审核关闭、完成五个节点，请重新配置流程");
        for (int i = 0; i < sections.size(); i++)
        {
            var node = nodes.getJSONObject(i);
            var keys = node == null ? null : node.getJSONArray("sectionKeys");
            if (keys == null || keys.size() != 1 || !sections.get(i).equals(keys.getString(0))
                    || node.getInteger("type") == null || node.getInteger("type") != (i == 3 ? 1 : 0))
                throw new ServiceException("见证通知第" + (i + 1) + "个节点须独立承接区块 " + sections.get(i) + "，请使用合并后的流程模板");
            if (node.containsKey("stage") && !Integer.valueOf(i).equals(node.getInteger("stage")))
                throw new ServiceException("见证通知节点阶段编码与顺序不一致，请重新配置流程");
        }
        var end = nodes.getJSONObject(4);
        if (end == null || !Integer.valueOf(3).equals(end.getInteger("type"))
                || end.getJSONArray("sectionKeys") != null && !end.getJSONArray("sectionKeys").isEmpty()
                || end.containsKey("stage") && !Integer.valueOf(4).equals(end.getInteger("stage")))
            throw new ServiceException("见证通知最后一个节点必须为独立完成节点");
    }
}

package com.liangyu.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.liangyu.common.exception.ServiceException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

/** 娴佺▼閰嶇疆鏈嶅姟鏍￠獙娴嬭瘯锛岃鐩栭厤缃繚瀛樺墠鐨勮妭鐐瑰姩浣滈棬绂併€?*/
class SysWorkflowConfigServiceImplTest
{
    /** 瀹℃壒鑺傜偣缂哄皯椹冲洖鍔ㄤ綔鏃讹紝鎻愮ず蹇呴』浣跨敤鏂扮殑鎸夐挳鏂囨銆?*/
    @Test
    void approvalNodeMissingRejectUsesRejectDisplayLabel() throws Exception
    {
        SysWorkflowConfigServiceImpl service = new SysWorkflowConfigServiceImpl(null, null, null, null);
        JSONObject node = new JSONObject();
        node.put("type", 1);
        node.put("actions", new JSONArray().fluentAdd("submit"));

        ServiceException error = assertThrows(ServiceException.class, () -> invokeValidateRequiredActions(service, node));

        assertEquals("绗?涓妭鐐逛负瀹℃壒鑺傜偣锛屽繀椤诲嬀閫夐┏鍥?, error.getMessage());
    }

    /** 閫氳繃鍙嶅皠瑙﹁揪绉佹湁鏍￠獙锛岄伩鍏嶄负娴嬭瘯鎵╁ぇ鐢熶骇鍙鎬с€?*/
    private void invokeValidateRequiredActions(SysWorkflowConfigServiceImpl service, JSONObject node) throws Exception
    {
        Method method = SysWorkflowConfigServiceImpl.class.getDeclaredMethod("validateRequiredActions", JSONObject.class, int.class);
        method.setAccessible(true);
        try
        {
            method.invoke(service, node, 1);
        }
        catch (InvocationTargetException e)
        {
            if (e.getCause() instanceof ServiceException serviceException)
            {
                throw serviceException;
            }
            throw e;
        }
    }
}



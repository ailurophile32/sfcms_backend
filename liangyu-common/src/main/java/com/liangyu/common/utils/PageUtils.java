package com.liangyu.common.utils;

import com.github.pagehelper.PageHelper;
import com.liangyu.common.core.page.PageDomain;
import com.liangyu.common.core.page.TableSupport;
import com.liangyu.common.utils.sql.SqlUtil;

/**
 * 分页工具类
 * 
 * @author liangyu
 */
public class PageUtils extends PageHelper
{
    /**
     * 设置请求分页数据
     */
    public static void startPage()
    {
        startPage(null);
    }

    /**
     * 设置请求分页数据，使用指定排序字段。
     */
    public static void startPage(String orderBy)
    {
        PageDomain pageDomain = TableSupport.buildPageRequest();
        Integer pageNum = pageDomain.getPageNum();
        Integer pageSize = pageDomain.getPageSize();
        orderBy = orderBy == null ? pageDomain.getOrderBy() : orderBy;
        orderBy = SqlUtil.escapeOrderBySql(orderBy);
        Boolean reasonable = pageDomain.getReasonable();
        PageHelper.startPage(pageNum, pageSize, orderBy).setReasonable(reasonable);
    }

    /**
     * 清理分页的线程变量
     */
    public static void clearPage()
    {
        PageHelper.clearPage();
    }
}

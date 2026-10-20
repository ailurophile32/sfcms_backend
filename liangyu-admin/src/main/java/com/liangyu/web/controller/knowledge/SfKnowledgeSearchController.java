package com.liangyu.web.controller.knowledge;

import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.system.domain.dto.SfKnowledgeSearchRequest;
import com.liangyu.system.service.ISfKnowledgeSearchService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识库热门搜索接口，输入显式搜索关键词，输出聚合热词或标准操作结果。
 * 约束：复用列表访问权限，独立于文档分页，不保存个人搜索历史。
 */
@RestController
@RequestMapping("/knowledgeBase/search")
public class SfKnowledgeSearchController extends BaseController
{
    private final ISfKnowledgeSearchService searchService;

    public SfKnowledgeSearchController(ISfKnowledgeSearchService searchService)
    {
        this.searchService = searchService;
    }

    /** 返回近30天前8个热词，不接受客户端指定统计范围或排序。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:list')")
    @GetMapping("/hot")
    public AjaxResult hot()
    {
        return success(searchService.selectHotKeywords());
    }

    /** 仅显式搜索动作调用一次，日期和增量由服务端确定。 */
    @PreAuthorize("@ss.hasPermi('knowledgeBase:document:list')")
    @PostMapping("/record")
    public AjaxResult record(@Valid @RequestBody SfKnowledgeSearchRequest request)
    {
        searchService.recordSearch(request.getKeyword());
        return success();
    }
}

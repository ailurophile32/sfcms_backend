package com.liangyu.web.controller.basic;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.utils.poi.ExcelUtil;
import com.liangyu.system.domain.SfSupervisionAgreement;
import com.liangyu.system.service.ISfSupervisionAgreementService;

/**
 * 监造协议台账控制器。
 *
 * 功能职责：提供基础设置下监造协议台账的分页查询、详情、新建、编辑、删除、导入、导出和风险识别接口。
 * 输入：页面筛选条件、表单 JSON、Excel 文件、台账 ID 和厂内工号列表。
 * 输出：分页表格数据、操作结果、Excel 文件或协议风险识别结果。
 * 约束：接口权限点与菜单 SQL 保持一致，导入覆盖口径由 Service 层统一处理。
 *
 * @author codex
 */
@RestController
@RequestMapping("/basicSettings/supervisionAgreement")
public class SfSupervisionAgreementController extends BaseController
{
    @Autowired
    private ISfSupervisionAgreementService agreementService;

    /**
     * 查询监造协议台账列表。
     *
     * @param agreement 查询条件
     * @return 分页后的监造协议台账列表
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:list')")
    @GetMapping("/list")
    public TableDataInfo list(SfSupervisionAgreement agreement)
    {
        startPage();
        List<SfSupervisionAgreement> list = agreementService.selectSupervisionAgreementList(agreement);
        return getDataTable(list);
    }

    /**
     * 导出监造协议台账。
     *
     * @param response HTTP 响应
     * @param agreement 查询条件
     */
    @Log(title = "监造协议台账", businessType = BusinessType.EXPORT)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:export')")
    @PostMapping("/export")
    public void export(HttpServletResponse response, SfSupervisionAgreement agreement)
    {
        List<SfSupervisionAgreement> list = agreementService.selectSupervisionAgreementList(agreement);
        ExcelUtil<SfSupervisionAgreement> util = new ExcelUtil<SfSupervisionAgreement>(SfSupervisionAgreement.class);
        util.exportExcel(response, list, "监造协议台账");
    }

    /**
     * 导入监造协议台账。
     *
     * @param file Excel 文件
     * @return 导入结果
     * @throws Exception Excel 解析异常
     */
    @Log(title = "监造协议台账", businessType = BusinessType.IMPORT)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:import')")
    @PostMapping("/importData")
    public AjaxResult importData(MultipartFile file) throws Exception
    {
        ExcelUtil<SfSupervisionAgreement> util = new ExcelUtil<SfSupervisionAgreement>(SfSupervisionAgreement.class);
        List<SfSupervisionAgreement> agreementList = util.importExcel(file.getInputStream());
        Map<String, Object> result = agreementService.importSupervisionAgreement(agreementList, getUsername());
        Object failed = result.get("failed");
        if (failed instanceof Number && ((Number) failed).intValue() > 0)
        {
            return AjaxResult.error("导入失败，请按错误明细修正后重新导入", result);
        }
        return AjaxResult.success("导入成功", result);
    }

    /**
     * 下载监造协议台账导入模板。
     *
     * @param response HTTP 响应
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:import')")
    @PostMapping("/importTemplate")
    public void importTemplate(HttpServletResponse response)
    {
        ExcelUtil<SfSupervisionAgreement> util = new ExcelUtil<SfSupervisionAgreement>(SfSupervisionAgreement.class);
        util.importTemplateExcel(response, "监造协议台账");
    }

    /**
     * 根据 ID 查询监造协议台账。
     *
     * @param agreementId 台账 ID
     * @return 监造协议台账详情
     */
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:query')")
    @GetMapping("/{agreementId}")
    public AjaxResult getInfo(@PathVariable Long agreementId)
    {
        return success(agreementService.selectSupervisionAgreementById(agreementId));
    }

    /**
     * 新增监造协议台账。
     *
     * @param agreement 表单数据
     * @return 操作结果
     */
    @Log(title = "监造协议台账", businessType = BusinessType.INSERT)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:add')")
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SfSupervisionAgreement agreement)
    {
        agreement.setCreateBy(getUsername());
        return toAjax(agreementService.insertSupervisionAgreement(agreement));
    }

    /**
     * 修改监造协议台账。
     *
     * @param agreement 表单数据
     * @return 操作结果
     */
    @Log(title = "监造协议台账", businessType = BusinessType.UPDATE)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:edit')")
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SfSupervisionAgreement agreement)
    {
        agreement.setUpdateBy(getUsername());
        return toAjax(agreementService.updateSupervisionAgreement(agreement));
    }

    /**
     * 删除监造协议台账。
     *
     * @param agreementIds 台账 ID 数组
     * @return 操作结果
     */
    @Log(title = "监造协议台账", businessType = BusinessType.DELETE)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:remove')")
    @DeleteMapping("/{agreementIds}")
    public AjaxResult remove(@PathVariable Long[] agreementIds)
    {
        return toAjax(agreementService.deleteSupervisionAgreementByIds(agreementIds));
    }

    /**
     * 批量查询协议风险。
     *
     * @param payload 厂内工号及容量列表
     * @return 每个工号的协议风险识别结果
     */
    @Log(title = "监造协议台账", businessType = BusinessType.OTHER)
    @PreAuthorize("@ss.hasPermi('basicSettings:supervisionAgreement:query')")
    @PostMapping("/risks")
    public AjaxResult risks(@RequestBody Map<String, List<String>> payload)
    {
        List<String> factoryJobNoCapacityList = payload == null ? Collections.emptyList()
            : payload.getOrDefault("factoryJobNoCapacityList", Collections.emptyList());
        return success(agreementService.selectAgreementRisks(factoryJobNoCapacityList));
    }
}

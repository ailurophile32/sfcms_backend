package com.liangyu.web.controller.system;

import java.util.Map;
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
import com.liangyu.common.annotation.Log;
import com.liangyu.common.core.controller.BaseController;
import com.liangyu.common.core.domain.AjaxResult;
import com.liangyu.common.core.page.TableDataInfo;
import com.liangyu.common.enums.BusinessType;
import com.liangyu.common.exception.ServiceException;
import com.liangyu.system.domain.SysFormCode;
import com.liangyu.system.service.ISysFormCodeService;

@RestController
@RequestMapping("/system/form-code")
public class SysFormCodeController extends BaseController
{
    @Autowired
    private ISysFormCodeService formCodeService;

    @PreAuthorize("@ss.hasPermi('system:formCode:list')")
    @GetMapping("/list")
    public TableDataInfo list(SysFormCode formCode)
    {
        startPage();
        return getDataTable(formCodeService.selectFormCodeList(formCode));
    }

    @PreAuthorize("@ss.hasPermi('system:formCode:query')")
    @GetMapping("/{ruleId}")
    public AjaxResult getInfo(@PathVariable Long ruleId)
    {
        return success(formCodeService.selectFormCodeById(ruleId));
    }

    @GetMapping("/form-types")
    public AjaxResult formTypes()
    {
        return success(formCodeService.selectFormTypeOptions());
    }

    @PreAuthorize("@ss.hasPermi('system:formCode:add')")
    @Log(title = "表单编码", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysFormCode formCode)
    {
        checkFormCodeBody(formCode);
        formCode.setCreateBy(getUsername());
        return toAjax(formCodeService.insertFormCode(formCode));
    }

    @PreAuthorize("@ss.hasPermi('system:formCode:edit')")
    @Log(title = "表单编码", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysFormCode formCode)
    {
        checkFormCodeBody(formCode);
        formCode.setUpdateBy(getUsername());
        return toAjax(formCodeService.updateFormCode(formCode));
    }

    @PreAuthorize("@ss.hasPermi('system:formCode:edit')")
    @Log(title = "表单编码", businessType = BusinessType.UPDATE)
    @PutMapping("/batchChangeStatus")
    public AjaxResult batchChangeStatus(@RequestBody FormCodeStatusBatchRequest request)
    {
        if (request == null)
        {
            throw new ServiceException("请求参数不能为空");
        }
        return toAjax(formCodeService.updateFormCodeStatus(request.getRuleIds(), request.getStatus(), getUsername()));
    }

    @PreAuthorize("@ss.hasPermi('system:formCode:remove')")
    @Log(title = "表单编码", businessType = BusinessType.DELETE)
    @DeleteMapping("/{ruleIds}")
    public AjaxResult remove(@PathVariable Long[] ruleIds)
    {
        return toAjax(formCodeService.deleteFormCodeByIds(ruleIds));
    }

    @PostMapping("/preview")
    public AjaxResult preview(@RequestBody SysFormCode formCode)
    {
        checkFormCodeBody(formCode);
        return success(formCodeService.preview(formCode));
    }

    @PostMapping("/next")
    public AjaxResult next(@RequestBody Map<String, Integer> body)
    {
        if (body == null)
        {
            throw new ServiceException("表单类型不能为空");
        }
        return success(formCodeService.nextCode(body.get("formType"), getUsername()));
    }

    private void checkFormCodeBody(SysFormCode formCode)
    {
        if (formCode == null)
        {
            throw new ServiceException("请求参数不能为空");
        }
    }

    public static class FormCodeStatusBatchRequest
    {
        private Long[] ruleIds;

        private String status;

        public Long[] getRuleIds()
        {
            return ruleIds;
        }

        public void setRuleIds(Long[] ruleIds)
        {
            this.ruleIds = ruleIds;
        }

        public String getStatus()
        {
            return status;
        }

        public void setStatus(String status)
        {
            this.status = status;
        }
    }
}

package com.liangyu.system.domain.vo;

import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工作联系单涉及事业部负责人（本部门部长岗位人员）预览结果。
 *
 * 功能职责：向信息录入页提供当前所选事业部下已激活和未激活的部长人员，仅作页面小字提示与发起通知依据。
 */
@Data
public class WorkContactDeptHeadPreview
{
    /** 所选涉及事业部ID。 */
    private Long deptId;

    /** 所选涉及事业部名称。 */
    private String deptName;

    private String source = "post";

    /** 已激活且正常在职的部长人员，第1节点成功提交时将发送邮件通知。 */
    private List<UserSummary> activeUsers = new ArrayList<>();

    /** 正常但未激活的部长人员，仅用于在页面小字提示联系管理员激活，不发送通知。 */
    private List<UserSummary> inactiveUsers = new ArrayList<>();

    /** 精简用户展示项：保留稳定用户ID、账号和昵称。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserSummary
    {
        private Long userId;

        private String userName;

        private String nickName;
        private String activeFlag;

        public UserSummary(Long userId, String userName, String nickName)
        {
            this(userId, userName, nickName, null);
        }
    }
}

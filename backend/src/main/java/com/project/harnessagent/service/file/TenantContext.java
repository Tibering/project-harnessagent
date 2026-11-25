package com.project.harnessagent.service.file;

import com.project.harnessagent.common.CurrentUser;
import com.project.harnessagent.common.CurrentUserHolder;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * 体验期租户与操作人解析：有身份用身份的租户，匿名落到 default（与用户模块一致）。
 * 正式认证落地后只改这里。
 */
@Component
public class TenantContext {

    public static final String DEFAULT_TENANT = "default";
    private static final String ANONYMOUS = "匿名";

    public String tenantId() {
        CurrentUser user = CurrentUserHolder.get();
        return user == null || user.tenantId() == null ? DEFAULT_TENANT : user.tenantId();
    }

    public String operatorName() {
        CurrentUser user = CurrentUserHolder.get();
        if (user == null) {
            return ANONYMOUS;
        }
        if (user.nickname() != null && !user.nickname().isBlank()) {
            return user.nickname();
        }
        return user.username() == null || user.username().isBlank() ? ANONYMOUS : user.username();
    }

    public UUID operatorId() {
        CurrentUser user = CurrentUserHolder.get();
        if (user == null || user.userId() == null) {
            return null;
        }
        try {
            return UUID.fromString(user.userId());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}

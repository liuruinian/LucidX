package com.lucidx.system.adapter.web;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.service.InboxService;
import com.lucidx.system.app.vo.InboxVO;

@RestController
@RequestMapping("/system/notification")
@ConditionalOnProperty(name = "lucidx.notify.enabled", havingValue = "true", matchIfMissing = true)
public class InboxController {
    private final InboxService inbox;

    public InboxController(InboxService inbox) {
        this.inbox = inbox;
    }

    @GetMapping("/page")
    @PreAuthorize("hasAuthority('system:notification:list')")
    public R<PageResult<InboxVO>> page(PageQuery query) {
        return R.ok(inbox.page(query));
    }

    @PutMapping("/{id}/read")
    @PreAuthorize("hasAuthority('system:notification:read')")
    public R<Void> markRead(@PathVariable("id") long id) {
        inbox.markRead(id);
        return R.ok();
    }
}

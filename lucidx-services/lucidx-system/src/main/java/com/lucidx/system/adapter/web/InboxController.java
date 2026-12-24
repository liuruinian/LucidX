package com.lucidx.system.adapter.web;

import java.util.List;

import jakarta.validation.Valid;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.InboxPageQuery;
import com.lucidx.system.app.dto.NotificationPreferenceCmd;
import com.lucidx.system.app.service.InboxService;
import com.lucidx.system.app.vo.InboxSummaryVO;
import com.lucidx.system.app.vo.InboxVO;
import com.lucidx.system.app.vo.NotificationPreferenceVO;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/notification")
@ConditionalOnProperty(name = "lucidx.notify.enabled", havingValue = "true", matchIfMissing = true)
@Validated
public class InboxController {
	private final InboxService inbox;

	public InboxController(InboxService inbox) {
		this.inbox = inbox;
	}

	@GetMapping("/page")
	@PreAuthorize("hasAuthority('system:notification:list')")
	public R<PageResult<InboxVO>> page(@Valid InboxPageQuery query) {
		return R.ok(this.inbox.page(query));
	}

	@GetMapping("/summary")
	@PreAuthorize("hasAuthority('system:notification:list')")
	public R<InboxSummaryVO> summary() {
		return R.ok(this.inbox.summary());
	}

	@PutMapping("/{id}/read")
	@PreAuthorize("hasAuthority('system:notification:read')")
	public R<Void> markRead(@PathVariable("id") long id) {
		this.inbox.markRead(id);
		return R.ok();
	}

	@PutMapping("/read-all")
	@PreAuthorize("hasAuthority('system:notification:read')")
	public R<Integer> markReadAll() {
		return R.ok(this.inbox.markReadAll());
	}

	@GetMapping("/preferences")
	@PreAuthorize("hasAuthority('system:notification:read')")
	public R<List<NotificationPreferenceVO>> preferences() {
		return R.ok(this.inbox.preferences());
	}

	@PutMapping("/preferences")
	@PreAuthorize("hasAuthority('system:notification:read')")
	public R<Void> savePreferences(@Valid @RequestBody List<NotificationPreferenceCmd> commands) {
		this.inbox.savePreferences(commands);
		return R.ok();
	}
}

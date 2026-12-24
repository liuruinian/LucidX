package com.lucidx.system.adapter.web;

import java.util.List;

import com.lucidx.common.core.R;
import com.lucidx.system.app.dto.DeveloperPortalVerifyCmd;
import com.lucidx.system.app.service.DeveloperPortalService;
import com.lucidx.system.app.vo.DeveloperPortalProfileVO;
import com.lucidx.system.app.vo.DeveloperPortalRouteVO;
import com.lucidx.system.app.vo.DeveloperPortalVerifyVO;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 外部开发者门户；所有端点由 API-Key HMAC 安全链保护。 */
@RestController
@RequestMapping("/openapi/developer")
@Validated
@ConditionalOnProperty(name = "lucidx.developer-portal.enabled", havingValue = "true")
public class DeveloperPortalController {

	private final DeveloperPortalService portal;

	public DeveloperPortalController(DeveloperPortalService portal) {
		this.portal = portal;
	}

	@GetMapping("/profile")
	public R<DeveloperPortalProfileVO> profile() {
		return R.ok(this.portal.profile());
	}

	@GetMapping("/routes")
	public R<List<DeveloperPortalRouteVO>> routes() {
		return R.ok(this.portal.routes());
	}

	@PostMapping("/verify")
	public R<DeveloperPortalVerifyVO> verify(@Validated @RequestBody DeveloperPortalVerifyCmd command) {
		return R.ok(this.portal.verify(command));
	}
}

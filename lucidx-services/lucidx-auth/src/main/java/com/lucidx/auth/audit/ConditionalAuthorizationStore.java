package com.lucidx.auth.audit;

import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;

/** 保存后返回一项仅在当前写入仍是最新版本时才生效的审计失败补偿。 */
public interface ConditionalAuthorizationStore extends OAuth2AuthorizationService {
	Runnable saveWithCompensation(OAuth2Authorization next, OAuth2Authorization previous);
}

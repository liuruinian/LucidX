<script lang="ts" setup>
import { computed, nextTick, ref } from 'vue';
import { useDeveloperPortal } from './useDeveloperPortal';
import { toast } from '@/composables/useToast';
import LxButton from '@/components/ui/LxButton.vue';
import LxInput from '@/components/ui/LxInput.vue';
import LxPageHeader from '@/components/patterns/LxPageHeader.vue';
import LxStatusTag from '@/components/ui/LxStatusTag.vue';

const portal = useDeveloperPortal();
const profileHeading = ref<HTMLElement>();
const routeCount = computed(() => portal.routes.value.length);

async function connect() {
  await portal.connect();
  if (portal.connected.value) {
    await nextTick();
    profileHeading.value?.focus();
  }
}

async function copyCurl() {
  if (!portal.verification.value) return;
  try {
    await navigator.clipboard.writeText(portal.verification.value.curl);
    toast('curl 命令已复制', { type: 'success' });
  } catch {
    toast('复制失败，请手动选择文本复制', { type: 'error' });
  }
}

defineOptions({ name: 'DeveloperPortalView' });
</script>

<template>
  <main class="developer-portal">
    <header class="developer-portal__masthead">
      <div class="developer-portal__brand" aria-label="LucidX OpenAPI">
        <span class="developer-portal__mark" aria-hidden="true">L</span>
        <div>
          <strong>LucidX OpenAPI</strong>
          <p>开发者门户</p>
        </div>
      </div>
      <p class="developer-portal__security">API Key 身份 · HMAC-SHA256 · 不使用浏览器会话</p>
    </header>

    <div class="developer-portal__content">
      <LxPageHeader
        subtitle="连接 API Key，查看当前租户可调用能力，验证签名与网关链路。"
        title="OpenAPI 开发者门户"
      />

      <section v-if="!portal.connected.value" class="onboarding" aria-labelledby="connect-title">
        <div class="onboarding__intro">
          <p class="eyebrow">开始接入</p>
          <h2 id="connect-title">使用管理员创建的 API Key 连接</h2>
          <p>
            AppKey 标识调用方，Secret 用于生成 HMAC 签名。Secret 只在创建或轮换时展示一次；
            本页面仅将其保存在当前浏览器内存中，不写入 localStorage、Cookie 或日志。
          </p>
          <ol class="steps">
            <li>在管理后台创建 API Key，并立即保存一次性 Secret。</li>
            <li>将 API Key 绑定到启用用户，并为目标 OpenAPI 路由授权。</li>
            <li>在本页输入 AppKey 与 Secret，连接后查看可调用路由。</li>
          </ol>
        </div>

        <form class="connect-form" @submit.prevent="connect">
          <label class="field">
            <span>AppKey</span>
            <LxInput
              v-model="portal.appKey.value"
              aria-label="AppKey"
              autocomplete="username"
              placeholder="ak_..."
              :disabled="portal.loading.value"
            />
          </label>
          <label class="field">
            <span>Secret</span>
            <LxInput
              v-model="portal.secret.value"
              aria-label="Secret"
              autocomplete="current-password"
              placeholder="sk_..."
              show-password
              type="password"
              :disabled="portal.loading.value"
            />
          </label>
          <p v-if="portal.error.value" class="form-error" role="alert">{{ portal.error.value }}</p>
          <LxButton :loading="portal.loading.value" type="submit" variant="primary"
            >连接 API Key</LxButton
          >
          <p class="form-hint">连接失败会清空 Secret；请重新输入后再试。</p>
        </form>
      </section>

      <section v-else class="portal-workspace" aria-label="已连接的门户工作区">
        <div class="portal-workspace__heading">
          <div>
            <p class="eyebrow">当前身份</p>
            <h2 ref="profileHeading" tabindex="-1">{{ portal.profile.value?.customerName }}</h2>
            <p class="identity-line">
              <code>{{ portal.profile.value?.appKey }}</code>
              <span aria-hidden="true">·</span>
              <span>{{ portal.profile.value?.tenantCode }}</span>
              <span aria-hidden="true">·</span>
              <span>{{ portal.profile.value?.nickname || portal.profile.value?.username }}</span>
            </p>
          </div>
          <div class="portal-workspace__actions">
            <LxButton variant="ghost" @click="portal.disconnect()">断开连接</LxButton>
          </div>
        </div>

        <p v-if="portal.error.value" class="workspace-error" role="alert">
          {{ portal.error.value }}
        </p>

        <div class="portal-grid">
          <section class="panel routes-panel" aria-labelledby="routes-title">
            <div class="panel__heading">
              <div>
                <h3 id="routes-title">可调用路由</h3>
                <p>仅显示当前 API Key 已授权、启用且不暴露内部管理端口的路由。</p>
              </div>
              <span class="count-badge">{{ routeCount }}</span>
            </div>
            <p v-if="routeCount === 0" class="empty-state">
              当前 API Key 尚无可用路由，请联系租户管理员授权。
            </p>
            <ul v-else class="route-list">
              <li v-for="route in portal.routes.value" :key="route.routeKey" class="route-card">
                <div class="route-card__main">
                  <div class="route-card__title">
                    <span class="method">{{ route.httpMethod }}</span>
                    <code>{{ route.uri }}</code>
                  </div>
                  <strong>{{ route.routeName }}</strong>
                  <p>{{ route.module || 'OpenAPI' }} · {{ route.routeKey }}</p>
                </div>
                <div class="route-card__side">
                  <LxStatusTag :status="route.syncStatus" />
                  <LxButton
                    :disabled="portal.verifying.value"
                    :loading="portal.verifying.value"
                    size="sm"
                    variant="secondary"
                    @click="portal.verify(route)"
                    >验证调用</LxButton
                  >
                </div>
              </li>
            </ul>
          </section>

          <aside class="panel guidance-panel" aria-labelledby="guidance-title">
            <h3 id="guidance-title">接入说明</h3>
            <div class="guidance">
              <h4>签名格式</h4>
              <p>
                每个请求携带 Date 与 Authorization 头；签名串为 AppKey、METHOD + 路径和 Date
                的三行组合。
              </p>
              <pre><code>curl -i -X GET "https://api.example.com/demo/items" \
  -H "Date: &lt;RFC 1123 GMT&gt;" \
  -H 'Authorization: Signature keyId="ak_...",algorithm="hmac-sha256",headers="@request-target date",signature="..."'</code></pre>
            </div>
            <div class="guidance">
              <h4>常见错误</h4>
              <dl class="error-codes">
                <div>
                  <dt>401</dt>
                  <dd>签名、AppKey 或 Secret 无效，或请求已过期/重放。</dd>
                </div>
                <div>
                  <dt>403</dt>
                  <dd>API Key 未绑定、用户/租户停用，或路由未授权。</dd>
                </div>
                <div>
                  <dt>429</dt>
                  <dd>触发租户或 API Key 限流，请按 Retry-After 退避。</dd>
                </div>
                <div>
                  <dt>5xx</dt>
                  <dd>网关或上游异常；幂等请求可有限重试。</dd>
                </div>
              </dl>
            </div>
            <div class="guidance">
              <h4>限流与重试</h4>
              <p>
                遵守响应中的限流头与
                Retry-After；使用指数退避和抖动，仅重试幂等请求，并设置连接/读取/总超时。
              </p>
            </div>
          </aside>
        </div>

        <section
          v-if="portal.verification.value"
          class="panel verification"
          aria-labelledby="verification-title"
        >
          <div class="panel__heading">
            <div>
              <h3 id="verification-title">调用验证结果</h3>
              <p>
                {{ portal.verification.value.routeKey }} · 耗时
                {{ portal.verification.value.elapsedMs }} ms
              </p>
            </div>
            <LxButton size="sm" variant="ghost" @click="copyCurl">复制 curl</LxButton>
          </div>
          <p class="verification__status" role="status">
            HTTP {{ portal.verification.value.status }}
          </p>
          <pre class="verification__curl"><code>{{ portal.verification.value.curl }}</code></pre>
          <details>
            <summary>查看响应</summary>
            <pre><code>{{ portal.verification.value.body }}</code></pre>
          </details>
        </section>
      </section>
    </div>
  </main>
</template>

<style lang="scss" scoped>
.developer-portal {
  min-height: 100dvh;
  background: var(--c-sunken);
  color: var(--c-ink-900);

  &__masthead {
    display: flex;
    min-height: 72px;
    padding: var(--c-s3) var(--c-s6);
    align-items: center;
    justify-content: space-between;
    gap: var(--c-s4);
    border-bottom: 1px solid var(--c-line);
    background: var(--c-paper);
  }

  &__brand {
    display: flex;
    align-items: center;
    gap: var(--c-s3);

    strong {
      display: block;
      font-size: var(--c-text-lg);
    }

    p {
      margin: 2px 0 0;
      color: var(--c-ink-500);
      font-size: var(--c-text-sm);
    }
  }

  &__mark {
    display: grid;
    width: 36px;
    height: 36px;
    place-items: center;
    border-radius: var(--c-r-md);
    background: var(--c-brand-500);
    color: var(--c-on-brand);
    font-weight: 700;
  }

  &__security {
    margin: 0;
    color: var(--c-ink-600);
    font-size: var(--c-text-sm);
  }

  &__content {
    width: min(1180px, calc(100% - var(--c-s8)));
    margin: 0 auto;
    padding: var(--c-s8) 0 var(--c-s12);
  }
}

.onboarding {
  display: grid;
  grid-template-columns: minmax(0, 1.15fr) minmax(320px, 0.85fr);
  gap: var(--c-s8);
  margin-top: var(--c-s6);

  &__intro {
    padding: var(--c-s8);
    border: 1px solid var(--c-line);
    border-radius: var(--c-r-lg);
    background: var(--c-paper);

    h2 {
      margin: var(--c-s2) 0 var(--c-s3);
      font-size: clamp(24px, 4vw, 36px);
      line-height: 1.15;
      letter-spacing: -0.03em;
    }

    > p:not(.eyebrow) {
      max-width: 68ch;
      margin: 0;
      color: var(--c-ink-600);
      line-height: 1.7;
    }
  }
}

.eyebrow {
  margin: 0;
  color: var(--c-brand-700);
  font-size: var(--c-text-sm);
  font-weight: 600;
  letter-spacing: 0.08em;
  text-transform: uppercase;
}

.steps {
  display: grid;
  margin: var(--c-s6) 0 0;
  padding-left: 1.4em;
  gap: var(--c-s3);
  color: var(--c-ink-700);
  line-height: 1.6;
}

.connect-form {
  display: flex;
  padding: var(--c-s7);
  flex-direction: column;
  gap: var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-lg);
  background: var(--c-paper);
}

.field {
  display: grid;
  gap: var(--c-s2);
  color: var(--c-ink-700);
  font-size: var(--c-text-md);
  font-weight: 500;
}

.form-error,
.workspace-error {
  margin: 0;
  color: var(--c-danger-fg);
}

.form-hint {
  margin: 0;
  color: var(--c-ink-500);
  font-size: var(--c-text-sm);
}

.portal-workspace {
  display: grid;
  margin-top: var(--c-s6);
  gap: var(--c-s5);

  &__heading {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--c-s4);

    h2 {
      margin: var(--c-s1) 0;
      font-size: clamp(22px, 3vw, 30px);
      letter-spacing: -0.02em;
    }
  }

  &__actions {
    display: flex;
    gap: var(--c-s2);
  }
}

.identity-line {
  display: flex;
  margin: 0;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--c-s2);
  color: var(--c-ink-600);
}

.portal-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.6fr) minmax(280px, 0.8fr);
  align-items: start;
  gap: var(--c-s5);
}

.panel {
  padding: var(--c-s6);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-lg);
  background: var(--c-paper);

  h3 {
    margin: 0;
    font-size: var(--c-text-xl);
  }

  &__heading {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--c-s4);

    p {
      margin: var(--c-s1) 0 0;
      color: var(--c-ink-500);
      font-size: var(--c-text-sm);
    }
  }
}

.count-badge {
  display: grid;
  min-width: 32px;
  height: 32px;
  padding: 0 var(--c-s2);
  place-items: center;
  border-radius: var(--c-r-sm);
  background: var(--c-sunken);
  color: var(--c-ink-700);
  font-weight: 600;
}

.empty-state {
  margin: var(--c-s6) 0 0;
  padding: var(--c-s6);
  border: 1px dashed var(--c-line);
  border-radius: var(--c-r-md);
  color: var(--c-ink-500);
  text-align: center;
}

.route-list {
  display: grid;
  margin: var(--c-s5) 0 0;
  padding: 0;
  gap: var(--c-s3);
  list-style: none;
}

.route-card {
  display: flex;
  padding: var(--c-s4);
  align-items: center;
  justify-content: space-between;
  gap: var(--c-s4);
  border: 1px solid var(--c-line);
  border-radius: var(--c-r-md);

  &__main {
    min-width: 0;

    strong {
      display: block;
      margin-top: var(--c-s2);
    }

    p {
      margin: var(--c-s1) 0 0;
      color: var(--c-ink-500);
      font-size: var(--c-text-sm);
    }
  }

  &__title {
    display: flex;
    min-width: 0;
    align-items: center;
    gap: var(--c-s2);

    code {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  }

  &__side {
    display: flex;
    flex-shrink: 0;
    align-items: center;
    gap: var(--c-s3);
  }
}

.method {
  display: inline-flex;
  min-width: 54px;
  height: 24px;
  padding: 0 var(--c-s2);
  align-items: center;
  justify-content: center;
  border-radius: var(--c-r-xs);
  background: var(--c-brand-50);
  color: var(--c-brand-700);
  font-size: var(--c-text-sm);
  font-weight: 700;
}

.guidance {
  margin-top: var(--c-s5);

  h4 {
    margin: 0 0 var(--c-s2);
    font-size: var(--c-text-md);
  }

  p {
    margin: 0;
    color: var(--c-ink-600);
    font-size: var(--c-text-sm);
    line-height: 1.65;
  }

  pre {
    margin: var(--c-s3) 0 0;
    padding: var(--c-s3);
    overflow-x: auto;
    border-radius: var(--c-r-sm);
    background: var(--c-sunken);
    color: var(--c-ink-700);
    font-size: 12px;
    line-height: 1.6;
  }
}

.error-codes {
  display: grid;
  margin: 0;
  gap: var(--c-s3);

  > div {
    display: grid;
    grid-template-columns: 44px minmax(0, 1fr);
    gap: var(--c-s3);
  }

  dt {
    font-weight: 700;
  }

  dd {
    margin: 0;
    color: var(--c-ink-600);
    font-size: var(--c-text-sm);
    line-height: 1.55;
  }
}

.verification {
  &__status {
    margin: var(--c-s4) 0;
    color: var(--c-success-fg);
    font-size: var(--c-text-2xl);
    font-weight: 700;
  }

  pre {
    padding: var(--c-s4);
    overflow-x: auto;
    border-radius: var(--c-r-md);
    background: var(--c-sunken);
  }

  details {
    margin-top: var(--c-s4);
  }

  summary {
    cursor: pointer;
    color: var(--c-ink-700);
  }
}

@media (max-width: 900px) {
  .onboarding,
  .portal-grid {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 600px) {
  .developer-portal {
    &__masthead {
      align-items: flex-start;
      flex-direction: column;
    }

    &__content {
      width: min(100% - var(--c-s4), 1180px);
      padding-top: var(--c-s5);
    }
  }

  .onboarding__intro,
  .connect-form,
  .panel {
    padding: var(--c-s5);
  }

  .portal-workspace__heading,
  .route-card,
  .panel__heading {
    align-items: stretch;
    flex-direction: column;
  }

  .route-card__side {
    justify-content: space-between;
  }
}

@media (prefers-reduced-motion: reduce) {
  .developer-portal *,
  .developer-portal *::before,
  .developer-portal *::after {
    scroll-behavior: auto !important;
    transition-duration: 0.01ms !important;
    animation-duration: 0.01ms !important;
    animation-iteration-count: 1 !important;
  }
}
</style>

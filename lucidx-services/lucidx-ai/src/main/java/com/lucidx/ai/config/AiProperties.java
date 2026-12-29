package com.lucidx.ai.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Runtime switches and limits for the optional AI service. */
@Validated
@ConfigurationProperties(prefix = "lucidx.ai")
public class AiProperties {
	private boolean enabled;
	private boolean publicChatEnabled;
	private boolean ragEnabled;
	private final Tools tools = new Tools();
	private final Stream stream = new Stream();
	private final Quota quota = new Quota();
	private final Worker worker = new Worker();
	private String secretsMasterKey = "";
	private String publicTokenSecret = "";

	public boolean isEnabled() { return this.enabled; }
	public void setEnabled(boolean enabled) { this.enabled = enabled; }
	public boolean isPublicChatEnabled() { return this.publicChatEnabled; }
	public void setPublicChatEnabled(boolean enabled) { this.publicChatEnabled = enabled; }
	public boolean isRagEnabled() { return this.ragEnabled; }
	public void setRagEnabled(boolean enabled) { this.ragEnabled = enabled; }
	public Tools getTools() { return this.tools; }
	public Stream getStream() { return this.stream; }
	public Quota getQuota() { return this.quota; }
	public Worker getWorker() { return this.worker; }
	public String getSecretsMasterKey() { return this.secretsMasterKey; }
	public void setSecretsMasterKey(String key) { this.secretsMasterKey = key; }
	public String getPublicTokenSecret() { return this.publicTokenSecret; }
	public void setPublicTokenSecret(String key) { this.publicTokenSecret = key; }

	public static class Tools {
		private boolean fileTerminalEnabled;
		private boolean stdioEnabled;
		public boolean isFileTerminalEnabled() { return this.fileTerminalEnabled; }
		public void setFileTerminalEnabled(boolean enabled) { this.fileTerminalEnabled = enabled; }
		public boolean isStdioEnabled() { return this.stdioEnabled; }
		public void setStdioEnabled(boolean enabled) { this.stdioEnabled = enabled; }
	}

	public static class Stream {
		@Min(1000)
		@Max(1_800_000)
		private long maxDurationMs = 300_000;
		@Min(1000)
		private long heartbeatMs = 15_000;
		public long getMaxDurationMs() { return this.maxDurationMs; }
		public void setMaxDurationMs(long value) { this.maxDurationMs = value; }
		public long getHeartbeatMs() { return this.heartbeatMs; }
		public void setHeartbeatMs(long value) { this.heartbeatMs = value; }
	}

	public static class Quota {
		@Min(1)
		private long maxRunsPerMinute = 60;
		@Min(1)
		private long maxTokensPerRun = 16_000;
		public long getMaxRunsPerMinute() { return this.maxRunsPerMinute; }
		public void setMaxRunsPerMinute(long value) { this.maxRunsPerMinute = value; }
		public long getMaxTokensPerRun() { return this.maxTokensPerRun; }
		public void setMaxTokensPerRun(long value) { this.maxTokensPerRun = value; }
	}

	public static class Worker {
		private boolean enabled;
		private String group = "ai-workers";
		private String consumer = "${HOSTNAME:ai-worker}";
		@Min(100)
		private long pollMs = 500;
		@Min(1_000)
		private long staleAfterMs = 60_000;
		@Min(1)
		private int batchSize = 10;

		public boolean isEnabled() { return this.enabled; }
		public void setEnabled(boolean enabled) { this.enabled = enabled; }
		public String getGroup() { return this.group; }
		public void setGroup(String group) { this.group = group; }
		public String getConsumer() { return this.consumer; }
		public void setConsumer(String consumer) { this.consumer = consumer; }
		public long getPollMs() { return this.pollMs; }
		public void setPollMs(long pollMs) { this.pollMs = pollMs; }
		public long getStaleAfterMs() { return this.staleAfterMs; }
		public void setStaleAfterMs(long staleAfterMs) { this.staleAfterMs = staleAfterMs; }
		public int getBatchSize() { return this.batchSize; }
		public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
	}
}

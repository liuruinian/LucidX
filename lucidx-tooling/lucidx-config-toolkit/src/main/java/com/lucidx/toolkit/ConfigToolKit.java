package com.lucidx.toolkit;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import com.lucidx.toolkit.ConfigCatalog.EnvironmentVariable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * 离线配置工具：生成密钥、输出环境变量模板、校验环境文件并解释配置项。
 */
@Command(name = "lucidx-config-toolkit", mixinStandardHelpOptions = true, version = "LucidX config toolkit v1")
public final class ConfigToolKit {

	private ConfigToolKit() {
	}

	public static void main(String[] args) {
		CommandLine cli = new CommandLine(new ConfigToolKit());
		System.exit(run(cli, cli.getOut(), args));
	}

	static int run(PrintWriter output, String... args) {
		return run(new CommandLine(new ConfigToolKit()), output, args);
	}

	private static int run(CommandLine cli, PrintWriter output, String... args) {
		cli.addSubcommand("secrets", new SecretsCommand());
		cli.addSubcommand("env", new EnvironmentTemplateCommand());
		cli.addSubcommand("check", new CheckCommand());
		cli.addSubcommand("explain", new ExplainCommand());
		cli.setOut(output);
		cli.setErr(output);
		cli.setExecutionExceptionHandler((failure, command, parsed) -> {
			if (failure instanceof IOException) {
				output.println("环境文件读取失败 · 请检查路径、编码和文件权限");
			}
			else if (failure instanceof IllegalArgumentException) {
				output.println("环境文件格式错误 · 请检查变量名、重复项和赋值格式");
			}
			else {
				output.println("配置工具执行失败 · 未输出任何环境变量值");
			}
			return 1;
		});
		return cli.execute(args);
	}

	@Command(name = "secrets", description = "生成高熵部署密钥；输出只能写入受控环境。")
	static final class SecretsCommand implements Callable<Integer> {

		@Spec
		private CommandSpec command;

		@Override
		public Integer call() {
			PrintWriter output = this.command.commandLine().getOut();
			for (Map.Entry<String, String> entry : SecretGenerator.generate().entrySet()) {
				output.println(entry.getKey() + "=" + entry.getValue());
			}
			return 0;
		}
	}

	@Command(name = "env", description = "输出环境变量模板；敏感项只保留空占位符。")
	static final class EnvironmentTemplateCommand implements Callable<Integer> {

		@Spec
		private CommandSpec command;

		@Override
		public Integer call() {
			PrintWriter output = this.command.commandLine().getOut();
			output.println("# LucidX 环境变量模板 · 由 ConfigToolKit 生成");
			output.println("# 敏感项必须由密钥管理系统注入，不要提交到仓库。");
			for (EnvironmentVariable variable : ConfigCatalog.variables()) {
				String sensitivity = variable.sensitive() ? "敏感" : "普通";
				String defaultValue = variable.defaultValue().isEmpty() ? "" : "；默认值 " + variable.defaultValue();
				output.println("# [" + sensitivity + "] " + variable.name() + "："
					+ variable.description() + defaultValue);
				output.println(variable.name() + "=" + (variable.sensitive() ? "" : variable.defaultValue()));
			}
			return 0;
		}
	}

	@Command(name = "check", description = "校验环境变量完整性与密钥格式，不输出变量值。")
	static final class CheckCommand implements Callable<Integer> {

		@Spec
		private CommandSpec command;

		@Option(names = "--env-file", required = true)
		private Path envFile;

		@Option(names = "--production", description = "按生产 HTTPS、Cookie 和审计持久化要求校验。")
		private boolean production;

		@Override
		public Integer call() throws IOException {
			PrintWriter output = this.command.commandLine().getOut();
			Map<String, String> values = EnvironmentFile.read(this.envFile);
			List<String> problems = EnvironmentFile.validate(values, this.production);
			if (problems.isEmpty()) {
				output.println("校验通过 · 环境变量结构与密钥格式符合要求");
				return 0;
			}

			output.println("校验失败 · 以下问题不包含任何环境变量值");
			for (String problem : problems) {
				output.println(" - " + problem);
			}
			return 1;
		}
	}

	@Command(name = "explain", description = "输出环境变量说明、默认值、必填范围和敏感级别。")
	static final class ExplainCommand implements Callable<Integer> {

		@Spec
		private CommandSpec command;

		@Override
		public Integer call() {
			PrintWriter output = this.command.commandLine().getOut();
			output.println("变量\t默认值\t必填\t敏感\t说明");
			for (EnvironmentVariable variable : ConfigCatalog.variables()) {
				String required = variable.required() ? "是" : variable.productionRequired() ? "生产" : "否";
				String sensitive = variable.sensitive() ? "是" : "否";
				output.println(variable.name() + "\t" + variable.defaultValue() + "\t" + required + "\t"
					+ sensitive + "\t" + variable.description());
			}
			return 0;
		}
	}
}

package com.lucidx.codegen;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * CLI reports validation or drift as a nonzero exit status, without printing user-provided document contents.
 */
@Command(name = "lucidx-codegen", mixinStandardHelpOptions = true, version = "LucidX codegen v1")
public final class CodegenCli {
	private CodegenCli() {
	}

	public static void main(String[] args) {
		CommandLine cli = new CommandLine(new CodegenCli());
		System.exit(run(cli, cli.getOut(), args));
	}

	static int run(PrintWriter output, String... args) {
		return run(new CommandLine(new CodegenCli()), output, args);
	}

	private static int run(CommandLine cli, PrintWriter output, String... args) {
		for (String action : new String[]{"validate", "plan", "generate", "check"}) {
			cli.addSubcommand(action, new Operation(action));
		}
		cli.setOut(output);
		cli.setErr(output);
		cli.setExecutionExceptionHandler((failure, command, parsed) -> {
			if (failure instanceof IOException) {
				output.println("生成失败 · 请核对清单、输出目录和文件读写权限");
			}
			else if (failure instanceof IllegalArgumentException) {
				output.println("生成失败 · 请核对清单格式、资源预留与文件归属");
			}
			else {
				output.println("生成失败 · 生成器内部处理失败");
			}
			return 1;
		});
		return cli.execute(args);
	}

	@Command(mixinStandardHelpOptions = true)
	static final class Operation implements Callable<Integer> {
		private final String action;

		@Option(names = "--spec", required = true)
		private Path manifest;

		@Option(names = "--root", defaultValue = ".")
		private Path root;

		@Option(names = "--write")
		private boolean write;

		@Option(names = "--update-generated")
		private boolean update;

		@Spec
		private CommandSpec command;

		Operation(String action) {
			this.action = action;
		}

		@Override
		public Integer call() throws IOException {
			if (this.write && !"generate".equals(this.action) || this.update && !this.write) {
				throw new IllegalArgumentException("仅 generate --write 可写入或配合 --update-generated");
			}
			PrintWriter out = this.command.commandLine().getOut();
			Manifest spec = Manifest.read(this.manifest);
			Repository repository = new Repository(this.root);
			new SqlReservations(repository).validate(spec);
			if ("validate".equals(this.action)) {
				out.println("校验通过 · " + spec.entity());
				return 0;
			}

			List<Artifact> plan = new SliceTemplates().render(spec);
			repository.apply(plan, this.write, this.update, "check".equals(this.action), out);
			out.println("人工集成 · 审核根 POM、BOM、Nacos、Gateway、Compose、角色授权与服务开关");
			return 0;
		}
	}
}

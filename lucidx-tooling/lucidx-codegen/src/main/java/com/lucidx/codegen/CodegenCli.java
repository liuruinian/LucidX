package com.lucidx.codegen;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.Callable;

import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;
import picocli.CommandLine;

/**
 * CLI reports validation or drift as a nonzero exit status, without printing user-provided document contents.
 */
@Command(name = "lucidx-codegen", mixinStandardHelpOptions = true, version = "LucidX codegen v1")
public final class CodegenCli {
    private CodegenCli() {
    }

    public static void main(String[] args) {
        System.exit(run(new PrintWriter(System.out, true, StandardCharsets.UTF_8), args));
    }

    static int run(PrintWriter output, String... args) {
        CommandLine cli = new CommandLine(new CodegenCli());
        for (String action : new String[]{"validate", "plan", "generate", "check"}) {
            cli.addSubcommand(action, new Operation(action));
        }
        cli.setOut(output);
        cli.setErr(output);
        cli.setExecutionExceptionHandler((failure, command, parsed) -> {
            output.println("生成失败 · " + failure.getMessage());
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
            if (write && !"generate".equals(action) || update && !write) {
                throw new IllegalArgumentException("仅 generate --write 可写入或配合 --update-generated");
            }
            PrintWriter out = command.commandLine().getOut();
            Manifest spec = Manifest.read(manifest);
            Repository repository = new Repository(root);
            new SqlReservations(repository).validate(spec);
            if ("validate".equals(action)) {
                out.println("校验通过 · " + spec.entity());
                return 0;
            }

            var plan = new SliceTemplates().render(spec);
            repository.apply(plan, write, update, "check".equals(action), out);
            out.println("人工集成 · 审核根 POM、BOM、Nacos、Gateway、Compose、角色授权与服务开关");
            return 0;
        }
    }
}

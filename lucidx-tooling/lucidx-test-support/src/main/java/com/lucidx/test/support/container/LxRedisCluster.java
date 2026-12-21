package com.lucidx.test.support.container;
import java.net.InetAddress;
import java.time.Duration;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/** One real cluster master serving all slots, including Redis' CROSSSLOT checks. */
public final class LxRedisCluster {
    private static GenericContainer<?> master;

    private LxRedisCluster() {
    }

    public static synchronized String address() {
        if (master == null) {
            GenericContainer<?> container = new GenericContainer<>(DockerImageName.parse(LxRedisContainer.resolveImage()))
                .withCommand("redis-server", "--cluster-enabled", "yes", "--appendonly", "yes")
                .withExposedPorts(6379)
                .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*", 1));
            container.start();
            try {
                String host = InetAddress.getByName(container.getHost()).getHostAddress();
                cli(container, "config", "set", "cluster-announce-ip", host,
                    "cluster-announce-port", container.getMappedPort(6379).toString());
                cli(container, "cluster", "addslotsrange", "0", "16383");
                long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
                while (!cli(container, "cluster", "info").contains("cluster_state:ok")) {
                    if (System.nanoTime() > deadline) {
                        throw new IllegalStateException("Redis cluster is not ready");
                    }
                    Thread.sleep(100);
                }
                master = container;
                Runtime.getRuntime().addShutdownHook(new Thread(container::stop, "lx-redis-cluster-stop"));
            } catch (Exception ex) {
                container.stop();
                if (ex instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                throw new IllegalStateException("Cannot prepare Redis cluster", ex);
            }
        }
        return master.getHost() + ":" + master.getMappedPort(6379);
    }

    private static String cli(GenericContainer<?> container, String... args) throws Exception {
        String[] command = new String[args.length + 2];
        command[0] = "redis-cli";
        command[1] = "-e";
        System.arraycopy(args, 0, command, 2, args.length);
        var result = container.execInContainer(command);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException(result.getStderr());
        }
        return result.getStdout();
    }
}

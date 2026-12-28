"""Create, exercise and remove a private three-node kind cluster. Existing clusters are never selected."""

import argparse
import json
import os
import secrets
from contextlib import ExitStack
from pathlib import Path
from tempfile import TemporaryDirectory

import quickstart
from kind_support import HERE, METRICS, METRICS_DIGEST, NODE, Cluster, local_engine, owned, require, run
from verify_rollout import exercise


def remove_network(cluster, name):
    owned(cluster, name)
    run("docker", "network", "rm", name)


def remove_cluster(cluster, config):
    owned(cluster, cluster + "-nodes")
    run("kind", "delete", "cluster", "--name", cluster, "--kubeconfig", str(config), timeout=240)


def rehearse(tag, alternate, stock):
    local_engine.require()
    name = "lxk-" + secrets.token_hex(6)
    require(name not in run("kind", "get", "clusters").split(), "Refusing to reuse an existing cluster")
    refs = list(quickstart.images(tag).values()) + [quickstart.images(alternate)["LX_SYSTEM_IMAGE"]]
    if stock:
        refs.append("lucidx/lucidx-stock:" + tag)
    for image in refs:
        run("docker", "image", "inspect", image, "-f", "{{.Id}}")
    run("docker", "pull", METRICS, timeout=480)
    refs_found = json.loads(run("docker", "image", "inspect", METRICS, "-f", "{{json .RepoDigests}}"))
    require(METRICS.rsplit(":", 1)[0] + "@" + METRICS_DIGEST in refs_found, "Unapproved metrics manifest")
    with TemporaryDirectory(prefix="lucidx-kind-") as folder, ExitStack() as scope:
        config = Path(folder) / "private.config"
        os.environ["KUBECONFIG"] = str(config)
        os.environ["KIND_EXPERIMENTAL_DOCKER_NETWORK"] = name + "-nodes"
        for suffix, flags in [("-local", ["--internal"]), ("-nodes", [])]:
            network = name + suffix
            run(
                "docker",
                "network",
                "create",
                "--driver",
                "bridge",
                "--label",
                "com.lucidx.rehearsal=" + name,
                *flags,
                network,
            )
            scope.callback(remove_network, name, network)
        scope.callback(remove_cluster, name, config)
        print("Creating local cluster", name, flush=True)
        run(
            "kind",
            "create",
            "cluster",
            "--name",
            name,
            "--kubeconfig",
            str(config),
            "--image",
            NODE,
            "--config",
            str(HERE / "kind-cluster.yaml"),
            "--wait",
            "180s",
            timeout=900,
        )
        cluster = Cluster(name, config)
        # Only kind_stack.attach connects the private database network, after bootstrap.
        run(
            "kind",
            "load",
            "docker-image",
            "--name",
            name,
            "--nodes",
            name + "-worker," + name + "-worker2",
            METRICS,
            *refs,
            timeout=900,
        )
        cluster.metrics()
        return exercise(cluster, tag, alternate, stock)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--alternate-tag", required=True)
    parser.add_argument("--stock", action="store_true")
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    if args.report.exists():
        parser.error("Choose an unused report path")
    findings = rehearse(args.tag, args.alternate_tag, args.stock)
    with args.report.open("x", encoding="utf-8", newline="\n") as output:
        json.dump(findings, output, sort_keys=True, indent=2)
        output.write("\n")
    print("Local cluster removed and evidence saved", flush=True)


if __name__ == "__main__":
    main()

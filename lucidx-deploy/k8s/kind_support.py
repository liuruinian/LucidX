"""Helpers for disposable, label-checked local kind clusters. Never use the default kubectl context."""

import base64
import hashlib
import json
import re
import subprocess
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.request import urlopen

import yaml

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "scripts"))
import local_engine  # noqa: E402

NODE = "kindest/node:v1.35.8@sha256:07b2536e30b803ed61d1677a79df6115f798ce64c80f9e22f6ed45afd09323c0"
METRICS = "registry.k8s.io/metrics-server/metrics-server:v0.9.2"
METRICS_DIGEST = "sha256:4d9d1c00911c693b5c17f5306c76955822a9c4b822ae6e8d37ff6829b5eadbd1"
COMPONENTS = "https://github.com/kubernetes-sigs/metrics-server/releases/download/v0.9.2/components.yaml"
COMPONENTS_SHA256 = "2c8b89d78dadd8e0b73c8d00a684d5e5e067f622616ef0f6af9b0278638cf504"


def run(*cmd, data=None, timeout=90):
    return subprocess.run(cmd, input=data, capture_output=True, check=True, timeout=timeout).stdout.decode().strip()


def require(condition, detail):
    if not condition:
        raise RuntimeError(detail)


def owned(name, network):
    require(bool(re.fullmatch(r"lxk-[a-z0-9-]{6,24}", name)), "A dedicated LucidX kind name is required")
    require(network in (name + "-nodes", name + "-local"), "Use only the dedicated kind networks")
    label = run("docker", "network", "inspect", "-f", '{{index .Labels "com.lucidx.rehearsal"}}', network)
    require(label == name, "Network ownership mismatch")


class Cluster:
    def __init__(self, name, config):
        local_engine.require()
        owned(name, name + "-nodes")
        self.name, self.config = name, Path(config).resolve()
        self.nodes = {name + "-" + n for n in ("control-plane", "worker", "worker2")}
        require(set(run("kind", "get", "nodes", "--name", name).split()) == self.nodes, "Wrong kind nodes")
        cfg = yaml.safe_load(self.config.read_text(encoding="utf-8"))
        active = "kind-" + name
        require(
            cfg["current-context"] == active and len(cfg["contexts"]) == 1, "Only an isolated kubeconfig is allowed"
        )
        cluster = cfg["clusters"][0]["cluster"]
        reference = yaml.safe_load(run("kind", "get", "kubeconfig", "--name", name))["clusters"][0]["cluster"]
        require(
            cluster == reference and re.fullmatch(r"https://127\.0\.0\.1:\d+", cluster["server"]),
            "The selected kubeconfig does not match the local kind API",
        )
        self.cmd = ["kubectl", "--kubeconfig", str(self.config), "--context", active]

    def k(self, *args, **kwargs):
        return run(*self.cmd, *args, **kwargs)

    def objects(self, *args):
        return json.loads(self.k("get", *args, "-o", "json"))

    def apply(self, items, *, create=False, dry=False):
        data = json.dumps({"apiVersion": "v1", "kind": "List", "items": items}).encode()
        args = ["create"] if create else ["apply", "--server-side", "--field-manager=lucidx-kind"]
        if dry:
            args.append("--dry-run=server")
        return self.k(*args, "-f", "-", data=data)

    def approve_serving(self):
        from cryptography import x509
        from cryptography.x509.oid import NameOID

        addresses = {
            n["metadata"]["name"]: {a["address"] for a in n["status"]["addresses"]}
            for n in self.objects("nodes")["items"]
        }
        require(set(addresses) == self.nodes, "Unexpected cluster membership")
        for item in self.objects("csr")["items"]:
            spec = item["spec"]
            if spec["signerName"] != "kubernetes.io/kubelet-serving" or item.get("status", {}).get("conditions"):
                continue
            user = spec["username"]
            name = user.removeprefix("system:node:")
            require(
                name in self.nodes
                and user == "system:node:" + name
                and set(spec["usages"]) == {"digital signature", "server auth"},
                "Unexpected requester",
            )
            csr = x509.load_pem_x509_csr(base64.b64decode(spec["request"], validate=True))
            expected = x509.Name(
                [
                    x509.NameAttribute(NameOID.ORGANIZATION_NAME, "system:nodes"),
                    x509.NameAttribute(NameOID.COMMON_NAME, user),
                ]
            )
            require(csr.is_signature_valid and csr.subject == expected, "Unexpected CSR subject or signature")
            sans = csr.extensions.get_extension_for_class(x509.SubjectAlternativeName).value
            names = {str(v.value) for v in sans}
            require(
                names and names <= addresses[name] and all(isinstance(v, (x509.IPAddress, x509.DNSName)) for v in sans),
                "Unexpected kubelet SAN",
            )
            self.k("certificate", "approve", item["metadata"]["name"])
            print("Verified kubelet serving request for", name, flush=True)

    def metrics(self, file=None):
        """Pin the upstream manifest and use authenticated TLS on both hops."""
        self.approve_serving()
        if file:
            document = Path(file).read_bytes()
        else:
            with urlopen(COMPONENTS, timeout=60) as response:
                document = response.read(100000)
        require(hashlib.sha256(document).hexdigest() == COMPONENTS_SHA256, "Metrics manifest digest mismatch")
        items = [x for x in yaml.safe_load_all(document) if x]
        pem, key, ca = serving_certificate()
        self.apply(
            [
                {
                    "apiVersion": "v1",
                    "kind": "Secret",
                    "metadata": {"name": "lx-metrics-tls", "namespace": "kube-system"},
                    "type": "kubernetes.io/tls",
                    "data": {"tls.crt": pem, "tls.key": key},
                }
            ]
        )
        for item in items:
            if item["kind"] == "APIService":
                item["spec"].pop("insecureSkipTLSVerify", None)
                item["spec"]["caBundle"] = ca
            if item["kind"] == "Deployment":
                spec = item["spec"]["template"]["spec"]
                container = spec["containers"][0]
                require(container["image"] == METRICS, "Unexpected metrics image")
                container["imagePullPolicy"] = "Never"
                container["args"].extend(
                    [
                        "--kubelet-certificate-authority=/var/run/secrets/kubernetes.io/serviceaccount/ca.crt",
                        "--tls-cert-file=/tls/tls.crt",
                        "--tls-private-key-file=/tls/tls.key",
                    ]
                )
                container["volumeMounts"].append({"name": "tls", "mountPath": "/tls", "readOnly": True})
                spec["volumes"].append({"name": "tls", "secret": {"secretName": "lx-metrics-tls"}})
                spec["securityContext"] = {"fsGroup": 1000}
        self.apply(items)
        print(
            self.k("-n", "kube-system", "rollout", "status", "deployment/metrics-server", "--timeout=150s", timeout=165)
        )
        print(self.k("wait", "apiservice/v1beta1.metrics.k8s.io", "--for=condition=Available", "--timeout=80s"))


def serving_certificate():
    from cryptography import x509
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import ec
    from cryptography.x509.oid import ExtendedKeyUsageOID, NameOID

    def encoded(raw):
        return base64.b64encode(raw).decode("ascii")

    def identity(name):
        return x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, name)])

    now = datetime.now(timezone.utc)
    ca, leaf = [ec.generate_private_key(ec.SECP256R1()) for _ in range(2)]
    root = identity("LucidX disposable metrics CA")
    host = "metrics-server.kube-system.svc"

    def build(key, subject, is_ca):
        return (
            x509.CertificateBuilder()
            .serial_number(x509.random_serial_number())
            .subject_name(subject)
            .issuer_name(root)
            .not_valid_before(now - timedelta(minutes=5))
            .not_valid_after(now + timedelta(hours=24))
            .public_key(key.public_key())
            .add_extension(x509.BasicConstraints(ca=is_ca, path_length=None), True)
        )

    authority = build(ca, root, True).sign(ca, hashes.SHA256())
    cert = (
        build(leaf, identity(host), False)
        .add_extension(x509.SubjectAlternativeName([x509.DNSName(host)]), False)
        .add_extension(x509.ExtendedKeyUsage([ExtendedKeyUsageOID.SERVER_AUTH]), False)
        .sign(ca, hashes.SHA256())
    )
    pem = serialization.Encoding.PEM
    return (
        encoded(cert.public_bytes(pem)),
        encoded(leaf.private_bytes(pem, serialization.PrivateFormat.PKCS8, serialization.NoEncryption())),
        encoded(authority.public_bytes(pem)),
    )

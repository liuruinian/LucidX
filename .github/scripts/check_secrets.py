"""Offline secret and endpoint policy. Only the rule name, file and line are reported."""
import argparse
import ipaddress
from pathlib import Path
import re
import subprocess

ROOT = Path(__file__).resolve().parents[2]
FLOWABLE_DDL = Path("lucidx-deploy/sql/migration/workflow/V110000_1__flowable_8_postgresql.sql")
# The PostgreSQL schema stamp has four components, just like a dotted IPv4 literal.
FLOWABLE_STAMP = re.compile(
    r"values \('(?:(?:common\.)?schema\.version', '8\.0\.0\.0|schema\.history', 'create\(8\.0\.0\.0\))', 1\);"
)
CREDENTIAL = (r"(?:password|passwd|pwd|secret|(?:access|auth|refresh|admin|internal|api|bot)[_.-]?token|"
              r"token|(?:api|master|admin|access|secret|signing)[_.-]?key|smtp[_.-]?(?:username|user)|"
              r"nacos[_.-]?(?:auth[_.-]?)?identity[_.-]?(?:key|value))")
ASSIGN = re.compile(
    r'(?i)(?<![\w{.-])["\']?(?P<key>(?:[\w.-]*[_.-])?' + CREDENTIAL + r')["\']?\s*[:=]\s*'
    r'(?P<value>"[^"\n]*"|\'[^\'\n]*\'|\$\{[^}]*\}|[^\s,#;}\]]+)')
JWK = re.compile(r'(?i)"kty"\s*:\s*"(?:RSA|EC|OKP|oct)"')
JWK_PRIVATE = re.compile(r'"(?:d|p|q|dp|dq|qi|k)"\s*:\s*"[^"]+"')
WORKFLOW_REF = re.compile(
    r"\s*[A-Z_][A-Z0-9_]*:\s*\$\{\{\s*(?:secrets\.[A-Z_][A-Z0-9_]*|github\.token)\s*\}\}\s*"
)
RULES = {
    'private-key': re.compile(r'-----BEGIN (?:[A-Z0-9 ]+ )?PRIVATE KEY-----'),
    'access-token': re.compile(r'(?<![\w-])(?:gh[pousr]_[a-zA-Z0-9]{32,}|github_pat_[\w]{42,}|'
                               r'(?:AKIA|ASIA)[0-9A-Z]{16}|xox[baprs]-[a-zA-Z0-9-]{16,}|'
                               r'sk-(?:proj-)?[A-Za-z0-9_-]{32,}|eyJ[\w-]{8,}\.[\w-]{16,}\.[\w-]{16,})'),
    'basic-or-bearer': re.compile(r'(?i)Authorization["\']?\s*[:=]\s*["\']?(?:Basic|Bearer)\s+[A-Za-z0-9._~+/=-]{12,}'),
    'inline-dsn': re.compile(r'(?i)\w+://[^\s/:@"$]+:[^\s/@"$]+@'),
    'xml-password': re.compile(r'(?i)<(?:password|secret|token)>\s*[^<$\s]'),
    'command-line-secret': re.compile(r'(?i)--(?:requirepass|masterauth|password)\s+["\']?[a-zA-Z0-9+/_.-]{6,}'),
    'cloud-endpoint': re.compile(r'(?i)[\w-]+\.(?:[\w-]+\.)*(?:aliyuncs\.com|amazonaws\.com|'
                                r'myqcloud\.com|tencentcloud\.com|database\.azure\.com)(?:\b|$)'),
    'production-endpoint': re.compile(r'(?i)https?://(?:[\w-]+\.)*(?:prod|production|staging|internal)\.'
                                     r'(?!example\.(?:org|com|net))[\w-]+\.[a-z.-]+'),
}
IP = re.compile(r'(?<![\d.])(?:[0-9]{1,3}\.){3}\d{1,3}(?![\d.])|\[([0-9A-Fa-f:]{3,})\]')
ENDPOINT = re.compile(r'(?i)(?:^|\s)[\w.-]*(?:host|endpoint|server[_.-]?addr|base[_.-]?url|nodes|issuer|'
                      r'admin[_.-]?url|jwks[_.-]?uri|origins|smtp[_.-]?server|db[_.-]?url)\s*[:=]\s*["\']?'
                      r'(?:(?:jdbc:)?[\w+.-]+://)?([a-zA-Z0-9_-]+(?:\.[\w-]+)+)')
SAFE_HOST = re.compile(r'(?i)(?:^|\.)(?:test|example|invalid|localhost|demo\.local|example\.(?:com|net|org)|svc.cluster.local)$')
CONFIG = {".env", ".properties", ".yaml", ".yml", ".xml", ".toml", ".cfg", ".ini", ".conf", ".example", ".json"}
KEY_FILES = {".key", ".pem", ".p12", ".pfx", ".keystore", ".jks", ".jwk", ".jwks"}
TEST_NETS = [ipaddress.ip_network(s) for s in ('192.0.2.0/24', '198.51.100.0/24', '203.0.113.0/24', '2001:db8::/32')]


def safe_address(raw):
    try:
        addr = ipaddress.ip_address(raw)
    except ValueError:
        return None
    return addr.is_loopback or addr.is_unspecified or any(addr in net for net in TEST_NETS)


def literal(match, config):
    value = match["value"]
    key = match["key"]
    quoted = value[0] in "\"'"
    if quoted:
        if len(value) <= 2 or not value.endswith(value[0]):
            return False
        value = value[1:-1]
    if (key.startswith("HEADER_") and value.startswith("X-") or
            key.startswith("PARAM_") and value == key[6:].lower() or
            key == "--initial-cluster-token"):
        return False
    if value.startswith("$ENV:"):
        return not re.fullmatch(r"\$ENV://[A-Z_][A-Z0-9_]*", value)
    if value.startswith("${"):
        return not re.fullmatch(r"\$\{[\w.-]+(?::(?:\?[^}]*)?)?\}", value)
    if quoted:
        return True
    if not config:
        return False
    return value not in ("null", "~", "|", ">", "==") and bool(re.match(r"[\w/!@#%+.-]", value))


def findings(path, content):
    name = path.name.lower()
    if (path.suffix.lower() in KEY_FILES or name in (".env", "id_rsa", "id_ed25519")
            or name.startswith(".env.") and not name.endswith(".example")):
        return [(1, "credential-file")]
    violations = []
    config = path.suffix.lower() in CONFIG or name.endswith("env")
    is_jwk = JWK.search(content) is not None
    workflow = path.parent == Path(".github/workflows") and path.suffix in (".yml", ".yaml")
    for number, line in enumerate(content.splitlines(), 1):
        for label, pattern in RULES.items():
            if pattern.search(line):
                violations.append((number, label))
        if is_jwk and JWK_PRIVATE.search(line):
            violations.append((number, "private-jwk"))
        if (any(literal(match, config) for match in ASSIGN.finditer(line))
                and not (workflow and WORKFLOW_REF.fullmatch(line))):
            violations.append((number, "credential"))
        schema_stamp = path == FLOWABLE_DDL and FLOWABLE_STAMP.fullmatch(line)
        if not schema_stamp and any(safe_address(match[1] or match[0]) is False for match in IP.finditer(line)):
            violations.append((number, "network-address"))
        if config:
            for host in ENDPOINT.findall(line):
                if not SAFE_HOST.search(host) and safe_address(host) is None:
                    violations.append((number, "environment-endpoint"))
    return violations


def git(root, *args, data=None):
    return subprocess.run(["git", *args], cwd=root, input=data, stdout=subprocess.PIPE, check=True).stdout


def files(root, staged):
    if staged:
        entries = git(root, "ls-files", "--stage", "-z").split(b"\0")
        names = {}
        for line in entries:
            if not line:
                continue
            meta, name = line.split(b"\t", 1)
            mode, digest, stage = meta.split()
            if stage != b"0":
                raise ValueError("unmerged files")
            if mode != b"160000":
                names[Path(name.decode("utf-8"))] = digest
        data = git(root, "cat-file", "--batch", data=b"\n".join(names.values()) + b"\n")
        offset = 0
        for path in names:
            end = data.index(b"\n", offset)
            size = int(data[offset:end].rsplit(b" ", 1)[1])
            yield path, data[end+1:end+1+size]
            offset = end+2+size
    else:
        names = git(root, "ls-files", "--cached", "--others", "--exclude-standard", "-z")
        for name in names.split(b"\0"):
            if not name:
                continue
            path = Path(name.decode("utf-8"))
            source = root / path
            if not source.is_symlink() and source.is_file():
                yield path, source.read_bytes()


def check(root, staged):
    count = problems = 0
    for path, raw in files(root, staged):
        count += 1
        if raw.startswith((b"\xff\xfe", b"\xfe\xff")):
            content = raw.decode("utf-16", errors="replace")
        else:
            content = "" if b"\0" in raw else raw.decode("utf-8-sig", errors="replace")
        for line, rule in findings(path, content):
            print(f"{path.as_posix()}:{line} [{rule}]")
            problems += 1
    print(f"Scanned {count} files, {problems} violation(s). Values are never printed.")
    return int(bool(problems) or count == 0)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--staged", action="store_true", help="read Git index contents, independent of worktree")
    raise SystemExit(check(ROOT, parser.parse_args().staged))

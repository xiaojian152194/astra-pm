import re
import pathlib
import sys

root = pathlib.Path(r"D:\develop\PM")
ok = True

# 1. compose YAML 可解析
try:
    import yaml
except ImportError:
    yaml = None

for f in ["deploy/docker-compose.yml", "deploy/docker-compose.single.yml"]:
    p = root / f
    txt = p.read_text(encoding="utf-8")
    if yaml is None:
        print(f"{f}: (未安装 pyyaml，跳过解析)")
        continue
    try:
        data = yaml.safe_load(txt)
        services = list((data or {}).get("services", {}).keys())
        print(f"{f}: YAML OK, services={services}")
    except Exception as e:  # noqa: BLE001
        ok = False
        print(f"{f}: YAML ERROR -> {e}")

# 2. Dockerfile 多阶段引用是否闭合
for f in ["Dockerfile", "backend/Dockerfile", "frontend/Dockerfile"]:
    p = root / f
    txt = p.read_text(encoding="utf-8")
    stages = re.findall(r"^FROM\s+(\S+)(?:\s+AS\s+(\S+))?", txt, re.M | re.I)
    names = [s[1] for s in stages if s[1]]
    refs = re.findall(r"^COPY\s+--from=(\S+)", txt, re.M | re.I)
    missing = [r for r in refs if r not in names]
    if missing:
        ok = False
    print(f"{f}: stages={names} copy_from={refs} missing={missing}")

# 3. entrypoint 引用的配置文件是否都在
ep = (root / "deploy/entrypoint.sh").read_text(encoding="utf-8")
for need in ["/app/app.jar", "/api/actuator/health", "nginx -g"]:
    if need not in ep:
        ok = False
        print(f"entrypoint 缺少关键内容: {need}")

# 4. nginx 反代目标端口与 Dockerfile 的 SERVER_PORT 是否一致
df = (root / "Dockerfile").read_text(encoding="utf-8")
conf = (root / "deploy/nginx-allinone.conf").read_text(encoding="utf-8")
m = re.search(r"SERVER_PORT=(\d+)", df)
port = m.group(1) if m else "?"
if f"127.0.0.1:{port}" not in conf:
    ok = False
    print(f"端口不一致: SERVER_PORT={port}, nginx 未代理到该端口")
else:
    print(f"端口一致: 后端 {port}，nginx 反代 127.0.0.1:{port}")

print("RESULT:", "OK" if ok else "FAIL")
sys.exit(0 if ok else 1)

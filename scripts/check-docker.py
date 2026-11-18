"""在没装 Docker 的机器上做一轮静态校验：
1. compose YAML 能否解析、build.context 与 dockerfile 是否存在
2. 每个 Dockerfile 的 COPY 源文件是否真的存在（用各自的构建上下文）
3. 多阶段 COPY --from 是否指向已定义的 stage
4. 一体化镜像的 SERVER_PORT 与 nginx 反代端口是否一致
用法：python scripts/check-docker.py
"""

import glob
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
ok = True


def fail(msg):
    global ok
    ok = False
    print("  [FAIL] " + msg)


try:
    import yaml
except ImportError:
    yaml = None

print("== compose 文件 ==")
for name in ["deploy/docker-compose.yml", "deploy/docker-compose.single.yml"]:
    p = ROOT / name
    if not p.exists():
        fail(f"{name} 不存在")
        continue
    text = p.read_text(encoding="utf-8")
    if yaml:
        try:
            data = yaml.safe_load(text)
        except Exception as e:  # noqa: BLE001
            fail(f"{name} YAML 解析失败: {e}")
            continue
        for svc, cfg in (data.get("services") or {}).items():
            build = cfg.get("build")
            if not build:
                continue
            ctx = (p.parent / build["context"]).resolve()
            df = (ctx / build.get("dockerfile", "Dockerfile")).resolve()
            if not ctx.is_dir():
                fail(f"{name} 服务 {svc} 的构建上下文不存在: {ctx}")
            if not df.is_file():
                fail(f"{name} 服务 {svc} 的 Dockerfile 不存在: {df}")
        print(f"  {name}: OK, services={list(data['services'])}")
    else:
        print(f"  {name}: 未安装 pyyaml，跳过深度校验")

print("== Dockerfile ==")
targets = [
    ("Dockerfile", ROOT),
    ("backend/Dockerfile", ROOT / "backend"),
    ("frontend/Dockerfile", ROOT / "frontend"),
]
for df_rel, ctx in targets:
    df = ROOT / df_rel
    if not df.exists():
        fail(f"{df_rel} 不存在")
        continue
    lines = df.read_text(encoding="utf-8").splitlines()
    stages = []
    issues = 0
    for raw in lines:
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        m = re.match(r"^FROM\s+(\S+)(?:\s+AS\s+(\S+))?", line, re.I)
        if m:
            if m.group(2):
                stages.append(m.group(2))
            continue
        if re.match(r"^COPY\s", line, re.I):
            from_ref = re.search(r"--from=(\S+)", line)
            rest = re.sub(r"--\S+(?:=\S+)?", "", line[4:]).strip()
            parts = rest.split()
            if from_ref:
                if from_ref.group(1) not in stages:
                    fail(f"{df_rel}: COPY --from={from_ref.group(1)} 未定义")
                    issues += 1
                continue
            *srcs, dst = parts
            for src in srcs:
                target = (ctx / src).resolve()
                if any(ch in src for ch in "*?["):
                    if not glob.glob(str(ctx / src)):
                        fail(f"{df_rel}: COPY 源匹配不到文件 {src}")
                        issues += 1
                elif not target.exists():
                    fail(f"{df_rel}: COPY 源不存在 {src} (基于上下文 {ctx.name})")
                    issues += 1
    print(f"  {df_rel}: stages={stages}, 问题={issues}")

print("== 端口一致性 ==")
df = (ROOT / "Dockerfile").read_text(encoding="utf-8")
conf = (ROOT / "deploy/nginx-allinone.conf").read_text(encoding="utf-8")
m = re.search(r"SERVER_PORT=(\d+)", df)
port = m.group(1) if m else None
if port and f"127.0.0.1:{port}" in conf:
    print(f"  OK: 后端 {port}，nginx 反代 127.0.0.1:{port}")
else:
    fail(f"端口不一致：SERVER_PORT={port}")

print("== 缓存挂载 ==")
for df_rel, _ in targets[:2]:
    txt = (ROOT / df_rel).read_text(encoding="utf-8")
    if "--mount=type=cache,target=/root/.m2/repository" not in txt and df_rel != "frontend/Dockerfile":
        fail(f"{df_rel} 缺少 Maven 依赖缓存挂载")
    if "syntax=docker/dockerfile:1.7" not in txt:
        fail(f"{df_rel} 缺少 BuildKit syntax 声明，--mount 不会生效")

print("\nRESULT:", "OK" if ok else "FAIL")
sys.exit(0 if ok else 1)

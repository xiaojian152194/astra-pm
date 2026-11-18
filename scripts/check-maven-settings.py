import pathlib
import sys
import xml.etree.ElementTree as ET

mirror = "https://maven.aliyun.com/repository/public"
xml = (
    '<settings xmlns="http://maven.apache.org/SETTINGS/1.2.0"><mirrors><mirror>'
    "<id>mirror</id><name>mirror</name><url>"
    + mirror
    + "</url><mirrorOf>central</mirrorOf></mirror></mirrors></settings>"
)

out = pathlib.Path("logs/settings-check.xml")
out.parent.mkdir(parents=True, exist_ok=True)
out.write_text(xml, encoding="utf-8")

root = ET.parse(out).getroot()


def find(endswith):
    for el in root.iter():
        if el.tag.split("}")[-1] == endswith:
            return el
    return None


url = find("url")
mirror_of = find("mirrorOf")
print("XML OK, root =", root.tag)
print("mirror url =", url.text if url is not None else None)
print("mirrorOf   =", mirror_of.text if mirror_of is not None else None)
if url is None or mirror_of is None:
    print("生成的 settings.xml 缺少 url / mirrorOf", file=sys.stderr)
    sys.exit(1)

# 顺带确认 Dockerfile 里拼的是同一个字符串（三段 printf 参数）
df = pathlib.Path("Dockerfile").read_text(encoding="utf-8")
for part in [
    "<settings xmlns=\"http://maven.apache.org/SETTINGS/1.2.0\"><mirrors><mirror><id>mirror</id><name>mirror</name><url>",
    "$MAVEN_MIRROR_URL",
    "</url><mirrorOf>central</mirrorOf></mirror></mirrors></settings>",
]:
    if part not in df:
        print("Dockerfile 缺少片段:", part[:40], file=sys.stderr)
        sys.exit(1)
print("Dockerfile 片段一致")
sys.exit(0)

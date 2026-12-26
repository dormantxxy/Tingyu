#!/usr/bin/env python3
"""听屿在线更新发版：传 APK 到服务器 + 更新 latest.json + 回读验证。

用法（先 assembleRelease 构建好）：
  python3 tools/publish_update.py <apk> <versionCode> <versionName> <更新说明> [--force]

服务器：47.96.86.180 /srv/tingyu-updates/（独立路径，不碰 Y cam）。
App 启动查 http://47.96.86.180/api/v1/tingyu/latest，
version_code 大于已装版本就弹窗下载安装。
"""
import glob
import hashlib
import json
import os
import re
import subprocess
import sys
import time
import urllib.request

HOST = "47.96.86.180"
SSH = os.path.expanduser("~/workspace/tools/ssh-server.sh")
SCP = [
    "scp", "-i", os.path.expanduser("~/.ssh/id_ed25519"),
    "-o", "BatchMode=yes", "-o", "StrictHostKeyChecking=accept-new",
    "-o", "ProxyCommand=python3 "
          + os.path.expanduser("~/workspace/tools/proxy_tunnel.py") + " %h %p",
]


def find_aapt() -> str:
    candidates = []
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if sdk:
        candidates += glob.glob(os.path.join(sdk, "build-tools", "*", "aapt"))
    candidates += glob.glob(os.path.expanduser(
        "~/workspace/android-sdk/build-tools/*/aapt"))
    candidates = [c for c in candidates if os.access(c, os.X_OK)]
    if not candidates:
        raise SystemExit("找不到 aapt，无法核对 APK 版本，已停止发布")
    return sorted(candidates)[-1]


def validate_apk(apk: str, code: int, name: str) -> None:
    """发布前核对 APK 本体包名/版本，防止参数写错把错包推给 App。"""
    out = subprocess.check_output(
        [find_aapt(), "dump", "badging", apk], text=True)
    first = out.splitlines()[0] if out.splitlines() else ""
    match = re.search(
        r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']*)'",
        first,
    )
    if not match:
        raise SystemExit(f"无法解析 APK 版本信息，已停止发布：{first}")
    package, apk_code, apk_name = match.group(1), int(match.group(2)), match.group(3)
    if package != "com.lin.xmly" or apk_code != code or apk_name != name:
        raise SystemExit(
            "APK 与发布参数不一致，已停止发布："
            f"APK 是 {package} {apk_name} ({apk_code})，"
            f"参数是 {name} ({code})"
        )


def main() -> int:
    args = [a for a in sys.argv[1:] if a != "--force"]
    force = "--force" in sys.argv
    if len(args) != 4:
        print(__doc__)
        return 2
    apk, code, name, changelog = args[0], int(args[1]), args[2], args[3]
    validate_apk(apk, code, name)
    data = open(apk, "rb").read()
    sha = hashlib.sha256(data).hexdigest()
    remote_name = f"tingyu-{code}.apk"

    print(f"上传 {remote_name}（{len(data)} 字节，sha256 {sha[:12]}…）")
    # 先传临时名并在服务器核对 sha256，再原子 mv 成正式名；
    # 直接覆盖正式包会让正在下载的 App 拿到截断文件。
    tmp_name = remote_name + ".uploading"
    subprocess.run(
        SCP + [apk, f"root@{HOST}:/srv/tingyu-updates/releases/{tmp_name}"],
        check=True,
    )
    subprocess.run(
        [SSH,
         f"cd /srv/tingyu-updates/releases && echo '{sha}  {tmp_name}'"
         f" | sha256sum -c - && chmod 644 {tmp_name}"
         f" && mv {tmp_name} {remote_name} && chmod 644 {remote_name}"],
        check=True,
    )
    latest = {
        "version_code": code,
        "version_name": name,
        "apk_url": f"/api/v1/tingyu/download/{remote_name}",
        "changelog": changelog,
        "force": force,
        "sha256": sha,
        "size_bytes": len(data),
        "released_at": int(time.time()),
    }
    payload = json.dumps(latest, ensure_ascii=False)
    # 先写临时文件再 mv，避免 App 读到写一半的清单
    subprocess.run(
        [SSH, "cat > /srv/tingyu-updates/latest.json.tmp"
         + " && mv /srv/tingyu-updates/latest.json.tmp"
         + " /srv/tingyu-updates/latest.json"
         + " && chmod 644 /srv/tingyu-updates/latest.json"],
        input=payload.encode(), check=True,
    )
    with urllib.request.urlopen(
            f"http://{HOST}/api/v1/tingyu/latest", timeout=15) as resp:
        served = json.loads(resp.read())
    assert served["version_code"] == code, served
    assert served["sha256"] == sha, served
    print(f"已推送 {name}（code {code}），清单回读验证通过：")
    print(json.dumps(served, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    sys.exit(main())

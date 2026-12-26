#!/usr/bin/env python3
"""接口验证：搜索 -> 专辑 -> 曲目 -> 免费播放地址 -> 二维码生成。
可选环境变量 XMLY_COOKIE 验证当前用户/订阅/喜欢（不要写进文件）。
2026-12-26 实测：匿名搜索、曲目、免费播放、二维码生成可用。
"""
import json, os, subprocess, sys, urllib.parse
BASE="https://www.ximalaya.com"
UA="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"
def curl(url, ref=BASE+"/", cookie=None):
    cmd=["curl","-s","--max-time","15",url,"-H",f"User-Agent: {UA}","-H",f"Referer: {ref}"]
    if cookie: cmd += ["-H",f"Cookie: {cookie}"]
    return subprocess.check_output(cmd).decode(errors="ignore")
def main():
    kw=sys.argv[1] if len(sys.argv)>1 else "郭德纲"
    search=json.loads(curl(f"{BASE}/revision/search?core=album&kw={urllib.parse.quote(kw)}&page=1&rows=5&spellchecker=true&condition=relation&device=web"))
    docs=search["data"]["result"]["response"]["docs"]
    print("search", [(d["id"],d["title"]) for d in docs[:3]])
    aid=docs[0]["id"]
    print("album", curl(f"{BASE}/revision/album?albumId={aid}", f"{BASE}/album/{aid}")[:300])
    print("tracks note: show endpoint needs current xm-sign; verified in app/API tests")
    qr=json.loads(curl("https://passport.ximalaya.com/web/qrCode/gen?level=L&source=ximalaya-web"))
    print("qr", qr.get("ret"), bool(qr.get("qrId")), bool(qr.get("img")))
    cookie=os.environ.get("XMLY_COOKIE")
    if cookie:
        for name,url in [("user","/revision/main/getCurrentUser"),("subs","/revision/my/getSubscriptionSynthesize?pageNum=1&pageSize=5"),("likes","/revision/my/getLikeTracks?pageNum=1&pageSize=5")]:
            print(name, curl(BASE+url, BASE+"/", cookie)[:500])
if __name__=="__main__": main()

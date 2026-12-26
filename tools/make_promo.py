#!/usr/bin/env python3
"""听屿宣传图：真实界面渲染截图（mockups/promo-raw）套版式，不改界面内容。"""
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import os

ROOT = os.path.expanduser("~/workspace/projects/ximalaya-client")
RAW = os.path.join(ROOT, "mockups/promo-raw")
OUT = os.path.join(ROOT, "mockups/promo")
os.makedirs(OUT, exist_ok=True)
W, H = 1080, 1920
BOLD = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
REG = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"

def font(path, size):
    return ImageFont.truetype(path, size, index=2)  # SC

def gradient(top, bottom):
    img = Image.new("RGB", (W, H))
    d = ImageDraw.Draw(img)
    for y in range(H):
        t = y / H
        d.line([(0, y), (W, y)], fill=tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)))
    return img

def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, img.size[0], img.size[1]], radius, fill=255)
    out = Image.new("RGBA", img.size)
    out.paste(img, (0, 0), mask)
    return out

ICON = Image.open(os.path.join(ROOT, "icon-candidates-v3/tingyu-icon-v3-b.png")).convert("RGBA")

def make(name, shot, headline, sub, dark=False, accent=(242, 100, 48), pw=800):
    if dark:
        img = gradient((26, 18, 16), (58, 26, 14)).convert("RGBA")
        fg, muted = (255, 255, 255), (214, 196, 188)
    else:
        img = gradient((255, 246, 240), (255, 224, 205)).convert("RGBA")
        fg, muted = (24, 24, 28), (110, 96, 90)
    d = ImageDraw.Draw(img)
    # 装饰光晕
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([W - 520, -320, W + 320, 520], fill=accent + (70,))
    gd.ellipse([-420, H - 620, 300, H + 160], fill=accent + (46,))
    img.alpha_composite(glow.filter(ImageFilter.GaussianBlur(90)))
    d = ImageDraw.Draw(img)
    # 顶部品牌行
    icon = rounded(ICON.resize((92, 92), Image.LANCZOS), 24)
    img.alpha_composite(icon, (72, 64))
    d.text((188, 74), "听屿", font=font(BOLD, 54), fill=fg)
    d.text((292, 92), "第三方喜马拉雅客户端", font=font(REG, 30), fill=muted)
    # 标题
    d.text((72, 216), headline, font=font(BOLD, 82), fill=fg)
    d.text((74, 330), sub, font=font(REG, 37), fill=muted)
    # 手机截图（真实渲染，原样缩放，底部出血）
    shot_img = Image.open(os.path.join(RAW, shot)).convert("RGB")
    ph = int(pw * shot_img.size[1] / shot_img.size[0])
    shot_img = shot_img.resize((pw, ph), Image.LANCZOS)
    phone = rounded(shot_img, 58)
    x, y = (W - pw) // 2, 452
    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle([x + 6, y + 26, x + pw + 6, y + ph], 58, fill=(60, 20, 0, 110))
    img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(28)))
    img.alpha_composite(phone, (x, y))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([x, y, x + pw - 1, y + ph - 1], 58, outline=(0, 0, 0, 40) if not dark else (255, 255, 255, 60), width=2)
    out = os.path.join(OUT, name)
    img.convert("RGB").save(out, quality=95)
    print(out)

make("promo-01-home.jpg", "promo-home-light.png",
     "轻快地听，别的都别管", "HyperOS 风格 · Miuix 玻璃模糊 · 只有 3.8MB")
make("promo-02-continue.jpg", "promo-home-dark.png",
     "上次听到哪，这次接着听", "云端历史与断点同步 · 继续收听一目了然", dark=True)
make("promo-03-player.jpg", "promo-player.png",
     "沉浸播放，功能都在手边", "波形进度 · 倍速定时 · 评论 · 离线缓存", dark=True, pw=700)
make("promo-04-album.jpg", "promo-album.png",
     "专辑节目，一眼看清", "播放全部 · 单集缓存 · 评论区直达")
make("promo-05-mine.jpg", "promo-mine.png",
     "账号同步，深浅随心", "订阅 / 喜欢 / 历史同步 · 深色模式 · 播放列表")

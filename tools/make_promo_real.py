#!/usr/bin/env python3
"""听屿宣传图（真机截图版）：lin 真机截图裁状态栏后套版式，界面原样不改。
仅「我的」页账号昵称数字做模糊，避免宣传图外泄账号标识。"""
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import os

ROOT = os.path.expanduser("~/workspace/projects/ximalaya-client")
SRC = os.path.expanduser("~/workspace/user/files")
OUT = os.path.expanduser("~/workspace/your_files/tingyu-promo")
os.makedirs(OUT, exist_ok=True)
W, H = 1080, 1920
BOLD = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
REG = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
STATUS_CROP = 110  # 状态栏高度（921x2048 截图实测）

def font(path, size):
    return ImageFont.truetype(path, size, index=2)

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

def make(name, shot_file, headline, sub, dark=False, accent=(242, 100, 48), pw=680, mask_account=False):
    if dark:
        img = gradient((26, 18, 16), (58, 26, 14)).convert("RGBA")
        fg, muted = (255, 255, 255), (214, 196, 188)
    else:
        img = gradient((255, 246, 240), (255, 224, 205)).convert("RGBA")
        fg, muted = (24, 24, 28), (110, 96, 90)
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([W - 520, -320, W + 320, 520], fill=accent + (70,))
    gd.ellipse([-420, H - 620, 300, H + 160], fill=accent + (46,))
    img.alpha_composite(glow.filter(ImageFilter.GaussianBlur(90)))
    d = ImageDraw.Draw(img)
    icon = rounded(ICON.resize((92, 92), Image.LANCZOS), 24)
    img.alpha_composite(icon, (72, 64))
    d.text((188, 74), "听屿", font=font(BOLD, 54), fill=fg)
    d.text((314, 92), "第三方喜马拉雅客户端", font=font(REG, 30), fill=muted)
    d.text((72, 216), headline, font=font(BOLD, 82), fill=fg)
    d.text((74, 330), sub, font=font(REG, 37), fill=muted)

    shot = Image.open(os.path.join(SRC, shot_file)).convert("RGB")
    shot = shot.crop((0, STATUS_CROP, shot.size[0], shot.size[1]))
    if mask_account:
        # 昵称「听友+数字」在原图约 x275-615, y350-410；裁状态栏后上移 110
        box = (270, 350 - STATUS_CROP, 620, 412 - STATUS_CROP)
        region = shot.crop(box).filter(ImageFilter.GaussianBlur(14))
        shot.paste(region, box[:2])
    ph = int(pw * shot.size[1] / shot.size[0])
    shot = shot.resize((pw, ph), Image.LANCZOS)
    phone = rounded(shot, 52)
    x, y = (W - pw) // 2, 452
    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle([x + 6, y + 26, x + pw + 6, y + ph], 52, fill=(60, 20, 0, 110))
    img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(28)))
    img.alpha_composite(phone, (x, y))
    d = ImageDraw.Draw(img)
    d.rounded_rectangle([x, y, x + pw - 1, y + ph - 1], 52,
                        outline=(0, 0, 0, 40) if not dark else (255, 255, 255, 60), width=2)
    out = os.path.join(OUT, name)
    img.convert("RGB").save(out, quality=95)
    print(out, img.size)

make("promo-real-01-home.jpg", "523768_6_gz7p.jpg",
     "轻快地听，别的都别管", "继续收听 · 为你推荐 · Miuix 玻璃模糊")
make("promo-real-02-player.jpg", "523770_4_fkkv.jpg",
     "沉浸播放，功能都在手边", "波形进度 · 倍速定时 · 评论 · 离线缓存", dark=True)
make("promo-real-03-mine.jpg", "523769_5_tsrn.jpg",
     "账号同步，深浅随心", "订阅 / 喜欢 / 历史同步 · 播放列表 · 离线缓存", mask_account=True)

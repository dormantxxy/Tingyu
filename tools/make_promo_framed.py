#!/usr/bin/env python3
"""听屿宣传图（带壳真机截图版）：lin 提供的带手机壳截图整机套版式，界面原样不改。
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

def erase_status_icons(shot):
    """去掉状态栏 Muse 图标（左）与 VPN 图标（右）：按邻近干净背景列逐行延伸修补，
    适配播放页的渐变底；时间、省略号、蓝牙等其余状态图标保留。"""
    px = shot.load()
    # (修补框, 取色列)：取色列选图标旁干净背景列逐行延伸，避免邻近图标抗锯齿污染
    for (x0, y0, x1, y1), sample_x in [((190, 69, 225, 102), 186), ((545, 69, 596, 100), 535)]:
        for y in range(y0, y1):
            color = px[sample_x, y]
            for x in range(x0, x1):
                px[x, y] = color
    return shot

def framed(shot_file, mask_account=False):
    """带壳截图抠掉四角白底：机身外框圆角 + 右侧按键。"""
    shot = erase_status_icons(Image.open(os.path.join(SRC, shot_file)).convert("RGB"))
    if mask_account:
        box = (382, 362, 625, 418)  # 昵称数字区（957x2048 实测）
        region = shot.crop(box).filter(ImageFilter.GaussianBlur(12))
        shot.paste(region, box[:2])
    mask = Image.new("L", shot.size, 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle([0, 0, 949, 2048], 118, fill=255)
    md.rounded_rectangle([946, 517, 957, 781], 4, fill=255)   # 音量键
    md.rounded_rectangle([946, 859, 957, 996], 4, fill=255)   # 电源键
    out = Image.new("RGBA", shot.size)
    out.paste(shot, (0, 0), mask)
    return out

def make(name, shot_file, headline, sub, dark=False, accent=(242, 100, 48), pw=630, mask_account=False):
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

    phone = framed(shot_file, mask_account=mask_account)
    ph = int(pw * phone.size[1] / phone.size[0])
    phone = phone.resize((pw, ph), Image.LANCZOS)
    x, y = (W - pw) // 2, 492
    shadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle(
        [x + 6, y + 26, x + pw - 6, y + ph], 78, fill=(60, 20, 0, 110))
    img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(28)))
    img.alpha_composite(phone, (x, y))
    out = os.path.join(OUT, name)
    img.convert("RGB").save(out, quality=95)
    print(out, img.size, "phone", pw, ph, "bottom", y + ph)

make("promo-framed-01-home.jpg", "523772_7_rb2k.png",
     "轻快地听，别的都别管", "继续收听 · 为你推荐 · Miuix 玻璃模糊")
make("promo-framed-02-player.jpg", "523774_8_t06h.png",
     "沉浸播放，功能都在手边", "波形进度 · 倍速定时 · 评论 · 离线缓存", dark=True)
make("promo-framed-03-mine.jpg", "523776_9_2e97.png",
     "账号同步，深浅随心", "订阅 / 喜欢 / 历史同步 · 播放列表 · 离线缓存", mask_account=True)

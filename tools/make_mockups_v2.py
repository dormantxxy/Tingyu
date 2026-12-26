#!/usr/bin/env python3
"""听屿 UI v2 效果图：与代码 token 对齐（3x，360dp 宽）。
玻璃用真 backdrop 模拟：裁切玻璃下方的已绘内容 -> 高斯模糊 ->
白色混色提亮 -> 圆角遮罩贴回 -> 高光描边 + 柔影。
内容故意延伸到浮动玻璃下方，透出模糊的卡片/封面色。
"""
from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageEnhance
import os

OUT = os.path.expanduser("~/workspace/projects/ximalaya-client/mockups")
os.makedirs(OUT, exist_ok=True)
W, H = 1080, 2400
REG = "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
BOLD = "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"

def F(sz, bold=False):
    # TTC index 3 = SC
    return ImageFont.truetype(BOLD if bold else REG, sz, index=3)

BG = (242, 243, 246); INK = (25, 27, 31); SUB = (122, 126, 135)
TER = (166, 171, 181); ACC = (244, 90, 42); ACCD = (224, 74, 30)
SOFT = (255, 234, 226); CHIP = (233, 234, 238); CARD = (255, 255, 255)
PAGE = 60  # 20dp

def rr(d, box, r, fill=None, outline=None, width=1):
    d.rounded_rectangle(box, radius=r, fill=fill, outline=outline, width=width)

def text(d, xy, s, sz, color=INK, anchor="la", bold=False):
    d.text(xy, s, font=F(sz, bold), fill=color, anchor=anchor)

def cover(img, box, c1, c2, label, radius=None):
    x0, y0, x1, y1 = box; w, h = x1 - x0, y1 - y0
    g = Image.new("RGB", (w, h)); px = g.load()
    for y in range(h):
        for x in range(0, w, 3):
            t = (x + y) / (w + h)
            c = tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3))
            for dx in range(3):
                if x + dx < w: px[x + dx, y] = c
    gd = ImageDraw.Draw(g, "RGBA")
    gd.ellipse([w * 0.45, -h * 0.38, w * 1.28, h * 0.45], fill=(255, 255, 255, 42))
    gd.ellipse([-w * 0.32, h * 0.55, w * 0.45, h * 1.32], fill=(0, 0, 0, 30))
    if label:
        gd.text((w // 2, h // 2), label, font=F(int(h * 0.40), bold=True),
                fill=(255, 255, 255, 240), anchor="mm")
    r = radius if radius is not None else int(min(w, h) * 0.23)
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, w, h], radius=r, fill=255)
    img.paste(g, (x0, y0), mask)
    # 发丝内描边
    d = ImageDraw.Draw(img, "RGBA")
    d.rounded_rectangle(box, radius=r, outline=(0, 0, 0, 16), width=2)

def shadow(img, box, r, alpha=34, blur=30, dy=16):
    sh = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(sh).rounded_rectangle(
        [box[0], box[1] + dy, box[2], box[3] + dy], radius=r, fill=(42, 46, 58, alpha))
    img.paste(Image.alpha_composite(img.convert("RGBA"),
              sh.filter(ImageFilter.GaussianBlur(blur))).convert("RGB"), (0, 0))

def glass(img, box, r=90, tint_alpha=128, blur_radius=42):
    """真玻璃：模糊下方内容 + 白混色 + 高光描边。返回可继续画的 Draw。"""
    shadow(img, box, r, alpha=40, blur=34, dy=18)
    x0, y0, x1, y1 = box
    region = img.crop(box).filter(ImageFilter.GaussianBlur(blur_radius))
    region = ImageEnhance.Color(region).enhance(1.18)
    region = ImageEnhance.Brightness(region).enhance(1.04)
    tint = Image.new("RGB", region.size, (255, 255, 255))
    region = Image.blend(region, tint, tint_alpha / 255.0)
    mask = Image.new("L", region.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, region.size[0], region.size[1]],
                                           radius=r, fill=255)
    img.paste(region, (x0, y0), mask)
    d = ImageDraw.Draw(img, "RGBA")
    # 高光描边：整体淡白 + 顶部更亮一截（BloomStroke 近似）
    d.rounded_rectangle(box, radius=r, outline=(255, 255, 255, 150), width=2)
    d.arc([x0 + 6, y0 + 3, x1 - 6, y0 + (y1 - y0) * 2 - 3], start=195, end=345,
          fill=(255, 255, 255, 95), width=3)
    return ImageDraw.Draw(img)

def status(d):
    text(d, (PAGE, 52), "23:50", 40, INK, bold=True)
    for i in range(4):
        rr(d, [W - 252 + i * 26, 88 - i * 9, W - 238 + i * 26, 94], 4, fill=INK)
    rr(d, [W - 130, 62, W - PAGE, 94], 10, outline=INK, width=3)
    rr(d, [W - 124, 68, W - 88, 88], 6, fill=INK)

def icon_home(d, cx, cy, col, s=30):
    d.line([(cx - s, cy + 2), (cx, cy - s), (cx + s, cy + 2)], fill=col, width=7, joint="curve")
    d.line([(cx - s + 8, cy - 6), (cx - s + 8, cy + s - 4), (cx + s - 8, cy + s - 4),
            (cx + s - 8, cy - 6)], fill=col, width=7, joint="curve")

def icon_heart(d, cx, cy, col, s=28):
    pts = []
    import math
    for t in [i / 60 * 2 * math.pi for i in range(61)]:
        x = 16 * math.sin(t) ** 3
        y = 13 * math.cos(t) - 5 * math.cos(2 * t) - 2 * math.cos(3 * t) - math.cos(4 * t)
        pts.append((cx + x * s / 17, cy - y * s / 17))
    d.line(pts, fill=col, width=7, joint="curve")

def icon_person(d, cx, cy, col, s=28):
    d.ellipse([cx - 13, cy - s, cx + 13, cy - s + 26], outline=col, width=7)
    d.arc([cx - s, cy - 2, cx + s, cy + s + 22], start=180, end=360, fill=col, width=7)

def play_tri(d, cx, cy, s, col=(255, 255, 255)):
    d.polygon([(cx - s * 0.55, cy - s), (cx - s * 0.55, cy + s), (cx + s * 0.95, cy)], fill=col)

def bottom_bars(img, active=0, mini=True):
    if mini:
        box = [42, H - 436, W - 42, H - 262]
        d = glass(img, box, r=90)
        cover(img, [84, H - 416, 208, H - 292], (255, 170, 120), (200, 70, 30), "奉", radius=36)
        d = ImageDraw.Draw(img)
        text(d, (238, H - 402), "第 128 集 · 夜探听屿", 45, INK, bold=True)
        text(d, (238, H - 340), "大奉打更人 · 头陀渊", 37, SUB)
        # 进度线
        rr(d, [84, H - 282, W - 84, H - 273], 5, fill=(0, 0, 0, 0) if False else (222, 224, 230))
        rr(d, [84, H - 282, 84 + int((W - 168) * 0.41), H - 273], 5, fill=ACC)
        d.ellipse([W - 198, H - 412, W - 66, H - 280], fill=INK)
        play_tri(d, W - 132, H - 346, 30)
    box = [42, H - 236, W - 42, H - 56]
    d = glass(img, box, r=90)
    items = [(icon_home, "首页"), (icon_heart, "订阅"), (icon_person, "我的")]
    for i, (fn, lb) in enumerate(items):
        cx = W // 6 + i * (W // 3)
        if i == active:
            rr(d, [cx - 108, H - 214, cx + 108, H - 78], 68, fill=SOFT)
        col = ACC if i == active else SUB
        fn(d, cx, H - 176, col)
        text(d, (cx, H - 128), lb, 34, col, anchor="ma", bold=(i == active))

ALBUMS = [
    ("大奉打更人", "头陀渊 · 108亿播放 · 1876集", "许七安睁开眼，身处牢狱…", (255, 170, 120), (200, 70, 30), "奉"),
    ("尹笑声专辑", "评书相声大全 · 205万播放 · 71集", "天津著名相声演员尹笑声经典段子", (150, 190, 255), (60, 90, 200), "尹"),
    ("明朝那些事儿", "王更新播讲 · 15.5亿播放 · 362集", "从朱元璋到崇祯，三百年明朝兴衰", (255, 214, 150), (190, 120, 40), "明"),
    ("郭德纲单口相声精选", "经典单口 · 8600万播放 · 128集", "免费收听，老段子新听法", (180, 230, 190), (40, 140, 90), "郭"),
    ("三体全集", "云天明讲故事 · 9.2亿播放 · 480集", "给岁月以文明，而不是给文明以岁月", (170, 180, 255), (70, 60, 180), "体"),
]

def album_card(img, y, album):
    title, meta, intro, c1, c2, ch = album
    shadow(img, [PAGE, y, W - PAGE, y + 216], 66, alpha=16, blur=24, dy=10)
    d = ImageDraw.Draw(img)
    rr(d, [PAGE, y, W - PAGE, y + 216], 66, fill=CARD, outline=(0, 0, 0), width=1)
    d.rounded_rectangle([PAGE, y, W - PAGE, y + 216], radius=66, outline=(235, 236, 240), width=2)
    cover(img, [PAGE + 36, y + 36, PAGE + 216, y + 216 - 36], c1, c2, ch, radius=42)
    d = ImageDraw.Draw(img)
    text(d, (PAGE + 258, y + 38), title, 48, INK, bold=True)
    text(d, (PAGE + 258, y + 104), meta, 37, SUB)
    text(d, (PAGE + 258, y + 152), intro, 37, TER)
    # chevron
    cx, cy = W - PAGE - 44, y + 108
    d.line([(cx - 10, cy - 18), (cx + 10, cy), (cx - 10, cy + 18)], fill=TER, width=6, joint="curve")

# ---------------- Home v2 ----------------
img = Image.new("RGB", (W, H), BG); d = ImageDraw.Draw(img); status(d)
text(d, (PAGE, 158), "听屿", 96, INK, bold=True)
text(d, (PAGE, 282), "轻快地听，别的都别管", 44, SUB)
d = glass(img, [PAGE, 376, W - PAGE, 500], r=62, tint_alpha=190, blur_radius=30)
d.ellipse([PAGE + 44, 412, PAGE + 96, 464], outline=TER, width=6)
d.line([PAGE + 88, 456, PAGE + 114, 482], fill=TER, width=7)
text(d, (PAGE + 142, 438), "搜索专辑、声音、主播", 45, TER, anchor="lm")
channels = ["推荐", "有声书", "相声评书", "音乐", "儿童", "历史"]
x = PAGE
for i, c in enumerate(channels):
    wdt = 72 + len(c) * 46
    if i == 0:
        shadow(img, [x, 548, x + wdt, 644], 48, alpha=36, blur=22, dy=10)
        d = ImageDraw.Draw(img)
    rr(d, [x, 548, x + wdt, 644], 48, fill=INK if i == 0 else CHIP)
    text(d, (x + wdt // 2, 596), c, 43, (255, 255, 255) if i == 0 else INK,
         anchor="mm", bold=(i == 0))
    x += wdt + 24
text(d, (PAGE, 706), "为你推荐", 51, INK, bold=True)
text(d, (PAGE + 232, 720), "5 个专辑", 36, TER)
y = 792
for a in ALBUMS:  # 第 5 张延伸到玻璃下方，透出模糊
    album_card(img, y, a)
    y += 252
bottom_bars(img, active=0, mini=True)
img.save(f"{OUT}/v2-01-home.png")

# ---------------- Album v2 ----------------
img = Image.new("RGB", (W, H), BG); d = ImageDraw.Draw(img); status(d)
# 返回玻璃圆钮
d = glass(img, [PAGE, 140, PAGE + 120, 260], r=60, tint_alpha=190, blur_radius=26)
d.line([(PAGE + 72, 172), (PAGE + 46, 200), (PAGE + 72, 228)], fill=INK, width=8, joint="curve")
shadow(img, [PAGE, 316, PAGE + 336, 652], 60, alpha=52, blur=36, dy=18)
cover(img, [PAGE, 316, PAGE + 336, 652], (255, 170, 120), (200, 70, 30), "奉", radius=60)
d = ImageDraw.Draw(img)
text(d, (PAGE + 390, 336), "大奉打更人", 63, INK, bold=True)
text(d, (PAGE + 390, 428), "头陀渊领衔多人有声剧", 44, SUB)
# meta chips
cx = PAGE + 390
for label in ["108亿播放", "1876集"]:
    wdt = 56 + len(label) * 36
    rr(d, [cx, 508, cx + wdt, 584], 38, fill=CHIP)
    text(d, (cx + wdt // 2, 546), label, 36, SUB, anchor="mm")
    cx += wdt + 18
text(d, (PAGE, 712), "许七安睁开眼，身处牢狱，三日后流放边陲……", 42, SUB)
text(d, (PAGE, 776), "这个世界有儒、有道、有佛、有妖，有术士。", 42, SUB)
# 播放全部 + 节目
shadow(img, [PAGE, 856, PAGE + 348, 972], 58, alpha=64, blur=28, dy=14)
d = ImageDraw.Draw(img)
rr(d, [PAGE, 856, PAGE + 348, 972], 58, fill=ACC)
play_tri(d, PAGE + 74, 914, 24)
text(d, (PAGE + 118, 914), "播放全部", 45, (255, 255, 255), anchor="lm", bold=True)
text(d, (W - PAGE, 914), "节目 · 1876集", 44, INK, anchor="rm", bold=True)
# 曲目白卡（延伸到玻璃下方）
card = [PAGE, 1016, W - PAGE, H - 120]
shadow(img, card, 72, alpha=16, blur=24, dy=10)
d = ImageDraw.Draw(img)
rr(d, card, 72, fill=CARD)
d.rounded_rectangle(card, radius=72, outline=(235, 236, 240), width=2)
tracks = [("1", "第 1 集 · 牢狱之灾", "18:24 · 920万播放", False),
          ("2", "第 2 集 · 妖物", "19:02 · 880万播放", False),
          ("3", "第 3 集 · 税银案", "17:46 · 851万播放", False),
          ("", "第 128 集 · 夜探听屿", "21:10 · 640万播放", True),
          ("129", "第 129 集 · 司天监", "20:33 · 612万播放", False),
          ("130", "第 130 集 · 打更人", "19:58 · 598万播放", False),
          ("131", "第 131 集 · 临安城", "20:12 · 580万播放", False)]
y = 1048
for num, t, m, active in tracks:
    if active:
        rr(d, [PAGE + 24, y, W - PAGE - 24, y + 150], 48, fill=SOFT)
    if active:
        for i, hh in enumerate([30, 58, 42]):
            bx = PAGE + 66 + i * 26
            rr(d, [bx, y + 92 - hh, bx + 14, y + 92], 7, fill=ACC)
    else:
        text(d, (PAGE + 56, y + 66), num, 42, TER, anchor="mm")
    text(d, (PAGE + 168, y + 34), t, 46, ACCD if active else INK, bold=active)
    text(d, (PAGE + 168, y + 96), m, 36, TER)
    if not active:
        d.line([PAGE + 168, y + 150, W - PAGE - 48, y + 150], fill=(242, 243, 246), width=2)
    y += 166
bottom_bars(img, active=0, mini=True)
img.save(f"{OUT}/v2-02-album.png")

# ---------------- Player v2 ----------------
img = Image.new("RGB", (W, H), BG)
cover(img, [-260, -260, W + 260, H + 260], (255, 190, 150), (220, 90, 50), "", radius=0)
img = img.filter(ImageFilter.GaussianBlur(110))
img = ImageEnhance.Color(img).enhance(1.12)
# 向底色过渡：上淡下浓的白渐变
grad = Image.new("L", (1, H))
for yy in range(H):
    t = yy / H
    grad.putpixel((0, yy), int(96 + (244 - 96) * (t ** 1.6)))
white = Image.new("RGB", (W, H), (255, 255, 255))
img = Image.composite(white, img, grad.resize((W, H)))
d = ImageDraw.Draw(img); status(d)
d = glass(img, [PAGE, 140, PAGE + 120, 260], r=60, tint_alpha=170, blur_radius=30)
d.line([(PAGE + 36, 186), (PAGE + 60, 214), (PAGE + 84, 186)], fill=INK, width=8, joint="curve")
# 专辑名玻璃药丸居中
label = "大奉打更人"
wdt = 88 + len(label) * 40
d = glass(img, [(W - wdt) // 2, 152, (W + wdt) // 2, 248], r=48, tint_alpha=170, blur_radius=30)
text(d, (W // 2, 200), label, 40, SUB, anchor="mm")
shadow(img, [108, 348, W - 108, 348 + (W - 216)], 96, alpha=66, blur=44, dy=24)
cover(img, [108, 348, W - 108, 348 + (W - 216)], (255, 170, 120), (200, 70, 30), "奉", radius=96)
d = ImageDraw.Draw(img)
cy = 348 + (W - 216)
text(d, (W // 2, cy + 64), "第 128 集 · 夜探听屿", 60, INK, anchor="ma", bold=True)
text(d, (W // 2, cy + 156), "头陀渊领衔多人有声剧", 44, SUB, anchor="ma")
py = cy + 296
rr(d, [90, py, W - 90, py + 18], 9, fill=(0, 0, 0))
d.rounded_rectangle([90, py, W - 90, py + 18], radius=9, fill=(228, 229, 234))
rr(d, [90, py, 90 + int((W - 180) * 0.41), py + 18], 9, fill=ACC)
kx = 90 + int((W - 180) * 0.41)
d.ellipse([kx - 27, py - 18, kx + 27, py + 36], fill=ACC, outline=(255, 255, 255), width=9)
text(d, (90, py + 48), "08:42", 37, SUB)
text(d, (W - 90, py + 48), "21:10", 37, TER, anchor="ra")
# 控制区
ctrl_y = py + 196
for cx, nxt in [(216, False), (W - 216, True)]:
    if nxt:
        d.polygon([(cx - 52, ctrl_y - 46), (cx - 52, ctrl_y + 46), (cx + 34, ctrl_y)], fill=INK)
        rr(d, [cx + 44, ctrl_y - 46, cx + 62, ctrl_y + 46], 9, fill=INK)
    else:
        d.polygon([(cx + 52, ctrl_y - 46), (cx + 52, ctrl_y + 46), (cx - 34, ctrl_y)], fill=INK)
        rr(d, [cx - 62, ctrl_y - 46, cx - 44, ctrl_y + 46], 9, fill=INK)
shadow(img, [W // 2 - 117, ctrl_y - 117, W // 2 + 117, ctrl_y + 117], 117, alpha=56, blur=36, dy=18)
d = ImageDraw.Draw(img)
d.ellipse([W // 2 - 117, ctrl_y - 117, W // 2 + 117, ctrl_y + 117], fill=INK)
rr(d, [W // 2 - 44, ctrl_y - 52, W // 2 - 14, ctrl_y + 52], 14, fill=(255, 255, 255))
rr(d, [W // 2 + 14, ctrl_y - 52, W // 2 + 44, ctrl_y + 52], 14, fill=(255, 255, 255))
# 功能药丸：三枚居中排满
pills = ["1.0× 倍速", "−15s", "+15s"]
widths = [84 + len(p) * 40 for p in pills]
total = sum(widths) + 30 * (len(pills) - 1)
x = (W - total) // 2
pill_y = ctrl_y + 300
for p, wdt in zip(pills, widths):
    d = glass(img, [x, pill_y, x + wdt, pill_y + 116], r=58, tint_alpha=185, blur_radius=34)
    text(d, (x + wdt // 2, pill_y + 58), p, 43, INK, anchor="mm")
    x += wdt + 30
img.save(f"{OUT}/v2-03-player.png")
print("mockups v2 done")

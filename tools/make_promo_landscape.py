#!/usr/bin/env python3
"""听屿横版宣传图：比例对齐参考横幅 921x414 ≈ 20:9，左标题右带壳真机截图。"""
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import os
ROOT=os.path.expanduser("~/workspace/projects/ximalaya-client")
SRC=os.path.expanduser("~/workspace/user/files")
OUT=os.path.expanduser("~/workspace/your_files/tingyu-promo")
os.makedirs(OUT,exist_ok=True)
W,H=2000,900
BOLD="/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
REG="/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
def font(p,s): return ImageFont.truetype(p,s,index=2)
def rounded(img,r):
    m=Image.new("L",img.size,0); ImageDraw.Draw(m).rounded_rectangle([0,0,img.size[0],img.size[1]],r,fill=255)
    o=Image.new("RGBA",img.size); o.paste(img,(0,0),m); return o
def erase(shot):
    px=shot.load()
    for (x0,y0,x1,y1),sx in [((190,69,225,102),186),((545,69,596,100),535)]:
        for y in range(y0,y1):
            c=px[sx,y]
            for x in range(x0,x1): px[x,y]=c
    return shot
def framed(fn):
    shot=erase(Image.open(os.path.join(SRC,fn)).convert("RGB"))
    mask=Image.new("L",shot.size,0); md=ImageDraw.Draw(mask)
    md.rounded_rectangle([0,0,949,2048],118,fill=255)
    md.rounded_rectangle([946,517,957,781],4,fill=255)
    md.rounded_rectangle([946,859,957,996],4,fill=255)
    out=Image.new("RGBA",shot.size); out.paste(shot,(0,0),mask); return out

# dark warm gradient + glow, echoing reference dark banner but Tingyu red-orange
img=Image.new("RGB",(W,H)); d=ImageDraw.Draw(img)
for x in range(W):
    t=x/W
    d.line([(x,0),(x,H)],fill=(int(24+34*t),int(16+10*t),int(20+2*t)))
img=img.convert("RGBA")
glow=Image.new("RGBA",(W,H),(0,0,0,0)); gd=ImageDraw.Draw(glow)
gd.ellipse([1180,-420,2250,520],fill=(242,100,48,86))
gd.ellipse([-360,520,620,1180],fill=(201,16,46,58))
img.alpha_composite(glow.filter(ImageFilter.GaussianBlur(110)))
d=ImageDraw.Draw(img)
# faint diagonal lines right
for i in range(5):
    d.line([(1120+i*180,H),(1620+i*180,0)],fill=(255,180,140,26),width=2)

icon=rounded(Image.open(os.path.join(ROOT,"icon-candidates-v3/tingyu-icon-v3-b.png")).convert("RGBA").resize((104,104),Image.LANCZOS),28)
img.alpha_composite(icon,(110,210)); d=ImageDraw.Draw(img)
d.text((110,352),"听屿 Tingyu",font=font(BOLD,92),fill=(255,255,255))
d.text((114,495),"第三方喜马拉雅客户端 · 继续收听 · 账号同步",font=font(REG,34),fill=(214,196,188))
# pills
x=112
for label in ["HyperOS 风格","Miuix 玻璃模糊","v0.6.7"]:
    f=font(REG,30); tw=d.textlength(label,font=f); pw=int(tw+44)
    d.rounded_rectangle([x,595,x+pw,651],28,fill=(62,38,34,255),outline=(255,190,160,255),width=2)
    d.text((x+22,607),label,font=f,fill=(255,235,226)); x+=pw+18

# back phone: player, front phone: home (fills right half like reference cards)
back=framed("523774_8_t06h.png"); bh=760; bw=int(bh*back.size[0]/back.size[1])
back=back.resize((bw,bh),Image.LANCZOS)
bshadow=Image.new("RGBA",(W,H),(0,0,0,0))
ImageDraw.Draw(bshadow).rounded_rectangle([1168,94,1168+bw,70+bh],52,fill=(0,0,0,130))
img.alpha_composite(bshadow.filter(ImageFilter.GaussianBlur(26)))
img.alpha_composite(back,(1160,70))
phone=framed("523772_7_rb2k.png")
ph=840; pw=int(ph*phone.size[0]/phone.size[1]); phone=phone.resize((pw,ph),Image.LANCZOS)
px,py=W-pw-130,(H-ph)//2
shadow=Image.new("RGBA",(W,H),(0,0,0,0))
ImageDraw.Draw(shadow).rounded_rectangle([px+8,py+24,px+pw-4,py+ph],56,fill=(0,0,0,150))
img.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(30)))
img.alpha_composite(phone,(px,py))
out=os.path.join(OUT,"promo-landscape-home.jpg")
img.convert("RGB").save(out,quality=95); print(out,img.size,"ratio",W/H)

from PIL import Image, ImageDraw, ImageFont, ImageFilter
import os, math, random
OUT=os.path.expanduser("~/workspace/projects/ximalaya-client/mockups"); os.makedirs(OUT,exist_ok=True)
W,H=1080,2400
SANS="/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"
def F(sz,bold=False):
    # TTC index 2 = SC approx; PIL picks first face, fine for mockup
    return ImageFont.truetype(SANS,sz)
BG=(244,244,247); INK=(26,26,30); SUB=(138,138,147); ACC=(242,100,48); CARD=(255,255,255)
def rr(d,box,r,fill=None,outline=None,width=1): d.rounded_rectangle(box,radius=r,fill=fill,outline=outline,width=width)
def text(d,xy,s,sz,color=INK,anchor="la",bold=False): d.text(xy,s,font=F(sz,bold),fill=color,anchor=anchor)
def cover(img,box,c1,c2,label):
    x0,y0,x1,y1=box; w,h=x1-x0,y1-y0
    g=Image.new("RGB",(w,h))
    px=g.load()
    for y in range(h):
        for x in range(0,w,4):
            t=(x+y)/(w+h)
            c=tuple(int(c1[i]+(c2[i]-c1[i])*t) for i in range(3))
            for dx in range(4):
                if x+dx<w: px[x+dx,y]=c
    # circles deco
    gd=ImageDraw.Draw(g,"RGBA")
    gd.ellipse([w*0.45,-h*0.35,w*1.25,h*0.45],fill=(255,255,255,38))
    gd.ellipse([-w*0.3,h*0.55,w*0.45,h*1.3],fill=(0,0,0,26))
    gd.text((w//2,h//2),label,font=F(int(h*0.42)),fill=(255,255,255,235),anchor="mm")
    mask=Image.new("L",(w,h),0); ImageDraw.Draw(mask).rounded_rectangle([0,0,w,h],radius=int(min(w,h)*0.18),fill=255)
    img.paste(g,(x0,y0),mask)
def glass(img,box,r=84):
    x0,y0,x1,y1=box
    # shadow
    sh=Image.new("RGBA",(W,H),(0,0,0,0)); ImageDraw.Draw(sh).rounded_rectangle([x0,y0+14,x1,y1+14],radius=r,fill=(30,30,50,42))
    img.paste(Image.alpha_composite(img.convert("RGBA"),sh.filter(ImageFilter.GaussianBlur(28))).convert("RGB"),(0,0))
    ov=Image.new("RGBA",(W,H),(0,0,0,0)); d=ImageDraw.Draw(ov)
    d.rounded_rectangle(box,radius=r,fill=(255,255,255,216),outline=(255,255,255,170),width=2)
    img.paste(Image.alpha_composite(img.convert("RGBA"),ov).convert("RGB"),(0,0))
    return ImageDraw.Draw(img)
def status(d):
    text(d,(64,54),"23:25",40,INK); 
    for i in range(4): rr(d,[W-250+i*26,86-i*9,W-236+i*26,92],4,fill=INK)
    rr(d,[W-128,60,W-64,92],10,outline=INK,width=3); rr(d,[W-122,66,W-84,86],6,fill=INK)
def bottom(img,mini=True,active=0):
    d=ImageDraw.Draw(img)
    if mini:
        d=glass(img,[44,H-430,W-44,H-272],76)
        cover(img,[76,H-398,196,H-278],(255,150,110),(184,58,27),"♪")
        d=ImageDraw.Draw(img)
        text(d,(228,H-386),"第 128 集 · 夜探听屿",44,INK)
        text(d,(228,H-328),"大奉打更人 · 头陀渊",38,SUB)
        d.ellipse([W-196,H-402,W-76,H-282],fill=INK)
        text(d,(W-136,H-342),"▶",52,(255,255,255),anchor="mm")
    d=glass(img,[44,H-240,W-44,H-64],88)
    items=[("HOME","首页"),("♡","订阅"),("●","我的")]
    for i,(ic,lb) in enumerate(items):
        cx=W//6+i*(W//3)
        if i==active: rr(d,[cx-118,H-222,cx+118,H-82],70,fill=(255,233,224))
        col=ACC if i==active else SUB
        if ic=="HOME":
            d.line([(cx-30,H-160),(cx,H-196),(cx+30,H-160)],fill=col,width=7)
            d.rectangle([cx-22,H-162,cx+22,H-128],outline=col,width=6)
        else:
            text(d,(cx,H-196),ic,54,col,anchor="ma")
        text(d,(cx,H-128),lb,36,col,anchor="ma")

# ---- Home ----
img=Image.new("RGB",(W,H),BG); d=ImageDraw.Draw(img); status(d)
text(d,(64,170),"听屿",96,INK); text(d,(64,292),"轻快地听，别的都别管",44,SUB)
d=glass(img,[64,392,W-64,520],64)
d.ellipse([112,428,168,484],outline=SUB,width=6); d.line([160,476,190,506],fill=SUB,width=7); text(d,(216,456),"搜索专辑、声音、主播",46,SUB,anchor="lm")
channels=["推荐","有声书","相声评书","音乐","儿童","历史"]
x=64
for i,c in enumerate(channels):
    wdt=76+len(c)*48
    rr(d,[x,576,x+wdt,680],52,fill=INK if i==0 else (233,233,238))
    text(d,(x+wdt//2,628),c,44,(255,255,255) if i==0 else INK,anchor="mm")
    x+=wdt+28
albums=[
 ("大奉打更人","头陀渊领衔多人有声剧","▶ 108亿 · 1876集",(255,170,120),(200,70,30),"奉"),
 ("尹笑声专辑","评书相声大全","▶ 205万 · 71集",(150,190,255),(60,90,200),"尹"),
 ("明朝那些事儿","王更新播讲","▶ 15.5亿 · 362集",(255,214,150),(190,120,40),"明"),
 ("郭德纲单口相声精选","免费收听 · 经典单口","▶ 8600万 · 128集",(180,230,190),(40,140,90),"郭"),
]
y=736
for title,sub,meta,c1,c2,ch in albums:
    rr(d,[64,y,W-64,y+252],56,fill=CARD)
    cover(img,[96,y+32,284,y+220],c1,c2,ch)
    d=ImageDraw.Draw(img)
    text(d,(324,y+44),title,52,INK)
    text(d,(324,y+118),sub,40,SUB)
    text(d,(324,y+178),meta,40,SUB)
    text(d,(W-110,y+126),"›",64,SUB,anchor="mm")
    y+=284
bottom(img,mini=True,active=0)
img.save(f"{OUT}/01-home.png")

# ---- Album ----
img=Image.new("RGB",(W,H),BG); d=ImageDraw.Draw(img); status(d)
text(d,(64,150),"‹ 返回",46,INK)
cover(img,[64,250,376,562],(255,170,120),(200,70,30),"奉")
d=ImageDraw.Draw(img)
text(d,(420,270),"大奉打更人",68,INK)
text(d,(420,366),"头陀渊领衔多人有声剧",42,SUB)
text(d,(420,436),"▶ 108亿 · 1876集 · 连载中",42,SUB)
rr(d,[420,492,760,592],50,fill=ACC); text(d,(590,542),"▶ 播放全部",44,(255,255,255),anchor="mm")
text(d,(64,640),"许七安睁开眼，身处牢狱，三日后流放边陲……",42,SUB)
text(d,(64,706),"这个世界有儒、有道、有佛、有妖，有术士。",42,SUB)
text(d,(64,812),"节目",54,INK)
rr(d,[W-330,796,W-64,892],48,fill=(233,233,238)); text(d,(W-197,844),"正序 ⇅",40,INK,anchor="mm")
tracks=[("第 1 集 · 牢狱之灾","18:24 · ▶ 920万"),("第 2 集 · 妖物","19:02 · ▶ 880万"),
("第 3 集 · 税银案","17:46 · ▶ 851万"),("第 128 集 · 夜探听屿","21:10 · ▶ 640万"),
("第 129 集 · 司天监","20:33 · ▶ 612万"),("第 130 集 · 打更人","19:58 · ▶ 598万")]
y=940
for i,(t,m) in enumerate(tracks):
    if i==3: rr(d,[44,y-14,W-44,y+150],44,fill=(255,233,224))
    text(d,(96,y+58),"♪" if i==3 else str(i+1 if i<3 else 128+i-3),44,ACC if i==3 else SUB,anchor="mm")
    text(d,(176,y+18),t,48,ACC if i==3 else INK)
    text(d,(176,y+88),m,38,SUB)
    y+=176
bottom(img,mini=True,active=0)
img.save(f"{OUT}/02-album.png")

# ---- Player ----
img=Image.new("RGB",(W,H),BG)
cover(img,[-200,-200,W+200,H+200],(255,190,150),(220,90,50),"")
img=img.filter(ImageFilter.GaussianBlur(90))
ov=Image.new("RGBA",(W,H),(255,255,255,90)); img=Image.alpha_composite(img.convert("RGBA"),ov).convert("RGB")
d=ImageDraw.Draw(img); status(d)
d.line([(52,172),(80,200),(108,172)],fill=INK,width=8)
text(d,(W//2,190),"大奉打更人",44,SUB,anchor="mm")
cover(img,[140,330,W-140,1130],(255,170,120),(200,70,30),"奉")
d=ImageDraw.Draw(img)
text(d,(W//2,1230),"第 128 集 · 夜探听屿",62,INK,anchor="ma")
text(d,(W//2,1330),"头陀渊领衔多人有声剧",44,SUB,anchor="ma")
# progress
rr(d,[90,1500,W-90,1516],8,fill=(215,215,222)); rr(d,[90,1500,620,1516],8,fill=ACC)
d.ellipse([596,1484,644,1532],fill=ACC)
text(d,(90,1550),"08:42",38,SUB); text(d,(W-90,1550),"21:10",38,SUB,anchor="ra")
# controls
d.rectangle([168,1718,184,1802],fill=INK); d.polygon([(262,1718),(262,1802),(196,1760)],fill=INK)
d.rectangle([W-184,1718,W-168,1802],fill=INK); d.polygon([(W-262,1718),(W-262,1802),(W-196,1760)],fill=INK)
d.ellipse([W//2-118,1642,W//2+118,1878],fill=INK); d.rectangle([W//2-42,1708,W//2-14,1812],fill=(255,255,255)); d.rectangle([W//2+14,1708,W//2+42,1812],fill=(255,255,255))
pills=["1.0× 倍速","−15s","+15s","定时"]
x=90
for p in pills:
    wdt=70+len(p)*40
    d=glass(img,[x,1990,x+wdt,2106],58); text(d,(x+wdt//2,2048),p,42,INK,anchor="mm"); x+=wdt+30
img.save(f"{OUT}/03-player.png")
print("mockups done")

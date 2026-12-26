#!/usr/bin/env python3
"""听屿美化 v3 效果图（不改 App 代码）：真封面感大卡横滑/频道图标/榜单、
我的页 VIP 渐变卡+历史封面、播放页封面模糊。HyperOS + Miuix 玻璃模拟。"""
from PIL import Image, ImageDraw, ImageFont, ImageFilter, ImageEnhance
import math, os
OUT=os.path.expanduser("~/workspace/projects/ximalaya-client/mockups"); os.makedirs(OUT,exist_ok=True)
W,H=1080,2400; PAGE=60
REG="/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"; BOLD="/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc"
def F(s,b=False): return ImageFont.truetype(BOLD if b else REG,s,index=3)
BG=(242,243,246);INK=(25,27,31);SUB=(112,117,128);TER=(166,171,181);ACC=(244,90,42);ACCD=(214,66,24);SOFT=(255,234,226);CHIP=(233,234,238);CARD=(255,255,255)
def rr(d,box,r,fill=None,outline=None,width=1): d.rounded_rectangle(box,radius=r,fill=fill,outline=outline,width=width)
def tx(d,xy,s,sz,c=INK,anchor="la",b=False): d.text(xy,s,font=F(sz,b),fill=c,anchor=anchor)
def grad(size,c1,c2,diag=True):
    w,h=size; im=Image.new("RGB",size); px=im.load()
    for y in range(h):
        for x in range(w):
            t=((x+y)/(w+h)) if diag else y/max(h-1,1)
            px[x,y]=tuple(int(c1[i]+(c2[i]-c1[i])*t) for i in range(3))
    return im
def paste_round(img,art,box,r):
    w,h=box[2]-box[0],box[3]-box[1]; art=art.resize((w,h))
    m=Image.new("L",(w,h),0); ImageDraw.Draw(m).rounded_rectangle([0,0,w,h],radius=r,fill=255)
    img.paste(art,(box[0],box[1]),m)
    ImageDraw.Draw(img,"RGBA").rounded_rectangle(box,radius=r,outline=(0,0,0,18),width=2)
def shadow(img,box,r,alpha=34,blur=30,dy=16):
    sh=Image.new("RGBA",(W,H),(0,0,0,0)); ImageDraw.Draw(sh).rounded_rectangle([box[0],box[1]+dy,box[2],box[3]+dy],radius=r,fill=(42,46,58,alpha))
    base=img.convert("RGBA"); img.paste(Image.alpha_composite(base,sh.filter(ImageFilter.GaussianBlur(blur))).convert("RGB"),(0,0))
def glass(img,box,r=90,tint=128,blur=42):
    shadow(img,box,r,40,34,18); reg=img.crop(box).filter(ImageFilter.GaussianBlur(blur))
    reg=ImageEnhance.Color(reg).enhance(1.18); reg=Image.blend(reg,Image.new("RGB",reg.size,(255,255,255)),tint/255)
    m=Image.new("L",reg.size,0); ImageDraw.Draw(m).rounded_rectangle([0,0,reg.size[0],reg.size[1]],radius=r,fill=255)
    img.paste(reg,(box[0],box[1]),m); d=ImageDraw.Draw(img,"RGBA")
    d.rounded_rectangle(box,radius=r,outline=(255,255,255,150),width=2)
    d.arc([box[0]+6,box[1]+3,box[2]-6,box[1]+(box[3]-box[1])*2-3],195,345,fill=(255,255,255,95),width=3)
    return ImageDraw.Draw(img)
def status(d,t="00:32"):
    tx(d,(PAGE,50),t,40,INK,b=True)
    for i in range(4): rr(d,[W-252+i*26,88-i*9,W-238+i*26,94],4,fill=INK)
    rr(d,[W-130,62,W-PAGE,94],10,outline=INK,width=3); rr(d,[W-124,68,W-88,88],6,fill=INK)

# ---- 封面美术（模拟真封面：插画感渐变+地景+书名排版）----
def cover_ming(w=760,h=760):
    im=grad((w,h),(246,232,205),(222,196,155),False); d=ImageDraw.Draw(im,"RGBA")
    d.ellipse([w*.58,-h*.18,w*1.15,h*.38],fill=(196,62,38,235))          # 朱红日
    for i,(yy,c) in enumerate([(0.62,(120,96,70,160)),(0.72,(88,70,54,190)),(0.84,(52,44,40,230))]):
        pts=[(0,h)]+[(w*k/8,h*yy-abs(math.sin(k*1.7+i))*h*.07) for k in range(9)]+[(w,h)]
        d.polygon(pts,fill=c)
    tx(d,(w*.09,h*.08),"明朝",int(w*.17),(40,32,28),b=True); tx(d,(w*.09,h*.08+w*.19),"那些事儿",int(w*.17),(40,32,28),b=True)
    rr(d,[w*.09,h*.50,w*.09+int(w*.30),h*.50+6],3,fill=(196,62,38))
    tx(d,(w*.09,h*.53),"当年明月 著 · 王更新 播讲",int(w*.045),(90,74,58))
    return im
def cover_night(w=760,h=760):
    im=grad((w,h),(24,34,64),(8,12,30)); d=ImageDraw.Draw(im,"RGBA")
    import random; random.seed(7)
    for _ in range(90):
        x,y,r=random.random()*w,random.random()*h*.7,random.choice([2,3,4]); d.ellipse([x-r,y-r,x+r,y+r],fill=(255,240,200,200))
    d.ellipse([w*.62,h*.06,w*.92,h*.36],fill=(245,230,190,255)); d.ellipse([w*.70,h*.03,w*.98,h*.33],fill=(20,30,58,255))
    for i in range(7):  # 屋脊剪影
        x=w*i/7; d.polygon([(x,h),(x,h*.78-((i*37)%50)),(x+w*.09,h*.70-((i*37)%50)),(x+w*.16,h*.78-((i*37)%50)),(x+w*.16,h)],fill=(10,14,28,255))
    for i in range(14):
        x,y=w*(.06+.06*i),h*(.82+.05*((i*29)%3)); rr(d,[x,y,x+16,y+22],3,fill=(255,190,90,235))
    tx(d,(w*.08,h*.10),"大奉",int(w*.18),(245,238,220),b=True); tx(d,(w*.08,h*.10+w*.20),"打更人",int(w*.18),(245,238,220),b=True)
    tx(d,(w*.08,h*.52),"头陀渊领衔 · 多人有声剧",int(w*.045),(200,205,225))
    return im
def cover_xiang(w=760,h=760):
    im=grad((w,h),(255,176,92),(214,72,32)); d=ImageDraw.Draw(im,"RGBA")
    for i in range(6): d.ellipse([-w*.2+i*40,h*.55+i*30,w*.55+i*40,h*1.15+i*30],outline=(255,255,255,60),width=10)
    d.ellipse([w*.55,h*.10,w*.95,h*.50],fill=(255,255,255,36))
    tx(d,(w*.09,h*.12),"尹笑声",int(w*.16),(255,255,255),b=True); tx(d,(w*.09,h*.12+w*.185),"专辑",int(w*.16),(255,255,255),b=True)
    tx(d,(w*.09,h*.54),"评书相声大全 · 经典段子",int(w*.047),(255,240,228))
    return im
def cover_santi(w=760,h=760):
    im=grad((w,h),(18,22,52),(66,40,110)); d=ImageDraw.Draw(im,"RGBA")
    for cx,cy,r,c in [(.30,.34,.20,(255,190,90)),(.62,.24,.12,(140,200,255)),(.72,.52,.09,(255,120,90))]:
        d.ellipse([w*(cx-r),h*(cy-r),w*(cx+r),h*(cy+r)],fill=c+(255,))
        d.ellipse([w*(cx-r*.55),h*(cy-r*1.15),w*(cx+r*.55),h*(cy-r*.55)],fill=(255,255,255,70))
    tx(d,(w*.08,h*.68),"三体全集",int(w*.15),(255,255,255),b=True)
    tx(d,(w*.08,h*.86),"云天明讲故事",int(w*.047),(210,215,240))
    return im
COVERS={"ming":cover_ming,"night":cover_night,"xiang":cover_xiang,"santi":cover_santi}

def icon_home(d,cx,cy,col,s=30):
    d.line([(cx-s,cy+2),(cx,cy-s),(cx+s,cy+2)],fill=col,width=7,joint="curve")
    d.line([(cx-s+8,cy-6),(cx-s+8,cy+s-4),(cx+s-8,cy+s-4),(cx+s-8,cy-6)],fill=col,width=7,joint="curve")
def icon_heart(d,cx,cy,col,s=28):
    pts=[(cx+16*math.sin(t)**3*s/17,cy-(13*math.cos(t)-5*math.cos(2*t)-2*math.cos(3*t)-math.cos(4*t))*s/17) for t in [i/60*2*math.pi for i in range(61)]]
    d.line(pts,fill=col,width=7,joint="curve")
def icon_person(d,cx,cy,col,s=28):
    d.ellipse([cx-13,cy-s,cx+13,cy-s+26],outline=col,width=7); d.arc([cx-s,cy-2,cx+s,cy+s+22],180,360,fill=col,width=7)
def play_tri(d,cx,cy,s,col=(255,255,255)): d.polygon([(cx-s*.55,cy-s),(cx-s*.55,cy+s),(cx+s*.95,cy)],fill=col)
def bottom(img,active,mini=True):
    if mini:
        box=[42,H-436,W-42,H-262]; glass(img,box,90)
        paste_round(img,cover_ming(300,300),[84,H-416,208,H-292],36); d=ImageDraw.Draw(img)
        tx(d,(238,H-404),"明朝那些事儿 第16集",45,INK,b=True); tx(d,(238,H-342),"上次听到 12:36 · 继续播放",37,SUB)
        rr(d,[84,H-282,W-84,H-273],5,fill=(222,224,230)); rr(d,[84,H-282,84+int((W-168)*.38),H-273],5,fill=ACC)
        d.ellipse([W-198,H-412,W-66,H-280],fill=INK); play_tri(d,W-132,H-346,30)
    box=[42,H-236,W-42,H-56]; d=glass(img,box,90)
    for i,(fn,lb) in enumerate([(icon_home,"首页"),(icon_heart,"订阅"),(icon_person,"我的")]):
        cx=W//6+i*(W//3)
        if i==active: rr(d,[cx-108,H-214,cx+108,H-78],68,fill=SOFT)
        col=ACC if i==active else SUB; fn(d,cx,H-176,col); tx(d,(cx,H-128),lb,34,col,anchor="ma",b=i==active)

# ================= 首页 v3 =================
img=Image.new("RGB",(W,H),BG); d=ImageDraw.Draw(img); status(d)
tx(d,(PAGE,150),"听屿",92,INK,b=True)
tx(d,(W-PAGE,196),"晚上好，继续听明朝",38,SUB,anchor="ra")
d=glass(img,[PAGE,300,W-PAGE,416],58,tint=195,blur=28)
d.ellipse([PAGE+42,332,PAGE+92,382],outline=TER,width=6); d.line([PAGE+84,374,PAGE+110,400],fill=TER,width=7)
tx(d,(PAGE+138,358),"搜索专辑、声音、主播",44,TER,anchor="lm")
# 频道（带图标）
channels=[("推荐","star"),("有声书","book"),("相声评书","mic"),("音乐","note"),("历史","clock")]
x=PAGE
for i,(name,ic) in enumerate(channels):
    wdt=118+len(name)*44
    if i==0: shadow(img,[x,452,x+wdt,552],50,36,22,10); d=ImageDraw.Draw(img)
    rr(d,[x,452,x+wdt,552],50,fill=INK if i==0 else CHIP)
    cx,cy=x+52,502; col=(255,255,255) if i==0 else ACC
    if ic=="star": d.polygon([(cx,cy-24),(cx+7,cy-8),(cx+24,cy-7),(cx+11,cy+4),(cx+15,cy+22),(cx,cy+12),(cx-15,cy+22),(cx-11,cy+4),(cx-24,cy-7),(cx-7,cy-8)],fill=col)
    elif ic=="book": rr(d,[cx-20,cy-24,cx+20,cy+24],6,outline=col,width=6); d.line([cx,cy-24,cx,cy+24],fill=col,width=5)
    elif ic=="mic": rr(d,[cx-11,cy-26,cx+11,cy+8],11,fill=col); d.arc([cx-22,cy-14,cx+22,cy+24],0,180,fill=col,width=6); d.line([cx,cy+24,cx,cy+32],fill=col,width=6)
    elif ic=="note": d.line([cx+14,cy-26,cx+14,cy+16],fill=col,width=6); d.polygon([(cx+14,cy-26),(cx-14,cy-16),(cx-14,cy-2),(cx+14,cy-12)],fill=col); d.ellipse([cx-24,cy+8,cx+2,cy+28],fill=col)
    else: d.ellipse([cx-24,cy-24,cx+24,cy+24],outline=col,width=6); d.line([cx,cy,cx,cy-14],fill=col,width=6); d.line([cx,cy,cx+11,cy+6],fill=col,width=6)
    tx(d,(x+86,502),name,42,(255,255,255) if i==0 else INK,anchor="lm",b=i==0); x+=wdt+22
# 大卡横滑：主卡 + 右侧露头
tx(d,(PAGE,606),"为你精选",50,INK,b=True); tx(d,(W-PAGE,620),"左右滑换一本",36,TER,anchor="ra")
shadow(img,[PAGE,686,PAGE+700,1330],72,54,40,20)
paste_round(img,cover_ming(),[PAGE,686,PAGE+700,1330],72)
# 卡内底部玻璃信息条
d=glass(img,[PAGE+28,1150,PAGE+672,1302],56,tint=120,blur=36)
tx(d,(PAGE+64,1176),"明朝那些事儿",46,INK,b=True); tx(d,(PAGE+64,1240),"王更新播讲 · 15.5亿播放",36,SUB)
d.ellipse([PAGE+556,1182,PAGE+648,1274],fill=ACC); play_tri(d,PAGE+602,1228,26)
# 下一张露头
shadow(img,[PAGE+736,726,W+120,1290],72,40,36,18)
paste_round(img,cover_night(),[PAGE+736,726,W+120,1290],72)
d=ImageDraw.Draw(img)
for i in range(4):
    cx=W//2-54+i*36; rr(d,[cx-(22 if i==0 else 9),1368,cx+(22 if i==0 else 9),1386],9,fill=ACC if i==0 else (205,208,215))
# 榜单卡
tx(d,(PAGE,1432),"热播榜",50,INK,b=True); tx(d,(W-PAGE,1446),"本周",36,TER,anchor="ra")
shadow(img,[PAGE,1512,W-PAGE,1900],66,18,26,10); d=ImageDraw.Draw(img)
rr(d,[PAGE,1512,W-PAGE,1900],66,fill=CARD); d.rounded_rectangle([PAGE,1512,W-PAGE,1900],radius=66,outline=(235,236,240),width=2)
ranks=[("1","大奉打更人","108亿播放","night"),("2","三体全集","9.2亿播放","santi"),("3","尹笑声专辑","205.3万播放","xiang")]
y=1542
for num,title,meta,key in ranks:
    tx(d,(PAGE+52,y+44),num,58,ACC if num=="1" else TER,anchor="mm",b=True)
    paste_round(img,COVERS[key](300,300),[PAGE+108,y,PAGE+216,y+108],30); d=ImageDraw.Draw(img)
    tx(d,(PAGE+252,y+14),title,44,INK,b=True); tx(d,(PAGE+252,y+72),meta,35,SUB)
    if num!="3": d.line([PAGE+252,y+124,W-PAGE-44,y+124],fill=(242,243,246),width=2)
    y+=128
bottom(img,0,mini=True)
img.save(f"{OUT}/v3-01-home.png")

# ================= 我的 v3 =================
img=Image.new("RGB",(W,H),BG); d=ImageDraw.Draw(img); status(d)
tx(d,(PAGE,150),"我的",92,INK,b=True)
# VIP 渐变卡
shadow(img,[PAGE,296,W-PAGE,756],76,64,42,22)
vip=grad((W-2*PAGE,460),(58,42,38),(196,72,36)); vd=ImageDraw.Draw(vip,"RGBA")
vd.ellipse([560,-220,1080,300],fill=(255,170,90,70)); vd.ellipse([700,-140,1040,200],outline=(255,255,255,50),width=3)

paste_round(img,vip,[PAGE,296,W-PAGE,756],76); d=ImageDraw.Draw(img,"RGBA")
# 头像（真头像感插画）
av=grad((220,220),(255,214,170),(244,130,80)); ad=ImageDraw.Draw(av,"RGBA")
ad.ellipse([62,34,158,130],fill=(255,244,230,255)); ad.ellipse([30,132,190,250],fill=(255,244,230,255))
ad.pieslice([58,26,162,110],180,360,fill=(70,48,40,255))
m=Image.new("L",(220,220),0); ImageDraw.Draw(m).ellipse([0,0,220,220],fill=255)
img.paste(av,(PAGE+52,352),m); d=ImageDraw.Draw(img,"RGBA"); d.ellipse([PAGE+52,352,PAGE+272,572],outline=(255,255,255,190),width=5)
tx(d,(PAGE+312,372),"听友501259407",50,(255,255,255),b=True)
rr(d,[PAGE+312,446,PAGE+452,510],32,fill=(255,196,64)); tx(d,(PAGE+382,478),"VIP",36,(90,52,10),anchor="mm",b=True)
tx(d,(PAGE+476,478),"畅听全站 · 有效期内",36,(255,226,205),anchor="lm")
for i,(n,lb) in enumerate([("0","订阅"),("0","喜欢"),("2","关注"),("6","历史")]):
    cx=PAGE+130+i*216; tx(d,(cx,606),n,54,(255,255,255),anchor="ma",b=True); tx(d,(cx,676),lb,34,(255,220,198),anchor="ma")
# 继续收听
tx(d,(PAGE,836),"继续收听",50,INK,b=True); tx(d,(W-PAGE,850),"云端同步",36,TER,anchor="ra")
shadow(img,[PAGE,916,W-PAGE,1168],66,20,28,12); d=ImageDraw.Draw(img)
rr(d,[PAGE,916,W-PAGE,1168],66,fill=CARD)
paste_round(img,cover_ming(400,400),[PAGE+36,952,PAGE+216,1132],42); d=ImageDraw.Draw(img)
tx(d,(PAGE+258,962),"明朝那些事儿 第16集",46,INK,b=True)
tx(d,(PAGE+258,1028),"昨天 · 上次听到 12:36 / 24:10",37,SUB)
rr(d,[PAGE+258,1096,W-PAGE-150,1112],8,fill=(233,234,238)); rr(d,[PAGE+258,1096,PAGE+258+int((W-2*PAGE-408)*.52),1112],8,fill=ACC)
d.ellipse([W-PAGE-126,1006,W-PAGE-42,1090],fill=INK); play_tri(d,W-PAGE-84,1048,24)
# 历史封面墙
tx(d,(PAGE,1248),"收听历史",50,INK,b=True); tx(d,(W-PAGE,1262),"全部 6 条 ›",36,TER,anchor="ra")
hist=[("ming","第16集","昨天"),("night","第128集","昨天"),("santi","第42集","更早"),("xiang","经典段子","更早")]
x=PAGE
for key,ep,when in hist:
    shadow(img,[x,1328,x+216,1544],44,26,24,10)
    paste_round(img,COVERS[key](432,432),[x,1328,x+216,1544],44); d=ImageDraw.Draw(img)
    tx(d,(x,1564),ep,38,INK,b=True); tx(d,(x,1616),when,33,TER); x+=216+32
# 关注主播
tx(d,(PAGE,1716),"关注的主播",50,INK,b=True)
shadow(img,[PAGE,1796,W-PAGE,2036],66,16,24,10); d=ImageDraw.Draw(img)
rr(d,[PAGE,1796,W-PAGE,2036],66,fill=CARD)
for i,(ch,name,meta) in enumerate([("听","喜马社区","21个专辑 · 2.5亿粉丝"),("头","喜马头条","1300个专辑 · 2.4亿粉丝")]):
    y=1826+i*108
    rr(d,[PAGE+36,y,PAGE+124,y+88],28,fill=ACC); tx(d,(PAGE+80,y+44),ch,44,(255,255,255),anchor="mm",b=True)
    tx(d,(PAGE+160,y+6),name,42,INK,b=True); tx(d,(PAGE+160,y+56),meta,33,SUB)
    if i==0: d.line([PAGE+160,y+100,W-PAGE-44,y+100],fill=(242,243,246),width=2)
bottom(img,2,mini=False)
img.save(f"{OUT}/v3-02-mine.png")

# ================= 播放 v3 =================
base=cover_ming(1200,1200).resize((W+400,H+400)).crop((200,200,200+W,200+H))
img=base.filter(ImageFilter.GaussianBlur(90)); img=ImageEnhance.Color(img).enhance(1.15)
gradm=Image.new("L",(1,H))
for yy in range(H): gradm.putpixel((0,yy),int(70+(238-70)*((yy/H)**1.5)))
img=Image.composite(Image.new("RGB",(W,H),(252,248,242)),img,gradm.resize((W,H)))
d=ImageDraw.Draw(img); status(d)
d=glass(img,[PAGE,140,PAGE+120,260],60,tint=170,blur=30)
d.line([(PAGE+36,186),(PAGE+60,214),(PAGE+84,186)],fill=INK,width=8,joint="curve")
label="明朝那些事儿"; wdt=88+len(label)*40
d=glass(img,[(W-wdt)//2,152,(W+wdt)//2,248],48,tint=170,blur=30); tx(d,(W//2,200),label,40,SUB,anchor="mm")
shadow(img,[108,330,W-108,330+(W-216)],96,70,48,26)
paste_round(img,cover_ming(),[108,330,W-108,330+(W-216)],96); d=ImageDraw.Draw(img)
cy=330+(W-216)
tx(d,(W//2,cy+56),"第 16 集 · 洪武大帝的崛起",58,INK,anchor="ma",b=True)
tx(d,(W//2,cy+146),"当年明月 著 · 王更新 播讲",42,SUB,anchor="ma")
# 声波进度
py=cy+282; import random; random.seed(16)
for i in range(56):
    x=90+i*((W-180)/56); hh=18+abs(math.sin(i*.7))*54+((i*37)%22)
    rr(d,[x,py+44-hh/2,x+9,py+44+hh/2],5,fill=ACC if i<29 else (214,208,198))
tx(d,(90,py+112),"12:36",37,SUB); tx(d,(W-90,py+112),"24:10",37,TER,anchor="ra")
ctrl=py+252
for cx,nxt in [(216,False),(W-216,True)]:
    if nxt: d.polygon([(cx-52,ctrl-46),(cx-52,ctrl+46),(cx+34,ctrl)],fill=INK); rr(d,[cx+44,ctrl-46,cx+62,ctrl+46],9,fill=INK)
    else: d.polygon([(cx+52,ctrl-46),(cx+52,ctrl+46),(cx-34,ctrl)],fill=INK); rr(d,[cx-62,ctrl-46,cx-44,ctrl+46],9,fill=INK)
shadow(img,[W//2-117,ctrl-117,W//2+117,ctrl+117],117,60,38,20); d=ImageDraw.Draw(img)
d.ellipse([W//2-117,ctrl-117,W//2+117,ctrl+117],fill=INK)
rr(d,[W//2-44,ctrl-52,W//2-14,ctrl+52],14,fill=(255,255,255)); rr(d,[W//2+14,ctrl-52,W//2+44,ctrl+52],14,fill=(255,255,255))
pills=["1.0× 倍速","−15s","+15s","定时"]; widths=[58+len(p)*34 for p in pills]; total=sum(widths)+26*3; x=(W-total)//2; pill_y=ctrl+268
for p,wdt in zip(pills,widths):
    d=glass(img,[x,pill_y,x+wdt,pill_y+112],56,tint=185,blur=34); tx(d,(x+wdt//2,pill_y+56),p,38,INK,anchor="mm"); x+=wdt+26
img.save(f"{OUT}/v3-03-player.png")
print("v3 mockups done")

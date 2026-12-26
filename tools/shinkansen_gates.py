"""Rebuild the two platform gate atlases, inventory art and empty BER models.

Run with Python and Pillow. All legends, metal finishes and linework are drawn
here. The coordinates in atlas() are shared with ShinkansenGateRenderer.
"""
import json
from functools import lru_cache
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw, ImageFont

PROJECT = Path(__file__).resolve().parents[1]
ROOT = PROJECT / "src/main/resources/assets/create_real_trains"
INK, WHITE, AMBER, STOP = "#17212b", "#fafafa", "#ffce21", "#ce382b"


@lru_cache(None)
def font(size):
    return ImageFont.truetype(str(PROJECT / "web/screens/shared/fonts/noto-sans-jp-bold.ttf"), size)


def text(d, x, y, label, size, colour=INK):
    d.text((x,y), label, fill=colour, font=font(size), anchor="mm")


def finish(w, h, j, shade=0):
    """Directionally brushed stainless for the Central case, satin paint for East."""
    im = Image.new("RGB",(w,h))
    rng = Random((w<<16)+h)
    pixels = im.load()
    for x in range(w):
        p = x/w
        sky = (1-abs(.33-p)*2.3)*21 + max(0,1-abs(.88-p)*9)*20
        stripe = rng.randrange(-6,7) if j else 0
        light = (165+sky+stripe if j else 213+sky*.32)+shade
        for y in range(h):
            v = max(0,min(245,int(light+10-19*y/h+rng.randrange(-2,3))))
            pixels[x,y] = (v,v+4,v+6 if j else v+5)
    return im


def screw(d,x,y,r=4):
    d.ellipse((x-r,y-r,x+r,y+r), fill="#65737b", outline="#edf3f3")
    d.line((x-r+2,y+1,x+r-2,y-1),fill="#35444e",width=2)


def forbidden(d,x,y,r):
    d.ellipse((x-r,y-r,x+r,y+r),WHITE)
    d.rectangle((x-r//2,y+1,x+r//2,y+4),INK)
    d.ellipse((x-r//3,y-r//2,x,y-r//6),INK)
    d.line((x-r//4,y-r//6,x+r//4,y+r//4),fill=INK,width=max(2,r//5))
    d.ellipse((x-r,y-r,x+r,y+r),outline=STOP,width=max(3,r//6))
    d.line((x-r*.7,y-r*.7,x+r*.7,y+r*.7),fill=STOP,width=max(3,r//6))


def caution(d,x,y):
    d.rounded_rectangle((x,y,x+230,y+48),5,AMBER,INK,2)
    d.polygon([(x+7,y+40),(x+24,y+6),(x+41,y+40)],outline=INK,width=3)
    text(d,x+24,y+29,"!",20)
    text(d,x+136,y+14,"CAUTION",16)
    text(d,x+136,y+33,"動く扉にご注意ください",15)


def hand(d,x,y):
    d.ellipse((x-30,y-30,x+30,y+30),WHITE,outline=STOP,width=5)
    for i,offset in enumerate((8,3,4,10)):
        k=x-11+i*6
        d.rounded_rectangle((k,y-23+offset,k+4,y+8),2,INK)
    d.polygon([(x-11,y+1),(x+11,y+1),(x+9,y+13),(x+6,y+19),
               (x-6,y+19),(x-9,y+11),(x-18,y+2),(x-17,y-2)],INK)
    d.line((x-21,y-21,x+21,y+21),fill=STOP,width=5)


def housing(j, passenger):
    im = finish(384,400,j)
    d = ImageDraw.Draw(im)
    d.rectangle((0,0,383,399),outline="#737d82",width=2)
    d.rectangle((3,3,380,396),outline="#e2e7eb",width=2)
    d.line((8,3,8,398),fill="#677075",width=2)
    d.line((374,3,374,398),fill="#62737a",width=2)
    for x in (19,364):
        for y in (17,196,381):
            screw(d,x,y)
    if passenger:
        # The last identified car selects the two-digit field.
        if j:
            d.rounded_rectangle((24,20,260,176),5,fill="#d5d9d9",outline="#8b9499")
            d.line((55,33,55,156),fill=INK,width=5)
            d.polygon([(66,91),(104,48),(104,70),(130,70),(130,112),(104,112),(104,134)],INK)
            text(d,177,147,"号車  Car",18)
            caution(d,25,199)
        else:
            d.rectangle((25,82,126,249),fill=WHITE,outline="#8b9499")
            for i,msg in enumerate(("立入禁止","手をはさむ","もたれない","足元注意")):
                forbidden(d,44,104+i*41,13)
                text(d,89,104+i*41,msg,12)
            d.rectangle((135,128,262,202),fill="#eef1f1",outline="#888f90")
            d.polygon([(140,155),(163,143),(163,167)],INK)
            text(d,240,155,"号車",15)
            text(d,199,188,"Car No.",13)
            d.rectangle((135,211,262,245),fill=WHITE)
            text(d,199,227,"東北新幹線",16,"#167254")
        d.rounded_rectangle((276,23,349,190),4,"#788388",outline="#dce0df",width=2)
        d.rectangle((283,31,342,182),fill="#364452")
        for x in (290,335):
            for y in (37,176):
                screw(d,x,y,3)
        text(d,313,54,"取 扱",11,WHITE)
        text(d,313,168,"STAFF",9,WHITE)
        d.line((26,268,358,268),fill="#7b868c",width=2)
        d.line((26,271,358,271),fill="#e6e9e9",width=2)
        # Door motor service hatch, keyed fastener, recessed handles.
        d.rounded_rectangle((29,290,354,377),6,outline="#7e888e",width=2)
        for x in (49,266):
            d.rounded_rectangle((x,325,x+67,341),4,"#6d797e",outline="#e5e8e8",width=2)
            d.line((x+6,331,x+61,331),fill="#394951",width=4)
        screw(d,192,309,7)
        d.rectangle((151,346,234,364),fill="#76868d")
        text(d,193,355,"TC   01" if j else "ST   02",11,WHITE)
    else:
        for yy in (30,206):
            d.rounded_rectangle((22,yy,355,yy+161),4,outline="#687981",width=2)
            d.line((24,yy+3,352,yy+3),fill="#e5ebee",width=2)
            for x in (36,341):
                for y in (yy+17,yy+144):
                    screw(d,x,y)
            for y in (yy+28,yy+124):
                d.rounded_rectangle((316,y,352,y+13),2,fill="#727e83",outline="#e4eaee")
        d.rectangle((69,58,253,111),fill="#42515b")
        text(d,161,74,"ホーム可動柵",18,WHITE)
        text(d,161,95,"PLATFORM GATE",13,WHITE)
        for row in range(6):
            for x in (52,176):
                y=247+row*12
                d.line((x,y,x+105,y),fill="#5f7077",width=4)
                d.line((x,y+3,x+105,y+3),fill="#e3e8eb",width=2)
    return im


def gate_plate(im,n):
    """Printed car number, direction marks and pictograms for each cabinet."""
    x,y=(512+126*((n-1)%4),416+126*((n-1)//4)) if n else (0,609)
    board=Image.new("RGB",(120,120),"#f8f9f8")
    d=ImageDraw.Draw(board)
    blue="#192e50"
    d.rectangle((0,0,119,119),outline="#545d62",width=2)
    text(d,60,9,"東海道新幹線",13,blue)
    d.rectangle((0,16,119,19),fill=blue)
    d.line((1,22,118,22),fill=blue)
    if n:
        text(d,40,45,str(n),47 if n<10 else 41,INK)
        text(d,92,47,"号車",16)
        text(d,92,60,"Car",10,blue)
    else:
        text(d,60,42,"乗車口",24,blue)
        text(d,60,61,"Boarding",12,blue)
    d.rectangle((0,70,119,73),fill=blue)
    text(d,60,79,"16両編成",11,blue)
    d.polygon([(9,79),(21,74),(21,84)],blue)
    d.polygon([(111,79),(99,74),(99,84)],blue)
    d.rectangle((0,86,119,119),fill=blue)
    for u in (20,59,98):
        d.rounded_rectangle((u-16,89,u+16,116),3,fill=WHITE)
    forbidden(d,20,102,12)
    d.ellipse((48,91,70,113),outline=STOP,width=2)
    d.line((54,110,58,98,63,106,65,93),fill=INK,width=3)
    d.line((50,94,67,110),fill=STOP,width=3)
    d.polygon([(86,112),(98,92),(110,112)],fill=AMBER,outline=INK,width=2)
    text(d,98,104,"!",12)
    im.paste(board,(x,y))


def central_atlas(im):
    # Keep the common tactile strip and the white texel at (1008,1008).
    # One atlas holds the painted and satin-steel installations together.
    im.paste("#fafafa",(0,0,1024,761))
    for grey in (False,True):
        for small in (False,True):
            w=128 if small else 384
            x0=(768+128*grey) if small else 384*grey
            plate=finish(w,400,True)
            pixels=plate.load()
            for x in range(w):
                p=x/w
                for y in range(400):
                    source=pixels[x,y][0]
                    if grey:
                        v=round(155+(source-169)*.19+7*(1-y/400))
                        color=(v,v,v+5)
                    else:
                        # Thin vertical reflections and faint warm floor bounce.
                        v=source+round(28*max(0,1-abs(p-.425)*33))-4
                        gold=round(19*(y/400)**4)
                        color=(v+gold,v+gold//2,v-3-gold//2)
                    pixels[x,y]=color
            pen=ImageDraw.Draw(plate)
            border=5 if small else 8
            pen.rectangle((border,4,w-border-1,395),outline="#79797a",width=2)
            pen.line((border+2,394,border+2,7,w-border-3,7),fill="#d1d1d2",width=2)
            if not small:
                pen.line((118,6,118,394),fill="#818181")
                pen.line((120,7,120,392),fill="#c1c1c3")
            for x in (border+12,w-18):
                for y in (21,376):
                    screw(pen,x,y,4)
            im.paste(plate,(x0,0))
    for n in range(17):
        gate_plate(im,n)
    d=ImageDraw.Draw(im)
    for y in (614,686):
        d.rounded_rectangle((128,y,453,y+65),4,AMBER,outline="#433621",width=2)
    text(d,183,632,"Watch",25)
    text(d,183,660,"Hands",25)
    hand(d,275,646)
    text(d,376,632,"はさまれ",26)
    text(d,376,659,"注 意",25)
    for x in (159,423):
        d.polygon([(x-22,740),(x,696),(x+22,740)],outline=INK,width=4)
        text(d,x,723,"!",25)
    text(d,291,702,"CAUTION",22)
    text(d,291,731,"扉の開閉にご注意",24)
    # Full-width swatches are cropped, never stretched, when retracting.
    for y,h,grey,lower in ((820,72,False,False),(898,112,False,True),(930,78,True,False)):
        strip=finish(480,h,True)
        px=strip.load()
        for j in range(h):
            t=j/(h-1)
            for i in range(480):
                v=px[i,j][0]
                if grey:
                    b=round(154+.15*(v-166)-12*t)
                    col=(b,b,b+3)
                else:
                    v+=round(20*max(0,1-abs(i/480-.39)*27)-6)
                    reflection=round(35*t*t) if lower else 0
                    col=(v+reflection,v+reflection//2,v-3-reflection//2)
                px[i,j]=col
        pen=ImageDraw.Draw(strip)
        pen.line((0,2,479,2),fill="#dadbd7",width=3)
        pen.line((0,h-2,479,h-2),fill="#676963",width=3)
        if lower:
            pen.line((0,55,479,55),fill="#353634",width=2)
            pen.line((0,57,479,57),fill="#cec9b9",width=1)
            pen.line((240,0,240,h-1),fill="#494841",width=2)
            for x in (13,226,253,466):
                screw(pen,x,102,2)
        im.paste(strip,(512 if grey else 0,y))


def atlas(j):
    im = Image.new("RGB",(1024,1024),WHITE)
    im.paste(housing(j,True),(0,0))
    im.paste(housing(j,False),(384,0))
    d = ImageDraw.Draw(im)
    for rear in (False,True):
        left=768+128*rear
        im.paste(finish(128,400,j,-3),(left,0))
        d.rounded_rectangle((left+4,5,left+123,394),5,outline="#697a83",width=2)
        d.rectangle((left+45,19,left+83,117),fill="#2c3840")
        for x in (left+13,left+114):
            for y in (18,382):
                screw(d,x,y)
        if rear:
            text(d,left+64,190,"線路側",17)
            d.rectangle((left+25,246,left+103,326),fill="#485861")
            for k in range(5):
                d.line((left+30,255+k*15,left+98,255+k*15),fill="#b6c0c2",width=5)
        else:
            forbidden(d,left+64,209,41)
            text(d,left+64,280,"立入禁止",21)
            text(d,left+64,305,"No entry",15)
    # Two short movable rails form one continuous band when closed.
    im.paste(finish(480,84,j,7),(0,410))
    d.rectangle((0,410,479,416),fill="#e1e6e9" if j else "#929ca1")
    d.rectangle((0,486,479,493),fill="#5c686e" if j else "#28363b")
    if j:
        d.rounded_rectangle((94,414,386,490),8,AMBER,outline=INK,width=2)
        text(d,155,435,"DO NOT",19)
        text(d,155,464,"TOUCH",20)
        hand(d,239,452)
        text(d,327,435,"まき込み",22)
        text(d,327,465,"注 意",23)
    else:
        d.rounded_rectangle((86,425,394,473),3,fill="#e6ebeb",outline="#899598")
        forbidden(d,115,449,19)
        text(d,256,438,"開閉中のドアにご注意ください",16)
        text(d,256,459,"Stand clear of moving doors",13)
    im.paste(finish(480,80,j,-12),(0,502))
    d.rectangle((0,502,479,507),fill="#dfe6e9")
    d.rectangle((0,574,479,581),fill="#454f55")
    for x in (11,465):
        screw(d,x,542)
    if not j:
        d.rectangle((0,524,479,537),fill="#505e64")
        d.rectangle((0,540,479,549),fill="#b3c0bd")
    # Plate used while a platform hasn't seen a train yet.
    text(d,58,660,"乗車口",33)
    text(d,58,697,"Boarding",20)
    for n in range(16):
        x,y=512+126*(n%4),416+126*(n//4)
        text(d,x+60,y+51,str(n+1),90 if n<9 else 78)
    # Digit backing matches the painted panel and should not show as a sticker.
    for x0,y0,x1,y1 in ((0,609,120,729),(512,416,1016,920)):
        c=(213,217,217) if j else (238,241,241)
        for y in range(y0,y1):
            for x in range(x0,x1):
                px=im.getpixel((x,y))
                if px[0]>24:
                    im.putpixel((x,y),tuple(round(a*b/250) for a,b in zip(px,c)))
    # Yellow sliding-door caution stripe with an inset guide line.
    d.rectangle((0,762,479,813),fill="#f5cd39")
    d.rectangle((0,805,479,810),fill="#e1ac27")
    for n in range(10):
        d.rounded_rectangle((4+48*n,771,46+48*n,795),3,fill="#d7a120")
        d.rounded_rectangle((4+48*n,769,46+48*n,791),3,fill="#ffe05d")
    if j:
        central_atlas(im)
    return im


def icon(j, sheet):
    """Oblique inventory view of the closed kit, with the post on the right."""
    im=Image.new("RGBA",(512,512))
    d=ImageDraw.Draw(im)
    def plate(x1,x2,y1,y2,col,trim="#606d77"):
        d.polygon([(x1,y1),(x2,y1),(x2,y2),(x1,y2)],col,outline=trim,width=3)
    plate(18,67,136,378,"#d4dcde")
    plate(58,67,145,366,"#273235")
    plate(67,316,160,192,"#bcc7ce")
    if j:
        for left in (69,193):
            for t in (192,266):
                plate(left,left+123,t,t+63,"#abd0ddb0","#57666a")
                d.polygon([(left+94,t+2),(left+117,t+2),(left+77,t+59),(left+55,t+59)],"#e0f3f8bd")
        plate(67,316,254,266,"#b0babb")
        for left,y in ((73,614),(201,686)):
            im.paste(sheet.crop((128,y,454,y+66)).resize((84,21),Image.Resampling.LANCZOS),(left,166))
    else:
        for x in (68,192):
            plate(x,x+122,189,329,"#87b7c6ac","#2a373f")
            d.polygon([(x+94,192),(x+120,192),(x+63,324),(x+28,324)],"#d6e1e5a3")
            d.line((x,300,x+121,300),fill="#e5f2f6",width=4)
    plate(67,316,328,357,"#aebdc4")
    plate(67,76 if j else 81,158,359,"#a4aba9" if j else "#2c3d47")
    plate(187,197,158,359,"#172326" if j else "#354953")
    plate(300,479,135,378,"#cbd3d5")
    im.paste(sheet.crop((0,0,384,400)).resize((172,228),Image.Resampling.LANCZOS),(303,141))
    if j:
        im.paste(sheet.crop((890,794,1010,914)).resize((42,74),Image.Resampling.LANCZOS),(317,155))
    else:
        text(d,391,229,"10",18)
    plate(292,307,153,368,"#5b656e")
    plate(302,470,366,378,"#6b757d")
    plate(22,61,150,161,"#cc7333")
    d.polygon([(479,135),(499,120),(499,361),(479,378)],"#6b7882")
    for x,z,y in ((18,67,136),(300,479,135)):
        d.polygon([(x,y),(x+18,y-15),(z+18,y-15),(z,y)],"#e7edef",outline="#536570",width=3)
    return im.transform(im.size,Image.Transform.AFFINE,(1,0,0,-.112,1,24),
                        Image.Resampling.BICUBIC).resize((128,128),Image.Resampling.LANCZOS)


def write(location, value):
    file=ROOT/location
    file.parent.mkdir(exist_ok=True, parents=True)
    if isinstance(value,Image.Image):
        value.save(file,compress_level=9)
    else:
        file.write_text(json.dumps(value,indent=2)+"\n",encoding="utf-8",newline="\n")


def main():
    for variant in ("e5","n700s"):
        name=variant+"_platform_gate"
        j=variant=="n700s"
        page=atlas(j)
        write("textures/block/"+name+".png",page)
        write("textures/item/"+name+".png",icon(j,page))
        write("blockstates/"+name+".json",{"variants":{"":{"model":"create_real_trains:block/"+name}}})
        write("models/block/"+name+".json",{"textures":{"particle":"minecraft:block/iron_block"},"elements":[]})
        write("models/item/"+name+".json",{"parent":"minecraft:item/generated",
                                              "textures":{"layer0":"create_real_trains:item/"+name}})


if __name__=="__main__":
    main()

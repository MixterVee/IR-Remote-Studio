#!/usr/bin/env python3
"""Bake rounded, illuminated material skins into the offline WebView asset."""
import base64, io, json, re, sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageEnhance

root=Path(__file__).resolve().parents[2]
p=Path(sys.argv[1]) if len(sys.argv)>1 else root/'android/app/src/main/assets/graphical_remote.html'
s=p.read_text(encoding='utf-8')
s=re.sub(r'/\* BEGIN BAKED SKINS \*/.*?/\* END BAKED SKINS \*/','',s,flags=re.S)
ids=[a['id'] for a in json.loads(re.search(r'const materialChoices=(\[[^\n]+\]);',s)[1]) if a['id']!='auto']
assert len(ids)==26
polished={'vintage-bakelite','smoked-glass','piano-black','pearlescent','black-marble','rose-gold','holographic-metal','copper','premium-aluminum','gunmetal-titanium','champagne-brass','black-aluminum'}
metal={'silver','black-aluminum','blue-steel','copper','titanium','champagne','premium-aluminum','gunmetal-titanium','champagne-brass','rose-gold','damascus-steel','holographic-metal','antique-bronze'}
matte={'leather','textured-rubber','slate-stone','gunmetal','dark-satin','titanium'}
light={'silver','titanium','champagne','rose-gold','pearlescent'}
def uri(img):
    b=io.BytesIO();img.save(b,format='WEBP',quality=88,method=4);return 'url("data:image/webp;base64,'+base64.b64encode(b.getvalue()).decode()+'")'
def tex(id):
    m=re.search(r'\.phone\[data-material="'+id+r'"\][^\n]*?--material-grain:url\("data:image/[^;]+;base64,([^"\n]+)"\)',s)
    assert m,id
    im=Image.open(io.BytesIO(base64.b64decode(m[1]))).convert('RGB')
    return ImageEnhance.Color(im).enhance(1.22 if id not in light else 1.06)


# A single non-periodic portrait surface for each material. Detail is generated
# in world coordinates, not from small repeating tiles or stretched button crops.
from PIL import ImageDraw, ImageFilter, ImageOps
W,H=720,1280
Y,X=np.mgrid[0:H,0:W].astype(np.float32)
XX=X/W; YY=Y/H
def field(rng,nx,ny):
    a=rng.random((ny,nx),dtype=np.float32)
    return np.asarray(Image.fromarray(a,mode='F').resize((W,H),Image.Resampling.BICUBIC))
def fbm(rng,scales):
    return sum(w*(field(rng,nx,ny)-.5) for nx,ny,w in scales)
def palette(v,stops):
    q=np.clip(np.nan_to_num(v,nan=.5,posinf=1,neginf=0),0,1)*(len(stops)-1)
    p=np.asarray([tuple(int(c[i:i+2],16) for i in (0,2,4)) for c in stops],dtype=np.float32)
    i=np.minimum(q.astype(np.int32),len(stops)-2)
    return p[i]*(1-(q-i))[...,None]+p[i+1]*(q-i)[...,None]
def image_rgb(a):
    if not np.isfinite(a).all(): raise ValueError('Non-finite material pixels')
    return Image.fromarray(np.uint8(np.clip(a,0,255)),'RGB')
def material_map(id,source,index):
    rng=np.random.default_rng(8719+index*713)
    macro=fbm(rng,[(3,4,.63),(7,9,.27),(14,22,.10)])
    fine=rng.normal(0,1,(H,W)).astype(np.float32)
    mid=fbm(rng,[(18,32,.55),(45,75,.30),(110,190,.15)])
    if id=='wood-grain':
        # Long irregular grain: growth-ring spacing is non-periodic and follows
        # slowly changing longitudinal fibres instead of parallel sine stripes.
        warp=fbm(rng,[(3,3,.72),(7,4,.20),(13,7,.08)])
        u=np.clip(XX+.10*warp+.026*np.sin(YY*3.4+XX*3)+.012*np.sin(YY*7.3+XX*4),0,1)
        coords=np.linspace(0,1,3600)
        spacing=np.cumsum(rng.uniform(.35,1.65,150)); spacing=(spacing-spacing[0])/(spacing[-1]-spacing[0])
        widths=rng.uniform(.0007,.004,150)
        trace=np.zeros_like(coords)
        for pos,wd,amp in zip(spacing,widths,rng.uniform(.12,.65,150)):
            trace-=amp*np.exp(-((coords-pos)/wd)**2)
        trace=np.clip(trace,-1.2,0)
        vessels=np.interp(u,coords,trace)
        stripe=field(rng,170,5)-.5
        drift=field(rng,27,4)-.5
        v=.57+.28*macro+.10*drift+.14*stripe+.20*vessels+.036*mid+.011*fine
        # Warm walnut with dark pores and broad tonal variation.
        v=np.clip(.56+(v-.56)*1.25,.08,.94)
        a=palette(v,['24150e','4c2c1c','805035','b18154','d1a774'])
    elif id=='vintage-bakelite':
        # Warm translucent resin with irregular swirls on multiple scales.
        n=fbm(rng,[(5,8,.67),(14,22,.27),(32,53,.14),(85,140,.05)])
        warp=field(rng,6,9)-.5
        veins=np.sin(YY*19+XX*9+21*n+4*warp)
        v=.48+.35*n+.19*macro+.035*veins+.045*mid+.009*fine
        a=palette(v,['210906','45170d','7c351b','a6552a','d58b52'])
    elif id=='leather':
        # Irregular cell boundaries from jittered Voronoi sites, not repeated dots.
        cell=10; gx=np.floor(X/cell).astype(int); gy=np.floor(Y/cell).astype(int)
        nh=int(np.ceil(H/cell))+5; nw=int(np.ceil(W/cell))+5
        jx=rng.uniform(.13,.87,(nh,nw)); jy=rng.uniform(.13,.87,(nh,nw))
        values=rng.random((nh,nw))
        first=np.full((H,W),np.inf,dtype=np.float32); second=first.copy()
        grain=np.zeros_like(first)
        for dy in (-1,0,1):
            for dx in (-1,0,1):
                ix=gx+dx+2; iy=gy+dy+2
                d=(X-(gx+dx+jx[iy,ix])*cell)**2+(Y-(gy+dy+jy[iy,ix])*cell)**2
                better=d<first
                second=np.where(better,first,np.minimum(second,d))
                grain=np.where(better,values[iy,ix],grain)
                first=np.minimum(first,d)
        dist=np.sqrt(second)-np.sqrt(first)
        crease=np.exp(-(dist/.70)**2)
        ridge=np.exp(-((dist-1.3)/.8)**2)
        pores=field(rng,230,380)-.5
        v=.63+.22*macro+.14*(grain-.5)-.22*crease+.095*ridge+.09*mid+.038*pores+.013*fine
        # Charcoal black leather with subtle warm relief, not tan upholstery.
        z=np.asarray(v,dtype=np.float64)
        z=(z-np.median(z))/max(.015,float(np.std(z)))
        lum=np.clip(69+15*z,29,116)
        a=np.stack((lum*1.035,lum,lum*.955),axis=-1)
    elif id=='textured-rubber':
        micro=field(rng,245,410)-.5
        pores=np.clip((micro-.13)*2.5,0,1)
        v=.58+.12*macro+.12*mid+.19*micro-.10*pores+.024*fine
        # Matte rubber is intentionally lower contrast than leather.
        z=np.asarray(v,dtype=np.float64)
        z=(z-np.median(z))/max(.015,float(np.std(z)))
        lum=np.clip(49+8*z,26,78)
        a=np.stack((lum*.96,lum,lum*1.025),axis=-1)
    elif id=='carbon-fibre':
        # Fine 2x2 twill bundles; filament relief and a broad directional sheen.
        u=(X+Y)/8.0; v=(X-Y)/8.0
        over=(np.mod(np.floor(u)-np.floor(v),4)<2)
        cross=np.where(over,np.mod(u,1),np.mod(v,1))
        along=np.where(over,v,u)
        profile=np.sqrt(np.maximum(0,np.sin(np.pi*cross)))
        filaments=.5+.5*np.cos(2*np.pi*(cross*4+.045*np.sin(along*.8)))
        seam=np.exp(-((cross-.04)/.09)**2)+np.exp(-((cross-.96)/.09)**2)
        z=.34+.25*profile+.12*over+.085*filaments-.095*seam+.12*macro+.014*fine
        # Map the relief directly to bounded, cool charcoal luminance.  The
        # twill repeats only as real weave does; broad lighting and fine noise
        # vary continuously across the full portrait surface.
        z=np.asarray(z,dtype=np.float64)
        z=(z-np.median(z))/max(.015,float(np.std(z)))
        lum=np.clip(72+17*z,29,125)
        a=np.stack((lum*.90,lum,lum*1.055),axis=-1)
    elif id=='forged-carbon':
        # Individually placed angular elongated chopped fibre bundles.
        im=image_rgb(palette(.39+.28*macro+.06*mid,['080b0d','182128','38434b','77848b']))
        draw=ImageDraw.Draw(im,'RGBA')
        for k in range(4200):
            x,y=rng.uniform(-25,W+25),rng.uniform(-25,H+25)
            length=rng.uniform(7,43); width=rng.uniform(2,8); angle=rng.uniform(0,np.pi*2)
            c,d=np.cos(angle),np.sin(angle); z=rng.uniform(24,110)
            def pt(a,b): return (x+a*c-b*d,y+a*d+b*c)
            poly=[pt(-length*.5,-width*.3),pt(-length*.38,-width*.55),pt(length*.5,-width*.22),pt(length*.42,width*.5),pt(-length*.48,width*.37)]
            draw.polygon(poly,fill=(int(z*.82),int(z*.93),int(z),int(rng.uniform(42,160))))
            if k%3==0: draw.line([pt(-length*.32,0),pt(length*.32,0)],fill=(118,133,143,46),width=1)
        a=np.asarray(im,dtype=np.float32)+fine[...,None]*1.5
    elif id=='damascus-steel':
        warp=fbm(rng,[(4,5,.8),(10,12,.25),(25,33,.08)])
        z=XX*20+YY*7+warp*16+2.1*np.sin(YY*5+XX*2)
        bands=np.sin(z*2*np.pi)
        v=.49+.105*bands+.034*np.sin(z*4*np.pi)+.18*macro+.017*fine
        a=palette(v,['172129','38464f','687984','aab8be'])
    elif id in {'black-marble','slate-stone'}:
        warp=fbm(rng,[(5,8,.9),(14,24,.28),(38,70,.13)])
        z=XX*3+YY*4+warp*4
        vein=np.exp(-((np.sin(z*np.pi))/.085)**2)
        if id=='black-marble':
            v=.19+.35*macro+.10*mid+.52*vein+.012*fine
            a=palette(v,['080a0c','1e262c','4a565d','c9d2d4'])
        else:
            z=YY*12+XX*6+warp*4
            ridge=np.exp(-((np.sin(z*np.pi))/.16)**2)
            v=.42+.38*macro+.20*mid+.10*ridge+.025*fine
            a=palette(v,['11171b','253139','4b5d66','7d8c93'])
    elif id in {'smoked-glass','piano-black'}:
        # Broad controlled studio reflections, rather than mottled wallpaper.
        q=XX+.36*YY
        soft=np.exp(-((q-.30)/.17)**2)
        streak=np.exp(-((q-.36)/.025)**2)
        v=.26+.32*soft+.12*streak+.08*macro+.006*fine
        a=palette(v,['05090d','15232e','384c5c','819ba9'] if id=='smoked-glass' else ['020305','0b0f15','28313b','626f7a'])
    elif id in {'holographic-metal','pearlescent'}:
        # Subtle, low-frequency spectral reflection; no rainbow stripes.
        q=XX*.85+YY*.30+.10*macro
        spectral=np.stack([np.cos(q*5.2+.25),np.cos(q*5.2+2.1),np.cos(q*5.2+4.2)],axis=-1)
        brush=(field(rng,12,500)-.5)*6
        if id=='holographic-metal':
            l=57+35*np.exp(-((q-.40)/.27)**2)+macro*16+brush
            a=l[...,None]+spectral*18
        else:
            l=205+24*np.exp(-((q-.45)/.30)**2)+macro*13+brush
            a=l[...,None]+spectral*13
    else:
        # Original metallic palette retained, with long, non-looping machining grain.
        mean=np.asarray(source,dtype=np.float32).reshape(-1,3).mean(axis=0)
        lines=field(rng,10,650)-.5
        micro=field(rng,55,950)-.5
        broad=.13*np.exp(-((XX-.29-.05*YY)/.18)**2)-.075*np.exp(-((XX-.71)/.16)**2)
        if id in {'dark-satin','gunmetal','titanium'}:
            delta=.19*macro+.04*mid+.025*fine
        elif id=='antique-bronze':
            delta=.45*macro+.14*mid+.10*lines+.022*fine+broad
        else:
            delta=.23*macro+.15*lines+.06*micro+.014*fine+broad
        a=mean[None,None,:]*(1+delta[...,None]*1.5)+delta[...,None]*18
    # Guard both luminance and fine texture before encoding. The previous build
    # accepted any decodable bitmap, including a nearly black one.
    if not np.isfinite(a).all():
        raise ValueError('Non-finite surface: '+id)
    if id in {'leather','carbon-fibre'}:
        lum=a @ np.array([.2126,.7152,.0722])
        # Lift the entire distribution without clipping all low values to zero.
        a=np.clip(np.asarray(a,dtype=np.float64),0,255)
        lum=a @ np.array([.2126,.7152,.0722])
        a=np.clip(a+max(0,68-float(np.median(lum))),0,255)
    result=image_rgb(a)
    pixels=np.asarray(result,dtype=np.float32)
    lum=pixels @ np.array([.2126,.7152,.0722])
    if id in {'leather','carbon-fibre'}:
        assert np.median(lum)>=60 and np.std(lum)>=7, (id,float(np.median(lum)),float(np.std(lum)))
    print('Surface',id,'median',round(float(np.median(lum)),1),'std',round(float(np.std(lum)),1),flush=True)
    return result

def surface_uri(img):
    b=io.BytesIO(); img.save(b,format='WEBP',quality=91,method=4)
    return 'url("data:image/webp;base64,'+base64.b64encode(b.getvalue()).decode()+'")'

def lighting_sprite(id,circle=False,pressed=False):
    # A transparent optical layer. The actual texture is supplied independently
    # by CSS, so every command can sample different world coordinates.
    w,h=(320,320) if circle else (256,112)
    y,x=np.mgrid[0:h,0:w].astype(float); x+=.5;y+=.5
    cx,cy=w/2,h/2; r=min(w,h)/2 if circle else 28
    qx=np.abs(x-cx)-(cx-r); qy=np.abs(y-cy)-(cy-r)
    d=-(np.hypot(np.maximum(qx,0),np.maximum(qy,0))+np.minimum(np.maximum(qx,qy),0)-r)
    mask=np.clip(d+.5,0,1)
    gloss=.88 if id in polished else .24 if id in matte else .56
    if id=='carbon-fibre': gloss=.64
    if id in {'smoked-glass','piano-black','vintage-bakelite'}: gloss=.94
    # Narrow chamfer with an almost flat circular face: no inflated doughnut.
    bevel=8.5 if circle else 11.5
    u=np.clip(d/bevel,0,1)
    top=np.clip(.56-y/h+.48*(.5-x/w),0,1)
    bottom=np.clip(y/h-.42+.37*(x/w-.5),0,1)
    rim=np.exp(-((d-1.6)/.95)**2)
    edge=np.exp(-((d-4)/1.7)**2)
    hi=(.20+.82*gloss)*rim*top+(.055+.35*gloss)*rim*bottom+.24*gloss*edge*top
    chamfer=np.exp(-((d-5.4)/2.4)**2)
    hi+=.24*gloss*chamfer*np.clip(.9-y/h-x/w*.2,0,1)
    shade=(.25+.22*gloss)*(1-u)*(.42+.58*bottom)+.11*bottom
    shade+=.13*chamfer*bottom

    # The interior of a metal disc receives angular illumination and fine
    # machining detail, but its base material is not replaced by a smooth blob.
    if circle and id in metal:
        rr=np.hypot(x-cx,y-cy); th=np.arctan2(y-cy,x-cx)
        angle=.5+.5*np.cos(2*(th+.65))
        hi+=u*(.28*angle+.028*(np.sin(rr*5.1)*.5+.5))
        shade+=u*.21*(1-angle)
    elif id in {'smoked-glass','piano-black','vintage-bakelite','black-marble'}:
        q=x/w+.42*y/h
        band=np.exp(-((q-.30)/.21)**2)
        boundary=np.exp(-((q-.31)/.024)**2)*np.clip(1-y/h,0,1)
        hi+=gloss*(.30*band+.12*boundary)*u
        shade+=.24*np.clip(q-.55,0,1)*u
    else:
        hi+=(.06+gloss*.19)*np.exp(-((x/w+.23*y/h-.27)/.22)**2)*u
    if pressed:
        hi*=.44; shade=np.minimum(.7,shade+.19*u)
    hi=np.clip(hi,0,.78)*mask; shade=np.clip(shade,0,.65)*mask
    alpha=hi+shade*(1-hi)
    rgb=np.divide(hi,alpha,out=np.zeros_like(hi),where=alpha>1e-6)
    rgba=np.dstack([rgb*255,rgb*252,rgb*246,alpha*255])
    return Image.fromarray(np.uint8(np.clip(rgba,0,255)),'RGBA')

def skin(id,im,circle=False,pressed=False,red=False):
    W,H=(320,320) if circle else (256,112)
    y,x=np.mgrid[0:H,0:W].astype(float); x+=.5;y+=.5
    cx,cy=W/2,H/2
    R=min(W,H)/2 if circle else 28
    qx=np.abs(x-cx)-(cx-R); qy=np.abs(y-cy)-(cy-R)
    d=-(np.hypot(np.maximum(qx,0),np.maximum(qy,0))+np.minimum(np.maximum(qx,qy),0)-R)
    alpha=np.clip(d+.5,0,1)
    width=15 if circle else 12
    u=np.clip(d/width,0,1)
    h=width*.78*np.sqrt(np.maximum(0,1-(1-u)**2))
    h+=2.7*np.maximum(0,1-((x-cx)/cx)**2-((y-cy)/cy)**2)
    gy,gx=np.gradient(h); nz=1/np.sqrt(1+gx*gx+gy*gy); nx=-gx*nz;ny=-gy*nz
    gloss=.87 if id in polished else .19 if id in matte else .45
    a=np.asarray(im.resize((W,H),Image.Resampling.LANCZOS),dtype=float)/255
    if id=='carbon-fibre':
        uu=(x+y)/5.6; vv=(x-y)/5.6; ii=np.floor(uu); jj=np.floor(vv)
        over=(np.mod(ii-jj,4)<2)
        fibre=np.where(over,np.sin(uu*2*np.pi),np.sin(vv*2*np.pi))
        weave=.08+.065*over+.025*fibre+.028*np.sin(np.pi*np.where(over,vv,uu)*4)
        a=np.stack([weave*.84,weave*.94,weave],axis=2)
    if id in {'vintage-bakelite','piano-black','smoked-glass'}:
        a=a*.87
    if red:
        lum=a.mean(axis=2); a=np.stack([.40+.48*lum,.025+.10*lum,.042+.11*lum],axis=2)
        gloss=max(gloss,.55)
    nd=np.clip(-.46*nx-.56*ny+.69*nz,0,1)
    spec=np.clip(-.27*nx-.43*ny+.861*nz,0,1)**(22 if gloss>.5 else 10)
    rim=np.exp(-((d-2.5)/1.5)**2); inner=np.exp(-((d-8)/3.6)**2)
    top=np.clip((.65-y/H)+(.5-x/W)*.65,0,1)
    bottom=np.clip((y/H-.38)+(x/W-.5)*.38,0,1)
    shine=(.10+.72*gloss)*rim*top+(.04+.45*gloss)*rim*bottom+.27*gloss*inner*top
    if gloss>.5:
        arc=np.exp(-((d-5)/3.4)**2)
        focus=np.exp(-(((x/W-.22)/.20)**2+((y/H-.16)/.25)**2))
        counter=np.exp(-(((x/W-.78)/.26)**2+((y/H-.86)/.24)**2))
        shine+=gloss*arc*(.86*focus+.48*counter)
        shine+=gloss*.12*np.exp(-((x/W+.60*y/H-.28)/.10)**2)*np.clip(1-y/H,0,1)
    band=np.exp(-((x/W+.24*y/H-.28)/.17)**2)
    lighting=.54+.53*nd+(.08+.22*gloss)*band
    if id in metal and not circle:
        rng=np.random.default_rng(29)
        lines=rng.normal(0,.034,(H,1))+rng.normal(0,.012,(H,W))
        lighting+=lines+.21*np.exp(-((x/W-.24)/.11)**2)-.10*np.exp(-((x/W-.57)/.15)**2)
    if circle and id in metal:
        r=np.hypot(x-cx,y-cy); th=np.arctan2(y-cy,x-cx)
        mean=a.mean(axis=(0,1)); a=np.broadcast_to(mean,a.shape).copy()
        machining=(np.sin(r*3.7)+.55*np.sin(r*8.1))*.025
        lighting+=.30*np.cos(2*(th+.64))+.10*np.cos(4*(th+.64))+machining
    elif circle:
        lighting+=.12*gloss*np.exp(-(((x/W-.28)/.30)**2+((y/H-.20)/.26)**2))
    rolled=(.20+.10*gloss)*(1-u)**1.4
    color=a*np.maximum(.1,lighting-rolled)[...,None]+(spec*.10*gloss+shine)[...,None]*np.array([1,.96,.89])
    if id=='vintage-bakelite' and not red:
        mottling=(np.sin(x*.11+y*.047)+np.sin(x*.047-y*.091)+np.sin(x*.21+y*.19))*.012
        color+=mottling[...,None]*np.array([1.5,.40,.10])
    if pressed: color=color*.74; color+=.035*rim[...,None]
    return Image.fromarray(np.dstack([np.uint8(np.clip(color,0,1)*255),np.uint8(alpha*255)]),'RGBA')

css=['/* BEGIN BAKED SKINS */']
for index,id in enumerate(ids):
    im=tex(id); selector=f'.phone[data-material="{id}"]'
    world=material_map(id,im,index)
    assert world.size==(W,H)
    if id in polished:
        shine='linear-gradient(135deg,#ffffff40 0%,#ffffff20 15%,#ffffff03 37%,#00000021 72%,#0000004a 100%)'
    elif id in matte:
        shine='linear-gradient(145deg,#ffffff1c,transparent 38%,#00000033 100%)'
    else:
        shine='linear-gradient(120deg,#ffffff30 0%,#ffffff10 23%,transparent 46%,#0000003b 100%)'
    if id in light:
        shine='linear-gradient(125deg,#ffffff32,transparent 42%,#00000023 100%)'
    css.append(selector+f',.remote-picker[data-app-finish="{id}"],.material-sample[data-finish="{id}"]'+'{--material-map:'+surface_uri(world)+';--face-light:'+shine+';}')
    names={'key':lighting_sprite(id),'key-down':lighting_sprite(id,pressed=True),'round':lighting_sprite(id,circle=True),'round-down':lighting_sprite(id,circle=True,pressed=True),'red':skin(id,im,red=True),'red-down':skin(id,im,red=True,pressed=True)}
    css.append(selector+'{'+''.join('--skin-'+k+':'+uri(v)+';' for k,v in names.items())+'}')
css.append('''
/* Full-height material image: one continuous surface, no repeating tiles. */
.phone[data-material]:not([data-material=none]){
 background-image:linear-gradient(155deg,#0000000d,#00000032),var(--material-map);
 background-size:100% 100%,cover;background-position:center,center;background-repeat:no-repeat;
}
.material-sample[data-finish]:not([data-finish=auto]){
 background-image:var(--material-map);background-size:cover;background-position:center;background-repeat:no-repeat;
}
.remote-picker[data-app-finish]:not([data-app-finish=graphite]):not([data-app-finish=pearl]):not([data-app-finish=black]) :is(.picker-tile,.remote-picker-sheet){
 background-image:var(--surface-face),var(--material-map);background-size:100% 100%,cover;background-repeat:no-repeat;
}
/* The normal texture layer is separate from the transparent baked bevel.
   Nine-slice retains corner geometry for custom button dimensions. */
.phone[data-material]:not([data-material=none]) .key[data-color=default],
.phone[data-material]:not([data-material=none]) .rock{
 --face:var(--skin-key);--down:var(--skin-key-down);
 background-image:var(--face-light),var(--material-map);background-size:100% 100%,max(100%,520px) max(100%,920px);background-position:center,var(--patch-x,37%) var(--patch-y,62%);background-repeat:no-repeat;
 border-color:transparent;border-image-source:var(--face);border-image-slice:28 fill;border-image-width:15px;border-image-repeat:stretch;
 box-shadow:0 calc(var(--depth)*.75) 1px #0009,0 calc(var(--lift)*.85) calc(2px + var(--lift)) #0007;
}
.phone[data-material]:not([data-material=none]) .key[data-color=default][data-shape=square]{border-image-width:5px}
.phone[data-material]:not([data-material=none]) .key[data-color=default][data-shape=pill]{
 border-image:none;background-image:var(--face),var(--face-light),var(--material-map);background-size:100% 100%,100% 100%,max(100%,520px) max(100%,920px);background-position:center,center,var(--patch-x,37%) var(--patch-y,62%);
}
.phone[data-material]:not([data-material=none]) .pad,
.phone[data-material]:not([data-material=none]) .ok,
.phone[data-material]:not([data-material=none]) .key[data-color=default][data-shape=round]{
 border-image:none;background-image:var(--skin-round),var(--material-map);background-size:100% 100%,max(100%,520px) max(100%,920px);background-position:center,var(--patch-x,23%) var(--patch-y,41%);background-repeat:no-repeat;border-color:transparent;
 box-shadow:0 calc(var(--depth)*.68) 2px #0009,0 calc(var(--lift)*.83) calc(2px + var(--lift)) #0007;
}
 .phone[data-material]:not([data-material=none]) .ok{background-image:var(--skin-round),linear-gradient(#0002,#0003),var(--material-map);background-size:100% 100%,100% 100%,max(100%,520px) max(100%,920px);background-position:center,center,var(--patch-x,23%) var(--patch-y,41%);box-shadow:0 3px 3px #000a,0 0 0 1px #0007}
.phone[data-material]:not([data-material=none]) .key[data-color=default]:is(:active,.pressed){background-image:var(--face-light),var(--material-map);background-size:100% 100%,max(100%,520px) max(100%,920px);background-position:center,var(--patch-x,37%) var(--patch-y,62%);background-repeat:no-repeat;border-image-source:var(--down);transform:translateY(calc(var(--depth)*.55));box-shadow:0 1px 2px #0008}
.phone[data-material]:not([data-material=none]) .key[data-color=default][data-shape=pill]:is(:active,.pressed){border-image:none;background-image:var(--down),var(--material-map);background-size:100% 100%,max(100%,520px) max(100%,920px);background-position:center,var(--patch-x,37%) var(--patch-y,62%)}
.phone[data-material]:not([data-material=none]) .ok:is(:active,.pressed),
.phone[data-material]:not([data-material=none]) .key[data-color=default][data-shape=round]:is(:active,.pressed){border-image:none;background-image:var(--skin-round-down),var(--material-map);background-size:100% 100%,max(100%,520px) max(100%,920px);background-position:center,var(--patch-x,23%) var(--patch-y,41%);box-shadow:0 1px 2px #0008}
.phone[data-material]:not([data-material=none]) .key[data-color=red]{
 --face:var(--skin-red);--down:var(--skin-red-down);background:none;border-color:transparent;border-image-source:var(--face);border-image-slice:28 fill;border-image-width:15px;border-image-repeat:stretch;
 box-shadow:0 calc(var(--depth)*.5) 2px #0008,0 calc(var(--lift)*.62) calc(2px + var(--lift)) #0006;
}
.phone[data-material]:not([data-material=none]) .key[data-color=red][data-shape=square]{border-image-width:5px}
.phone[data-material]:not([data-material=none]) .key[data-color=red]:is([data-shape=pill],[data-shape=round]){border-image:none;background-image:var(--face);background-size:100% 100%;background-repeat:no-repeat}
.phone[data-material]:not([data-material=none]) .key[data-color=red]:is(:active,.pressed){border-image-source:var(--down);transform:translateY(calc(var(--depth)*.55));box-shadow:0 1px 2px #0008}
.phone[data-material]:not([data-material=none]) .key[data-color=red]:is([data-shape=pill],[data-shape=round]):is(:active,.pressed){border-image:none;background-image:var(--down)}
.phone[data-material]:not([data-material=none])[data-depth=flat] :is(.key,.pad,.ok,.rock){box-shadow:none}
.phone[data-material]:not([data-material=none]) :is(.key,.ok,.dir,.rock button){text-shadow:0 1px 1px #0004}
 .phone[data-material="leather"] :is(.pad,.ok,.key[data-color=default])::after{border-color:#c6a17675;inset:5px}
.phone[data-material="carbon-fibre"]{--edge:#68747c;--accent:#8afff7}
.phone[data-material="leather"]{--edge:#927053;--accent:#f1c483}
''')
css.append('/* END BAKED SKINS */')
p.write_text(s.replace('</style>','\n'+'\n'.join(css)+'\n</style>',1),encoding='utf-8')
print('Baked six skin sprites for each of',len(ids),'materials:',p.stat().st_size,'bytes')

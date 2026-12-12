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
for id in ids:
    im=tex(id); selector=f'.phone[data-material="{id}"]'
    names={'key':skin(id,im),'key-down':skin(id,im,pressed=True),'round':skin(id,im,circle=True),'round-down':skin(id,im,circle=True,pressed=True),'red':skin(id,im,red=True),'red-down':skin(id,im,red=True,pressed=True)}
    css.append(selector+'{'+''.join('--skin-'+k+':'+uri(v)+';' for k,v in names.items())+'}')
css.append('''
.phone[data-material]:not([data-material=none]) .key[data-color=default],
.phone[data-material]:not([data-material=none]) .key[data-color=red],
.phone[data-material]:not([data-material=none]) .rock{
 --face:var(--skin-key);--down:var(--skin-key-down);
 background:none;border-color:transparent;border-image-source:var(--face);border-image-slice:28 fill;border-image-width:15px;border-image-repeat:stretch;
 box-shadow:0 calc(var(--depth)*.6) 2px #0009,0 calc(var(--lift)*.6) calc(2px + var(--lift)) #0007;
}
.phone[data-material]:not([data-material=none]) .key[data-color=red]{--face:var(--skin-red);--down:var(--skin-red-down)}
.phone[data-material]:not([data-material=none]) .key[data-shape=square]{border-image-width:5px}
.phone[data-material]:not([data-material=none]) .key[data-color=default][data-shape=pill],
.phone[data-material]:not([data-material=none]) .key[data-color=red][data-shape=pill]{border-image:none;background-image:var(--face);background-size:100% 100%;background-repeat:no-repeat}
.phone[data-material]:not([data-material=none]) .pad,
.phone[data-material]:not([data-material=none]) .ok,
.phone[data-material]:not([data-material=none]) .key[data-color=default][data-shape=round]{border-image:none;background-image:var(--skin-round);background-size:100% 100%;background-repeat:no-repeat;border-color:transparent;box-shadow:0 calc(var(--depth)*.65) 2px #0009,0 calc(var(--lift)*.8) calc(3px + var(--lift)) #0008}
.phone[data-material]:not([data-material=none]) .key[data-color=red][data-shape=round]{border-image:none;background-image:var(--skin-red);background-size:100% 100%;border-color:transparent}
.phone[data-material]:not([data-material=none]) .key[data-color=default]:is(:active,.pressed),
.phone[data-material]:not([data-material=none]) .key[data-color=red]:is(:active,.pressed){border-image-source:var(--down);background:none;transform:translateY(calc(var(--depth)*.6));box-shadow:0 1px 2px #0008}
.phone[data-material]:not([data-material=none]) .key[data-color=default][data-shape=pill]:is(:active,.pressed),
.phone[data-material]:not([data-material=none]) .key[data-color=red][data-shape=pill]:is(:active,.pressed){border-image:none;background-image:var(--down);background-size:100% 100%}
.phone[data-material]:not([data-material=none]) .ok:is(:active,.pressed),
.phone[data-material]:not([data-material=none]) .key[data-color=default][data-shape=round]:is(:active,.pressed){border-image:none;background-image:var(--skin-round-down);background-size:100% 100%;box-shadow:0 1px 2px #0008}
.phone[data-material]:not([data-material=none]) .key[data-color=red][data-shape=round]:is(:active,.pressed){border-image:none;background-image:var(--skin-red-down);background-size:100% 100%}
.phone[data-material]:not([data-material=none])[data-depth=flat] :is(.key,.pad,.ok,.rock){box-shadow:none}
.phone[data-material]:not([data-material=none]) :is(.key,.ok,.dir,.rock button){text-shadow:0 1px 2px #0007}
''')
css.append('/* END BAKED SKINS */')
p.write_text(s.replace('</style>','\n'+'\n'.join(css)+'\n</style>',1),encoding='utf-8')
print('Baked six skin sprites for each of',len(ids),'materials:',p.stat().st_size,'bytes')

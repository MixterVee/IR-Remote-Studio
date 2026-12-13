#!/usr/bin/env python3
"""Attach reference-derived, text-free art to the actual offline IRRS renderer.
The existing functional layout, material IDs, controls and IR bridge are untouched.
"""
import base64, io, pathlib, zipfile
from PIL import Image, ImageFilter
import numpy as np
root=pathlib.Path(__file__).resolve().parents[2]
pack=root/'android/reference/irrs-reference-art-v0.9.1.zip'
p=root/'android/app/src/main/assets/graphical_remote.html'
ids=['textured-rubber','leather','wood-grain','vintage-bakelite','smoked-glass','slate-stone','premium-aluminum','gunmetal-titanium','champagne-brass','carbon-fibre']
names=['body','key0','key1','key2','key3','red','pad','ok']
if not pack.is_file():
    raise SystemExit('Missing reference art package: upload irrs-reference-art-v0.9.1.zip to android/reference/')
def bakelite_body(data):
    """Keep reference pigments and fine resin detail, remove recurring large motif."""
    im=Image.open(io.BytesIO(data)).convert('RGB')
    w,h=im.size
    original=np.asarray(im,dtype=np.float32)
    smooth=np.asarray(im.filter(ImageFilter.GaussianBlur(14)),dtype=np.float32)
    residual=original-smooth
    rng=np.random.default_rng(925012)
    def field(nx,ny):
        return np.asarray(Image.fromarray(rng.random((ny,nx),dtype=np.float32),mode='F').resize((w,h),Image.Resampling.BICUBIC))
    broad=.60*field(4,6)+.26*field(9,13)+.14*field(22,33)
    fold=field(7,11)-.5
    # One continuous non-periodic resin volume: sparse warm patches of different
    # size and irregular density, not a copy of the repeated diagonal cloud.
    t=np.clip((broad+.10*fold-.30)/.58,0,1)
    t=t*t*(3-2*t)
    lo=np.percentile(original.reshape(-1,3),18,axis=0)
    hi=np.percentile(original.reshape(-1,3),93,axis=0)
    surface=lo+(hi-lo)*t[...,None]
    surface+=residual*(.18+.30*t[...,None])
    out=Image.fromarray(np.uint8(np.clip(surface,0,255)),'RGB')
    b=io.BytesIO();out.save(b,format='WEBP',quality=92,method=4)
    return b.getvalue()

css=['/* BEGIN REFERENCE ART */']
with zipfile.ZipFile(pack) as z:
    expected={f'{id}/{name}.webp' for id in ids for name in names}
    assert set(z.namelist())==expected and len(z.namelist())==len(expected), 'Incorrect reference art inventory'
    for id in ids:
        props=[]
        for name in names:
            data=z.read(f'{id}/{name}.webp')
            if id=='vintage-bakelite' and name=='body': data=bakelite_body(data)
            with Image.open(io.BytesIO(data)) as im:
                im.load()
                assert im.format=='WEBP' and min(im.size)>75,(id,name,im.size)
                if name=='body': assert im.size==(720,1280),(id,im.size)
                else: assert im.mode=='RGBA',(id,name,im.mode)
            props.append('--ref-'+name+':url("data:image/webp;base64,'+base64.b64encode(data).decode()+'")')
        sel=f'.phone[data-material="{id}"],.remote-picker[data-app-finish="{id}"],.material-sample[data-finish="{id}"]'
        css.append(sel+'{--reference-art-ready:yes;'+';'.join(props)+';}')
selector='.phone[data-material]:not([data-material=none])[data-material]:is('+','.join(f'[data-material="{id}"]' for id in ids)+')'
P=selector
css.append(P+'{background-image:var(--ref-body);background-size:cover;background-position:center;background-repeat:no-repeat;}')
# use existing real buttons as the foreground, not screenshots or image maps.
css.append(P+''' :is(.key[data-color=default],.rock){
 --reference-key:var(--ref-key0);
 border-image-source:var(--reference-key);border-image-slice:29 fill;
 border-image-width:14px;border-image-repeat:stretch;
 border-color:transparent;background:none;
 box-shadow:0 calc(var(--depth)*.65) 1px #0009,0 calc(var(--lift)*.8) calc(3px + var(--lift)) #0009;
 text-shadow:0 1px 2px #0009;
}''')
for n in range(4):
    css.append(P+f' .key[data-color=default]:nth-child(4n+{n+1})'+'{--reference-key:var(--ref-key'+str(n)+');}')
css.append(P+''' .key[data-color=red]{
 --reference-key:var(--ref-red);border-image-source:var(--reference-key);
 border-image-slice:29 fill;border-image-width:14px;border-image-repeat:stretch;
 background:none;border-color:transparent;
 box-shadow:0 calc(var(--depth)*.65) 1px #0009,0 calc(var(--lift)*.8) calc(3px + var(--lift)) #0009;
}''')
css.append(P+' :is(.key[data-color=default],.key[data-color=red])[data-shape=square]{border-image-width:5px;}')
css.append(P+' :is(.key[data-color=default],.key[data-color=red])[data-shape=pill]{border-image:none;background-image:var(--reference-key);background-size:100% 100%;background-position:center;background-repeat:no-repeat;}')
css.append(P+' .pad{border-image:none;background-image:var(--ref-pad);background-size:100% 100%;background-repeat:no-repeat;background-position:center;border-color:transparent;box-shadow:0 calc(var(--depth)*.8) 2px #0009,0 calc(var(--lift)*.8) calc(4px + var(--lift)) #0009;}')
css.append(P+' :is(.ok,.key[data-color=default][data-shape=round]){border-image:none;background-image:var(--ref-ok);background-size:100% 100%;background-position:center;background-repeat:no-repeat;border-color:transparent;box-shadow:0 2px 3px #000a,0 4px 6px #0006;}')
css.append(P+' .key[data-color=red][data-shape=round]{border-image:none;background-image:var(--ref-red);background-size:100% 100%;background-position:center;}')
css.append(P+' :is(.key[data-color=default],.key[data-color=red]):is(:active,.pressed){background:none;border-image-source:var(--reference-key);transform:translateY(calc(var(--depth)*.55));filter:brightness(.78);box-shadow:0 1px 2px #0008;}')
css.append(P+' :is(.key[data-color=default],.key[data-color=red])[data-shape=pill]:is(:active,.pressed){border-image:none;background-image:var(--reference-key);background-size:100% 100%;}')
css.append(P+' :is(.ok,.key[data-color=default][data-shape=round]):is(:active,.pressed){border-image:none;background-image:var(--ref-ok);background-size:100% 100%;filter:brightness(.78);box-shadow:0 1px 2px #0008;}')
css.append(P+' .key[data-color=red][data-shape=round]:is(:active,.pressed){border-image:none;background-image:var(--ref-red);background-size:100% 100%;}')
css.append(P+' #pager button:not([disabled]){border-image-source:var(--ref-key1);border-image-slice:29 fill;border-image-width:12px;border-image-repeat:stretch;background:none;border-color:transparent;box-shadow:0 3px 6px #0008;}')
css.append(P+'[data-depth=flat] :is(.key,.pad,.ok,.rock){box-shadow:none;}')
# Stitching is already in the art; do not double it with the legacy dashed border.
css.append(P+'[data-material="leather"] :is(.pad,.ok,.key[data-color=default])::after{content:none;}')
for id in ids:
    css.append(f'.material-sample[data-finish="{id}"],.remote-picker[data-app-finish="{id}"] .picker-tile'+'{background-image:var(--ref-body);background-size:cover;background-repeat:no-repeat;}')
    css.append(f'.remote-picker[data-app-finish="{id}"] .remote-picker-sheet'+'{background-image:var(--ref-body);background-size:cover;background-repeat:no-repeat;}')
for id in ['wood-grain','leather','vintage-bakelite','champagne-brass']:
    css.append(P+f'[data-material="{id}"]'+'{--ink:#fff0dc;--accent:#ffd083;}')
for id in ['textured-rubber','carbon-fibre','smoked-glass','slate-stone','premium-aluminum','gunmetal-titanium']:
    css.append(P+f'[data-material="{id}"]'+'{--ink:#fff;--accent:#65f1f7;}')
css.append('/* END REFERENCE ART */')
s=p.read_text(encoding='utf-8')
assert '/* BEGIN REFERENCE ART */' not in s
p.write_text(s.replace('</style>','\n'+'\n'.join(css)+'\n</style>',1),encoding='utf-8')
print('Installed 80 reference-derived artwork assets for 10 finishes; 16 retain previous renderer.')

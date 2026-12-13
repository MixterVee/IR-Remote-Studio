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
# Text-free crop from the approved Fosman Bakelite artwork, encoded as WebP.
BAKELITE_REFERENCE = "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"
def bakelite_body(data):
    original=Image.open(io.BytesIO(data)).convert('RGB')
    w,h=original.size
    art=Image.open(io.BytesIO(base64.b64decode(BAKELITE_REFERENCE,validate=True))).convert('RGB')
    assert art.size==(240,426)
    art=np.asarray(art.resize((w,h),Image.Resampling.LANCZOS),dtype=np.float32)
    # Preserve the large, non-repeating swirls. Add only fine resin detail
    # from the old body, not its repeating low-frequency motifs.
    detail=np.asarray(original,dtype=np.float32)-np.asarray(original.filter(ImageFilter.GaussianBlur(3)),dtype=np.float32)
    surface=art*np.array([1.20,1.15,1.0],dtype=np.float32)+np.array([14,8,4],dtype=np.float32)+.22*detail
    out=Image.fromarray(np.uint8(np.clip(surface,0,255)),'RGB')
    b=io.BytesIO();out.save(b,format='WEBP',quality=92,method=4)
    encoded=b.getvalue()
    decoded=np.asarray(Image.open(io.BytesIO(encoded)).convert('RGB'),dtype=np.float32)
    red=decoded[:,:,0]; lum=decoded@np.array([.2126,.7152,.0722])
    assert np.median(red)>60 and np.percentile(red,95)-np.percentile(red,5)>35 and np.median(lum)>18, 'Bakelite artwork became too dark or flat'
    print('Bakelite body: median red',float(np.median(red)),'luminance',float(np.median(lum)),flush=True)
    return encoded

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
css.append(P+'[data-material="vintage-bakelite"]{background-color:#3a1008;background-image:var(--ref-body);background-size:cover;background-position:center;background-repeat:no-repeat;}')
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

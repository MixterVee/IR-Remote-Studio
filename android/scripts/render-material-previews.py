#!/usr/bin/env python3
"""Capture the actual offline graphical editor with a synthetic learned remote."""
import json, pathlib, re, shutil, subprocess, tempfile
root=pathlib.Path(__file__).resolve().parents[2]
html=(root/'android/app/src/main/assets/graphical_remote.html').read_text()
materials=json.loads(re.search(r'const materialChoices=(\[[^\n]+\]);',html).group(1))
ids=[x['id'] for x in materials if x['id']!='auto']
assert len(ids)==26 and len(set(ids))==26
chrome=shutil.which('google-chrome') or shutil.which('chromium') or shutil.which('chromium-browser')
if not chrome: raise RuntimeError('Chromium unavailable')
out=root/'android/material-render-previews'
out.mkdir(exist_ok=True)
labels=['INPUT','HOME','UP','LEFT','OK','RIGHT','DOWN','RETURN','Power','Shield','VCR/DVR','LG DVD','Switch','AUX','TUNER','TV/CD','PORT','NET','USB','MUTING','Volume Up','Volume Down','Channel Up','Channel Down','Menu','Exit','1','2','3']
items=[dict(id=i+1,label=x,learned=True,space=False,span=4) for i,x in enumerate(labels)]
with tempfile.TemporaryDirectory() as td:
    td=pathlib.Path(td)
    # Validate all actual image resources independently of screenshot generation.
    images=re.findall(r'--material-grain:url\("(data:image/[^"]+)"\)',html)
    images=[x for x in images if 'base64,' in x]
    assert len(images)==26, len(images)
    sprites=re.findall(r'--skin-[a-z-]+:url\("(data:image/webp;base64,[^"]+)"\)',html)
    assert len(sprites)==156, len(sprites)
    maps=re.findall(r'--material-map:url\("(data:image/webp;base64,[^"]+)"\)',html)
    assert len(maps)==26 and len(set(maps))==26, 'Missing distinct material maps'
    images+=maps
    # Decode actual compressed maps and verify the two known visual regressions.
    from PIL import Image
    import numpy as np, io, base64
    for material,src in zip(ids,maps):
        im=Image.open(io.BytesIO(base64.b64decode(src.split(',',1)[1]))).convert('RGB')
        assert im.size==(720,1280), material
        a=np.asarray(im,dtype=np.float32)
        lum=a @ np.array([.2126,.7152,.0722])
        if material in {'leather','carbon-fibre'}:
            assert np.median(lum)>55 and np.std(lum)>5, (material,'decoded texture too dark or flat')
    # Verify each sprite once, independently of the WebView render.
    import base64
    for src in sprites:
        raw=base64.b64decode(src.split(',',1)[1],validate=True)
        assert raw[:4]==b'RIFF' and raw[8:12]==b'WEBP', 'Invalid skin sprite'
    for material in ids:
        data=dict(name='Onkyo Receiver',items=items,style=json.dumps(dict(material=material,layout='smart',depth='deep',density='compact',topSpacing=8)),dedicated=True,emitter=True,revision=1,remotes=[],pickerPrefs='{}',appAppearance=material)
        stub='<script>window.Studio=new Proxy({data:()=>JSON.stringify('+json.dumps(data)+'),iconManagerPrefs:()=>\"{}\",installedPacks:()=>\"[]\"},{get:(o,k)=>o[k]||(()=>{})});window.addEventListener(\"error\",e=>document.documentElement.dataset.renderError=e.message);</script>'
        check='<script>Promise.all('+json.dumps(images)+'.map(src=>new Promise((resolve,reject)=>{const i=new Image();i.onload=()=>resolve();i.onerror=reject;i.src=src;}))).then(()=>document.documentElement.dataset.images=\"ok\",()=>document.documentElement.dataset.images=\"failed\");setTimeout(()=>{const p=document.getElementById(\"phone\");const keys=[...p.querySelectorAll(".key[data-color=default]")];const offsets=new Set(keys.map(k=>k.style.getPropertyValue("--patch-x")+k.style.getPropertyValue("--patch-y")));const continuous=getComputedStyle(p).backgroundRepeat==="no-repeat"||getComputedStyle(p).backgroundRepeat==="no-repeat, no-repeat";if(p.dataset.material&&continuous&&keys.length>0&&offsets.size===keys.length&&getComputedStyle(p).getPropertyValue("--material-map").includes("data:image/webp")&&getComputedStyle(p).getPropertyValue("--skin-key").includes("data:image/webp")&&p.querySelectorAll(\".key\").length>0&&!document.documentElement.dataset.renderError)document.documentElement.dataset.renderReady=\"yes\"},350);</script>'
        preview=html.replace('<script>',stub+'<script>',1).replace('</body>',check+'</body>')
        p=td/(material+'.html');p.write_text(preview)
        base=[chrome,'--headless','--no-sandbox','--disable-dev-shm-usage','--disable-gpu','--hide-scrollbars','--window-size=412,900','--virtual-time-budget=1800','--no-first-run','--no-default-browser-check']
        dom=subprocess.check_output(base+['--dump-dom',p.as_uri()],stderr=subprocess.DEVNULL,timeout=90).decode()
        if 'data-render-ready="yes"' not in dom or 'data-images="ok"' not in dom or 'data-render-error=' in dom:
            raise RuntimeError('Renderer or image decode failed: '+material)
        target=out/(material+'.png')
        subprocess.run(base+['--screenshot='+str(target),p.as_uri()],check=True,stderr=subprocess.DEVNULL,timeout=90)
        assert target.exists() and target.stat().st_size>10000,material
        if material in {'leather','carbon-fibre'}:
            frame=np.asarray(Image.open(target).convert('RGB'),dtype=np.float32)
            h,w=frame.shape[:2]
            # Unobstructed left body margin, not text or highlights.
            margin=frame[int(h*.20):int(h*.85),:max(4,int(w*.025))]
            lum=margin @ np.array([.2126,.7152,.0722])
            assert np.median(lum)>30, (material,'rendered body is nearly black',float(np.median(lum)))
        print('Rendered '+material,flush=True)

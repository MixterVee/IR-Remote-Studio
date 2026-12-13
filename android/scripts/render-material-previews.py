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
    ref_art=re.findall(r'--ref-[a-z0-9]+:url\("(data:image/webp;base64,[^"]+)"\)',html)
    if '/* BEGIN REFERENCE ART */' in html:
        assert len(ref_art)==80, len(ref_art)
        # Check every embedded asset independently, avoiding a second copy of the full
        # reference art in the generated browser test payload.
        from PIL import Image
        import base64, io
        for src in ref_art:
            im=Image.open(io.BytesIO(base64.b64decode(src.split(',',1)[1])))
            im.load()

    # Decode actual compressed maps and verify the two known visual regressions.
    from PIL import Image
    import numpy as np, io, base64
    for material,src in zip(ids,maps):
        im=Image.open(io.BytesIO(base64.b64decode(src.split(',',1)[1]))).convert('RGB')
        assert im.size==(720,1280), material
        a=np.asarray(im,dtype=np.float32)
        lum=a @ np.array([.2126,.7152,.0722])
        if material in {'leather','carbon-fibre','wood-grain'}:
            assert np.median(lum)>55 and np.std(lum)>4, (material,'decoded texture too dark or flat')
            assert np.mean(lum<20)<.02, (material,'decoded texture has excessive black pixels')
        if material=='wood-grain':
            assert np.median(lum)>75 and np.median(a[:,:,0]-a[:,:,2])>30, 'walnut colour or brightness lost'
    # Verify each sprite once, independently of the WebView render.
    import base64
    for src in sprites:
        raw=base64.b64decode(src.split(',',1)[1],validate=True)
        assert raw[:4]==b'RIFF' and raw[8:12]==b'WEBP', 'Invalid skin sprite'
    for material in ids:
        data=dict(name='Onkyo Receiver',items=items,style=json.dumps(dict(material=material,layout='smart',depth='deep',density='compact',topSpacing=8)),dedicated=True,emitter=True,revision=1,remotes=[dict(index=0,key='a',name='Alpha',count=4),dict(index=1,key='b',name='Beta',count=6),dict(index=2,key='c',name='Gamma',count=7)],selectedRemote=0,pickerPrefs='{}',appAppearance=material)
        stub='<script>window.Studio=new Proxy({data:()=>JSON.stringify('+json.dumps(data)+'),iconManagerPrefs:()=>\"{}\",installedPacks:()=>\"[]\",saveStyle:()=>{window.previewSaves=(window.previewSaves||0)+1},press:()=>{window.previewPresses=(window.previewPresses||0)+1},texturePreviewActive:v=>{window.previewLocked=v},savePreviewPosition:(x,y)=>{window.previewSavedXY=[x,y]},savePicker:s=>{window.savedPicker=JSON.parse(s)},selectRemote:(index,rev)=>{(window.remoteSelections||=[]).push([index,rev])}},{get:(o,k)=>o[k]||(()=>{})});window.addEventListener(\"error\",e=>document.documentElement.dataset.renderError=e.message);</script>'
        check='<script>Promise.all('+json.dumps(images)+'.map(src=>new Promise((resolve,reject)=>{const i=new Image();i.onload=()=>resolve();i.onerror=reject;i.src=src;}))).then(()=>document.documentElement.dataset.images=\"ok\",()=>document.documentElement.dataset.images=\"failed\");setTimeout(()=>{const p=document.getElementById(\"phone\");const keys=[...p.querySelectorAll(".key[data-color=default]")];const offsets=new Set(keys.map(k=>k.style.getPropertyValue("--patch-x")+k.style.getPropertyValue("--patch-y")));const continuous=getComputedStyle(p).backgroundRepeat==="no-repeat"||getComputedStyle(p).backgroundRepeat==="no-repeat, no-repeat";if(p.dataset.material&&continuous&&keys.length>0&&offsets.size===keys.length&&getComputedStyle(p).getPropertyValue("--material-map").includes("data:image/webp")&&getComputedStyle(p).getPropertyValue("--skin-key").includes("data:image/webp")&&p.querySelectorAll(\".key\").length>0&&!document.documentElement.dataset.renderError)document.documentElement.dataset.renderReady=\"yes\"},350);</script>'
        # Exercise the real editor entry, floating panel, save/cancel and IR lock.
        test='<script>setTimeout(()=>{try{const $=id=>document.getElementById(id),p=$("phone"),t=$("texturePreview"),old=p.dataset.material,rect=()=>t.getBoundingClientRect(),open=()=>{$("exitFull").click();if(p.classList.contains("dedicated"))throw Error("did not return to editor");$("editorTexturePreview").click();if(!p.classList.contains("dedicated")||t.hidden||!window.previewLocked)throw Error("editor preview failed")},drag=(dx,dy)=>{const n=$("previewName"),r=n.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2;for(const [kind,xx,yy] of [["pointerdown",x,y],["pointermove",x+dx,y+dy],["pointerup",x+dx,y+dy]])n.dispatchEvent(new PointerEvent(kind,{pointerId:1,isPrimary:true,button:0,clientX:xx,clientY:yy,bubbles:true}))};if($("textureEntry")||$("pickerTexturePreview"))throw Error("old preview entry still present");open();const original=[...$("remote").querySelectorAll("button")].map(b=>b.getBoundingClientRect().toJSON());$("previewNext").click();if(p.dataset.material===old||window.previewSaves)throw Error("preview saved prematurely");const current=[...$("remote").querySelectorAll("button")].map(b=>b.getBoundingClientRect().toJSON());if(JSON.stringify(original)!==JSON.stringify(current))throw Error("preview moved remote buttons");$("remote").querySelector("button").click();if(window.previewPresses)throw Error("IR sent during preview");const before=rect();drag(28,-210);const moved=rect();if(moved.left<=before.left+10||moved.top>=before.top-150||!window.previewSavedXY)throw Error("free drag failed");drag(-1000,-1000);const corner=rect();if(corner.left<0||corner.top<0||corner.left>15||corner.top>15)throw Error("edge bounds failed");drag(48,240);const saved=rect();$("previewCancel").click();if(p.dataset.material!==old||window.previewLocked||window.previewSaves||!p.classList.contains("dedicated"))throw Error("cancel failed");open();if(Math.abs(rect().left-saved.left)>1||Math.abs(rect().top-saved.top)>1)throw Error("position not retained");$("previewNext").click();$("previewSave").click();if(p.dataset.material===old||window.previewLocked||window.previewSaves!==1||!p.classList.contains("dedicated"))throw Error("save failed");open();$("previewPrevious").click();$("previewSave").click();if(p.dataset.material!==old||window.previewSaves!==2)throw Error("restore failed");const notice=$("notice"),status=$("status"),success="USB write complete · 1 frame(s), 56 bytes · dongle ACK received — check target";for(const msg of ["USB sending Power…","USB selected","Phone IR selected","Sending Power…","Sent: Power",success]){window.studioStatus(msg);if(notice.textContent||status.textContent!==msg)throw Error("routine notice not suppressed or diagnostic lost: "+msg)}window.studioStatus("USB write complete · 1 frame(s), 56 bytes · no ACK observed — check target");if(!notice.textContent.includes("no acknowledgment"))throw Error("missing ACK warning suppressed");for(const msg of ["USB unavailable — insert Ocrustar 045C:0132","USB permission required — grant, then tap again","USB transmission failed","IR busy — try again","Invalid signal","Not learned"]){window.studioStatus(msg);if(notice.textContent!==msg)throw Error("warning suppressed: "+msg)}notice.textContent="";$("remoteName").click();if($("favoritesTab")||$("allTab")||$("pickerList").querySelectorAll(".picker-tile").length!==3)throw Error("not a single complete remote list");$("pickerEdit").click();$("pickerList").querySelectorAll(".organize-row")[0].querySelectorAll("button")[3].click();const order=[...$("pickerList").querySelectorAll(".picker-tile-name")].map(x=>x.textContent).join(",");if(order!=="Beta,Alpha,Gamma"||window.savedPicker.a.orderRank!==1)throw Error("remote order did not persist");$("pickerEdit").click();$("pickerClose").click();const name=$("remoteName"),gesture=(dx,dy)=>{const r=name.getBoundingClientRect(),x=r.left+r.width/2,y=r.top+r.height/2;for(const [kind,xx,yy] of [["pointerdown",x,y],["pointermove",x+dx,y+dy],["pointerup",x+dx,y+dy]])name.dispatchEvent(new PointerEvent(kind,{pointerId:7,isPrimary:true,button:0,clientX:xx,clientY:yy,bubbles:true}));name.dispatchEvent(new MouseEvent("click",{detail:1,bubbles:true,cancelable:true}))};gesture(-65,0);if(!$("remotePicker").hidden||window.remoteSelections.length!==1||window.remoteSelections[0][0]!==2||window.remoteSelections[0][1]!==1)throw Error("left swipe did not follow custom order");gesture(65,0);if(window.remoteSelections.length!==1)throw Error("duplicate switch during pending request");window.studioPickerError("IR busy — try again");gesture(65,0);if(!$("remotePicker").hidden||window.remoteSelections.length!==2||window.remoteSelections[1][0]!==1)throw Error("right swipe did not follow custom order");window.studioPickerError("IR busy — try again");gesture(8,70);if(!$("remotePicker").hidden||window.remoteSelections.length!==2)throw Error("vertical gesture opened menu");gesture(0,0);if($("remotePicker").hidden)throw Error("tap did not open My Remotes");$("pickerClose").click();notice.textContent="";open();gesture(-65,0);if(window.remoteSelections.length!==2||!$("remotePicker").hidden)throw Error("swipe not blocked in preview");$("previewCancel").click();document.documentElement.dataset.previewTest="ok"}catch(e){document.documentElement.dataset.renderError=e.message}},650);</script>'
        preview=html.replace('<script>',stub+'<script>',1).replace('</body>',check+(test if material==ids[0] else '')+'</body>')
        p=td/(material+'.html');p.write_text(preview)
        base=[chrome,'--headless','--no-sandbox','--disable-dev-shm-usage','--disable-gpu','--hide-scrollbars','--window-size=412,900','--virtual-time-budget=1800','--no-first-run','--no-default-browser-check']
        dom=subprocess.check_output(base+['--dump-dom',p.as_uri()],stderr=subprocess.DEVNULL,timeout=90).decode()
        if 'data-render-ready="yes"' not in dom or 'data-images="ok"' not in dom or 'data-render-error=' in dom:
            raise RuntimeError('Renderer or image decode failed: '+material)
        if material==ids[0] and 'data-preview-test="ok"' not in dom: raise RuntimeError('Live texture preview interaction test failed')
        target=out/(material+'.png')
        subprocess.run(base+['--screenshot='+str(target),p.as_uri()],check=True,stderr=subprocess.DEVNULL,timeout=90)
        assert target.exists() and target.stat().st_size>10000,material
        if material in {'leather','carbon-fibre','wood-grain'}:
            frame=np.asarray(Image.open(target).convert('RGB'),dtype=np.float32)
            h,w=frame.shape[:2]
            # Unobstructed left body margin, not text or highlights.
            margin=frame[int(h*.20):int(h*.85),:max(4,int(w*.025))]
            lum=margin @ np.array([.2126,.7152,.0722])
            threshold=55 if material=='wood-grain' else 30
            if ref_art:
                reference_ids=['textured-rubber','leather','wood-grain','vintage-bakelite','smoked-glass','slate-stone','premium-aluminum','gunmetal-titanium','champagne-brass','carbon-fibre']
                idx=reference_ids.index(material)*8
                body=np.asarray(Image.open(io.BytesIO(base64.b64decode(ref_art[idx].split(',',1)[1]))).convert('RGB'),dtype=np.float32)
                expected=float(np.median(body @ np.array([.2126,.7152,.0722])))
                threshold=max(8,min(threshold,expected*.45))
            assert np.median(lum)>threshold, (material,'rendered body is nearly black',float(np.median(lum)))
        if material=='vintage-bakelite' and ref_art:
            # A sparse HDMI switch exposes body artwork that dense remotes hide.
            sparse=dict(data,name='Fosman HDMI 5-in-1 Switch',items=[dict(id=i+1,label=x,learned=True,space=False,span=6) for i,x in enumerate(['1','2','3','4','5','Up','Down'])])
            sparse_stub=stub.replace(json.dumps(data),json.dumps(sparse),1)
            sparse_path=td/'bakelite-sparse.html'
            sparse_path.write_text(html.replace('<script>',sparse_stub+'<script>',1).replace('</body>',check+'</body>'))
            sparse_target=out/'vintage-bakelite-sparse.png'
            subprocess.run(base+['--screenshot='+str(sparse_target),sparse_path.as_uri()],check=True,stderr=subprocess.DEVNULL,timeout=90)
            frame=np.asarray(Image.open(sparse_target).convert('RGB'),dtype=np.float32)
            hh,ww=frame.shape[:2]
            region=frame[int(hh*.58):int(hh*.88),int(ww*.08):int(ww*.92)]
            red=region[:,:,0]; warm=red-region[:,:,1]
            assert np.median(red)>35 and np.median(warm)>20 and np.percentile(red,95)-np.percentile(red,5)>12, 'Bakelite background missing or flattened in real renderer'
        print('Rendered '+material,flush=True)

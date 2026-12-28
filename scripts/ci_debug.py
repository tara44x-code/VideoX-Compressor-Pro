import base64,io,glob,os,re,subprocess,sys
subprocess.run([sys.executable,'-m','pip','-q','install','pillow'],capture_output=True)
esc=lambda t:t.replace('%','%25').replace('\r','').replace('\n','%0A')
log=re.sub(r'(?m)^\d\d-\d\d (\S+)\s+\d+\s+\d+ ',r'\1 ',open('ci-out/logcat.txt',errors='replace').read())
log='\n'.join(l[:200] for l in log.split('\n') if not re.search(r'\tat |\bframe=',l))
k=log.find('PASS MP3 from silent'); log=log[max(0,k):]
rep=open('ci-out/selftest.txt',errors='replace').read()
print('::notice title=Self test::'+esc(rep[-3900:]))
for i in range(9): 
    p=log[i*1900:(i+1)*1900]
    if p: print(f'::notice title=log {i}::'+esc(p))
try:
    from PIL import Image
    out=[]
    for f in ['shot_home','shot_land','shot_hdr','settings1']:
        im=Image.open(f'ci-out/{f}.png').convert('RGB'); im.thumbnail((330,740)); b=io.BytesIO(); im.save(b,'WEBP',quality=45); t=base64.b64encode(b.getvalue()).decode()
        for j in range(0,len(t),4000): out.append((f'img {f} {j//4000}',t[j:j+4000]))
    for n,(t,d) in enumerate(out[:19]): print(f'::{"warning" if n<10 else "error"} title={t}::{d}')
    print(len(out),'image chunks')
except Exception as e: print('::warning title=noimg::'+str(e))

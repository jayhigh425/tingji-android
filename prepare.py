"""Rebuild the listening assets in the original study workspace. No changes to source MP3s."""
from pathlib import Path
import json, re, ast, subprocess, array, os, hashlib, csv, zlib
here=Path(__file__).resolve().parent
work=here.parent
out=work.parent/'outputs'
ffmpeg=os.getenv("FFMPEG",r'D:\KokoroGPU\ffmpeg.exe')
def read(p): return json.loads(p.read_text(encoding='utf-8-sig'))
audit=[]
for idx,src,title in [('hr',work/'hr','人力资源管理'),('policy',work,'公共政策概论')]:
 t=read(src/'tts-check.json')
 sections=read(src/'chapters.json')
 ch=ast.literal_eval(re.search(r'^chap=(\[.+\])',(src/'data.py').read_text(encoding='utf-8-sig'),re.M)[1])
 track=out/(title+'·期末背诵朗读版.mp3')
 assert track.stat().st_size>1e6
 # Decode the entire gapless track once. No encoder delay or MP3 reservoir seek on device.
 decoded=subprocess.check_output([ffmpeg,'-v','error','-i',str(track),'-ac','1','-ar','24000','-f','s16le','-'])
 assert len(decoded)==round(t['duration']*24000)*2
 samples=array.array('h',decoded)
 peaks=bytes(int(255*(max(abs(i) for i in samples[k:k+1200])/32768.)**0.55) for k in range(0,len(samples),1200))
 (here/'assets'/(idx+'.peaks')).write_bytes(peaks)
 parts=t['parts']
 duration=round(1000*t['duration'])
 # The title at 0:00 has the file's lead-in. Split other 500/340 ms silences 40:60.
 for i,p in enumerate(parts):
  prev=parts[i-1]['start']+parts[i-1]['frames'] if i else 0
  gap=p['start']-prev
  assert gap>=2400
  a=round((prev+gap*.40)/24) if i else 0
  if i:
   assert gap>=8100
   parts[i-1]['to']=a
  p['from']=a
 parts[-1]['to']=duration
 decoded=(decoded+b'\0'*48)[:duration*48]
 (here/'assets'/(idx+'.pcm')).write_bytes(decoded)
 for i,p in enumerate(parts):
  a=p['from'];end=p['to']
  pre=p['start']-24*a
  post=end*24-p['start']-p['frames']
  assert (pre>=4800 if i else pre>=2390) and post>=3100
  # Confirm at least 60 ms of actual digital silence on each side.
  peak=max(max(map(abs,samples[24*a:24*(a+60)])),max(map(abs,samples[24*(end-60):24*end])))
  assert peak<=10,(idx,i,peak)
  audit.append([idx,p['ch'],p['topic'],p['id'],p['t'][:15],a,end,round(pre/24,2),round(post/24,2),peak])
 data=dict(id=idx,title=title,ms=duration,groups=ch,items=[],chapters=[],sourceSha256=hashlib.sha256(track.read_bytes()).hexdigest())
 for s in sections:
  a=[p for p in parts if p['topic']==s['n']]
  assert ''.join(p['t'] for p in a)==s['core']
  start=a[0]['from'];end=a[-1]['to']
  oldA=round(a[0]['start']/24)
  oldB=min(round(a[-1]['end']/24),round((a[-1]['start']+a[-1]['frames'])/24)+180)
  assert not data['items'] or data['items'][-1]['b']<=start
  assert 0<=start<end<=data['ms']
  assert start<=oldA-299 and end>=oldB
  ps=[dict(t=p['t'],a=p['from'],b=p['to']) for p in a]
  data['items'].append(dict(n=s['n'],c=s['c'],title=s['title'],a=start,b=end,oldA=oldA,oldB=oldB,lines=ps,
   ref=s['ref'],tip=s['tip'],note=s['note'],crc=zlib.crc32(decoded[start*48:end*48])))
  if not data['chapters'] or s['c']!=data['chapters'][-1]['c']:
   first=next((p for p in parts if p['topic']==0 and p['ch']==s['c']),a[0])
   data['chapters'].append(dict(c=s['c'],a=first['from'],oldA=round(first['start']/24)))
 (here/'assets'/(idx+'.json')).write_text(json.dumps(data,ensure_ascii=False,separators=(',',':')),encoding='utf8')
 print(idx,len(data['items']),data['ms'],len(data['chapters']),len(parts),'segments',len(decoded),'bytes')
 if idx=='policy':
  (here/'tests'/'assets').mkdir(exist_ok=True)
  subprocess.run([ffmpeg,'-v','error','-y','-i',str(track),'-t','9','-ar','24000','-ac','1','-b:a','128k',str(here/'tests'/'assets'/'probe.mp3')],check=True)
with (here/'gen'/'timing.csv').open('w',encoding='utf-8-sig',newline='') as f:
 writer=csv.writer(f)
 writer.writerow(['课程','章','知识点','录音编号','开头','A 毫秒','B 毫秒','前留白 ms','后留白 ms','首尾60ms最大绝对值'])
 writer.writerows(audit)

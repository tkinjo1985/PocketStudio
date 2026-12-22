import os, ssl, json, threading, subprocess, secrets, shutil, time, re, struct, zlib
from pathlib import Path
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from xml.sax.saxutils import escape

base=Path(__file__).resolve().parent
os.umask(0o077)
token=(base/'token').read_text().strip()
lock=threading.RLock()
slots=threading.Semaphore(1)
root=base/'projects'
root.mkdir(exist_ok=True)
projects={}
busy={}

def save(p):
    d=root/p['id']
    (d/'tmp.json').write_text(json.dumps(p,ensure_ascii=False))
    os.replace(d/'tmp.json',d/'project.json')

def create(name,legacy=False):
    pid='counter' if legacy else 'p'+secrets.token_hex(6)
    d=root/pid
    d.mkdir(exist_ok=legacy)
    pkg='jp.local.pocketsample' if legacy else 'jp.local.studio.'+pid
    p=dict(id=pid,name=name,package=pkg,updated=int(time.time()*1000),messages=[],builds=[],session=None)
    if legacy:
        p['messages']=json.loads((base/'history.json').read_text())
        shutil.copyfile(base/'MainActivity.java',d/'MainActivity.java')
        if (base/'sample.apk').exists():
            shutil.copyfile(base/'sample.apk',d/'1.apk')
            shutil.copyfile(d/'MainActivity.java',d/'1.java')
            p['builds'].append(1)
    save(p)
    projects[pid]=p
    return p

for file in root.glob('*/project.json'):
    p=json.loads(file.read_text())
    projects[p['id']]=p
if 'counter' not in projects and not (base/'trash/counter').exists() and (base/'history.json').exists():
    create('カウンター',True)

def summary(p):
    return dict(id=p['id'],name=p['name'],package=p['package'],updated=p['updated'],
        preview=next((m['text'][:90] for m in reversed(p['messages']) if m['role']=='You'),''),
        status=busy.get(p['id'],'待機中'),busy=p['id'] in busy,builds=p['builds'])

def say(p,role,text):
    with lock:
        p['messages'].append(dict(role=role,text=text))
        p['updated']=int(time.time()*1000)
        save(p)

def icon(d,pid):
    def chunk(t,b):
        return struct.pack('>I',len(b))+t+b+struct.pack('>I',zlib.crc32(t+b))
    color=bytes(35+x%125 for x in pid[-3:].encode())
    rows=bytearray()
    for y in range(96):
        rows.append(0)
        for x in range(96):
            rows.extend(b'\xff'*3 if abs(x-46+abs(y-48))<6 and abs(y-48)<22 or 50<x<74 and 60<y<69 else color)
    path=d/'res/drawable'
    path.mkdir(parents=True)
    (path/'icon.png').write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',96,96,8,2,0,0,0))+chunk(b'IDAT',zlib.compress(rows))+chunk(b'IEND',b''))

def build(p,java):
    pid=p['id']
    pkg=p['package']
    d=root/pid
    version=max(p['builds'] or [0])+1
    tmp=d/'work'
    if tmp.exists(): shutil.rmtree(tmp)
    tmp.mkdir()
    icon(tmp,pid)
    manifest=(base/'AndroidManifest.xml').read_text().replace('jp.local.pocketsample',pkg)
    manifest=manifest.replace('android:versionCode="1"',f'android:versionCode="{version}"').replace('versionName="1.0"',f'versionName="1.{version-1}"')
    manifest=manifest.replace('android:label="Pocket Sample"','android:icon="@drawable/icon" android:label="@string/title"')
    (tmp/'AndroidManifest.xml').write_text(manifest)
    (tmp/'res/values').mkdir()
    title=escape(p['name']).replace('\\','\\\\').replace('"','\\"').replace("'","\\'")
    (tmp/'res/values/strings.xml').write_text('<resources><string name="title" formatted="false">"'+title+'"</string></resources>')
    (tmp/'MainActivity.java').write_text(java)
    r=subprocess.run(['bash',base/'build.sh',base,pkg],cwd=tmp,text=True,capture_output=True,timeout=150)
    if r.returncode: raise ValueError((r.stderr or r.stdout)[-900:])
    shutil.copyfile(tmp/'MainActivity.java',d/f'{version}.java')
    shutil.copyfile(tmp/'app.apk',d/f'{version}.apk')
    with lock:
        p['builds'].append(version)
        say(p,'Studio',f'ビルド成功 · {p["name"]}  v{version}')

def generate(p,q):
    pid=p['id']
    d=root/pid
    src=d/'MainActivity.java'
    busy[pid]='Codex が考えています'
    args=['codex','exec','-s','read-only']
    if p['session']: args+=['resume']
    args+=['--skip-git-repo-check','--json','--output-schema',base/'schema.json','-o',d/'answer.json']
    if p['session']: args.append(p['session'])
    prompt=f"""You are Pocket Studio. Reply briefly in Japanese. No tools. Return complete Java source in java for app creation or edits, empty string for conversation. Package {p['package']}, public class MainActivity extends android.app.Activity. API 16 compile stubs, Java 8, no libraries, programmatic views, no resources, no permissions, external intents, network or shell. Preserve existing features. Do not claim build success. App name: {p['name']}
Current file: {src.read_text() if src.exists() else ''}
Context: {json.dumps(p['messages'][-7:-1],ensure_ascii=False)}
Request: {q}"""
    r=subprocess.run(args+['-'],cwd=d,input=prompt,text=True,capture_output=True,timeout=300)
    if r.returncode: raise RuntimeError((r.stderr or r.stdout)[-600:])
    events=[json.loads(line) for line in r.stdout.splitlines() if line.startswith('{')]
    data=json.loads((d/'answer.json').read_text())
    with lock:
        p['session']=next((e['thread_id'] for e in events if e.get('type')=='thread.started'),p['session'])
        say(p,'Codex',data['message'])
    java=data['java'].strip()
    if java:
        busy[pid]='APK を作成中'
        src.write_text(java)
        build(p,java)

def work(p,q):
    try:
        with slots: generate(p,q)
    except Exception as e:
        say(p,'Studio','処理に失敗しました。\n'+str(e)[-900:])
    finally:
        with lock: busy.pop(p['id'],None)

class Handler(BaseHTTPRequestHandler):
    def reply(self,obj,code=200):
        body=obj if isinstance(obj,bytes) else json.dumps(obj,ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header('Content-Length',str(len(body)))
        self.end_headers()
        self.wfile.write(body)
    def do_POST(self):
        if not secrets.compare_digest(self.headers.get('Authorization',''),'Bearer '+token):
            return self.reply({},403)
        n=int(self.headers.get('Content-Length',0))
        if not 0<=n<=24000: return self.reply({},400)
        text=self.rfile.read(n).decode().strip()
        with lock:
            if self.path=='/delete':
                if text not in projects: return self.reply(dict(error='missing'))
                if text in busy: return self.reply(dict(error='busy'))
                trash=base/'trash'
                trash.mkdir(exist_ok=True)
                (root/text).rename(trash/text)
                del projects[text]
            if self.path in ('/list','/delete'):
                return self.reply(dict(projects=[summary(p) for p in sorted(projects.values(),key=lambda x:-x['updated'])]))
            if self.path=='/new':
                if not text or len(text)>40 or not text.isprintable(): return self.reply({},400)
                return self.reply(summary(create(text)))
            parts=self.path.strip('/').split('/')
            if len(parts)!=2 or parts[0] not in projects: return self.reply({},404)
            pid,op=parts
            p=projects[pid]
            if op=='send':
                if not text or pid in busy: return self.reply({},409)
                busy[pid]='順番待ち'
                say(p,'You',text)
                threading.Thread(target=work,args=(p,text),daemon=True).start()
            elif op=='apk' and text.isdecimal() and int(text) in p['builds']:
                return self.reply((root/pid/f'{int(text)}.apk').read_bytes())
            elif op!='state': return self.reply({},404)
            self.reply(dict(**summary(p),messages=p['messages']))
class Server(ThreadingHTTPServer):
    def get_request(self):
        sock,addr=super().get_request()
        sock.settimeout(6)
        return ctx.wrap_socket(sock,server_side=True,do_handshake_on_connect=False),addr
ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
ctx.load_cert_chain(base/"cert.pem",base/"key.pem")
Server(("127.0.0.1",18762),Handler).serve_forever()

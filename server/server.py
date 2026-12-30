import json, sqlite3, threading, time, calendar, datetime as dt
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
lock = threading.Lock()
db = sqlite3.connect('/data/weigh.db', check_same_thread=False)
db.execute('create table if not exists w(id text primary key,t integer,lb real,updated integer,deleted integer default 0)')

def rows(where=''):
    return [dict(zip(('id','t','lb','updated','deleted'), r)) for r in db.execute('select id,t,lb,updated,deleted from w '+where+' order by t')]

def merge(items):
    for r in items:  # newest edit of each entry wins
        db.execute('insert into w values(?,?,?,?,?) on conflict(id) do update set t=excluded.t,lb=excluded.lb,updated=excluded.updated,deleted=excluded.deleted where excluded.updated>w.updated',
                   (str(r['id']), int(r['t']), float(r['lb']), int(r['updated']), int(r['deleted'])))

def day(ms):
    return dt.datetime.fromtimestamp(ms/1000 - 8*3600, dt.timezone.utc).date()

def import_mfp(doc):
    res = doc['outcome']['results']
    year, later, dated = dt.date.today().year, None, []
    for r in reversed(res):  # dates have no year: walk backwards from the newest
        m, d = map(int, r['date'].split('/'))
        if later is None and dt.date(year, m, d) > dt.date.today() + dt.timedelta(1): year -= 1
        if later is not None and (m, d) > later: year -= 1
        later = (m, d)
        dated.append((dt.date(year, m, d), float(r['total'])))
    have = {day(x['t']) for x in rows('where deleted=0')}
    n = 0
    for date, lb in reversed(dated):
        if lb <= 0: continue
        if date not in have:
            t = calendar.timegm((date.year, date.month, date.day, 20, 0, 0)) * 1000
            n += db.execute('insert or ignore into w values(?,?,?,?,0)', ('mfp-%s' % date, t, lb, 1)).rowcount
    return n

PAGE = '''<!doctype html><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1"><title>Weigh</title>
<style>:root{color-scheme:light dark;--bg:#f6f5f4;--card:#fff;--ink:#1c1c1f}@media(prefers-color-scheme:dark){:root{--bg:#111113;--card:#1c1c20;--ink:#ededef}}
body{font:16px system-ui,sans-serif;max-width:720px;margin:auto;padding:20px;background:var(--bg);color:var(--ink)}
#now{font-size:56px;font-weight:300}#chg,.m,footer{color:#8b8d98}#chips{margin:16px 0 8px}
button{font:inherit;border:0;border-radius:20px;padding:8px 16px;background:none;color:#8b8d98;cursor:pointer}button.on{background:#e5484d;color:#fff}
svg{display:block;width:100%;height:260px;background:var(--card);border-radius:16px;touch-action:pan-y;user-select:none}text{font-size:12px;fill:#8b8d98}
.row{display:flex;align-items:center;padding:14px 4px;border-bottom:1px solid #8884}.row span:first-child{flex:1}.row b{font-size:18px;font-weight:400;width:80px;text-align:right}.m{font-size:13px}
footer{margin-top:24px;font-size:14px}a{color:#e5484d}</style>
<div id=now>-- lb</div><div id=chg></div><div id=chips><button>30 days</button><button>90 days</button><button>All</button></div>
<svg id=c></svg><div id=list></div>
<footer><p><a href=/export.csv>Download CSV</a></p><p><a id=mfp target=_blank rel=noreferrer>Get MyFitnessPal weight JSON</a></p><p>Import MyFitnessPal JSON: <input type=file id=f></p></footer>
<script>
let all=[],shown=[],range=1,xy=[]
const days=[30,90,0]
const fmt=(t,o)=>new Date(t).toLocaleDateString('en-US',o)
const short={month:'short',day:'numeric'},long={weekday:'short',month:'short',day:'numeric',year:'numeric'}
const day=t=>{const q=new Date(t);return Date.UTC(q.getFullYear(),q.getMonth(),q.getDate())/864e5}
const diff=(a,b)=>(a-b>=0?'+':'')+(a-b).toFixed(1)
const line=(a,b,p,q,dash)=>'<path d="M'+a+' '+b+'L'+p+' '+q+'" stroke="#e5484d" stroke-width=2 stroke-linecap=round '+(dash?'stroke-dasharray="5 4"':'')+' />'
const dot=(x,y,r,fill)=>'<circle cx='+x+' cy='+y+' r='+r+' fill="'+(fill||'#e5484d')+'" />'
const label=(x,y,s,a)=>'<text x='+x+' y='+y+' text-anchor='+(a||'start')+'>'+s+'</text>'
function draw(pick){const d=shown,W=c.clientWidth,H=260;xy=[]
if(!d.length){c.innerHTML=label(16,130,'No entries in this range');return}
const v=d.map(r=>r.lb),lo=Math.min(...v)-1,hi=Math.max(...v)+1,a=d[0].t,span=(d[d.length-1].t-a)||1,L=40,R=W-12,T=14,B=H-28
const x=t=>L+(R-L)*(t-a)/span,y=l=>B-(B-T)*(l-lo)/(hi-lo)
let s=''
for(let i=0;i<4;i++){const g=B-(B-T)*i/3;s+='<path d="M'+L+' '+g+'H'+R+'" stroke="#8884" />'+label(8,g+4,Math.round(lo+(hi-lo)*i/3))}
d.forEach((r,i)=>{const X=x(r.t),Y=y(r.lb);xy.push([X,Y])
if(i){const p=d[i-1];let from=x(p.t)
if(day(r.t)-day(p.t)>1){const e=x(Math.max(p.t,r.t-864e5));s+=line(from,y(p.lb),e,y(p.lb),1);from=e}
s+=line(from,y(p.lb),X,Y)}
if(d.length<=45)s+=dot(X,Y,3)})
s+=dot(...xy[d.length-1],5)+label(L,H-8,fmt(a,short))+label(R,H-8,fmt(d[d.length-1].t,short),'end')
if(pick!=null){const [X,Y]=xy[pick],r=d[pick],w=140,left=Math.max(4,Math.min(X-w/2,W-w-4)),top=Y-76>=0?Y-76:Y+28
s+='<path d="M'+X+' '+T+'V'+B+'" stroke="#8b8d98" />'+dot(X,Y,6,'#fff')+dot(X,Y,4)
s+='<rect x='+left+' y='+top+' width='+w+' height=48 rx=10 fill="#2b2b30" />'
s+='<text x='+(left+w/2)+' y='+(top+22)+' text-anchor=middle style="fill:#fff;font-size:17px;font-weight:bold">'+r.lb.toFixed(1)+' lb</text>'
s+='<text x='+(left+w/2)+' y='+(top+39)+' text-anchor=middle style="fill:#fff">'+fmt(r.t,long)+'</text>'}
c.innerHTML=s}
function show(){const n=days[range];shown=n?all.filter(r=>r.t>Date.now()-n*864e5):all
chips.querySelectorAll('button').forEach((b,i)=>b.className=i==range?'on':'')
chg.textContent=shown.length<2?'':diff(shown[shown.length-1].lb,shown[0].lb)+' lb '+(n?'over '+n+' days':'since the start');draw()}
function touch(e){if(!xy.length)return
const at=e.clientX-c.getBoundingClientRect().left;let best=0
xy.forEach((p,i)=>{if(Math.abs(p[0]-at)<Math.abs(xy[best][0]-at))best=i});draw(best)}
c.onpointerdown=c.onpointermove=touch
chips.querySelectorAll('button').forEach((b,i)=>b.onclick=()=>{range=i;show()})
onresize=()=>draw()
// days of history to ask for, counting both May 12 2026 and today
mfp.href='https://www.myfitnesspal.com/api/services/reports/results/progress/1/'+(day(Date.now())-Date.UTC(2026,4,12)/864e5+1)+'?report_name='
async function load(){all=await(await fetch('/data')).json()
if(all.length)now.textContent=all[all.length-1].lb.toFixed(1)+' lb'
let s=''
for(let i=all.length-1;i>=0;i--){const r=all[i];s+='<div class=row><span>'+fmt(r.t,long)+'</span><span class=m>'+(i?diff(r.lb,all[i-1].lb):'')+'</span><b>'+r.lb.toFixed(1)+'</b></div>'}
list.innerHTML=s;show()}
f.onchange=async()=>{const r=await fetch('/import',{method:'POST',headers:{'Content-Type':'application/json'},body:await f.files[0].text()});alert(await r.text());load()}
load()
</script>'''

class H(BaseHTTPRequestHandler):
    def send(self, body, kind='application/json', code=200):
        b = body.encode()
        self.send_response(code); self.send_header('Content-Type', kind+'; charset=utf-8')
        self.send_header('Content-Length', str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_GET(self):
        with lock: live = rows('where deleted=0')
        if self.path == '/': self.send(PAGE, 'text/html')
        elif self.path == '/data': self.send(json.dumps(live))
        elif self.path == '/export.csv': self.send('time_utc,lb\n'+''.join('%s,%s\n' % (time.strftime('%Y-%m-%d %H:%M', time.gmtime(r['t']/1000)), r['lb']) for r in live), 'text/csv')
        else: self.send('not found', 'text/plain', 404)
    def do_POST(self):
        # requiring JSON stops other websites from posting here through your browser
        if self.headers.get('Content-Type','').split(';')[0] != 'application/json': return self.send('JSON only','text/plain',415)
        try:
            doc = json.loads(self.rfile.read(int(self.headers['Content-Length'])))
            with lock, db:
                if self.path == '/sync': merge(doc['rows']); out = json.dumps({'rows': rows()})
                elif self.path == '/import': out = 'Imported %d entries' % import_mfp(doc)
                else: return self.send('not found','text/plain',404)
            self.send(out)
        except Exception as e:
            self.send('Bad request: %s' % e, 'text/plain', 400)

ThreadingHTTPServer(('', 8765), H).serve_forever()

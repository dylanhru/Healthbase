"""Fetches Java test libraries and what they need, checking each against the checksum its repository publishes. Arguments: folder, group:name:version ..."""
import sys,os,re,hashlib,urllib.request,xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor
R=["https://repo1.maven.org/maven2","https://dl.google.com/dl/android/maven2"]
N="{http://maven.apache.org/POM/4.0.0}"
out=sys.argv[1]; os.makedirs(out,exist_ok=True); cache={}
def fetch(p):
    for r in R:
        try:
            d=urllib.request.urlopen(r+"/"+p,timeout=60).read(); s=urllib.request.urlopen(r+"/"+p+".sha1",timeout=30).read().decode().split()[0][:40]
            assert hashlib.sha1(d).hexdigest()==s,p; return d
        except urllib.error.HTTPError: pass
    raise Exception("missing "+p)
def pom(g,a,v):
    k=(g,a,v)
    if k in cache: return cache[k]
    x=ET.fromstring(fetch(f"{g.replace('.','/')}/{a}/{v}/{a}-{v}.pom")); props={};dm={}
    p=x.find(N+"parent")
    if p is not None:
        _,props,dm,_=pom(*(p.find(N+t).text.strip() for t in("groupId","artifactId","version"))); props=dict(props);dm=dict(dm)
    for e in x.find(N+"properties") if x.find(N+"properties") is not None else []: props[e.tag.replace(N,"")]=(e.text or "").strip()
    props["project.version"]=v;props["project.groupId"]=g
    def s(t):
        for _ in range(5): t=re.sub(r"\$\{([^}]+)\}",lambda m:props.get(m[1],m[0]),t)
        return t
    f=lambda d,t:s(d.find(N+t).text.strip()) if d.find(N+t) is not None else None
    for d in x.findall(f"{N}dependencyManagement/{N}dependencies/{N}dependency"):
        if f(d,"scope")=="import": dm.update(pom(f(d,"groupId"),f(d,"artifactId"),f(d,"version"))[2])
        else: dm[(f(d,"groupId"),f(d,"artifactId"))]=f(d,"version")
    deps=[(f(d,"groupId"),f(d,"artifactId"),f(d,"version") or dm.get((f(d,"groupId"),f(d,"artifactId")))) for d in x.findall(f"{N}dependencies/{N}dependency") if f(d,"scope") in(None,"compile","runtime") and f(d,"optional")!="true"]
    cache[k]=(x,props,dm,deps); return cache[k]
got={};q=[tuple(c.split(":")) for c in sys.argv[2:]]
while q:
    g,a,v=q.pop(0); v=v.strip("[]")
    if (g,a) in got: continue
    x,_,_,deps=pom(g,a,v); pk=x.find(N+"packaging"); got[(g,a)]=(v,pk.text if pk is not None else "jar"); q+=deps
def jar(i):
    (g,a),(v,pk)=i
    if pk=="pom": return
    for e in(("aar",) if pk=="aar" else ("jar","aar")):
        try: d=fetch(f"{g.replace('.','/')}/{a}/{v}/{a}-{v}.{e}"); break
        except Exception as x: err=x
    else: raise err
    if e=="aar":
        import zipfile,io; d=zipfile.ZipFile(io.BytesIO(d)).read("classes.jar")
    open(f"{out}/{a}-{v}.jar","wb").write(d)
with ThreadPoolExecutor(8) as ex: list(ex.map(jar,got.items()))
print(len(got),"libraries")

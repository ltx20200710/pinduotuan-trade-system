import subprocess, re, os, pathlib, sys
import xml.etree.ElementTree as ET
repo = pathlib.Path.home()/"workspace/proactivity/env-setup/m2repo"
base = "http://insecure.repo1.maven.org/maven2"
env = dict(os.environ)
env["JAVA_HOME"] = str(pathlib.Path.home()/"tools/jdk-17.0.21.1+2")
env["PATH"] = env["JAVA_HOME"]+"/bin:"+str(pathlib.Path.home()/"tools/apache-maven-3.9.9/bin")+":"+env["PATH"]
fetched_new = 0
def fetch(g,a,v,ext,depth=0):
    global fetched_new
    if depth>10 or not v or '$' in v: return False
    path = f"{g.replace('.','/')}/{a}/{v}/{a}-{v}.{ext}"
    dest = repo/path
    new=False
    if not (dest.exists() and dest.stat().st_size>0):
        dest.parent.mkdir(parents=True, exist_ok=True)
        r = subprocess.run(["curl","-sfL","-o",str(dest),f"{base}/{path}"],capture_output=True)
        if r.returncode!=0:
            dest.unlink(missing_ok=True); return False
        fetched_new+=1; new=True; print("fetched",g,a,v,ext,flush=True)
    if ext=="pom":
        try:
            root=ET.parse(dest).getroot()
            ns={'m':'http://maven.apache.org/POM/4.0.0'}
            p=root.find('m:parent',ns) or root.find('parent')
            if p is not None:
                pg=p.findtext('m:groupId',namespaces=ns) or p.findtext('groupId'); pa=p.findtext('m:artifactId',namespaces=ns) or p.findtext('artifactId'); pv=p.findtext('m:version',namespaces=ns) or p.findtext('version')
                if pg and pa and pv: fetch(pg.strip(),pa.strip(),pv.strip(),"pom",depth+1)
        except Exception as e:
            print("pom parse fail",g,a,v,e,flush=True)
    return new
for i in range(400):
    for junk in repo.rglob("*.lastUpdated"): junk.unlink()
    for junk in repo.rglob("_remote.repositories"): junk.unlink()
    before=fetched_new
    r = subprocess.run(["mvn","-o",f"-Dmaven.repo.local={repo}","-DskipTests","package"],
        cwd=pathlib.Path.home()/"workspace/pinduotuan-trade",capture_output=True,text=True,env=env)
    out = r.stdout+r.stderr
    if "BUILD SUCCESS" in out:
        print("BUILD SUCCESS after",i,"rounds, new files",fetched_new); sys.exit(0)
    # classifier artifacts g:a:jar:classifier:version
    for g,a,cl,v in set(re.findall(r"([a-zA-Z0-9_.-]+):([a-zA-Z0-9_.-]+):jar:([a-zA-Z0-9_.-]+):([a-zA-Z0-9_.-]+)", out)):
        fetch(g,a,v,"pom")
        dest=repo/f"{g.replace('.','/')}/{a}/{v}/{a}-{v}-{cl}.jar"
        if not dest.exists():
            dest.parent.mkdir(parents=True,exist_ok=True)
            r=subprocess.run(["curl","-sfL","-o",str(dest),f"{base}/{g.replace('.','/')}/{a}/{v}/{a}-{v}-{cl}.jar"],capture_output=True)
            if r.returncode==0:
                globals()['fetched_new']+=1; print("fetched classifier",g,a,v,cl,flush=True)
            else: dest.unlink(missing_ok=True)
    coords=set(re.findall(r"([a-zA-Z0-9_.-]+):([a-zA-Z0-9_.-]+):(pom|jar|war):([a-zA-Z0-9_.-]+)", out))
    for g,a,t,v in coords:
        for ext in (["pom"] if t=="pom" else ["pom","jar"]):
            fetch(g,a,v,ext)
    # also fetch parents of all poms already in repo (catch descriptor failures)
    for pom in list(repo.rglob("*.pom")):
        try:
            root=ET.parse(pom).getroot(); ns={'m':'http://maven.apache.org/POM/4.0.0'}
            p=root.find('m:parent',ns) or root.find('parent')
            if p is not None:
                pg=p.findtext('m:groupId',namespaces=ns) or p.findtext('groupId'); pa=p.findtext('m:artifactId',namespaces=ns) or p.findtext('artifactId'); pv=p.findtext('m:version',namespaces=ns) or p.findtext('version')
                if pg and pa and pv and '$' not in pv: fetch(pg.strip(),pa.strip(),pv.strip(),"pom")
        except Exception: pass
    if fetched_new==before:
        print("STUCK round",i); print("\n".join([l for l in out.splitlines() if "ERROR" in l][:15])); sys.exit(1)
    print("round",i,"new",fetched_new-before,flush=True)
print("too many rounds")

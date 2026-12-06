from pathlib import Path
import hashlib,zipfile
root=Path(__file__).resolve().parents[1];dst=root/'dist';dst.mkdir(exist_ok=True)
def files():
    for p in sorted(root.rglob('*')):
        r=p.relative_to(root)
        if any(x in {'.git','.build','.gradle','build','dist','__pycache__','.idea'} for x in r.parts):continue
        if p.is_file() and p.name not in {'local.properties','.dirkeep'} and p.suffix not in {'.jks','.keystore'}:yield p,r
with zipfile.ZipFile(dst/'OneDriveRtspAdmin-prepared-project.zip','w',zipfile.ZIP_DEFLATED) as z:
    for p,r in files():z.write(p,'OneDriveRtspAdmin/'+r.as_posix())
with (dst/'SHA256SUMS.txt').open('w') as f:
    for p in sorted(dst.iterdir()):
        if p.suffix in {'.apk','.zip'}: f.write(hashlib.sha256(p.read_bytes()).hexdigest()+'  '+p.name+'\n')

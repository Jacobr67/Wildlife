"""Makes the mod's animal files from the CC0 tevy.dev glTF models.
For each species and LOD: lod<L>.wm (tools/towm.mjs), color<L>.jpg (base colour, JPEG q92) and normal<L>.png (normal map
RGB + roughness in alpha; a flat normal when the LOD has no normal map). Downloads the models if missing and checks
their SHA-256 against tevy-index.json (the site's own index).
Needs: node with tools/node_modules (@gltf-transform/core, @gltf-transform/extensions, meshoptimizer), KTX-Software 'ktx'
on PATH (or KTX env var), Python 3 with Pillow.  Usage: python3 tools/build_assets.py <glb-cache-dir> <out animals dir>"""
import json, os, sys, subprocess, hashlib, urllib.request, tempfile
from PIL import Image
HERE = os.path.dirname(os.path.abspath(__file__))
SPECIES = {'fox': 'red-fox', 'deer': 'roe-deer', 'hare': 'mountain-hare', 'crow': 'hooded-crow', 'reindeer': 'reindeer', 'pig': 'pig',
           'cow': 'dairy-cow', 'moose': 'moose', 'bat': 'bat', 'fish': 'reef-fish', 'shark': 'reef-shark', 'manta': 'manta-ray'}
cache, out = sys.argv[1], sys.argv[2]
KTX = os.environ.get('KTX', 'ktx')
index = {m['slug']: m for m in json.load(open(os.path.join(HERE, 'tevy-index.json')))}
os.makedirs(cache, exist_ok=True)
for key, slug in SPECIES.items():
    m = index[slug]
    assert m['license'] == 'CC0-1.0', slug
    d = os.path.join(out, key); os.makedirs(d, exist_ok=True)
    for f in m['files']:
        lod = f['lod']; glb = os.path.join(cache, f'{slug}-lod{lod}.glb')
        if not os.path.exists(glb): urllib.request.urlretrieve('https://tevy.dev' + f['path'], glb)
        if hashlib.sha256(open(glb, 'rb').read()).hexdigest() != f['sha256']: raise SystemExit('hash mismatch ' + glb)
        with tempfile.TemporaryDirectory() as tmp:
            pre = os.path.join(tmp, 't')
            subprocess.run(['node', os.path.join(HERE, 'towm.mjs'), glb, os.path.join(d, f'lod{lod}.wm'), pre], check=True, stdout=subprocess.DEVNULL)
            def png(name):
                k = f'{pre}-{name}.ktx2'
                if not os.path.exists(k): return None
                p = f'{pre}-{name}.png'; subprocess.run([KTX, 'extract', '--transcode', 'rgba8', k, p], check=True)
                return Image.open(p)
            col, nrm, mr = png('color'), png('normal'), png('mr')
            col.convert('RGB').save(os.path.join(d, f'color{lod}.jpg'), quality=92, subsampling=0, optimize=True)
            size = nrm.size if nrm else (mr.size if mr else (64, 64))
            n = nrm.convert('RGB') if nrm else Image.new('RGB', size, (128, 128, 255))
            r = mr.convert('RGB').split()[1].resize(size, Image.BILINEAR) if mr else Image.new('L', size, 230)
            Image.merge('RGBA', (*n.split(), r)).save(os.path.join(d, f'normal{lod}.png'), optimize=True)
    print(key, slug, 'ok')

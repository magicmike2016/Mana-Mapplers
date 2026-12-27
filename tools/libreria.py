#!/usr/bin/env python3
"""
Arma la librería del escáner: qué cartas existen, en qué ediciones, y una huella de 24 bytes de cada ilustración.
No guarda ninguna imagen. Los datos vienen de Scryfall (https://scryfall.com/docs/api/bulk-data).

  python3 tools/libreria.py salida/

Si en salida/ ya está huellas.bin, solo baja las imágenes de las cartas nuevas. Lo corre GitHub cada semana
(.github/workflows/libreria.yml). El formato lo lee app/.../scan/Library.kt; si cambia aquí, cambia allá.
"""
import datetime, gzip, hashlib, io, json, struct, sys, threading, time, uuid, zlib
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import numpy as np, requests
from PIL import Image

UA = {'User-Agent': 'Mazoteca/0.10 (+https://github.com/magicmike2016/Mana-Mapplers)', 'Accept': 'application/json'}
NO_LAYOUT = {'token', 'emblem', 'art_series', 'double_faced_token'}
NO_SET = {'unk', 'ounk'}                       # cartas de prueba hechas a mano
LANGS = ['en', 'es', 'fr', 'de', 'it', 'pt', 'ja', 'ko', 'ru', 'zhs', 'zht', 'he', 'la', 'grc', 'ar', 'sa', 'ph', 'qya']
FIN = {'nonfoil': 1, 'foil': 2, 'etched': 4}

# ---- huella: se recorta la zona del dibujo, se reduce a 32x32 y se guarda el signo de 192 frecuencias bajas ----
BOX = (6 / 73, 11 / 102, 67 / 73, 56 / 102)
K, N, BITS = 17, 32, 192
ORDER = sorted(((u, v) for u in range(K) for v in range(K)), key=lambda p: (100 * (p[0] + p[1]) + 2 * p[0] * p[1], p[0]))[1:BITS + 1]
DCT = np.array([[np.cos(np.pi * (2 * x + 1) * u / (2 * N)) for x in range(N)] for u in range(K)], np.float32)
IU = [u for u, _ in ORDER]; IV = [v for _, v in ORDER]

def print_of(im):
    w, h = im.size
    a = np.asarray(im.convert('L').resize((N, N), Image.BOX, box=(BOX[0] * w, BOX[1] * h, BOX[2] * w, BOX[3] * h)), np.float32)
    return np.packbits((DCT @ a @ DCT.T)[IU, IV] > 0).tobytes()

def catalog():
    b = next(x for x in requests.get('https://api.scryfall.com/bulk-data', headers=UA, timeout=60).json()['data'] if x['type'] == 'default_cards')
    raw = requests.get(b['jsonl_download_uri'], headers=UA, timeout=600).content
    for line in gzip.GzipFile(fileobj=io.BytesIO(raw)):
        line = line.strip().rstrip(b',')
        if not line.startswith(b'{'): continue
        c = json.loads(line)
        if 'paper' not in c['games'] or c['digital'] or c['layout'] in NO_LAYOUT or c['set'] in NO_SET: continue
        f = c.get('card_faces') or [{}]
        im = c.get('image_uris') or f[0].get('image_uris') or {}
        yield dict(id=c['id'], name=c['name'], set=c['set'], sn=c['set_name'], num=c['collector_number'], date=c['released_at'], lang=c['lang'], fin=c['finishes'], artist=c.get('artist') or '',
                   type=c.get('type_line') or ' // '.join(x.get('type_line', '') for x in f), ci=c.get('color_identity', []), ok=c['image_status'] == 'highres_scan', has=c['image_status'] not in ('missing', 'placeholder'),
                   front=im.get('small'), back=(f[1].get('image_uris') or {}).get('small') if len(f) > 1 else None)

def load(p):
    d = {}
    if p.exists():
        b = p.read_bytes()
        for i in range(0, len(b), 42): d[b[i:i + 17]] = (b[i + 17:i + 41], b[i + 41])
    return d

def fingerprints(cards, old):
    """clave: id de Scryfall + cara. El último byte dice si la imagen ya era la definitiva; si no, se vuelve a bajar."""
    new = {}; todo = []
    for c in cards:
        for face, url in enumerate((c['front'], c['back'])):
            if not url or not c['has']: continue
            k = uuid.UUID(c['id']).bytes + bytes([face]); o = old.get(k)
            if o and (o[1] or not c['ok']): new[k] = o
            else: todo.append((k, url, c['ok']))
    print('huellas guardadas', len(new), 'por bajar', len(todo), flush=True)
    loc = threading.local(); bad = []
    def one(t):
        k, url, ok = t
        if not hasattr(loc, 's'): loc.s = requests.Session(); loc.s.headers.update(UA | {'Accept': 'image/*'})
        for a in range(4):
            try:
                r = loc.s.get(url, timeout=20); r.raise_for_status(); new[k] = (print_of(Image.open(io.BytesIO(r.content))), int(ok)); return
            except Exception as e:
                if a == 3: bad.append(str(e)[:90])
                time.sleep(1 + a)
    with ThreadPoolExecutor(12) as p: list(p.map(one, todo))
    if len(bad) > max(50, len(todo) // 20): sys.exit(f'Fallaron {len(bad)} imágenes: {bad[:3]}')
    if bad: print('sin imagen', len(bad))
    return new

def build(cards, fp):
    names = sorted({c['name'] for c in cards}); ni = {n: i for i, n in enumerate(names)}
    sets = sorted({(c['set'], c['sn'].replace('\t', ' ')) for c in cards}); si = {s: i for i, (s, _) in enumerate(sets)}
    artists = sorted({c['artist'] for c in cards}); ai = {a: i for i, a in enumerate(artists)}
    tl = {}; ci = {}
    for c in cards: tl.setdefault(c['name'], c['type']); ci.setdefault(c['name'], c['ci'])
    types = sorted(set(tl.values())); ti = {t: i for i, t in enumerate(types)}
    cards = sorted(cards, key=lambda c: c['num']); cards.sort(key=lambda c: c['date'], reverse=True); cards.sort(key=lambda c: ni[c['name']])
    # reimpresiones con el mismo dibujo en el mismo marco comparten huella
    arts = []; art = np.full(len(cards), 0xFFFFFFFF, '<u4'); extra = []; same = {}
    pc = np.array([bin(i).count('1') for i in range(256)], np.uint8)
    def group(name, h):
        a = np.frombuffer(h, np.uint8)
        for j in same.setdefault(name, []):
            if pc[a ^ np.frombuffer(arts[j], np.uint8)].sum() <= 14: return j
        arts.append(h); same[name].append(len(arts) - 1); return len(arts) - 1
    for i, c in enumerate(cards):
        k = uuid.UUID(c['id']).bytes
        if (h := fp.get(k + b'\0')): art[i] = group(c['name'], h[0])
        if (h := fp.get(k + b'\1')): extra.append((i, group(c['name'] + '/2', h[0])))
    count = np.zeros(len(names), '<u2')
    for c in cards: count[ni[c['name']]] += 1
    col = lambda f, t: np.array([f(c) for c in cards], t).tobytes()
    text = lambda l: '\n'.join(x.replace('\n', ' ') for x in l).encode()
    parts = [text(names), np.array([ti[tl[n]] for n in names], '<u2').tobytes(), bytes(sum(1 << 'WUBRG'.index(x) for x in ci[n]) for n in names), text(types),
             text(f'{a}\t{b}' for a, b in sets), text(artists), count.tobytes(),
             col(lambda c: si[c['set']], '<u2'), text(c['num'] for c in cards), col(lambda c: (datetime.date.fromisoformat(c['date']) - datetime.date(1990, 1, 1)).days, '<u2'),
             col(lambda c: ai[c['artist']], '<u2'), col(lambda c: sum(FIN.get(f, 0) for f in c['fin']) | (LANGS.index(c['lang']) if c['lang'] in LANGS else 0) << 3, 'u1'),
             art.tobytes(), b''.join(uuid.UUID(c['id']).bytes for c in cards), b''.join(arts), np.array(extra, '<u4').tobytes()]
    raw = b'MZL1' + b''.join(struct.pack('<I', len(p)) + p for p in parts)
    z = zlib.compressobj(9, zlib.DEFLATED, -15); out = z.compress(raw) + z.flush()
    print('cartas', len(names), 'ediciones', len(cards), 'dibujos', len(arts), 'colecciones', len(sets), 'MB', round(len(out) / 1e6, 2), 'sin comprimir', round(len(raw) / 1e6, 2))
    return out, len(raw), dict(cards=len(names), prints=len(cards), arts=len(arts))

def main():
    d = Path(sys.argv[1] if len(sys.argv) > 1 else 'salida'); d.mkdir(parents=True, exist_ok=True)
    cards = list(catalog())
    if len(cards) < 90_000: sys.exit(f'Scryfall mandó solo {len(cards)} cartas; se deja la librería anterior.')
    fp = fingerprints(cards, load(d / 'huellas.bin'))
    out, size, info = build(cards, fp)
    (d / 'huellas.bin').write_bytes(b''.join(k + h + bytes([ok]) for k, (h, ok) in sorted(fp.items())))
    (d / 'libreria.bin').write_bytes(out)
    (d / 'manifest.json').write_text(json.dumps(dict(format=1, date=datetime.date.today().isoformat(), size=len(out), raw=size, sha256=hashlib.sha256(out).hexdigest(), **info)))

if __name__ == '__main__': main()

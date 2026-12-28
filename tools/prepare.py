"""Makes src/main/resources/data from the open data. Needs rasterio, pyproj, numpy, pillow, scipy.

Heights and aerial photo: BEV, CC BY 4.0. Map of the 1820s: Land Oberoesterreich, CC BY 4.0. Buildings: OpenStreetMap, ODbL. Engraving: Michael Wening, 1721, public domain."""
import io, json, os, sys, urllib.parse, urllib.request, zipfile
import numpy as np, rasterio
from PIL import Image, ImageDraw
from pyproj import Transformer
from rasterio.enums import Resampling
from rasterio.transform import Affine, from_origin
from rasterio.warp import reproject
from rasterio.windows import Window
from scipy import ndimage

os.environ.update(GDAL_DISABLE_READDIR_ON_OPEN='EMPTY_DIR', GDAL_CACHEMAX='512')
Image.MAX_IMAGE_PIXELS = None
OUT = os.path.join(os.path.dirname(__file__), '../src/main/resources/data')
T = 'CRS3035RES50000mN2750000E4550000'
BEV = '/vsicurl/https://data.bev.gv.at/download/'
SURFACE, GROUND = f'{BEV}ALS/DSM/20250915/ALS_DSM_{T}.tif', f'{BEV}ALS/DTM/20250915/ALS_DTM_{T}.tif'
PHOTO = f'{BEV}DOP/20220128/DOP_{T}_20220128.tif'
to = Transformer.from_crs(4326, 3035, always_xy=True)
CX, CY = map(round, to.transform(13.1497, 48.1052))  # the middle of the picture, meters
HALF, FAR, STEP = 1500, 5600, 8  # half of the inner square and of the outer one, and meters per cell of the outer one


def read(path, half, size, how):
    with rasterio.open(path) as r:
        c, q = ~r.transform * (CX - half, CY + half)
        c2, q2 = ~r.transform * (CX + half, CY - half)
        w = Window(round(min(c, c2)), round(min(q, q2)), round(abs(c2 - c)), round(abs(q2 - q)))
        a = r.read(window=w, out_shape=(r.count, size, size), resampling=how)
        return a if q < q2 else a[:, ::-1]  # north is up


def fetch(url, data=None):
    ask = urllib.request.Request(url, data=data, headers={'User-Agent': 'demo-research/1.0'})
    return urllib.request.urlopen(ask, timeout=120).read()


class Web(io.RawIOBase):
    """A file on the web that is read in pieces."""

    def __init__(self, url, block=4 << 20):
        self.url, self.at, self.block, self.keep = url, 0, block, {}
        self.size = int(self.ask(0, 0).headers['Content-Range'].split('/')[1])

    def ask(self, a, b):
        return urllib.request.urlopen(urllib.request.Request(self.url, headers={'User-Agent': 'demo-research/1.0', 'Range': f'bytes={a}-{b}'}), timeout=120)

    def seekable(self):
        return True

    def readable(self):
        return True

    def tell(self):
        return self.at

    def seek(self, to_, how=0):
        self.at = to_ if how == 0 else self.at + to_ if how == 1 else self.size + to_
        return self.at

    def readinto(self, b):
        n = min(len(b), self.size - self.at)
        if n <= 0:
            return 0
        k = self.at // self.block
        if k not in self.keep:
            if len(self.keep) > 8:
                self.keep.pop(next(iter(self.keep)))
            self.keep[k] = self.ask(k * self.block, min(self.size, (k + 1) * self.block) - 1).read()
        d = self.keep[k][self.at - k * self.block:][:n]
        b[:len(d)] = d
        self.at += len(d)
        return len(d)


def old_map():
    """The map of the 1820s, on both squares. Its tiles are kept in the folder given as the first argument."""
    keep = sys.argv[1] if len(sys.argv) > 1 else '.'
    files = zipfile.ZipFile(Web('https://e-gov.ooe.gv.at/at.gv.ooe.dorisdaten/Braunau.zip'))
    near, far = np.zeros((3, 4 * HALF, 4 * HALF), 'uint8'), np.zeros((3, 2 * FAR // STEP, 2 * FAR // STEP), 'uint8')
    for k in ('4433', '4434', '4533', '4534'):
        tile = f'{keep}/{k}.jp2'
        if not os.path.exists(tile):
            open(tile, 'wb').write(files.read(k + '.JP2'))
        a, _, _, e, x, y = map(float, files.read(k + '.J2w').split())
        with rasterio.open(tile) as t:
            src = t.read([1, 2, 3])
        for out, half, cell, how in ((near, HALF, 0.5, Resampling.bilinear), (far, FAR, STEP, Resampling.average)):
            part = np.zeros_like(out)
            reproject(src, part, src_transform=Affine(a, 0, x - a / 2, 0, e, y - e / 2), src_crs='EPSG:31255',
                      dst_transform=from_origin(CX - half, CY + half, cell, cell), dst_crs='EPSG:3035', resampling=how)
            out[:, part.max(0) > 0] = part[:, part.max(0) > 0]
    return near, far


def old_houses(near):
    """Finds red (stone) and yellow (wood) houses. Their heights are a guess: a wall and a roof."""
    r, g, b = [ndimage.median_filter(c, 5).astype(float) for c in near]  # without the thin ink
    stone = (r - g > 62) & (b - g > 8) & (r > 120)
    wood = (r - b > 75) & (r - g < 62) & (g - b > 42) & (r > 140)
    high, kind = np.zeros(r.shape), np.zeros(r.shape, 'uint8')
    many = [0, 0]
    for n, (mask, wall, roof) in enumerate(((stone, 6.0, 5.0), (wood, 3.5, 3.5))):
        mask = ndimage.binary_opening(ndimage.binary_closing(mask, np.ones((5, 5))), np.ones((6, 6)))
        parts, count = ndimage.label(mask)
        size = ndimage.sum(mask, parts, range(count + 1))
        mask = mask & (size >= 100)[parts]  # 25 square meters
        many[n] = int((size >= 100).sum())
        inside = ndimage.distance_transform_edt(ndimage.binary_fill_holes(mask) if n else mask) / 2
        high = np.where(mask, wall + np.minimum(inside * 0.9, roof), high)
        kind = np.where(mask, n + 1, kind)
    print('stone and wood on the map:', many)
    cells = lambda a: a.reshape(2 * HALF, 2, 2 * HALF, 2).max((1, 3))
    return cells(high), cells(kind)


def main():
    os.makedirs(OUT, exist_ok=True)
    top, ground = read(SURFACE, HALF, 2 * HALF, Resampling.nearest)[0], read(GROUND, HALF, 2 * HALF, Resampling.nearest)[0]
    high = np.clip(top - ground, 0, 63.75)
    Image.fromarray(np.round((ground - 400) * 50).astype('uint16')).save(f'{OUT}/ground.png')  # 2 cm
    cells = 2 * FAR // STEP
    far = read(SURFACE, FAR, cells, Resampling.average)[0]
    Image.fromarray(np.round((np.clip(far, 400, 1000) - 400) * 50).astype('uint16')).save(f'{OUT}/far.png')
    Image.fromarray(read(PHOTO, HALF, 4 * HALF, Resampling.average).transpose(1, 2, 0)).save(f'{OUT}/photo.jpg', quality=82)
    Image.fromarray(read(PHOTO, FAR, cells, Resampling.average).transpose(1, 2, 0)).save(f'{OUT}/far.jpg', quality=88)

    near, wide = old_map()
    print('map without paper:', (near.max(0) == 0).mean(), (wide.max(0) == 0).mean())
    Image.fromarray(near.transpose(1, 2, 0)).save(f'{OUT}/map.jpg', quality=80)
    Image.fromarray(wide.transpose(1, 2, 0)).save(f'{OUT}/farmap.jpg', quality=88)
    old_high, old_kind = old_houses(near)

    q = '[out:json][timeout:90][bbox:48.0905,13.1280,48.1200,13.1715];(way["building"];relation["building"];);out body geom;'
    shapes = json.loads(fetch('https://overpass-api.de/api/interpreter', urllib.parse.urlencode({'data': q}).encode()))['elements']
    ids = Image.new('I', (2 * HALF, 2 * HALF))
    pen = ImageDraw.Draw(ids)
    square = np.array([[-27, 22], [75, -285]], float)  # the two ends of the town square
    away = [0.0]
    known = [{'address': '', 'name': '', 'height': 0, 'area': 0, 'old': 0}]

    def line(points):
        return [(x - CX + HALF, HALF - y + CY) for x, y in (to.transform(p['lon'], p['lat']) for p in points)]
    for s in shapes:
        rings = [(s['geometry'], True)] if 'geometry' in s else [(m['geometry'], m['role'] != 'inner') for m in s.get('members', []) if 'geometry' in m]
        rings = [(line(g), outer) for g, outer in rings if len(g) > 3]
        if not rings:
            continue
        x, y = np.mean(rings[0][0], axis=0) - HALF
        d = square[1] - square[0]
        f = np.clip(np.dot([x, -y] - square[0], d) / d.dot(d), 0, 1)
        far_away = np.hypot(*([x, -y] - square[0] - f * d))
        old = np.hypot(x + 50, -y - 119) < 25 or np.hypot(x - 25, -y - 44) < 25  # the church and the castle
        away.append(0 if old else max(40, far_away))
        tags = s.get('tags', {})
        street, number = tags.get('addr:street') or tags.get('addr:place') or '', tags.get('addr:housenumber') or ''
        known.append({'address': f'{street} {number}'.strip() if street else '', 'name': tags.get('name', '')})
        for ring, outer in rings:
            pen.polygon(ring, fill=len(away) - 1 if outer else 0)
        if old:
            print('old:', s.get('tags', {}).get('name'), round(x), round(-y))
    ids = np.array(ids)
    ids = np.where(ids > 0, ids, ndimage.grey_dilation(ids, 3))  # a wall belongs to its house
    house = ids > 0
    yy, xx = np.mgrid[0:2 * HALF, 0:2 * HALF]
    px, py = xx - HALF, HALF - yy
    d = square[1] - square[0]
    f = np.clip(((px - square[0][0]) * d[0] + (py - square[0][1]) * d[1]) / d.dot(d), 0, 1)
    dist = np.hypot(px - square[0][0] - f * d[0], py - square[0][1] - f * d[1])
    away = np.array(away)
    there = ndimage.binary_dilation(old_kind > 0, np.ones((3, 3)))
    share = ndimage.mean(there, ids, range(len(away)))
    on_old = (share > 0.5) & (away > 0)
    on_old[0] = False
    print('houses of today where the map has one:', on_old.sum(), 'and the church and the castle')
    away[on_old] = 8
    flat, which = ids.ravel(), old_kind.ravel()
    area, wood = np.bincount(flat, minlength=len(away)), np.bincount(flat[which == 2], minlength=len(away))
    stone = np.bincount(flat[which == 1], minlength=len(away))
    order = np.argsort(flat, kind='stable')
    parts = np.split(high.ravel()[order], np.cumsum(area)[:-1])
    for i in range(1, len(away)):
        known[i]['height'] = round(float(np.percentile(parts[i], 95)), 1) if area[i] else 0
        known[i]['area'] = int(area[i])
        # 0 no house found on the old map, 1 stone, 2 wood, 3 only on a part of the place
        known[i]['old'] = 0 if not area[i] or share[i] < 0.05 else 3 if share[i] <= 0.5 else 1 if stone[i] >= wood[i] else 2
    Image.fromarray(ids.astype('uint16')).save(f'{OUT}/houses.png', optimize=True)
    with open(f'{OUT}/houses.json', 'w') as f:
        json.dump(known, f, ensure_ascii=False, separators=(',', ':'))
    when = np.where(house, away[ids], np.maximum(40, dist))
    high[(~house) & (high < 1.2)] = 0  # cars and fences
    church = high[HALF - 119 - 25:HALF - 119 + 25, HALF - 50 - 30:HALF - 50 + 30]
    print('church', church.max(), 'castle', high[HALF - 64:HALF - 24, HALF + 5:HALF + 45].max(), 'houses', len(away) - 1, 'ground at church', ground[HALF - 119, HALF - 50])
    layers = np.stack([np.round(high * 4), np.clip(np.round(when / 8), 0, 255), house * 255.0], -1).astype('uint8')
    Image.fromarray(layers).save(f'{OUT}/things.png', optimize=True)

    old_high[ndimage.binary_dilation(when == 0, np.ones((9, 9)))] = 0  # the church and the castle are measured
    Image.fromarray(np.stack([np.round(old_high * 4), old_kind * 100.0, old_kind * 0.0], -1).astype('uint8')).save(f'{OUT}/old.png', optimize=True)

    sheet = os.path.join(OUT, 'wening.jpg')
    raw = fetch('https://upload.wikimedia.org/wikipedia/commons/0/02/Wening_B038b_Mattighofen%2C_Markt.jpg')
    open(sheet, 'wb').write(raw)
    Image.open(sheet).convert('L').resize((2400, 866), Image.LANCZOS).save(sheet, quality=88)
    for n in sorted(os.listdir(OUT)):
        print(n, os.path.getsize(f'{OUT}/{n}') // 1024, 'KB')


main()

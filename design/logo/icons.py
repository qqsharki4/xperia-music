"""Рисует стили иконок: python3 icons.py <chrome-headless-shell> [превью.png [стили через запятую]]. Нужен Pillow.

Рисунки берёт из funnel.svg и tornado.svg, кладёт слои в res/drawable-nodpi. Холст 108x108, видна середина 18..90.
"""
import math, random, re, subprocess, sys, tempfile
from concurrent.futures import ThreadPoolExecutor
from math import cos, sin, pi
from pathlib import Path
from PIL import Image

HERE = Path(__file__).parent
RES = HERE.parent.parent / 'app/src/main/res'
SHAPES = {}
for n in ('funnel', 'tornado'):
    s = (HERE / f'{n}.svg').read_text()
    SHAPES[n] = (re.search(r'<g transform="([^"]+)"', s).group(1), re.findall(r'<path d="([^"]+)"', s))

def P(d, **a): return f'<path d="{d}" ' + ' '.join(f'{k.replace("_","-")}="{v}"' for k, v in a.items()) + '/>'
def C(x, y, r, **a): return f'<circle cx="{x:.2f}" cy="{y:.2f}" r="{r:.2f}" ' + ' '.join(f'{k.replace("_","-")}="{v}"' for k, v in a.items()) + '/>'
def rect(fill): return f'<rect width="108" height="108" fill="{fill}"/>'
def lin(id, stops, x1=0, y1=0, x2=0, y2=108):
    return f'<linearGradient id="{id}" gradientUnits="userSpaceOnUse" x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}">' + ''.join(f'<stop offset="{o}" stop-color="{c}"/>' for o, c in stops) + '</linearGradient>'
def rad(id, stops, x=54, y=54, r=54):
    return f'<radialGradient id="{id}" gradientUnits="userSpaceOnUse" cx="{x}" cy="{y}" r="{r}">' + ''.join(f'<stop offset="{o}" stop-color="{c}"/>' for o, c in stops) + '</radialGradient>'
def star(x, y, r, k=.2, a0=0):
    return 'M' + 'L'.join(f'{x+(r if i%2==0 else r*k)*cos(a0+i*pi/4):.2f} {y+(r if i%2==0 else r*k)*sin(a0+i*pi/4):.2f}' for i in range(8)) + 'Z'

FILTERS = '''<filter id="shadow" x="-30%" y="-30%" width="160%" height="160%"><feDropShadow dx="0" dy="1.6" stdDeviation="1.8" flood-color="#000" flood-opacity=".35"/></filter>
<filter id="soft" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="7"/></filter>
<filter id="blur2" x="-50%" y="-50%" width="200%" height="200%"><feGaussianBlur stdDeviation="2.4"/></filter>
<filter id="edge" x="-20%" y="-20%" width="140%" height="140%"><feMorphology in="SourceAlpha" operator="erode" radius="1.25" result="e"/><feComposite in="SourceGraphic" in2="e" operator="out"/></filter>
<filter id="thin" x="-20%" y="-20%" width="140%" height="140%"><feMorphology in="SourceAlpha" operator="erode" radius=".55" result="e"/><feComposite in="SourceGraphic" in2="e" operator="out"/></filter>
<filter id="rough" x="-20%" y="-20%" width="140%" height="140%"><feTurbulence type="fractalNoise" baseFrequency=".32" numOctaves="3" seed="4"/><feDisplacementMap in="SourceGraphic" scale="2.2" xChannelSelector="R" yChannelSelector="G"/></filter>
<filter id="wash" x="0" y="0" width="100%" height="100%"><feTurbulence type="fractalNoise" baseFrequency=".035 .05" numOctaves="4" seed="8"/><feColorMatrix values="0 0 0 0 1  0 0 0 0 1  0 0 0 0 1  1.6 0 0 0 -.62"/></filter>
<filter id="crack" x="0" y="0" width="100%" height="100%"><feTurbulence type="turbulence" baseFrequency=".045 .03" numOctaves="3" seed="12"/><feColorMatrix values="0 0 0 0 1  0 0 0 0 1  0 0 0 0 1  -5 0 0 0 .75"/></filter>
<filter id="wood" x="0" y="0" width="100%" height="100%"><feTurbulence type="fractalNoise" baseFrequency=".018 .5" numOctaves="3" seed="3"/><feColorMatrix values="0 0 0 0 .3  0 0 0 0 .02  0 0 0 0 0  2.4 0 0 0 -1.15"/></filter>'''

class Shape:
    def __init__(s, name):
        s.name = name; s.t, s.paths = SHAPES[name]
        s.clip = '<clipPath id="shape">' + ''.join(f'<path transform="{s.t}" d="{d}"/>' for d in s.paths) + '</clipPath>'
    def flat(s, fill, extra=''): return f'<g transform="{s.t}" fill="{fill}" {extra}>' + ''.join(f'<path d="{d}"/>' for d in s.paths) + '</g>'
    def fat(s, c): return s.flat(c, f'stroke="{c}" stroke-width="3.8" stroke-linejoin="round"')
    def filled(s, art, extra=''): return f'<g {extra}><g clip-path="url(#shape)">{art}</g></g>'
    def points(s):
        """Точки контура каждой части на холсте."""
        tx, ty, k = map(float, re.match(r'translate\(([-\d.]+) ([-\d.]+)\) scale\(([\d.]+)\)', s.t).groups())
        out = []
        for d in s.paths:
            seg = [list(map(float, c.split())) for c in re.findall(r'C([^CZ]+)', d)]
            out.append([(tx + k * (c[4] - 54), ty + k * (c[5] - 54)) for c in seg])
        return out

def scatter(seed, n, lo=8, hi=100):
    r = random.Random(seed); return [(r.uniform(lo, hi), r.uniform(lo, hi), r.random(), r.random()) for _ in range(n)]

def osu():
    b = rect('#FF66AB')
    for x, y, u, v in scatter(5, 34, 0, 108):
        r = 5 + 15 * u; b += P(f'M{x} {y-r}L{x+r*.87} {y+r/2}L{x-r*.87} {y+r/2}Z', fill='#FFFFFF' if v > .5 else '#C2277A', opacity=f'{.1+.16*abs(v-.5):.2f}')
    return b, lambda s: s.flat('#FFFFFF', 'filter="url(#shadow)"')

QUAD = [('#EA4335', -150, -35), ('#4285F4', -35, 45), ('#34A853', 45, 140), ('#FBBC04', 140, 210)]
def quad(r=80, cx=54, cy=54):
    f = lambda a: f'{cx+r*cos(math.radians(a)):.1f} {cy+r*sin(math.radians(a)):.1f}'
    return ''.join(P(f'M{cx} {cy}L{f(a)}L{f((a+b)/2)}L{f(b)}Z', fill=c, stroke=c, stroke_width='.4') for c, a, b in QUAD)
def google():
    def fg(s):
        if s.name == 'tornado': return f'<g transform="{s.t}">' + ''.join(P(d, fill=c) for d, c in zip(s.paths, ('#EA4335', '#FBBC04', '#4285F4', '#34A853', '#EA4335'))) + '</g>'
        return s.filled(quad()) + f'<g transform="{s.t}">{P(s.paths[1], fill="#4285F4")}</g>'
    return rect('#FFFFFF'), fg
def google26():
    return rect('#FFFFFF'), lambda s: s.filled(rect('#4285F4') + f'<g filter="url(#soft)">{quad()}</g>')

def googleblue():
    """Три синих тона, разрезанных дугами."""
    art = rect('#0B57D0') + P('M0 0H74C68 34 46 58 0 66Z', fill='#5B8DFF') + C(56, 98, 35, fill='#AFC6FF')
    def fg(s):
        return s.filled(art) + (f'<g transform="{s.t}">{P(s.paths[1], fill="#0B57D0")}</g>' if s.name == 'funnel' else '')
    return rect('#FFFFFF'), fg
def googleblue26():
    """Синий, который светлеет до сиреневого в углу."""
    g = '<defs><radialGradient id="f" gradientUnits="userSpaceOnUse" cx="0" cy="0" r="1" gradientTransform="translate(78 28) rotate(135) scale(56 38)"><stop offset=".25" stop-color="#A9A6FF"/><stop offset="1" stop-color="#0A85FF"/></radialGradient></defs>'
    return rect('#FFFFFF'), lambda s: g + s.flat('url(#f)')

def nasa():
    b = rect('#103C94') + ''.join(C(x, y, .25 + .55 * u ** 3, fill='#FFF', opacity=f'{.5+.5*v:.2f}') for x, y, u, v in scatter(3, 110, 0, 108))
    b += ''.join(P(star(x, y, 2 + 1.4 * u, .12), fill='#FFF') for x, y, u, v in scatter(21, 7, 20, 88))
    b += '<ellipse cx="54" cy="57" rx="35" ry="11" transform="rotate(-14 54 57)" fill="none" stroke="#FFF" stroke-width=".7"/>'
    b += P('M8 70C38 64 74 46 100 16C84 48 52 68 8 74Z', fill='#F0390C')
    return b, lambda s: s.flat('#FFFFFF') + P('M20 90C40 62 66 54 98 22C74 58 44 68 20 90Z', fill='#F0390C')

def cyberpunk():
    b = rect('#0B0710') + '<defs>' + rad('g', [(0, '#5A0F5E'), (1, '#0B0710')], 54, 60, 50) + '</defs>' + rect('url(#g)')
    b += ''.join(P(f'M0 {y}H108', stroke='#00F0FF', stroke_width='.35', opacity='.28') for y in range(0, 109, 3))
    b += P('M0 27H30L35 32H52M108 78H80L74 84H60', stroke='#00F0FF', stroke_width='.9', fill='none') + P('M16 80h11v3h-11zM82 24h9v2.4h-9z', fill='#FF2A6D')
    def fg(s):
        e = lambda c, x: f'<g transform="translate({x} 0)" filter="url(#edge)">{s.flat(c)}</g>'
        return f'<g filter="url(#blur2)" opacity=".36">{s.flat("#FCEE0A")}</g>' + e('#00F0FF', -1.5) + e('#FF2A6D', 1.5) + e('#FCEE0A', 0)
    return b, fg

def psychosis():
    b = rect('#F5EBEB') + ''.join(P(f'M54 52L{54+90*cos(a*pi/18+.05*(a%3)):.1f} {52+90*sin(a*pi/18+.05*(a%3)):.1f}', stroke='#7A98CC', stroke_width='.6') for a in range(36))
    b += ''.join(C(54, 52, r, fill='none', stroke='#7A98CC', stroke_width='.5') for r in (31, 39))
    for x, y, r, k in ((26, 80, 6.5, 0), (84, 79, 8, 1), (80, 25, 5, 0)):  # шары с искажённой шахматкой
        b += C(x, y, r, fill='#FFF')
        for i in range(-4, 4):
            for j in range(10):
                if (i + j) % 2: continue
                q = lambda t, a: f'{x+r*sin(t*pi/8)*cos(a*pi/5+t*.3):.2f} {y+r*sin(t*pi/8)*sin(a*pi/5+t*.3):.2f}'
                if i >= 0: b += P(f'M{q(i,j)}L{q(i,j+1)}L{q(i+1,j+1)}L{q(i+1,j)}Z', fill='#111')
        b += C(x, y, r, fill='none', stroke='#111', stroke_width='.6')
    for x, y, w in ((27, 27, 8), (55, 86.5, 6)):  # глаза
        b += P(f'M{x-w} {y}Q{x} {y-w*.95} {x+w} {y}Q{x} {y+w*.95} {x-w} {y}Z', fill='#FFF', stroke='#1D35FF', stroke_width='1.2') + C(x, y, w * .36, fill='#1D35FF') + C(x, y, w * .15, fill='#111')
    return b, lambda s: f'{s.fat("#F5EBEB")}' + s.flat('#5F7FBF')

def space():
    b = '<defs>' + rad('g', [(0, '#151B5C'), (1, '#04051C')], 54, 54, 60) + '</defs>' + rect('url(#g)')
    b += ''.join(C(x, y, .2 + .4 * u, fill='#FFF', opacity=f'{.3+.5*v:.2f}') for x, y, u, v in scatter(9, 60, 0, 108))
    for x, y, r, a in ((82, 80, 11, 0), (28, 29, 5.5, .5), (84, 31, 6.5, .2), (25, 77, 6, .7), (56, 21.5, 3.6, 0), (88, 54, 3, 0), (20, 53, 4, .4), (52, 87, 3, 0)):
        b += C(x, y, r * .8, fill='#FFC94A', opacity='.35', filter='url(#blur2)') + P(star(x, y, r, .26, a), fill='#FFC94A')
    return b, lambda s: '<defs>' + lin('f', [(0, '#FFFFFF'), (1, '#C3B6E6')], 40, 24, 66, 84) + f'</defs><g filter="url(#blur2)">{s.flat("#3E6BFF")}</g><g opacity=".35">{s.fat("#7FA0FF")}</g>' + s.flat('url(#f)')

def human():
    b = rect('#FFF1D8')
    def blob(cx, cy, r, n, k, ph, **a):
        pts = [(cx + (r if i % 2 == 0 else r * k) * cos(ph + i * pi / n), cy + (r if i % 2 == 0 else r * k) * sin(ph + i * pi / n)) for i in range(2 * n)]
        d = ''; m = len(pts)
        for i in range(m):
            p, q, o = pts[i], pts[(i + 1) % m], pts[i - 1]
            d += (f'M{(o[0]+p[0])/2:.1f} {(o[1]+p[1])/2:.1f}' if i == 0 else '') + f'Q{p[0]:.1f} {p[1]:.1f} {(p[0]+q[0])/2:.1f} {(p[1]+q[1])/2:.1f}'
        return P(d + 'Z', **a)
    b += '<defs><pattern id="ch" width="8" height="8" patternUnits="userSpaceOnUse"><rect width="8" height="8" fill="#FFF1D8"/><rect width="4" height="4" fill="#CFCFFF"/><rect x="4" y="4" width="4" height="4" fill="#CFCFFF"/><path d="M0 0H8M0 4H8M0 0V8M4 0V8" stroke="#8D8DFF" stroke-width=".3"/></pattern></defs>'
    b += blob(80, 28, 34, 5, .3, .4, fill='url(#ch)', stroke='#0000FF', stroke_width='.9') + blob(26, 82, 36, 6, .32, .1, fill='url(#ch)', stroke='#0000FF', stroke_width='.9')
    b += P('M54 54L0 26L0 52ZM54 54L30 0L58 0ZM54 54L108 44L108 82ZM54 54L62 108L88 108ZM54 54L0 92L14 108Z', fill='#0000FF', stroke='#0000FF', stroke_width='4', stroke_linejoin='round')
    return b, lambda s: f'{s.fat("#0000FF")}' + s.flat('#FFF1D8')

def sunset():
    b = '<defs>' + lin('g', [(.15, '#8FB4FF'), (.42, '#C9A0FF'), (.65, '#FF9BD2'), (.88, '#FFA27A')], 10, 8, 98, 100) + '</defs>' + rect('url(#g)')
    return b, lambda s: '<defs>' + lin('f', [(0, '#3A2F46'), (1, '#17121D')], 40, 22, 60, 86) + '</defs>' + s.flat('url(#f)', 'filter="url(#shadow)"')

def amethyst():
    b = '<defs>' + rad('g', [(0, '#5B2C78'), (.55, '#241A33'), (1, '#121016')], 58, 56, 52) + '</defs>' + rect('url(#g)')
    def fg(s):
        r = random.Random(6); n = 6; w = 72 / n
        p = [[(18 + w * i + (r.uniform(-4, 4) if 0 < i < n else 0), 18 + w * j + (r.uniform(-4, 4) if 0 < j < n else 0)) for i in range(n + 1)] for j in range(n + 1)]
        art = '<defs>' + lin('f', [(.1, '#4F6BFF'), (.5, '#9A4DF2'), (.95, '#F04BE0')], 24, 22, 80, 86) + '</defs>' + rect('url(#f)')
        for j in range(n):
            for i in range(n):
                a, b_, c, d = p[j][i], p[j][i+1], p[j+1][i+1], p[j+1][i]
                for t in ((a, b_, c), (a, c, d)): art += P('M' + 'L'.join(f'{x:.1f} {y:.1f}' for x, y in t) + 'Z', fill='#FFF' if r.random() > .5 else '#1B0050', opacity=f'{r.uniform(.02,.3):.2f}', stroke='#E3C8FF', stroke_width='.25')
        return f'<g filter="url(#blur2)" opacity=".75">{s.flat("#A04DFF")}</g>' + s.filled(art) + f'<g filter="url(#thin)">{s.flat("#E6CBFF")}</g>'
    return b, fg

def aurora():
    b = '<defs>' + lin('g', [(.1, '#F7C6F7'), (.45, '#FF8CCB'), (.7, '#FF6B9E'), (.95, '#FFA083')], 12, 10, 96, 98) + '</defs>' + rect('url(#g)')
    b += P('M-6 66C24 40 46 78 74 50S104 30 116 34V8C84 10 74 34 50 38S16 30 -6 44Z', fill='#FFE3F6', opacity='.55', filter='url(#soft)')
    return b, lambda s: s.flat('#FFFFFF')

def glacier():
    b = '<defs>' + rad('g', [(0, '#2F86D6'), (1, '#0B3F86')], 54, 50, 62) + '</defs>' + rect('url(#g)') + '<g opacity=".25"><rect width="108" height="108" filter="url(#crack)"/></g>'
    def fg(s):
        r = random.Random(2); ice = ''
        for pts in s.points():
            x0, x1 = min(p[0] for p in pts), max(p[0] for p in pts)
            n = max(2, round((x1 - x0) / 5)) if s.name == 'funnel' else 2
            for i in range(n):
                x = x0 + (x1 - x0) * (i + .5 + r.uniform(-.2, .2)) / n if s.name == 'funnel' else sorted(pts, key=lambda p: -p[1])[0][0] + (i - .5) * 2.6
                y = max((p[1] for p in pts if abs(p[0] - x) < 1.8), default=0)
                if y: ice += P(f'M{x-1.5:.1f} {y-1.6:.1f}L{x+1.5:.1f} {y-1.6:.1f}L{x+r.uniform(-.2,.2):.1f} {y+r.uniform(2.5,6.5):.1f}Z', fill='#D9F2FF')
        art = '<defs>' + lin('f', [(0, '#F2FCFF'), (.45, '#9ADAF7'), (1, '#4BA8E2')], 48, 22, 60, 84) + '</defs>' + rect('url(#f)') + '<rect width="108" height="108" filter="url(#crack)" opacity=".7"/>'
        return f'<g filter="url(#shadow)"><g filter="url(#rough)">{ice}{s.filled(art)}<g filter="url(#edge)" opacity=".85">{s.flat("#FFFFFF")}</g></g></g>'
    return b, fg

def splat(seed, n, x0, y0, x1, y1, w, big):
    """Брызги вдоль линии: капли, вытянутые по ходу."""
    r = random.Random(seed); a = math.degrees(math.atan2(y1 - y0, x1 - x0)); o = ''
    for _ in range(n):
        t = r.random(); off = r.gauss(0, w); x = x0 + (x1 - x0) * t - off * sin(math.radians(a)); y = y0 + (y1 - y0) * t + off * cos(math.radians(a)); q = big * r.random() ** 2.5 + .35
        o += f'<ellipse cx="{x:.1f}" cy="{y:.1f}" rx="{q*r.uniform(1,3.2):.2f}" ry="{q:.2f}" transform="rotate({a:.0f} {x:.1f} {y:.1f})"/>'
    return o
def invincible():
    b = rect('#1BA5EE') + '<g fill="#07090C" filter="url(#rough)">' + splat(4, 60, 4, 60, 70, 4, 7, 2.4) + splat(8, 70, 30, 108, 108, 46, 8, 2.6) + splat(15, 26, 0, 100, 60, 60, 10, 1.4) + P('M0 47C24 36 40 20 62 4L66 6C46 26 28 40 0 52ZM44 108C64 88 86 78 108 56V62C90 80 68 92 50 108Z') + '</g>'
    return b, lambda s: f'{s.fat("#07090C")}' + s.filled(rect('#FFE600') + '<g fill="#D0101B" filter="url(#rough)">' + splat(5, 46, 28, 76, 86, 34, 4, 3) + P('M30 78C48 62 66 56 88 30L92 36C72 62 52 68 34 82Z') + '</g>')

def flower(x, y, r, c, a0, inner='#48D3EA'):
    petals = lambda q, f: ''.join(C(x + r * .58 * cos(a0 + i * 2 * pi / 5), y + r * .58 * sin(a0 + i * 2 * pi / 5), q, fill=f) for i in range(5))
    return petals(r * .43, c) + petals(r * .31, inner) + C(x, y, r * .3, fill=inner) + C(x, y, r * .24, fill=c) + C(x, y, r * .13, fill=inner)
def sponge():
    b = '<defs>' + lin('g', [(.1, '#5FF0F2'), (.6, '#33C3E8'), (1, '#1E78D0')]) + '</defs>' + rect('url(#g)') + flower(83, 27, 19, '#2C6FC4', .3) + flower(27, 83, 17, '#8CCF74', .8, '#2BA6DE') + flower(86, 78, 9, '#1F86C4', 0, '#2BA6DE') + flower(24, 34, 8, '#2F9FC9', .5) + '<rect width="108" height="108" filter="url(#wash)" opacity=".28"/>'
    def fg(s):
        holes = ''.join(f'<ellipse cx="{x:.1f}" cy="{y:.1f}" rx="{1+2.3*u:.1f}" ry="{.8+1.9*u:.1f}" fill="#C98F00" opacity=".75"/><ellipse cx="{x+.4:.1f}" cy="{y+.5:.1f}" rx="{.7+1.8*u:.1f}" ry="{.5+1.4*u:.1f}" fill="#A87300" opacity=".55"/>' for x, y, u, v in scatter(33, 95, 18, 90))
        return '<defs>' + lin('f', [(0, '#FFF06A'), (1, '#F7B500')], 40, 22, 62, 86) + f'</defs><g filter="url(#shadow)">{s.filled(rect("url(#f)")+holes)}<g filter="url(#thin)">{s.flat("#B98200")}</g></g>'
    return b, fg

def guitar():
    dark, wood = '#3A1D0D', '#FFE6CB'
    b = rect(wood) + C(54, 54, 34, fill=dark) + ''.join(C(54, 54, r, fill='none', stroke=dark, stroke_width=w) for r, w in ((37.5, 1.1), (45, 2.2)))
    lines = ''.join(P(f'M-10 {y+22}L118 {y-22}', stroke='{}', stroke_width=f'{1.9-.18*i:.2f}') for i, y in enumerate((30, 40, 50, 60, 70, 80)))
    b += lines.replace('{}', dark) + '<clipPath id="hole"><circle cx="54" cy="54" r="34"/></clipPath><g clip-path="url(#hole)">' + lines.replace('{}', wood) + '</g>'
    return b, lambda s: f'{s.fat(dark)}' + s.flat(wood)

def candy():
    b = '<defs>' + rad('g', [(.1, '#FFF3C9'), (.55, '#FF9A4D'), (1, '#FF4E1A')], 54, 54, 56) + '</defs>' + rect('url(#g)')
    art = rect('#FF7A00') + P('M0 0H50C40 40 44 70 20 108H0Z', fill='#FFE81A') + P('M50 0C40 40 44 70 20 108H38C60 70 52 40 64 0Z', fill='#FFB000') + P('M74 0C68 40 78 60 66 108H108V0Z', fill='#FFFFFF') + P('M74 0C68 40 78 60 66 108H60C72 60 62 40 68 0Z', fill='#FFD0B0')
    def fg(s):
        gloss = f'<g clip-path="url(#shape)"><g transform="translate(1.1 1.6)" filter="url(#thin)" opacity=".85">{s.flat("#FFFFFF")}</g></g>'
        return f'{s.fat("#2B0F06")}' + s.filled(art) + gloss
    return b, fg

def winter():
    b = rect('#E8302F') + ''.join(C(x, y, 1 + 2.4 * u * u, fill='#FFF', opacity=f'{.35+.6*v:.2f}') for x, y, u, v in scatter(41, 26, 14, 94))
    b += P('M0 82C16 74 24 86 40 82S62 74 74 81S94 84 108 76V108H0Z', fill='#FFFFFF')
    def fg(s):
        snow = f'<g clip-path="url(#shape)"><g transform="translate(0 2.4)" opacity="1">{s.flat("#D9E9F7")}</g></g>'
        return f'<g filter="url(#shadow)">{s.flat("#FFFFFF")}{snow}</g>'
    return b, fg

def avatar():
    b = rect('#A92314') + '<rect width="108" height="108" filter="url(#wood)" opacity=".8"/>'
    for k in range(10):  # языки ветра по кругу
        a = k * pi / 5; r = 32 + 9 * (k % 2); L = 1.0
        f = lambda t, q: f'{54+q*cos(t):.1f} {54+q*sin(t):.1f}'
        b += P(f'M{f(a,r)}A{r} {r} 0 0 1 {f(a+L,r)}L{f(a+L+.18,r+4.5)}A{r+5} {r+5} 0 0 0 {f(a+.25,r+3.6)}Z', fill='#7A170C')
    def fg(s):
        swirl = ''
        for k in range(3):
            pts = [(54 + (3 + 27 * u) * cos(k * 2 * pi / 3 + 2.6 * u), 54 + (3 + 27 * u) * sin(k * 2 * pi / 3 + 2.6 * u)) for u in [i / 20 for i in range(21)]]
            swirl += P('M' + 'L'.join(f'{x:.1f} {y:.1f}' for x, y in pts), fill='none', stroke='#B5281A', stroke_width='2.4', stroke_linecap='round')
        return f'{s.fat("#6B1409")}' + s.filled(rect('#EBC08A') + swirl)
    return b, fg

STYLES = dict(osu=osu, googleblue=googleblue, googleblue26=googleblue26, google=google, google26=google26, nasa=nasa, cyberpunk=cyberpunk, psychosis=psychosis, space=space, human=human, sunset=sunset,
              amethyst=amethyst, aurora=aurora, glacier=glacier, invincible=invincible, sponge=sponge, guitar=guitar, candy=candy, winter=winter, avatar=avatar)

def render(chrome, svg, out):
    with tempfile.TemporaryDirectory() as t:
        Path(t, 'i.html').write_text(f'<body style="margin:0;background:transparent"><svg xmlns="http://www.w3.org/2000/svg" width="432" height="432" viewBox="0 0 108 108" style="display:block">{svg}</svg>')
        subprocess.run([chrome, '--no-sandbox', '--default-background-color=00000000', f'--screenshot={t}/i.png', '--window-size=432,432', f'file://{t}/i.html'], check=True, capture_output=True)
        Image.open(f'{t}/i.png').convert('RGBA').save(out, 'WEBP', quality=88, method=6)

def wire():
    """Вписывает стили в манифест и значки лаунчера. Названия для людей лежат в AppIcon.kt."""
    aliases = ''
    for n in SHAPES:
        for k in STYLES:
            (RES / f'mipmap-anydpi-v26/ic_launcher_{n}_{k}.xml').write_text(f'''<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_back_{k}" />
    <foreground android:drawable="@drawable/ic_{n}_{k}" />
    <monochrome android:drawable="@drawable/ic_{n}" />
</adaptive-icon>
''')
            aliases += f'''        <activity-alias android:name=".Icon{n.title()}{k.title()}" android:enabled="false" android:exported="true" android:icon="@mipmap/ic_launcher_{n}_{k}" android:targetActivity=".MainActivity">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity-alias>
'''
    f = RES.parent / 'AndroidManifest.xml'; a, b = '        <!-- Стили, вписывает design/logo/icons.py -->\n', '        <!-- Конец стилей -->\n'
    s = f.read_text(); f.write_text(s[:s.index(a) + len(a)] + aliases + s[s.index(b):])

if __name__ == '__main__':
    if sys.argv[1] == 'wire': wire(); sys.exit()
    chrome = sys.argv[1]; out = RES / 'drawable-nodpi'; out.mkdir(exist_ok=True)
    only = [k for k in sys.argv[3].split(',') if k] if len(sys.argv) > 3 else STYLES
    jobs = []
    for k in only:
        back, front = STYLES[k]()
        jobs.append((f'<defs>{FILTERS}</defs>{back}', out / f'ic_back_{k}.webp'))
        for n in SHAPES:
            s = Shape(n); jobs.append((f'<defs>{FILTERS}{s.clip}</defs>{front(s)}', out / f'ic_{n}_{k}.webp'))
    with ThreadPoolExecutor(3) as pool: list(pool.map(lambda j: render(chrome, *j), jobs))
    if len(sys.argv) > 2:
        W = Image.new('RGB', (10 * 230 + 10, 4 * 230 + 10), 'white')
        for i, k in enumerate(STYLES):
            for j, n in enumerate(SHAPES):
                im = Image.open(out / f'ic_back_{k}.webp').convert('RGBA'); im.alpha_composite(Image.open(out / f'ic_{n}_{k}.webp').convert('RGBA'))
                W.paste(im.crop((72, 72, 360, 360)).resize((220, 220)).convert('RGB'), (10 + i % 10 * 230, 10 + (i // 10 * 2 + j) * 230))
        W.save(sys.argv[2])

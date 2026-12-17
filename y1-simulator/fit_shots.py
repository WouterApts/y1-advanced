"""Fit the flight model (Measured in ShotGeometry.kt) to shot recorder logs and print it as Kotlin.

    uv run --python 3.12 --with numpy --with scipy y1-simulator/fit_shots.py \
        captures/shot-recorder/2026-11-23 captures/shot-recorder/2026-11-27

The last folder is the reference, and the app uses its launch speeds. Each log in an earlier folder gets its own
launch speed factor, because balls, battery and temperature change from day to day. Where the reference has a
Baseline sweep, it replaces the earlier no-spin Baseline shots from wheel 196 up.

Straight balls (pan 2100) fit the flight. Aimed balls set the directions, then fit a speed factor for a head turned
5° and 10°; the app keeps --aimed-loss of that slowdown. Wheel 250's extra angle is fitted on its own, to the straight
speed-12 Baseline balls of every log (--top-both-days). Neither stage uses the net checks.
"""
import argparse, glob, json, os
import numpy as np
from scipy.optimize import least_squares

G = 9.81

SPORTS = {
    'tennis': dict(
        r=0.033,
        baseline=11.885,
        net_centre=0.914,
        net_post=1.07,
        net_reach=6.4,
        nodes=np.array([154, 196, 206, 212, 218, 224, 232, 240, 250], float),
        elevations=np.array([1305, 1500, 1630, 1745, 1890, 2025, 2215, 2320, 2465, 2590, 2740, 2900], float),
        marks={'BASELINE': 0, 'M1': 1, 'M2': 2, 'M3': 3, 'M4': 4, 'M5': 5, 'T': 11.885 - 6.4},
        baseline_bag='BASELINE',
        left=(2700, 2400),
        right=(1400, 1850),
        side_limit=1.0,
        drag_prior=(0.0225, 0.0025),
        drag_upper=0.08,
        top_wheel=250,
    ),
    'pickleball': dict(
        r=0.037,
        baseline=6.706,
        net_centre=0.864,
        net_post=0.914,
        net_reach=3.048 + 0.305,
        nodes=np.array([158, 162, 168, 175, 181, 186, 191, 196, 203, 210, 224, 238], float),
        elevations=np.array([1305 + 145 * i for i in range(12)], float),
        marks={'PICKLEBALL_BASELINE': 0, 'PICKLEBALL_M1': 1, 'PICKLEBALL_M2': 2, 'PICKLEBALL_M3': 3,
               'PICKLEBALL_KITCHEN': 6.706 - 2.134},
        baseline_bag='PICKLEBALL_BASELINE',
        left=(3000, 2600),
        right=(1300, 1850),
        side_limit=0.7,
        drag_prior=(0.056, 0.008),
        drag_upper=0.12,
        top_wheel=None,
    ),
}

R = SPORTS['tennis']['r']
NODES = SPORTS['tennis']['nodes']
ELEVATIONS = SPORTS['tennis']['elevations']
BASELINE, BAG_BACK, CENTRE = SPORTS['tennis']['baseline'], 0.30, 2100
MARKS = SPORTS['tennis']['marks']
LEFT, RIGHT = SPORTS['tennis']['left'], SPORTS['tennis']['right']
SIDE_LIMIT = SPORTS['tennis']['side_limit']
NET_CENTRE, NET_POST, NET_REACH = SPORTS['tennis']['net_centre'], SPORTS['tennis']['net_post'], SPORTS['tennis']['net_reach']
BASELINE_BAG = SPORTS['tennis']['baseline_bag']
DRAG_UPPER = SPORTS['tennis']['drag_upper']
TOP_WHEEL = SPORTS['tennis']['top_wheel']
NS, NE = len(NODES), len(ELEVATIONS)


def configure_sport(sport):
    global R, NODES, ELEVATIONS, BASELINE, MARKS, LEFT, RIGHT, SIDE_LIMIT
    global NET_CENTRE, NET_POST, NET_REACH, BASELINE_BAG, DRAG_UPPER, TOP_WHEEL, NS, NE
    cfg = SPORTS[sport]
    R, NODES, ELEVATIONS = cfg['r'], cfg['nodes'], cfg['elevations']
    BASELINE, MARKS = cfg['baseline'], cfg['marks']
    LEFT, RIGHT, SIDE_LIMIT = cfg['left'], cfg['right'], cfg['side_limit']
    NET_CENTRE, NET_POST, NET_REACH = cfg['net_centre'], cfg['net_post'], cfg['net_reach']
    BASELINE_BAG, DRAG_UPPER, TOP_WHEEL = cfg['baseline_bag'], cfg['drag_upper'], cfg['top_wheel']
    NS, NE = len(NODES), len(ELEVATIONS)
    Model.TOP = NS + NE + 3
    Model.FIRST_AIM = NS + NE + 5


def net_height(x):
    """Net height across the court, matching ShotGeometry.netHeight."""
    return NET_CENTRE + (NET_POST - NET_CENTRE) * np.minimum(np.abs(x) / NET_REACH, 1)


def load(folders):
    """Every ball with a bounce or a Net tap. Logs from the last folder have session 0, the others 1, 2, …"""
    rows, names = [], []
    for f, folder in enumerate(folders):
        for path in sorted(glob.glob(folder + '/*.jsonl')):
            records = [json.loads(line) for line in open(path) if line.strip()]
            header = records[0]
            reference = f == len(folders) - 1
            if not reference:
                names.append(os.path.basename(path))
            session = 0 if reference else len(names)
            undone = {r['id'] for r in records if r['type'] == 'undo'}
            for r in records:
                if r['type'] != 'ball' or r['id'] in undone or r['landing'] not in ('bounce', 'net'):
                    continue
                # Older logs put the outlet, not the bag's back, on the mark, so the launch point comes from the mark.
                rows.append(dict(r, z0=-BASELINE + MARKS[header['bag']] + BAG_BACK, session=session,
                                 log=os.path.basename(path), test=header['bag']))
    return rows, names


def superseded(r, rows):
    return (r['session'] != 0 and r['test'] == BASELINE_BAG and r['wheelA'] == r['wheelB'] >= NODES[1]
            and any(o['session'] == 0 and o['test'] == BASELINE_BAG for o in rows))


def bearing(r):
    return float(np.degrees(np.arctan2(r['x'], r['z'] - r['z0'])))


def drop_mistaps(rows):
    """Drops bounces that fly off their pan's median bearing. Returns the kept rows and the medians."""
    bounces = [r for r in rows if r['landing'] == 'bounce']
    medians = {pan: float(np.median([bearing(r) for r in bounces if r['pan'] == pan]))
               for pan in sorted({r['pan'] for r in bounces})}
    medians[CENTRE] = 0.0
    kept = []
    for r in rows:
        if r['landing'] == 'bounce':
            d = np.hypot(r['x'], r['z'] - r['z0'])
            side = d * (np.sin(np.radians(bearing(r))) - np.sin(np.radians(medians[r['pan']])))
            if abs(side) > SIDE_LIMIT:
                print(f"dropped {r['log']} ball {r['id']}: pan {r['pan']} flew {bearing(r):+.1f}°, "
                      f"{side:+.1f} m beside its pan's median of {medians[r['pan']]:+.1f}°")
                continue
        kept.append(r)
    return kept, medians


def arrays(rows, medians):
    a = {k: np.array([r[k] for r in rows], float) for k in ('wheelA', 'wheelB', 'elevation', 'z0', 'session')}
    a['session'] = a['session'].astype(int)
    # An aimed ball crosses the net further along its line, and off centre, where the net is higher.
    heading = np.radians([medians.get(r['pan'], 0.0) for r in rows])
    a['net_d'] = -a['z0'] / np.cos(heading)
    a['net'] = net_height(-a['z0'] * np.tan(heading))
    a['turn'] = np.abs(np.degrees(heading))
    a['straight'] = np.array([r['pan'] == CENTRE for r in rows])
    a['bounce'] = np.array([r['landing'] == 'bounce' for r in rows])
    a['observed'] = np.array([np.hypot(r['x'], r['z'] - r['z0']) if r['landing'] == 'bounce' else np.nan for r in rows])
    a['short'] = np.array([r['landing'] == 'bounce' and r['z'] < 0 for r in rows])
    return a


def simulate(v, theta, spin, net_d, drag, lift, h0, dt=0.01):
    """Ball bottom height and distance along the aim, with the net [net_d] along it. Returns bounce distance and
    height at the net."""
    n = len(v)
    d, y = np.zeros(n), np.full(n, h0 - R)
    vd, vy = v * np.cos(theta), v * np.sin(theta)
    land, at_net = np.full(n, np.nan), np.full(n, -1.0)

    def acc(vd, vy):
        s = np.hypot(vd, vy)
        return -drag * s * vd - lift * spin * vy, -G - drag * s * vy + lift * spin * vd

    for _ in range(int(8 / dt)):
        a1 = acc(vd, vy)
        a2 = acc(vd + a1[0] * dt / 2, vy + a1[1] * dt / 2)
        a3 = acc(vd + a2[0] * dt / 2, vy + a2[1] * dt / 2)
        a4 = acc(vd + a3[0] * dt, vy + a3[1] * dt)
        nd = d + dt * vd + dt * dt / 6 * (a1[0] + a2[0] + a3[0])
        ny = y + dt * vy + dt * dt / 6 * (a1[1] + a2[1] + a3[1])
        vd = vd + dt / 6 * (a1[0] + 2 * a2[0] + 2 * a3[0] + a4[0])
        vy = vy + dt / 6 * (a1[1] + 2 * a2[1] + 2 * a3[1] + a4[1])
        cross = (at_net < 0) & (d < net_d) & (nd >= net_d)
        at_net = np.where(cross, y + (net_d - d) / np.maximum(nd - d, 1e-9) * (ny - y), at_net)
        hit = np.isnan(land) & (y > 0) & (ny <= 0)
        land = np.where(hit, d + y / np.maximum(y - ny, 1e-9) * (nd - d), land)
        d, y = nd, ny
        if not np.isnan(land).any():
            break
    return land, at_net


class Model:
    """Parameter layout: speed at the first node and rises, angle at the first elevation and rises, drag, lift,
    the angle change per 10 wheel values above 224, the extra angle at wheel 250, launch height, the aimed speed
    factors at the 5° and 10° turns, and one speed factor per earlier log."""
    TOP = NS + NE + 3
    FIRST_AIM = NS + NE + 5

    def __init__(self, sessions, height, fit_height, drag_prior, turns):
        self.sessions = sessions
        self.height, self.fit_height, self.drag_prior = height, fit_height, drag_prior
        # The head's turn in degrees at aim 0, 5 and 10.
        self.turns = turns

    def unpack(self, p):
        speeds = p[0] + np.concatenate([[0], np.cumsum(p[1:NS])])
        angles = p[NS] + np.concatenate([[0], np.cumsum(p[NS + 1:NS + NE])])
        drag, lift, flat, top, height = p[NS + NE:NS + NE + 5]
        aimed = np.concatenate([[1.0], p[self.FIRST_AIM:self.FIRST_AIM + 2]])
        factors = np.concatenate([[1.0], p[self.FIRST_AIM + 2:]])
        return speeds, angles, drag, lift, (flat, top), height, aimed, factors

    def pack(self, speeds, angles, drag, lift, flat=0.0, factors=()):
        return np.concatenate([[speeds[0]], np.diff(speeds), [angles[0]], np.diff(angles),
                               [drag, lift, flat, 0.0, self.height, 1.0, 1.0],
                               list(factors) + [1.0] * (self.sessions - len(factors))])

    def bounds(self, flat, top):
        low, high = (0.05, 0.8) if self.fit_height else (self.height - 1e-9, self.height + 1e-9)
        lower = [3] + [0] * (NS - 1) + [-5] + [0] * (NE - 1) + [0, -0.2, -flat - 1e-9, -top - 1e-9, low, 0.85, 0.85] + \
            [0.85] * self.sessions
        upper = [27] + [10] * (NS - 1) + [40] + [15] * (NE - 1) + [DRAG_UPPER, 0.2, flat + 1e-9, top + 1e-9, high, 1.1, 1.1] + \
            [1.15] * self.sessions
        return np.array(lower), np.array(upper)

    def stage(self, aimed):
        """Which parameters each stage fits: everything but the aimed factors, or only those."""
        free = np.zeros(self.FIRST_AIM + 2 + self.sessions, bool)
        free[self.FIRST_AIM:self.FIRST_AIM + 2] = True
        if aimed:
            return free
        free = ~free
        if TOP_WHEEL is None:
            free[self.TOP] = False
        return free


def launch(p, model, a):
    speeds, angles, drag, lift, (flat, top), height, aimed, factors = model.unpack(p)
    wheel = (a['wheelA'] + a['wheelB']) / 2
    v = np.interp(wheel, NODES, speeds)
    # Below the first node the first segment's slope continues.
    slope = (speeds[1] - speeds[0]) / (NODES[1] - NODES[0])
    v = np.where(wheel < NODES[0], np.maximum(2.0, speeds[0] + slope * (wheel - NODES[0])), v)
    v = v * factors[a['session']] * np.interp(a['turn'], model.turns, aimed)
    degrees = (np.interp(a['elevation'], ELEVATIONS, angles) + flat * (wheel - 224) / 10
               + top * np.clip((wheel - 240) / 10, 0, 1))
    spin = (a['wheelA'] - a['wheelB']) / 14
    return v, np.radians(degrees), spin, drag, lift, height


def predict(p, model, a):
    v, theta, spin, drag, lift, height = launch(p, model, a)
    return simulate(v, theta, spin, a['net_d'], drag, lift, height)


def residuals(p, model, a, smooth, distance_only=False):
    land, over = predict(p, model, a)
    b, short = a['bounce'], a['short']
    # Soft L1 on bounces: past one 0.3 m step, a mis-tapped ball's pull stops growing.
    z = np.where(b, (np.nan_to_num(land, nan=40) - np.nan_to_num(a['observed'])) / 0.3, 0)
    robust = np.sign(z) * np.sqrt(2 * (np.sqrt(1 + z * z) - 1))
    # A bounce past the net cleared the tape, so the model's ball must too, with a 10 cm buffer.
    under = np.where(b & ~short & (over >= 0), np.maximum(0, a['net'] + 0.1 - over), 0) / 0.05
    # A Net tap only fails when the model's ball clears the tape.
    cleared = np.where(~b, np.maximum(0, over - a['net']), 0) / 0.05
    if distance_only:
        under, cleared = under * 0, cleared * 0
    speeds, angles, drag, lift, flat, height, aimed, factors = model.unpack(p)
    # The angle's slope per 100 raw changes smoothly between elevations.
    slopes = np.diff(angles) / np.diff(ELEVATIONS) * 100
    bend = np.diff(slopes) / smooth
    # Bounces fit about as well with drag from 0.008 to 0.028, trading it against speed and angle, so a tennis ball's
    # drag decides: 1.2 kg/m³ air, Cd about 0.6, 6.7 cm and 57.7 g give 0.0225 per metre. Speed factors stay near 1.
    centre, spread = model.drag_prior
    priors = [(drag - centre) / spread] + list((factors[1:] - 1) / 0.05)
    return np.concatenate([robust, under, cleared, bend, priors])


def fit(model, a, smooth, limits, starts, free, distance_only=False):
    """Fits the [free] parameters and keeps the others at their start values. [limits] bound the two angle terms."""
    best = None
    for start in starts:
        lower, upper = model.bounds(*limits)
        lower = np.where(free, lower, start - 1e-9)
        upper = np.where(free, upper, start + 1e-9)
        margin = np.minimum(1e-6, (upper - lower) / 4)
        x0 = np.clip(start, lower + margin, upper - margin)
        result = least_squares(residuals, x0, bounds=(lower, upper), args=(model, a, smooth, distance_only),
                               x_scale='jac')
        if best is None or result.cost < best.cost:
            best = result
    return best


def errors(p, model, a):
    land, over = predict(p, model, a)
    # The app stops a ball at the tape, so a bounce the model puts into the net counts from the launch point.
    netted = (over >= 0) & (over < a['net']) & ~a['short']
    land = np.where(netted, -a['z0'], land)
    return land - a['observed'], netted, over


def starts(model, sport='tennis'):
    if sport == 'pickleball':
        estimated = model.pack([6.95, 7.75, 8.95, 10.35, 11.75, 13.05, 14.15, 15.20, 16.30, 17.35, 19.15, 20.45],
                               [14.50, 15.70, 17.20, 19.00, 21.40, 24.50, 28.50, 32.53, 36.50, 40.39, 44.22, 47.96],
                               0.056, 0.020)
        slower = model.pack(np.linspace(6.0, 18.0, NS), np.linspace(12.0, 48.0, NE), 0.052, 0.010)
        return [estimated, slower]
    # The app's model from 23 November, and a slower, flatter solution with little drag.
    current = model.pack([6.8, 12.8, 14.2, 15.2, 16.3, 17.3, 18.2, 19.1, 20.3],
                         21.02 + 2.303 * (ELEVATIONS - 1890) / 100 + .0251 * ((ELEVATIONS - 1890) / 100) ** 2,
                         0.026, 0.023)
    slower = model.pack([7, 12, 13, 13.7, 14.4, 15, 15.6, 16, 16.4], np.linspace(8, 52, NE), 0.012, 0.02)
    return [current, slower]


def report(p, model, a, rows, names):
    speeds, angles, drag, lift, flat, height, aimed, factors = model.unpack(p)
    error, netted, over = errors(p, model, a)
    b = a['bounce']
    for s in range(model.sessions + 1):
        sel = b & (a['session'] == s)
        if not sel.any():
            continue
        label = 'reference' if s == 0 else names[s - 1]
        nets = ~b & (a['session'] == s)
        print(f'  {label}: {sel.sum()} bounces, rms {np.sqrt(np.mean(error[sel] ** 2)):.2f} m, '
              f'{int((nets & (over > a["net"])).sum())} of {nets.sum()} Net taps cleared, '
              f'{int((sel & netted).sum())} bounces netted'
              + ('' if s == 0 else f', speed factor {factors[s]:.3f}'))
    ref = b & (a['session'] == 0) & a['straight'] & np.array([r['test'] == BASELINE_BAG and r['spin'] == 0 for r in rows])
    table = {}
    for i in np.flatnonzero(ref):
        table.setdefault((rows[i]['speed'], rows[i]['angle']), []).append(-error[i])
    if table:
        cols = sorted({k[1] for k in table})
        print('  reference baseline, recorded minus model (m), speed by angle:')
        print('        ' + ''.join(f'{c:6d}' for c in cols))
        for s in sorted({k[0] for k in table}):
            print(f'   sp{s:2d} ' + ''.join(f'{np.mean(table[(s, c)]):+6.2f}' if (s, c) in table else '      '
                                          for c in cols))
    for i in np.flatnonzero(~b & (over > a['net'])):
        r = rows[i]
        print(f"  Net tap the model clears by {(over[i] - a['net'][i]) * 100:.0f} cm: {r['log']} ball {r['id']}, {r['test']} "
              f"wheels {r['wheelA']}/{r['wheelB']} raw {r['elevation']}")
    spun = b & (np.abs(a['wheelA'] - a['wheelB']) > 0)
    if spun.any():
        print(f'  spin shots: rms {np.sqrt(np.mean(error[spun] ** 2)):.2f} m')
    for turn, factor in zip(model.turns[1:], aimed[1:]):
        sel = b & (np.abs(a['turn'] - turn) < 0.5)
        print(f'  aimed {turn:.1f}°: speed factor {factor:.3f}, {sel.sum()} bounces, rms {np.sqrt(np.mean(error[sel] ** 2)):.2f} m, '
              f'median recorded minus model {np.median(-error[sel]):+.2f} m')
    for i in np.argsort(-np.abs(np.where(b, error, 0)))[:6]:
        r = rows[i]
        print(f"  worst: {r['log']} ball {r['id']}, {r['test']} wheels {r['wheelA']}/{r['wheelB']} raw {r['elevation']}"
              f" pan {r['pan']}: recorded {a['observed'][i]:.2f}, model {a['observed'][i] + error[i]:.2f}")


def kotlin(p, model, medians, aimed_loss):
    speeds, angles, drag, lift, flat, height, aimed, factors = model.unpack(p)
    kept = 1 - aimed_loss * (1 - aimed)
    left = [medians.get(pan, 0.0) for pan in LEFT]
    print('Kotlin:')
    print(f'    launch height (ball centre) = {height:.3f} m')
    print(f'    const val drag = {drag:.4f}')
    print(f'    const val lift = {lift:.4f}')
    print(f'    wheels = doubleArrayOf({", ".join(f"{w:.1f}" for w in NODES)})')
    print(f'    speeds = doubleArrayOf({", ".join(f"{s:.2f}" for s in speeds)})')
    print(f'    raws = intArrayOf({", ".join(str(int(e)) for e in ELEVATIONS)})')
    print(f'    angles = doubleArrayOf({", ".join(f"{x:.2f}" for x in angles)})')
    print(f'    flatter = {flat[0]:.4f} degrees per 10 wheel values above 224')
    print(f'    top = {flat[1]:.3f} degrees more at wheel 250, from none at 240')
    pans = list(LEFT) + [CENTRE] + list(RIGHT[::-1])
    headings = left + [0.0] + [-h for h in left[::-1]]
    print(f'    pans = intArrayOf({", ".join(map(str, pans))})')
    print(f'    headings = doubleArrayOf({", ".join(f"{h:.2f}" for h in headings)})')
    print(f'    aimed speed = doubleArrayOf({", ".join(f"{x:.4f}" for x in kept)}) at turns '
          f'{", ".join(f"{t:.2f}" for t in model.turns)} (fitted {", ".join(f"{x:.3f}" for x in aimed)})')


def folds(rows, k, test):
    """Straight shots of the reference [test] log split into k folds, both balls of a shot together."""
    shots = sorted({(r['log'], r['shot']) for r in rows
                    if r['session'] == 0 and r['test'] == test and r['pan'] == CENTRE})
    order = np.random.default_rng(1).permutation(len(shots))
    return [{shots[j] for j in order[i::k]} for i in range(k)]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('folders', nargs='+', help='log folders, oldest first; the last is the reference')
    parser.add_argument('--sport', choices=SPORTS, default='tennis', help='court and machine tables to fit against')
    parser.add_argument('--launch-height', type=float, default=0.15, help='centre of the ball at the outlet, metres')
    parser.add_argument('--smooth', type=float, default=0.3, help='allowed change of angle slope between elevations')
    parser.add_argument('--flat', type=float, default=1.0, help='largest angle change per 10 wheel values; 0 fixes it')
    parser.add_argument('--top', type=float, default=None, help='largest extra angle at wheel 250; 0 fixes it')
    parser.add_argument('--top-both-days', action=argparse.BooleanOptionalAction, default=True,
                        help="fit wheel 250's extra angle again to every log's straight speed-12 Baseline balls")
    parser.add_argument('--aimed-loss', type=float, default=0.5,
                        help='share of the fitted slowdown of aimed balls that the app keeps')
    parser.add_argument('--aimed-speed', action=argparse.BooleanOptionalAction, default=True,
                        help='fit a launch speed factor for aimed balls from their distances')
    parser.add_argument('--pool', action='store_true', help='one launch speed for every log')
    parser.add_argument('--keep-old-baseline', action='store_true', help='keep earlier Baseline shots without spin')
    parser.add_argument('--fit-height', action='store_true', help='fit the launch height too')
    parser.add_argument('--drag', type=float, nargs=2, default=None, help='drag prior: centre and spread')
    parser.add_argument('--cv', type=int, default=0, help='hold out the reference baseline shots in this many folds')
    args = parser.parse_args()
    configure_sport(args.sport)
    drag_prior = tuple(args.drag) if args.drag is not None else SPORTS[args.sport]['drag_prior']
    top_limit = args.top if args.top is not None else (3.0 if TOP_WHEEL is not None else 0.0)
    rows, names = load(args.folders)
    rows, medians = drop_mistaps(rows)
    # Wheel 250's own stage uses every log's straight speed-12 Baseline balls, superseded or not.
    top_rows = ([] if TOP_WHEEL is None else
                [r for r in rows if r['test'] == BASELINE_BAG and r['pan'] == CENTRE and r['wheelA'] == r['wheelB'] == TOP_WHEEL])
    if not args.keep_old_baseline:
        rows = [r for r in rows if not superseded(r, rows)]
    for pan in sorted(medians):
        print(f'pan {pan}: {medians[pan]:+.2f}°')
    if args.pool:
        rows = [dict(r, session=0) for r in rows]
        top_rows = [dict(r, session=0) for r in top_rows]
        names = []
    a = arrays(rows, medians)
    model = Model(len(names), args.launch_height, args.fit_height, drag_prior,
                  (0.0, abs(medians.get(LEFT[1], 6.0)), abs(medians.get(LEFT[0], 11.0))))
    print(f'{int(a["bounce"].sum())} bounces, {int((~a["bounce"]).sum())} Net taps, '
          f'launch height {"fitted" if args.fit_height else args.launch_height}, drag prior {drag_prior}, '
          f'smooth {args.smooth}, flat {args.flat}, top {top_limit}, '
          f'{"pooled" if args.pool else "speed factor per earlier log"}')
    part_of = lambda keep: {k: v[keep] for k, v in a.items()}
    limits = (args.flat, top_limit)
    best = fit(model, part_of(a['straight']), args.smooth, limits, starts(model, args.sport), model.stage(aimed=False))
    print(f'cost {best.cost:.1f} on straight balls')
    if args.top_both_days and top_rows:
        free = np.zeros_like(model.stage(aimed=False))
        free[Model.TOP] = True
        before = best.x[Model.TOP]
        best = fit(model, arrays(top_rows, medians), args.smooth, limits, [best.x], free, distance_only=True)
        print(f'wheel 250 angle from {len(top_rows)} speed-12 Baseline balls of every log: '
              f'{before:.3f}° -> {best.x[Model.TOP]:.3f}°')
    if args.aimed_speed and (~a['straight']).any():
        best = fit(model, part_of(~a['straight']), args.smooth, limits, [best.x], model.stage(aimed=True),
                   distance_only=True)
    report(best.x, model, a, rows, names)
    kotlin(best.x, model, medians, args.aimed_loss)
    if args.cv:
        held = []
        for part in folds(rows, args.cv, BASELINE_BAG):
            keep = np.array([(r['log'], r['shot']) not in part for r in rows]) & a['straight']
            sub = {k: v[keep] for k, v in a.items()}
            p = fit(model, sub, args.smooth, limits, [best.x], model.stage(aimed=False)).x
            out = {k: v[~keep & a['straight']] for k, v in a.items()}
            error, _, over = errors(p, model, out)
            held += list(error[out['bounce']])
            print(f'  fold: {len(part)} shots held out', flush=True)
        held = np.array(held)
        print(f'held-out rms {np.sqrt(np.mean(held ** 2)):.3f} m, median |error| {np.median(np.abs(held)):.3f} m')


if __name__ == '__main__':
    main()

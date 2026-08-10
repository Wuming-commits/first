import csv, re, statistics
from decimal import Decimal, ROUND_HALF_UP

CSV = r"D:\A_Project\原始数据处理-资料\原始记录模板\余肖锋\ICP\W26007-W26010 Sr Si.CSV"

def norm_key(s):
    return re.sub(r'[- ]', '_', s.strip().lower())

def parse_csv(path):
    rows = []
    with open(path, newline='', encoding='gb18030', errors='replace') as f:
        reader = csv.reader(f)
        header = next(reader)
        keys = [norm_key(h) for h in header]
        for i, raw in enumerate(reader, start=1):
            if not any(c.strip() for c in raw):
                continue
            rec = {keys[j]: (raw[j] if j < len(raw) else '') for j in range(len(keys))}
            rows.append((i, rec))
    return rows

def element_of(line):
    m = re.search(r'(Si|Sr)\s*(\d+(?:\.\d+)?)', line, re.I)
    if not m:
        return None, None
    return m.group(1), Decimal(m.group(2))

def classify(sample_id):
    # sample_id already stripped of replicate suffix " - N"
    if sample_id.endswith('+'):
        return 'spike'
    if 'BLK' in sample_id.upper():
        return 'blank'
    if 'STD' in sample_id.upper():
        return 'standard'
    if '平行' in sample_id:
        return 'parallel'
    return 'sample'

def base_id(sample_id, stype):
    b = sample_id
    if b.endswith('+'):
        b = b[:-1]
    if '平行' in b:
        b = b.replace('平行样', '').replace('平行', '')
    return b

def round_scale(value, scale):
    return Decimal(value).quantize(Decimal(1).scaleb(-scale), rounding=ROUND_HALF_UP)

# ---- parse ----
parsed = []
for idx, rec in parse_csv(CSV):
    sid_raw = rec.get('sample_id', '')
    # strip replicate suffix " - N"
    sid = re.sub(r'\s*-\s*\d+\s*$', '', sid_raw.strip())
    line = rec.get('line', '') or rec.get('view', '')
    elem, wl = element_of(line)
    try:
        conc = Decimal(rec.get('conc.', '0'))
    except Exception:
        conc = Decimal('0')
    stype = classify(sid)
    parsed.append({
        'idx': idx, 'sampleId': sid, 'rawSampleId': sid_raw,
        'sampleType': stype, 'element': elem, 'wavelength': wl,
        'concentration': conc, 'unit': rec.get('units', ''),
        'dateSample': rec.get('date_sample', ''),
    })

# group by sample+element
from collections import defaultdict
by_se = defaultdict(dict)  # (sampleId, element) -> conc
for p in parsed:
    by_se[(p['sampleId'], p['element'])] = p

elements = ['Sr', 'Si']
scales = {'Sr': 2, 'Si': 1}
dl = {'Sr': Decimal('0.04'), 'Si': Decimal('0.52')}
certified = {'STD-2': {'Sr': Decimal('0.2'), 'Si': Decimal('2.0')},
             'STD-5': {'Sr': Decimal('1.0'), 'Si': Decimal('10.0')}}
spike_amounts = {'Sr': Decimal('1.0'), 'Si': Decimal('10.0')}
tolerance = Decimal('0.10')

# blank mean rho0
rho0 = {}
for e in elements:
    vals = [p['concentration'] for p in parsed if p['sampleType'] == 'blank' and p['element'] == e]
    rho0[e] = (sum(vals) / len(vals)) if vals else Decimal('0')
print("rho0:", rho0)

# per-sample rows
samples = []
for p in parsed:
    if p['sampleType'] == 'standard':
        continue
    e = p['element']
    measured = p['concentration']
    calculated = round_scale(measured - rho0[e], scales[e])
    below = calculated < dl[e] or measured < dl[e]
    reported = ('<%s' % dl[e]) if below else str(calculated)
    samples.append({'sampleId': p['sampleId'], 'type': p['sampleType'], 'element': e,
                    'measured': measured, 'calculated': calculated, 'reported': reported, 'below': below})

# print a few
print("\n--- SAMPLES (Sr) ---")
for s in samples:
    if s['element'] == 'Sr':
        print(s['sampleId'], s['type'], 'meas', s['measured'], 'calc', s['calculated'], 'rep', s['reported'])

print("\n--- SAMPLES (Si) ---")
for s in samples:
    if s['element'] == 'Si':
        print(s['sampleId'], s['type'], 'meas', s['measured'], 'calc', s['calculated'], 'rep', s['reported'])

# parallel means
parallel = defaultdict(lambda: defaultdict(list))
for p in parsed:
    if p['sampleType'] == 'parallel':
        b = base_id(p['sampleId'], 'parallel')
        parallel[b][p['element']].append(p['concentration'])
print("\n--- PARALLEL MEANS ---")
for b, ed in parallel.items():
    print(b, {e: (round_scale(sum(v)/len(v), scales[e]), str(round_scale(sum(v)/len(v), scales[e]))) for e, v in ed.items()})

# std checks
std_rows = defaultdict(lambda: defaultdict(list))
for p in parsed:
    if p['sampleType'] == 'standard':
        std_rows[p['sampleId']][p['element']].append(p['concentration'])
print("\n--- STD CHECKS ---")
for sid, ed in std_rows.items():
    for e, vals in ed.items():
        mean = sum(vals)/len(vals)
        cert = certified.get(sid, {}).get(e)
        if cert:
            reldev = (mean - cert) / cert
            passed = abs(reldev) <= tolerance
            print(sid, e, 'meas_mean', round(mean,4), 'cert', cert, 'relDev', round(reldev,4), 'pass', passed)

# spike recovery
spikes = [p for p in parsed if p['sampleType'] == 'spike']
print("\n--- SPIKE RECOVERY ---")
for sp in spikes:
    b = base_id(sp['sampleId'], 'spike')
    e = sp['element']
    # find unspiked counterpart with same base
    cand = [p for p in parsed if p['element'] == e and base_id(p['sampleId'], p['sampleType']) == b
            and p['sampleType'] in ('sample', 'parallel')]
    if not cand:
        print('NO UNSPIKED for', sp['sampleId'], b); continue
    unspiked = cand[0]
    recovery = (sp['concentration'] - unspiked['concentration']) / spike_amounts[e]
    rng = Decimal('0.8') <= recovery <= Decimal('1.2')
    print(sp['sampleId'], e, 'spiked', sp['concentration'], 'unspiked', unspiked['sampleId'], unspiked['concentration'],
          'recovery', round(recovery,4), 'pass', rng)

import zipfile, re
from xml.etree import ElementTree as ET

path = r"D:\A_Project\原始数据处理-资料\原始记录模板\余肖锋\ICP\W26033 ICP-Sr Si 数据处理.xlsx"
ns = {'a': 'http://schemas.openxmlformats.org/spreadsheetml/2006/main'}
z = zipfile.ZipFile(path)
shared = []
if 'xl/sharedStrings.xml' in z.namelist():
    root = ET.fromstring(z.read('xl/sharedStrings.xml'))
    for si in root.findall('a:si', ns):
        txt = ''.join(t.text or '' for t in si.iter('{http://schemas.openxmlformats.org/spreadsheetml/2006/main}t'))
        shared.append(txt)
sheets = sorted([n for n in z.namelist() if re.match(r'xl/worksheets/sheet\d+\.xml$', n)])
print("=== SHEETS:", sheets)
for s in sheets:
    print("\n===== SHEET", s, "=====")
    root = ET.fromstring(z.read(s))
    for row in root.iter('{http://schemas.openxmlformats.org/spreadsheetml/2006/main}row'):
        cells = []
        for c in row.findall('a:c', ns):
            ref = c.get('r')
            t = c.get('t')
            v = c.find('a:v', ns)
            isv = c.find('a:is', ns)
            if t == 's' and v is not None:
                val = shared[int(v.text)]
            elif isv is not None:
                val = ''.join(tt.text or '' for tt in isv.iter('{http://schemas.openxmlformats.org/spreadsheetml/2006/main}t'))
            elif v is not None:
                val = v.text
            else:
                val = ''
            cells.append(f"{ref}={val!r}")
        if cells:
            print(" | ".join(cells))

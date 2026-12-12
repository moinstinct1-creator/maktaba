import io,re,unicodedata,collections,difflib,sys

def norm(s):
    s=unicodedata.normalize('NFKC',s)
    s=''.join(c for c in s if not (0x200e<=ord(c)<=0x200f or 0x202a<=ord(c)<=0x202e or 0x2066<=ord(c)<=0x2069))
    s=re.sub(r'[\u064b-\u0652\u0670\u0640]','',s)
    return re.sub(r'\s+','',s)

def load_gt(path):
    html=io.open(path,encoding='utf-8').read()
    pages=[]
    for pm in re.finditer(r'<page width="([\d.]+)" height="([\d.]+)">(.*?)</page>', html, re.S):
        H=float(pm.group(2)); body=pm.group(3)
        lines=[]
        for lm in re.finditer(r'<line[^>]*>(.*?)</line>', body, re.S):
            words=[]
            for wm in re.finditer(r'<word xMin="([\d.]+)" yMin="([\d.]+)" xMax="([\d.]+)" yMax="([\d.]+)">(.*?)</word>', lm.group(1), re.S):
                x0,y0,x1,y1=map(float,wm.group(1,2,3,4)); t=wm.group(5)
                words.append((x0,y0,x1,y1,norm(t[::-1])))
            words=[w for w in words if w[4]]
            if words:
                words.sort(key=lambda w:-w[0])
                lines.append(words)
        pages.append((H,lines))
    return pages

def load_glyphs(path):
    rows=collections.defaultdict(list)
    for line in io.open(path,encoding='utf-8'):
        p=line.rstrip('\n').split('\t')
        if len(p)<7: continue
        rows[int(p[0])].append((float(p[1]),float(p[2]),float(p[3]),float(p[4]),int(p[5]),p[6]))
    return rows

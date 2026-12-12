import sys; sys.path.insert(0,'/tmp')
from measure import *
import difflib, collections

MARK=set(range(0x064B,0x0656))|{0x0670}
def ismark(t): return t and all(ord(c) in MARK for c in t)
def isdig(t): return t and all(c.isdigit() for c in t)

def group_lines(gs, mode='baseline'):
    H=max(g[2] for g in gs)+50
    if mode=='baseline':
        s=sorted(gs,key=lambda g:(-g[2],g[0])); lines=[]
        for g in s:
            if lines and abs(lines[-1][0][2]-g[2])<=max(1.0,g[3]*0.6): lines[-1].append(g)
            else: lines.append([g])
        return lines
    # vertical overlap mode
    items=sorted(gs,key=lambda g:-(g[2]+g[3]*0.35))
    lines=[]
    for g in items:
        top=g[2]+g[3]*0.75; bot=g[2]-g[3]*0.25
        placed=False
        for ln in lines:
            lt=ln['top']; lb=ln['bot']
            ov=min(top,lt)-max(bot,lb)
            if ov > 0.5*min(top-bot, lt-lb):
                ln['g'].append(g); ln['top']=max(lt,top); ln['bot']=min(lb,bot); placed=True; break
        if not placed: lines.append({'g':[g],'top':top,'bot':bot})
    lines.sort(key=lambda ln:-ln['top'])
    return [ln['g'] for ln in lines]

def order(line, variant):
    if variant=='run_desc_rev':
        runs=collections.OrderedDict()
        for g in line: runs.setdefault(g[4],[]).append(g)
        out=[]
        for r in sorted(runs.values(),key=lambda r:-r[0][4]):
            out += r if all(isdig(x[5]) for x in r) else list(reversed(r))
        return out
    if variant=='x_rev':
        s=sorted(line,key=lambda g:g[0]); return list(reversed(s))
    raise SystemExit('bad variant')

def to_words(seq, height_factor=0.25):
    words=[]; cur=[]
    last=None
    for g in seq:
        gap = None if last is None else last[0]-g[1]
        if last is not None and gap is not None and gap > g[3]*height_factor and not ismark(g[5]):
            if cur: words.append(cur); cur=[]
        cur.append(g); last=g
    if cur: words.append(cur)
    out=[]
    for w in words:
        t=norm(''.join(x[5] for x in w))
        if not t: continue
        out.append((min(x[0] for x in w), max(x[1] for x in w), t))
    return out

def evaluate(rows, gt, variant='run_desc_rev', mode='baseline'):
    rec_hit=rec_tot=0; line_scores=[]; box_hit=0
    for page,(H,lines) in enumerate(gt, start=1):
        if not lines: continue
        gs=rows.get(page) or []
        if not gs: continue
        mylines=[to_words(order(l,variant)) for l in group_lines(gs,mode)]
        mywords=[w for l in mylines for w in l]
        gtwords=[w for l in lines for w in l]
        bag=collections.Counter(w[2] for w in mywords)
        for w in gtwords:
            rec_tot+=1
            if bag[w[2]]>0: rec_hit+=1; bag[w[2]]-=1
        mytexts=[norm(''.join(w[2] for w in l)) for l in mylines]
        for l in lines:
            t=norm(''.join(w[4] for w in l))
            best=max((difflib.SequenceMatcher(None,t,m).ratio() for m in mytexts), default=0)
            line_scores.append(best)
        # box agreement
        for w in gtwords:
            gx0,gy0,gx1,gy1=w[0],H-w[3],w[2],H-w[1]
            ok=False
            for mw in mywords:
                ix=min(gx1,mw[1])-max(gx0,mw[0]); iy=min(gy1,mw[1])-max(gy0,mw[0])
                if ix>0: ok=True; break
            if ok: box_hit+=1
    return (round(100*rec_hit/max(rec_tot,1)), round(100*sum(line_scores)/max(len(line_scores),1)),
            round(100*box_hit/max(rec_tot,1)), rec_tot)

"""What moved on the app's screens between two runs of AlignmentReportTest (docs/alignment.org), one block a picture.

    python3 tools/alignment-moved.py <before folder> <after folder> [start of the pictures' names]

Things are matched by kind and words, in order. l, t, r, b: how far the left, top, right and bottom sides moved, in dp.
"""
import sys,collections
def load(d):
    r=collections.OrderedDict()
    for l in open(d+'/bounds.tsv',encoding='utf-8').read().split('\n')[1:]:
        f=l.split('\t')
        if len(f)>=8 and f[2] in('text','icon','box','switch'): r.setdefault(f[0],[]).append((f[2],f[3],*map(float,f[4:8])))
    return r
a,b=load(sys.argv[1]),load(sys.argv[2]); p=sys.argv[3] if len(sys.argv)>3 else ''
print('only before:',[n for n in a if n not in b]); print('only after:',[n for n in b if n not in a])
for n in a:
    if not n.startswith(p) or n not in b: continue
    def key(ts):
        c=collections.Counter(); o={}
        for t in ts:
            c[t[:2]]+=1; o[t[0],t[1],c[t[:2]]]=t[2:]
        return o
    x,y=key(a[n]),key(b[n]); out=collections.OrderedDict()
    for k in x:
        if k not in y or not k[1]: continue
        d=tuple(round(q-w,0) for q,w in zip(y[k],x[k]))
        if any(abs(v)>=1 for v in d): out.setdefault(d,[]).append(f'{k[0]}:{k[1][:16]}')
    gone=[k[1][:18] for k in x if k not in y and k[1]]; new=[k[1][:18] for k in y if k not in x and k[1]]
    if out or gone or new:
        print(f'\n{n}'); 
        for d,v in sorted(out.items(),key=lambda e:-len(e[1]))[:9]: print('   l%+d t%+d r%+d b%+d'%d,len(v),v[:4])
        if gone: print('   gone',gone[:6])
        if new: print('   new',new[:6])

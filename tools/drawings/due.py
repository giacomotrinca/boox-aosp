import numpy as np,subprocess,sys; from com import *
c=corner(); q=sys.argv[1]
if q=='rami': noise(H+200,W+200,17,5).__mul__(.030).astype(np.float32).tofile('pot.f32')
P=[subprocess.Popen(['./nat',{'gruppo':'ising'}.get(q,q),str(i)]) for i in range(4 if q=='rami' else 1)]
assert all(p.wait()==0 for p in P)
if q=='gruppo':
    a=np.fromfile('ising.f32',np.float32).reshape(2240,1664); o=np.zeros((H,W),np.float32); y=0
    # renormalization: going down, each dot becomes the mean of a block twice as wide
    for b,hh in ((2,300),(4,300),(8,300),(16,300),(32,320),(64,320),(128,384)):
        m=a.reshape(2240//b if 2240%b==0 else -1,b,1664//b,b).mean((1,3)) if 2240%b==0 else a[:2240//b*b].reshape(2240//b,b,1664//b,b).mean((1,3))
        z=np.kron(m,np.ones((b,b),np.float32)); y0=y//b*b; e=min(H,y+hh); o[y:e]=z[y%z.shape[0]:y%z.shape[0]+e-y,:W] if y+hh<=z.shape[0] else z[-(e-y):,:W]; y=e
    save((.5+o*.5*np.sign(-o[1800:].mean() or 1))*c,'gruppo')
if q=='agata':
    t=np.fromfile('agata.f32',np.float32).reshape(H,W); T=np.sort(t[::7,::7].ravel()); u=t/T[int(.985*len(T))]
    s=u*7; k=np.abs((s%2)-1); save((.08+.92*k**1.2)*c,'agata')
if q=='rami':
    d=sum(np.fromfile('rami%d.f32'%i,np.float32) for i in range(4)).reshape(H,W); l=np.log1p(d/ np.percentile(d,60)); save(np.clip(l/np.percentile(l,99.6),0,1)**1.15*np.where(c>0,1,c),'rami')
if q=='mappa':
    d=np.fromfile('mappa.f32',np.float32).reshape(H,W); f=d>0; v=np.zeros_like(d); r=np.argsort(np.argsort(d[f])); v[f]=.1+.9*(1-r/len(r)); save(v*c,'mappa')

import numpy as np,subprocess,sys; from com import *
q=sys.argv[1]; C=lambda n:(subprocess.run(['./nat2',n],check=True),np.fromfile(n+'.f32',np.float32).reshape(H,W))[1]
y,x=np.mgrid[0:H,0:W].astype(np.float32); X=x-W/2; Y=y-H/2
if q=='velo':
    d=C(q); l=np.log1p(d/np.percentile(d[d>0],35)); save(np.clip(l/np.percentile(l,99.8),0,1),q)
if q=='rondini':
    d=C(q); n=d<0; o=np.zeros_like(d); o[n]=np.clip(1-np.abs(d[n]/np.percentile(d[n],4)),0,1)**1.6*.0+np.clip(np.abs(d[n]/np.percentile(d[n],6)),0,1)**.55; o[~n]=0; save(np.where(n,1-o,0)*.98+np.where(n,0,0),q)
if q=='brina': save(C(q),q)
if q=='quasi':
    s=sum(np.cos((X*np.cos(k*np.pi/7+.1)+Y*np.sin(k*np.pi/7+.1))/21) for k in range(7)); save(.5+.5*np.cos(s*1.15),q)
if q=='onde':
    r=np.random.default_rng(8); s=0
    for k in range(90): a=r.uniform(0,np.pi*2); s=s+np.cos((X*np.cos(a)+Y*np.sin(a))/19+r.uniform(0,6.28))
    s/=s.std(); save(np.clip(s*s/4.2,0,1)**.7,q)
if q=='spirali':
    r=np.random.default_rng(3); h,w=H//4,W//4; a=np.asarray(noise(h,w,12,3)+1j*noise(h,w,12,4))*.3; a=a.astype(np.complex64); dt=.05; b,c3=0.,-1.5+.75
    lap=lambda p:(np.roll(p,1,0)+np.roll(p,-1,0)+np.roll(p,1,1)+np.roll(p,-1,1)-4*p)
    for i in range(9000): a=a+dt*(a-(1-.9j)*abs(a)**2*a+1.6*lap(a))
    P=up(a.real,4)+1j*up(a.imag,4); P=np.pad(P,((0,H-P.shape[0]),(0,W-P.shape[1])),'edge'); t=np.angle(P); save((.5+.5*np.cos(t))*np.clip(abs(P)*1.3,0,1),q)
if q=='corallo':
    h,w=H//4,W//4; r=np.random.default_rng(5); u=np.ones((h,w),np.float32); v=np.zeros((h,w),np.float32)
    for k in range(60): j,i=r.integers(0,h-8),r.integers(0,w-8); v[j:j+8,i:i+8]=.5; u[j:j+8,i:i+8]=.5
    F=np.linspace(.026,.058,h,dtype=np.float32)[:,None]; K=np.linspace(.0555,.0635,h,dtype=np.float32)[:,None]
    L=lambda p:.2*(np.roll(p,1,0)+np.roll(p,-1,0)+np.roll(p,1,1)+np.roll(p,-1,1))+.05*(np.roll(p,(1,1),(0,1))+np.roll(p,(1,-1),(0,1))+np.roll(p,(-1,1),(0,1))+np.roll(p,(-1,-1),(0,1)))-p
    for i in range(9000): z=u*v*v; u=u+(.2097*5*.8*L(u)-z+F*(1-u)); v=v+(.105*5*.8*L(v)+z-(F+K)*v)
    V=up(v,4); V=np.pad(V,((0,H-V.shape[0]),(0,W-V.shape[1])),'edge'); save(np.clip(V/np.percentile(V,99),0,1),q)
if q=='farfalla': # Hofstadter: each gap has the gray of its Chern number
    o=np.zeros((H,W),np.float32); fr=sorted({(p/n,p,n) for n in range(1,110) for p in range(0,n+1) if np.gcd(p,n)==1}); f=np.array([a[0] for a in fr]); last=None
    for j in range(H):
        t=(j+.5)/H; k=int(np.abs(f-t).argmin()); _,p,n=fr[k]
        if last==(p,n): o[j]=o[j-1]; continue
        last=(p,n)
        if n<3: o[j]=0; continue
        def ev(kx,ky):
            m=np.diag(2*np.cos(2*np.pi*p/n*np.arange(n)+ky)).astype(complex); i=np.arange(n-1); m[i,i+1]+=1; m[i+1,i]+=1; m[0,n-1]+=np.exp(-1j*kx); m[n-1,0]+=np.exp(1j*kx); return np.linalg.eigvalsh(m)
        e=np.sort(np.stack([ev(0,0),ev(np.pi,np.pi/n)]),0); lo,hi=e; g=np.zeros(W,np.float32); px=lambda E:int((E+4.15)/8.3*W); inv=pow(int(p),-1,int(n))
        for r in range(1,n):
            a,b=px(hi[r-1]),px(lo[r]); c=(r*inv)%n; c=c-n if c>n/2 else c
            if b>a: g[a+1:b]=max(.12,1-abs(c)*.13) if abs(c)<8 else .06
        o[j]=g
    save(o,q)

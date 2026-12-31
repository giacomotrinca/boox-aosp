# Ising's big brother: the spin turns (XY / clock with 16 states), cooled at once. One field, two drawings.
import numpy as np; from com import *
r=np.random.default_rng(16); h,w=H//2,W//2
p=(r.normal(size=(h,w))+1j*r.normal(size=(h,w))).astype(np.complex64)*.1
def lap(p): return np.roll(p,1,0)+np.roll(p,-1,0)+np.roll(p,1,1)+np.roll(p,-1,1)-4*p
for i in range(1500): p+=.2*(lap(p)+.35*p*(1-abs(p)**2))
P=up(p.real)+1j*up(p.imag); m=np.clip(abs(P),0,1); t=np.angle(P); c=corner()
save((np.sin(t)**2*m)*c,'seta'); k=np.floor((t+np.pi)/(2*np.pi)*16)%16
save(k/15*np.where(c>.999,1,c),'sedici')

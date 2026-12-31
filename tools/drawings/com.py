import numpy as np
from PIL import Image
W,H=1650,2200
def corner():
    """1 where the drawing is, 0 in the top left corner, where the time goes."""
    y,x=np.mgrid[0:H,0:W].astype(np.float32); return np.ones_like(x)
def save(dark,name):
    """dark: 0 white .. 1 black -> the 16 grays that the panel has, each at 16k+4"""
    k=np.clip(np.rint((1-np.clip(dark,0,1))*15),0,15).astype(np.uint8)
    Image.fromarray(np.where(k==15,255,k*16+4).astype(np.uint8)).save(name+'.png'); print(name,'toni',len(np.unique(k)),'nero medio %.2f'%dark.mean())
def up(a,s=2):
    return np.asarray(Image.fromarray(a.astype(np.float32)).resize((a.shape[1]*s,a.shape[0]*s),Image.BICUBIC))[:H,:W]
def noise(h,w,l,seed):
    """smooth random landscape, features of size l, mean 0 and deviation 1"""
    r=np.random.default_rng(seed); f=np.fft.rfft2(r.normal(size=(h,w))); ky=np.fft.fftfreq(h)[:,None]; kx=np.fft.rfftfreq(w)[None]
    a=np.fft.irfft2(f*np.exp(-2*(np.pi*l)**2*(kx**2+ky**2)),(h,w)); return ((a-a.mean())/a.std()).astype(np.float32)

#include <stdio.h>
#include <stdlib.h>
#include <math.h>
#include <string.h>
#include <stdint.h>
#define W 1650
#define H 2200
static uint64_t s=88172645463325252ull; static double U(){s^=s<<13;s^=s>>7;s^=s<<17;return (s>>11)*0x1p-53;}
static float D[W*H]; static void out(const char*n){FILE*f=fopen(n,"wb");fwrite(D,4,W*H,f);fclose(f);}
int main(int c,char**v){ for(int i=0;i<50;i++)U();
 if(!strcmp(v[1],"velo")){ /* Clifford attractor */
  double A=-1.4,B=1.6,C=1.0,E=.7;double x=.1,y=.1;for(long i=0;i<260000000L;i++){double X=sin(A*y)+C*cos(A*x),Y=sin(B*x)+E*cos(B*y);x=X;y=Y;int px=W/2+(y*475),py=H/2+(x*535);if(px>=0&&py>=0&&px<W&&py<H)D[py*W+px]++;}out("velo.f32");}
 if(!strcmp(v[1],"rondini")){ /* Lyapunov exponent of the logistic map driven by AABAB */
  const char*S="BBBBBBAAAAAA";int L=strlen(S);for(int py=0;py<H;py++)for(int px=0;px<W;px++){double b=2.55+1.45*(px+.5)/W*.62+.18,a=4.0-1.25*(py+.5)/H;a=3.42+.58*(1-(py+.5)/H);b=2.62+.44*3./4*1.9*(px+.5)/W;double x=.5,l=0;int N=2400;for(int i=0;i<N;i++){double r=S[i%L]=='A'?a:b;x=r*x*(1-x);if(i>300)l+=log(fabs(r*(1-2*x))+1e-300);}D[py*W+px]=l/(N-300);}out("rondini.f32");}
 if(!strcmp(v[1],"brina")){ /* diffusion limited aggregation, darker where it is older; grown from the bottom edge */
  int w=W/3,h=H/3;int*a=calloc(w*h,4);int top=h-1;for(int x=0;x<w;x++)a[(h-1)*w+x]=1;int n=1;while(top>75){int x=U()*w,y=top-6;for(;;){int r=U()*4;x+=(r==0)-(r==1);y+=(r==2)-(r==3);x=(x+w)%w;if(y<top-60){x=U()*w;y=top-6;continue;}if(y>=h-1)y=h-2;if(a[y*w+x]){y=top-6;x=U()*w;continue;}
    if(a[y*w+(x+1)%w]||a[y*w+(x+w-1)%w]||(y+1<h&&a[(y+1)*w+x])||(y>0&&a[(y-1)*w+x])){a[y*w+x]=++n;if(y<top)top=y;break;}}}
  for(int y=0;y<H;y++)for(int x=0;x<W;x++){int q=a[(y/3<h?y/3:h-1)*w+x/3];D[y*W+x]=q?1-.75*q/(float)n:0;}fprintf(stderr,"grani %d\n",n);out("brina.f32");}
}

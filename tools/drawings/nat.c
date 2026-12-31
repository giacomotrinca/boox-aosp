#include <stdio.h>
#include <stdlib.h>
#include <math.h>
#include <string.h>
#include <stdint.h>
static uint64_t s=88172645463325252ull; static double U(){s^=s<<13;s^=s>>7;s^=s<<17;return (s>>11)*0x1p-53;}
static double G(){return sqrt(-2*log(U()+1e-300))*cos(6.283185307179586*U());}
static void out(const char*n,float*a,int N){FILE*f=fopen(n,"wb");fwrite(a,4,N,f);fclose(f);}
int main(int c,char**v){ int seme=c>2?atoi(v[2]):0; for(int i=0;i<1000*seme+20;i++)U(); if(seme)s^=(uint64_t)seme*0x9E3779B97F4A7C15ull;
 if(!strcmp(v[1],"ising")){int w=1664,h=2240;signed char*a=malloc(w*h);for(int i=0;i<w*h;i++)a[i]=U()<.5?-1:1;int*st=malloc(4L*w*h);double p=1-exp(-2/2.269185314);
  long fl=0;while(fl<60L*w*h){int i=U()*w*h,n=0;signed char o=a[i];a[i]=-o;st[n++]=i;while(n){int q=st[--n];fl++;int x=q%w,y=q/w;int nb[4]={y*w+(x+1)%w,y*w+(x+w-1)%w,((y+1)%h)*w+x,((y+h-1)%h)*w+x};for(int k=0;k<4;k++)if(a[nb[k]]==o&&U()<p){a[nb[k]]=-o;st[n++]=nb[k];}}}
  float*f=malloc(4L*w*h);for(int i=0;i<w*h;i++)f[i]=a[i];out("ising.f32",f,w*h);}
 if(!strcmp(v[1],"agata")){ /* first passage percolation: every step takes a time drawn by lot */
  int w=1650,h=2200;float*t=malloc(4L*w*h);for(int i=0;i<w*h;i++)t[i]=1e9;typedef struct{float t;int i;}E;E*q=malloc(sizeof(E)*8L*w*h);long n=0;
  #define PUSH(T,I){long k=n++;while(k&&q[(k-1)/2].t>(T)){q[k]=q[(k-1)/2];k=(k-1)/2;}q[k].t=(T);q[k].i=(I);}
  int S[4][2]={{1180,640},{430,1560},{1420,1840},{160,260}};float d[4]={0,40,170,260};for(int k=0;k<4;k++)PUSH(d[k],S[k][1]*w+S[k][0]);
  while(n){E e=q[0];E l=q[--n];long k=0;for(;;){long j=2*k+1;if(j>=n)break;if(j+1<n&&q[j+1].t<q[j].t)j++;if(q[j].t>=l.t)break;q[k]=q[j];k=j;}q[k]=l;if(e.t>=t[e.i])continue;t[e.i]=e.t;int x=e.i%w,y=e.i/w;
   for(int k=0;k<4;k++){int X=x+(k==0)-(k==1),Y=y+(k==2)-(k==3);if(X<0||Y<0||X>=w||Y>=h)continue;double u=U();float T=e.t+(float)pow(-log(u+1e-300),4.5);if(T<t[Y*w+X])PUSH(T,Y*w+X);}}
  out("agata.f32",t,w*h);}
 if(!strcmp(v[1],"rami")){ /* branched flow: rays through a weak random landscape */
  int w=1650,h=2200;int gw=w+200,gh=h+200;FILE*f=fopen("pot.f32","rb");float*V=malloc(4L*gw*gh);if(fread(V,4,(long)gw*gh,f)<1)return 1;fclose(f);float*D=calloc(w*h,4);
  for(int r=0;r<90000;r++){double x=1720,y=-60,a=1.45+(U())*1.75,X=cos(a),Y=sin(a);for(int i=0;i<5200;i++){int ix=x+100,iy=y+100;if(ix<1||iy<1||ix>=gw-1||iy>=gh-1)break;double fx=-(V[iy*gw+ix+1]-V[iy*gw+ix-1])/2,fy=-(V[(iy+1)*gw+ix]-V[(iy-1)*gw+ix])/2;X+=fx;Y+=fy;double m=sqrt(X*X+Y*Y);X/=m;Y/=m;x+=X;y+=Y;int px=x,py=y;if(px>=0&&py>=0&&px<w&&py<h)D[py*w+px]++;}}
  char nome[40];sprintf(nome,"rami%d.f32",seme);out(nome,D,w*h);}
 if(!strcmp(v[1],"mappa")){ /* Chirikov's standard map: islands of order in the chaos */
  int w=1650,h=2200;float*D=calloc(w*h,4);double K=1.02,P=6.283185307179586;for(int r=0;r<2600;r++){double p=U()*P,q=U()*P;int n=40000;float*b=malloc(8L*n);
   /* each orbit takes one gray: how wide it wanders */ double lo=1e9,hi=-1e9,pp=p;for(int i=0;i<n;i++){double dp=K*sin(q);p+=dp;pp+=dp;q=fmod(q+p,P);if(q<0)q+=P;p=fmod(p,P);if(p<0)p+=P;if(pp<lo)lo=pp;if(pp>hi)hi=pp;b[2*i]=q;b[2*i+1]=p;}
   float g=1+(hi-lo);for(int i=0;i<n;i++){double X=fmod(b[2*i]/P+.5,1),Y=fmod(b[2*i+1]/P+.5,1);int x=X*w,y=Y*h;D[y*w+x]=g;}free(b);}
  out("mappa.f32",D,w*h);}
}

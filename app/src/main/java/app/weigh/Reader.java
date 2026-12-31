package app.weigh;
import java.util.*;

/** Reads a red seven-segment display from ARGB pixels, at any 90-degree rotation. */
public class Reader {
  static class B { int x0=1<<30,y0=1<<30,x1,y1; List<int[]> p=new ArrayList<>();
    int w(){return x1-x0+1;} int h(){return y1-y0+1;}
    void add(int x,int y){p.add(new int[]{x,y});x0=Math.min(x0,x);y0=Math.min(y0,y);x1=Math.max(x1,x);y1=Math.max(y1,y);}
    void merge(B o){for(int[] q:o.p)add(q[0],q[1]);} }
  static int gx(B a,B b){return Math.max(a.x0,b.x0)-Math.min(a.x1,b.x1)-1;}
  static int gy(B a,B b){return Math.max(a.y0,b.y0)-Math.min(a.y1,b.y1)-1;}

  // try the normal red test first, then stricter ones for blown-out digits in the dark
  static final int[][] PASSES={{160,80,50,0},{200,0,0,90},{230,0,0,140},{245,0,0,180}};
  public static Double read(int[] px,int w,int h){
    for(int[] t:PASSES){Double v=pass(px,w,h,t);if(v!=null)return v;}
    return null;
  }
  static Double pass(int[] px,int w,int h,int[] t){
    boolean[] m=new boolean[w*h];int lit=0;
    for(int i=0;i<m.length;i++){int c=px[i],r=c>>16&255,g=c>>8&255,b=c&255;m[i]=r>t[0]&&r-g>t[1]&&r-b>t[2]&&g>=t[3];if(m[i])lit++;}
    if(lit>w*h/25)return null; // a bright scene, not a display: skip instead of grinding through it
    List<B> parts=new ArrayList<>(); int[] st=new int[w*h];
    for(int i=0;i<m.length;i++){ if(!m[i])continue; B bx=new B();int n=0;st[n++]=i;m[i]=false;
      while(n>0){int k=st[--n],x=k%w,y=k/w;bx.add(x,y);
        for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){int a=x+dx,c=y+dy;
          if(a>=0&&c>=0&&a<w&&c<h&&m[c*w+a]){m[c*w+a]=false;st[n++]=c*w+a;}}}
      if(bx.p.size()>3)parts.add(bx); }
    if(parts.size()>300)return null;
    // group nearby parts into candidate displays
    List<List<B>> groups=new ArrayList<>();
    for(B b:parts){ List<B> g=new ArrayList<>();g.add(b);
      for(Iterator<List<B>> it=groups.iterator();it.hasNext();){List<B> o=it.next();
        for(B c:o){int s=Math.max(Math.max(b.w(),b.h()),Math.max(c.w(),c.h()));
          if(Math.max(gx(b,c),gy(b,c))<0.8*s){g.addAll(o);it.remove();break;}}}
      groups.add(g);}
    for(List<B> g:groups){ if(g.size()<3||g.size()>60)continue;
      int size=0;for(B b:g)size+=b.p.size(); if(size>w*h/40)continue;
      for(double k:new double[]{0,.08,.16,-.08})
        for(int rot=0;rot<4;rot++){Double v=parse(g,rot,k);if(v!=null)return v;}}
    return null;
  }

  static Double parse(List<B> g,int rot,double k){
    List<B> d=new ArrayList<>();
    for(B b:g){B r=new B();for(int[] q:b.p){int x=q[0],y=q[1];
        if(rot==0)r.add(x+9999,y+9999);else if(rot==1)r.add(9999-y,x+9999);
        else if(rot==2)r.add(9999-x,9999-y);else r.add(y+9999,9999-x);}
      if(k!=0){B t=new B();for(int[] q:r.p)t.add(q[0]+(int)Math.round(k*(q[1]-r.y1)),q[1]);
        int shift=(int)Math.round(k*(r.y1-9999));B u=new B();for(int[] q:t.p)u.add(q[0]+shift,q[1]);r=u;}
      d.add(r);}
    // join segments of one digit: they overlap horizontally and nearly touch
    for(boolean again=true;again;){again=false;
      outer:for(int i=0;i<d.size();i++)for(int j=i+1;j<d.size();j++){B a=d.get(i),b=d.get(j);
        int sa=Math.max(a.w(),a.h()),sb=Math.max(b.w(),b.h());
        if(Math.min(sa,sb)>0.4*Math.max(sa,sb)&&-gx(a,b)>0.4*Math.min(a.w(),b.w())&&gy(a,b)<=0.25*Math.max(Math.max(a.w(),a.h()),Math.max(b.w(),b.h()))){
          //noinspection SuspiciousListRemoveInLoop (we leave both loops right away)
          a.merge(b);d.remove(j);again=true;break outer;}}}
    for(int i=0;i<d.size();i++)for(int j=0;j<d.size();j++){B a=d.get(i),b=d.get(j);
      if(i!=j&&a.h()>1.8*a.w()&&b.h()>1.8*b.w()&&Math.min(a.h(),b.h())>0.6*Math.max(a.h(),b.h())
         &&gy(a,b)>=0&&gy(a,b)<=0.5*Math.min(a.h(),b.h())&&gx(a,b)<=0.6*Math.max(a.w(),b.w())){a.merge(b);d.remove(j);i=-1;break;}}
    int H=0;for(B b:d)H=Math.max(H,b.h()); if(H<14)return null;
    List<B> digits=new ArrayList<>();int top=1<<30,bot=0;
    for(B b:d)if(b.h()>0.75*H){digits.add(b);top=Math.min(top,b.y0);}
    int[] ys=digits.stream().mapToInt(b->b.y1).sorted().toArray(); if(ys.length>0)bot=ys[(ys.length-1)/2];
    if(digits.size()<2||digits.size()>4|| bot-top>1.3*H)return null;
    for(B b:digits)if(b.y1>bot+0.08*H){List<int[]> keep=b.p;b.p=new ArrayList<>();b.x0=b.y0=1<<30;b.x1=b.y1=0;for(int[] q:keep)if(q[1]<=bot)b.add(q[0],q[1]);}
    digits.sort(Comparator.comparingInt(b->b.x0));
    B last=digits.get(digits.size()-1),prev=digits.get(digits.size()-2);
    B first=digits.get(0);
    for(B b:d){int cy=(b.y0+b.y1)/2;
      if(!digits.contains(b)&&b.h()>0.2*H&&b.x1<first.x0&&first.x0-b.x1<0.8*H&&cy>top&&cy<bot)return null;}
    int dots=0;
    for(B b:d){int cx=(b.x0+b.x1)/2,cy=(b.y0+b.y1)/2;
      if(b.h()<0.25*H&&b.w()<0.25*H&&cy>bot-0.2*H&&cy<=bot+0.05*H&&cx>prev.x0+prev.w()/2&&cx<last.x0+last.w()/2)dots++;}
    if(dots==0){int y=last.y0,hh=last.h(),low=1<<30,mid=1<<30;
      for(int[] q:last.p){double f=(q[1]-y)/(double)hh;if(f>.85)low=Math.min(low,q[0]);else if(f>.6&&f<.8)mid=Math.min(mid,q[0]);}
      if(mid-low>0.09*H){dots=1;List<int[]> all=last.p;int cut=mid-(int)(0.03*H);last.p=new ArrayList<>();
        last.x0=last.y0=1<<30;last.x1=last.y1=0;for(int[] q:all)if(q[0]>=cut)last.add(q[0],q[1]);}}
    if(dots!=1)return null;
    int val=0;for(B b:digits){int n=digit(b);if(n<0)return null;val=val*10+n;}
    return val%2==0?val/10.0:null; // this scale steps in 0.2 lb
  }

  static int digit(B b){
    int W=b.w(),H=b.h(); if(W<0.3*H)return 1;
    boolean[][] m=new boolean[H][W];for(int[] q:b.p)m[q[1]-b.y0][q[0]-b.x0]=true;
    double[][] z={{.3,.7,0,.18},{.7,1,.18,.38},{.7,1,.62,.82},{.3,.7,.82,1},{0,.3,.62,.82},{0,.3,.18,.38},{.3,.7,.41,.59}};
    int code=0;
    for(int s=0;s<7;s++){boolean across=s==0||s==3||s==6;
      int x0=(int)(z[s][0]*W),x1=(int)(z[s][1]*W),y0=(int)(z[s][2]*H),y1=(int)(z[s][3]*H),on=0;
      int len=across?x1-x0:y1-y0,wide=across?y1-y0:x1-x0;
      for(int i=0;i<len;i++)for(int j=0;j<wide;j++)if(across?m[y0+j][x0+i]:m[y0+i][x0+j]){on++;break;}
      if(on>0.55*len)code|=1<<s;}
    int[] t={0x3F,0x06,0x5B,0x4F,0x66,0x6D,0x7D,0x07,0x7F,0x6F};
    for(int i=0;i<10;i++)if(t[i]==code)return i;
    if(code==0x67)return 9; if(code==0x7C)return 6;
    if(System.getenv("D")!=null)System.out.println("bad "+code+" "+W+"x"+H);
    return -1;
  }
}

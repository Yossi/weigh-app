package app.weigh;
import android.content.Context; import android.graphics.*; import android.view.MotionEvent; import android.view.View; import java.util.*;
class Chart extends View {
  List<Db.Row> rows=new ArrayList<>(); final int muted; final float u;
  Chart(Context c,int muted){super(c);this.muted=muted;u=getResources().getDisplayMetrics().density;}
  Db.Row picked; float[] xs=new float[0];
  void set(List<Db.Row> r){rows=r;picked=null;xs=new float[0];invalidate();}
  public boolean onTouchEvent(MotionEvent e){
    if(e.getAction()!=MotionEvent.ACTION_DOWN&&e.getAction()!=MotionEvent.ACTION_MOVE)return true;
    int best=-1;for(int i=0;i<xs.length;i++)if(best<0||Math.abs(xs[i]-e.getX())<Math.abs(xs[best]-e.getX()))best=i;
    if(best>=0){picked=rows.get(best);invalidate();}
    return true;}
  protected void onDraw(Canvas c){
    Paint text=new Paint(1);text.setColor(muted);text.setTextSize(12*u);
    if(rows.isEmpty()){c.drawText("No entries in this range",16*u,getHeight()/2f,text);return;}
    double lo=1e9,hi=0;for(Db.Row r:rows){lo=Math.min(lo,r.lb);hi=Math.max(hi,r.lb);} lo-=1;hi+=1;
    long t0=rows.get(rows.size()-1).t,span=Math.max(1,rows.get(0).t-t0);
    float left=40*u,right=getWidth()-12*u,top=14*u,bottom=getHeight()-28*u;
    Paint grid=new Paint();grid.setColor(muted&0x33FFFFFF);grid.setStrokeWidth(u);
    for(int i=0;i<4;i++){float y=bottom-(bottom-top)*i/3;c.drawLine(left,y,right,y,grid);c.drawText(String.valueOf(Math.round(lo+(hi-lo)*i/3)),8*u,y+4*u,text);}
    Paint line=new Paint(1);line.setColor(0xFFE5484D);line.setStrokeWidth(2*u);line.setStyle(Paint.Style.STROKE);
    Paint dash=new Paint(line);dash.setPathEffect(new DashPathEffect(new float[]{5*u,4*u},0));
    Paint dot=new Paint(1);dot.setColor(0xFFE5484D);
    float px=0,py=0,sx=0,sy=0;Db.Row prev=null;xs=new float[rows.size()];
    for(int i=rows.size()-1;i>=0;i--){Db.Row r=rows.get(i);
      float x=left+(right-left)*(r.t-t0)/span,y=bottom-(float)((bottom-top)*(r.lb-lo)/(hi-lo));
      xs[i]=x;if(r==picked){sx=x;sy=y;}
      if(prev!=null){float from=px;
        if(MainActivity.day(r.t)-MainActivity.day(prev.t)>1){from=Math.max(px,left+(right-left)*(r.t-86400000L-t0)/span);
          Path p=new Path();p.moveTo(px,py);p.lineTo(from,py);c.drawPath(p,dash);}
        c.drawLine(from,py,x,y,line);}
      if(rows.size()<=45)c.drawCircle(x,y,3*u,dot);
      px=x;py=y;prev=r;}
    c.drawCircle(px,py,5*u,dot);
    c.drawText(String.format("%tb %<te",t0),left,getHeight()-8*u,text);
    text.setTextAlign(Paint.Align.RIGHT);c.drawText(String.format("%tb %<te",rows.get(0).t),right,getHeight()-8*u,text);
    if(picked!=null)bubble(c,sx,sy,top,bottom);
  }
  void bubble(Canvas c,float x,float y,float top,float bottom){
    Paint guide=new Paint();guide.setColor(muted);guide.setStrokeWidth(u);c.drawLine(x,top,x,bottom,guide);
    Paint dot=new Paint(1);dot.setColor(0xFFFFFFFF);c.drawCircle(x,y,6*u,dot);dot.setColor(0xFFE5484D);c.drawCircle(x,y,4*u,dot);
    String big=String.format("%.1f lb",picked.lb),small=String.format("%ta, %<tb %<te, %<tY",picked.t);
    Paint a=new Paint(1);a.setColor(0xFFFFFFFF);a.setTextSize(17*u);a.setFakeBoldText(true);a.setTextAlign(Paint.Align.CENTER);
    Paint b=new Paint(a);b.setTextSize(12*u);b.setFakeBoldText(false);
    float w=Math.max(a.measureText(big),b.measureText(small))+24*u,h=48*u;
    float left=Math.max(4*u,Math.min(x-w/2,getWidth()-w-4*u));
    // above the point when there is room, otherwise below, so a finger hides less of it
    float t=y-h-28*u>=0?y-h-28*u:y+28*u;t=Math.max(4*u,Math.min(t,getHeight()-h-4*u));
    Paint box=new Paint(1);box.setColor(0xF02B2B30);c.drawRoundRect(left,t,left+w,t+h,10*u,10*u,box);
    c.drawText(big,left+w/2,t+22*u,a);c.drawText(small,left+w/2,t+39*u,b);
  }
}

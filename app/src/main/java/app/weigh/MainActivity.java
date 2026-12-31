package app.weigh;
import android.app.*; import android.content.*; import android.graphics.*; import android.graphics.drawable.GradientDrawable; import android.os.Bundle; import android.view.*; import android.widget.*; import java.util.*;
public class MainActivity extends Activity {
  static final int RED=0xFFE5484D, MUTED=0xFF8B8D98;
  Db db; List<Db.Row> rows=new ArrayList<>(); BaseAdapter list; Chart chart; TextView big,change,server; TextView[] chips=new TextView[3];
  int ink,card,range=1; float u;
  protected void onCreate(Bundle s){super.onCreate(s);db=new Db(this);u=getResources().getDisplayMetrics().density;
    boolean night=(getResources().getConfiguration().uiMode&48)==32;ink=night?0xFFEDEDEF:0xFF1C1C1F;card=night?0xFF1C1C20:0xFFFFFFFF;
    LinearLayout root=column();root.setPadding(dp(20),dp(12),dp(20),dp(12));
    server=text("Set up sync",13,MUTED);server.setGravity(Gravity.END);server.setPadding(0,dp(8),0,dp(8));server.setOnClickListener(v->setServer());
    big=text("",56,ink);big.setTypeface(Typeface.create("sans-serif-light",0));change=text("",15,MUTED);
    LinearLayout pick=new LinearLayout(this);pick.setPadding(0,dp(16),0,dp(8));
    String[] names={"30 days","90 days","All"};
    for(int i=0;i<3;i++){final int n=i;chips[i]=text(names[i],14,ink);chips[i].setPadding(dp(16),dp(8),dp(16),dp(8));chips[i].setOnClickListener(v->{range=n;show();});pick.addView(chips[i]);}
    chart=new Chart(this,MUTED);chart.setBackground(round(card,16));
    list=new BaseAdapter(){
      public int getCount(){return rows.size();} public Object getItem(int i){return rows.get(i);} public long getItemId(int i){return i;}
      public View getView(int i,View old,ViewGroup parent){Db.Row r=rows.get(i);LinearLayout row=new LinearLayout(MainActivity.this);row.setPadding(dp(4),dp(14),dp(4),dp(14));row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text(String.format("%ta, %<tb %<te, %<tY",r.t),15,ink),new LinearLayout.LayoutParams(0,-2,1));
        if(i+1<rows.size())row.addView(text(String.format("%+.1f",r.lb-rows.get(i+1).lb),13,MUTED));
        TextView w=text(String.format("%.1f",r.lb),18,ink);w.setGravity(Gravity.END);row.addView(w,dp(80),-2);return row;}};
    ListView lv=new ListView(this);lv.setAdapter(list);
    lv.setOnItemLongClickListener((a,v,i,id)->{Db.Row r=rows.get(i);new AlertDialog.Builder(this).setMessage(String.format("Delete %.1f lb from %tb %<te?",r.lb,r.t))
      .setPositiveButton("Delete",(d,x)->{db.delete(r.id);load();}).setNegativeButton("Keep",null).show();return true;});
    LinearLayout bar=new LinearLayout(this);bar.setPadding(0,dp(12),0,0);
    TextView log=button("Log weight",RED,-1);log.setOnClickListener(v->startActivity(new Intent(this,ScanActivity.class)));
    bar.addView(log,new LinearLayout.LayoutParams(0,dp(56),1));
    LinearLayout head=new LinearLayout(this);
    remind=text("",13,MUTED);remind.setPadding(0,dp(8),0,dp(8));remind.setOnClickListener(v->pickReminder());
    head.addView(remind);head.addView(server,new LinearLayout.LayoutParams(0,-2,1));root.addView(head,-1,-2);root.addView(big);root.addView(change);root.addView(pick);root.addView(chart,-1,dp(220));
    root.addView(lv,new LinearLayout.LayoutParams(-1,0,1));root.addView(bar);
    FrameLayout outer=new FrameLayout(this);outer.setFitsSystemWindows(true);outer.addView(root);setContentView(outer);
    int lightNav=WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
    if(!night)getWindow().getInsetsController().setSystemBarsAppearance(lightNav,lightNav);}
  TextView remind;
  void showReminder(){int at=Reminder.minutes(this);
    Calendar c=Calendar.getInstance();c.set(Calendar.HOUR_OF_DAY,at/60);c.set(Calendar.MINUTE,at%60);
    remind.setText(at<0?"Set reminder":"Reminder: "+android.text.format.DateFormat.getTimeFormat(this).format(c.getTime()));}
  void pickReminder(){int at=Reminder.minutes(this),start=at<0?7*60:at;
    TimePickerDialog d=new TimePickerDialog(this,(v,h,m)->{Reminder.set(this,h*60+m);showReminder();
      if(android.os.Build.VERSION.SDK_INT>=33)requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},1);},
      start/60,start%60,android.text.format.DateFormat.is24HourFormat(this));
    if(at>=0)d.setButton(DialogInterface.BUTTON_NEUTRAL,"Turn off",(x,y)->{Reminder.set(this,-1);showReminder();});
    d.show();}
  int dp(int n){return Math.round(n*u);}
  LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
  TextView text(String s,int sp,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(sp);t.setTextColor(color);return t;}
  GradientDrawable round(int color,int r){GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(r));return g;}
  TextView button(String s,int fill,int color){TextView t=text(s,17,color);t.setGravity(Gravity.CENTER);t.setBackground(round(fill,28));return t;}
  static long day(long t){return java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay();}
  protected void onResume(){super.onResume();load();sync();showReminder();Reminder.schedule(this);}
  void sync(){Sync.start(this,msg->runOnUiThread(()->{load();server.setText("Sync: "+msg);}));}
  void load(){rows=db.all();list.notifyDataSetChanged();show();}
  void show(){
    for(int i=0;i<3;i++){chips[i].setBackground(i==range?round(RED,20):null);chips[i].setTextColor(i==range?-1:MUTED);}
    long now=System.currentTimeMillis();int days=range==0?30:range==1?90:100000;
    List<Db.Row> in=new ArrayList<>();for(Db.Row r:rows)if(r.t>now-days*86400000L)in.add(r);
    chart.set(in);
    big.setText(rows.isEmpty()?"-- lb":String.format("%.1f lb",rows.get(0).lb));
    change.setText(in.size()<2?"":String.format("%+.1f lb ",in.get(0).lb-in.get(in.size()-1).lb)+(range==2?"since the start":"over "+days+" days"));}
  void setServer(){EditText e=new EditText(this);e.setInputType(17);String now=Sync.url(this);e.setText(now.isEmpty()?"http://truenas-scale:8765":now);
    new AlertDialog.Builder(this).setTitle("Server address").setView(e).setPositiveButton("Save and sync",(d,x)->{
      getSharedPreferences("sync",0).edit().putString("url",e.getText().toString().trim()).apply();sync();}).setNegativeButton("Cancel",null).show();}
}

package app.weigh;
import android.app.*; import android.content.*; import java.util.*;
/** Daily weigh-in reminder. Each alarm schedules the next; reboots and clock changes reschedule. */
public class Reminder extends BroadcastReceiver {
  static final String FIRE="app.weigh.REMIND";
  static int minutes(Context c){return c.getSharedPreferences("remind",0).getInt("at",-1);}
  static void set(Context c,int at){c.getSharedPreferences("remind",0).edit().putInt("at",at).apply();schedule(c);}
  static void schedule(Context c){
    AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
    PendingIntent p=PendingIntent.getBroadcast(c,0,new Intent(c,Reminder.class).setAction(FIRE),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    am.cancel(p);int at=minutes(c);if(at<0)return;
    Calendar next=Calendar.getInstance();next.set(Calendar.HOUR_OF_DAY,at/60);next.set(Calendar.MINUTE,at%60);next.set(Calendar.SECOND,0);next.set(Calendar.MILLISECOND,0);
    if(next.getTimeInMillis()<=System.currentTimeMillis()+1000)next.add(Calendar.DATE,1);
    try{am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next.getTimeInMillis(),p);}
    catch(SecurityException e){am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next.getTimeInMillis(),p);}
  }
  public void onReceive(Context c,Intent i){
    if(FIRE.equals(i.getAction()))show(c);
    schedule(c);
  }
  void show(Context c){
    List<Db.Row> rows=new Db(c).all();
    if(!rows.isEmpty()&&MainActivity.day(rows.get(0).t)==MainActivity.day(System.currentTimeMillis()))return; // already weighed today
    NotificationManager nm=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
    nm.createNotificationChannel(new NotificationChannel("daily","Daily reminder",NotificationManager.IMPORTANCE_DEFAULT));
    PendingIntent open=PendingIntent.getActivity(c,1,new Intent(c,ScanActivity.class),PendingIntent.FLAG_IMMUTABLE);
    nm.notify(1,new Notification.Builder(c,"daily").setSmallIcon(android.R.drawable.ic_menu_camera)
      .setContentTitle("Time to weigh in").setContentText("Tap to scan the scale").setContentIntent(open).setAutoCancel(true).build());
  }
}

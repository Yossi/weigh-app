package app.weigh;
import android.content.*; import android.database.Cursor; import android.database.sqlite.SQLiteDatabase;
import org.json.*; import java.io.*; import java.net.*; import java.util.Scanner; import java.util.function.Consumer;
/** Two-way merge by entry id; the newest edit wins, so running it twice changes nothing. */
class Sync {
  static String url(Context c){return c.getSharedPreferences("sync",0).getString("url","");}
  static void start(Context c,Consumer<String> done){Context app=c.getApplicationContext();
    new Thread(()->{String msg=run(app);if(done!=null)done.accept(msg);}).start();}
  static synchronized String run(Context c){
    String base=url(c); if(base.isEmpty())return "not set up";
    try{SQLiteDatabase db=Db.open(new Db(c));JSONArray mine=new JSONArray();
      try(Cursor q=db.rawQuery("select id,t,lb,updated,deleted from w",null)){while(q.moveToNext())
        mine.put(new JSONObject().put("id",q.getString(0)).put("t",q.getLong(1)).put("lb",q.getDouble(2)).put("updated",q.getLong(3)).put("deleted",q.getInt(4)));}
      HttpURLConnection h=(HttpURLConnection)new URL(base.replaceAll("/+$","")+"/sync").openConnection();
      h.setConnectTimeout(5000);h.setReadTimeout(10000);h.setDoOutput(true);h.setRequestProperty("Content-Type","application/json");
      try(OutputStream o=h.getOutputStream()){o.write(new JSONObject().put("rows",mine).toString().getBytes("UTF-8"));}
      if(h.getResponseCode()!=200)return "error "+h.getResponseCode();
      JSONArray in;try(Scanner s=new Scanner(h.getInputStream(),"UTF-8")){in=new JSONObject(s.useDelimiter("\\A").next()).getJSONArray("rows");}
      db.beginTransaction();
      try{for(int i=0;i<in.length();i++){JSONObject r=in.getJSONObject(i);ContentValues v=new ContentValues();
          v.put("id",r.getString("id"));v.put("t",r.getLong("t"));v.put("lb",r.getDouble("lb"));v.put("updated",r.getLong("updated"));v.put("deleted",r.getInt("deleted"));
          if(db.insertWithOnConflict("w",null,v,SQLiteDatabase.CONFLICT_IGNORE)<0)
            db.update("w",v,"id=? and updated<?",new String[]{r.getString("id"),String.valueOf(r.getLong("updated"))});}
        db.setTransactionSuccessful();}finally{db.endTransaction();}
      return "synced";
    }catch(Exception e){return "can't reach it (will retry)";}
  }
}

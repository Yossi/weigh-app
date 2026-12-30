package app.weigh;
import android.content.*; import android.database.*; import android.database.sqlite.*; import java.util.*;
class Db extends SQLiteOpenHelper {
  static class Row { String id; long t; double lb; }
  private static SQLiteDatabase shared; private final Context app;
  static synchronized SQLiteDatabase open(Db h){if(shared==null)shared=h.getWritableDatabase();return shared;}
  Db(Context c){super(c.getApplicationContext(),"weigh.db",null,1);app=c.getApplicationContext();}
  public void onCreate(SQLiteDatabase d){d.execSQL("create table w(id text primary key,t integer,lb real,updated integer,deleted integer default 0)");}
  public void onUpgrade(SQLiteDatabase d,int a,int b){}
  String add(double lb){long now=System.currentTimeMillis();ContentValues v=new ContentValues();String id=UUID.randomUUID().toString();
    v.put("id",id);v.put("t",now);v.put("lb",lb);v.put("updated",now);open(this).insertOrThrow("w",null,v);Sync.start(app,null);return id;}
  void delete(String id){ContentValues v=new ContentValues();v.put("deleted",1);v.put("updated",System.currentTimeMillis());open(this).update("w",v,"id=?",new String[]{id});Sync.start(app,null);}
  List<Row> all(){List<Row> out=new ArrayList<>();try(Cursor c=open(this).rawQuery("select id,t,lb from w where deleted=0 order by t desc",null)){
    while(c.moveToNext()){Row r=new Row();r.id=c.getString(0);r.t=c.getLong(1);r.lb=c.getDouble(2);out.add(r);}}return out;}
}

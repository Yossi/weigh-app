package app.weigh;
import android.Manifest; import android.os.*; import android.util.Size; import android.view.*; import android.widget.*;
import android.text.*; import androidx.activity.ComponentActivity; import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.*; import androidx.camera.core.resolutionselector.*; import androidx.camera.lifecycle.ProcessCameraProvider; import androidx.camera.view.PreviewView;
import java.nio.ByteBuffer; import java.util.List; import java.util.concurrent.*;
public class ScanActivity extends ComponentActivity {
  final ExecutorService worker=Executors.newSingleThreadExecutor();
  PreviewView view; TextView status; double last=-1,shown=-1;
  final java.util.ArrayDeque<Double> votes=new java.util.ArrayDeque<>(); // the camera's latest readings
  EditText box; volatile boolean edited, fromBle; boolean filling; int looked;
  Ble ble; TextView link;
  protected void onCreate(Bundle s){super.onCreate(s);getWindow().addFlags(128);
    List<Db.Row> old=new Db(this).all(); if(!old.isEmpty())last=old.get(0).lb;
    float u=getResources().getDisplayMetrics().density;int pad=(int)(16*u);
    LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xFF000000);root.setFitsSystemWindows(true);root.setFocusableInTouchMode(true);
    view=new PreviewView(this);view.setScaleType(PreviewView.ScaleType.FIT_CENTER);
    status=new TextView(this);status.setText("Point at the red numbers");status.setTextSize(16);status.setTextColor(0xFFBBBBBB);status.setGravity(Gravity.CENTER);status.setPadding(pad,pad,pad,0);
    box=new EditText(this);box.setInputType(8194);box.setHint("lb");box.setOnFocusChangeListener((v,on)->box.setHint(on?"":"lb"));box.setTextSize(44);box.setGravity(Gravity.CENTER);box.setTextColor(-1);box.setHintTextColor(0xFF777777);
    box.addTextChangedListener(new TextWatcher(){
      public void beforeTextChanged(CharSequence c,int a,int b,int d){} public void onTextChanged(CharSequence c,int a,int b,int d){}
      public void afterTextChanged(Editable e){if(filling)return;edited=e.length()>0;if(!edited)fromBle=false;
        status.setText(edited?"Typed by you. Clear the box to scan again.":"Point at the red numbers");}});
    Button ok=new Button(this);ok.setText("Log weight");ok.setTextSize(18);ok.setTextColor(-1);
    android.graphics.drawable.GradientDrawable red=new android.graphics.drawable.GradientDrawable();red.setColor(0xFFE5484D);red.setCornerRadius(28*u);ok.setBackground(red);
    ok.setOnClickListener(x->log());
    root.addView(view,new LinearLayout.LayoutParams(-1,0,1));root.addView(status,-1,-2);root.addView(box,-1,-2);
    link=new TextView(this);link.setTextSize(13);link.setTextColor(0xFF888888);link.setGravity(Gravity.CENTER);root.addView(link,-1,-2);
    link.setPadding(pad,pad/2,pad,pad/2);
    // Android only lets an app ask; the person confirms in a system popup. The scan retries by itself afterwards.
    var turnOn=registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),r->{});
    link.setOnClickListener(x->{var adapter=getSystemService(android.bluetooth.BluetoothManager.class).getAdapter();
      if(adapter!=null&&!adapter.isEnabled()&&checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==android.content.pm.PackageManager.PERMISSION_GRANTED)
        turnOn.launch(new android.content.Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE));});
    ble=new Ble(this,v->{if(v>0)offer(v,true);},link::setText);
    LinearLayout.LayoutParams at=new LinearLayout.LayoutParams(-1,(int)(56*u));at.setMargins(pad,pad/2,pad,pad);root.addView(ok,at);setContentView(root);
    var ask=registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),got->{
      if(checkSelfPermission(Manifest.permission.CAMERA)==android.content.pm.PackageManager.PERMISSION_GRANTED)start();
      else status.setText("Camera access is off. Type your weight below.");
      ble.start();});
    var wanted=new java.util.ArrayList<>(java.util.Arrays.asList(Ble.PERMS));wanted.add(Manifest.permission.CAMERA);
    ask.launch(wanted.toArray(new String[0]));}
  protected void onStart(){super.onStart();ble.start();}
  protected void onStop(){super.onStop();ble.stop();}
  void log(){
    try{double w=Double.parseDouble(box.getText().toString());if(w>0&&w<1000){new Db(this).add(w);Toast.makeText(this,"Logged "+w+" lb",Toast.LENGTH_SHORT).show();finish();return;}}catch(NumberFormatException n){}
    box.setError("Enter a number like 169.8");}
  // camera and Bluetooth both come through here. Typing beats Bluetooth, which beats the camera.
  void offer(double v,boolean bluetooth){if(edited||(fromBle&&!bluetooth))return;
    if(bluetooth)fromBle=true;
    else if(box.getText().toString().equals(String.valueOf(v)))return;
    filling=true;box.setText(String.valueOf(v));filling=false;box.setSelection(box.length());box.setError(null);
    status.setText((bluetooth?"From Bluetooth. ":"From the camera. ")+(last>0&&Math.abs(last-v)>5?"Over 5 lb from your last entry. Check it.":"Tap the number to change it."));}
  void start(){var future=ProcessCameraProvider.getInstance(this);future.addListener(()->{try{
      var provider=future.get();Preview p=new Preview.Builder().build();p.setSurfaceProvider(view.getSurfaceProvider());
      ImageAnalysis a=new ImageAnalysis.Builder().setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        .setResolutionSelector(new ResolutionSelector.Builder().setResolutionStrategy(new ResolutionStrategy(new Size(2560,1920),ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build();
      a.setAnalyzer(worker,this::frame);
      Camera c=provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,p,a);
      c.getCameraControl().setZoomRatio(2f);c.getCameraControl().setExposureCompensationIndex(c.getCameraInfo().getExposureState().getExposureCompensationRange().clamp(-1));
    }catch(Exception e){status.setText("Camera failed: "+e.getMessage());}},getMainExecutor());}
  void frame(ImageProxy img){try{if(edited||fromBle)return;
      var plane=img.getPlanes()[0];ByteBuffer b=plane.getBuffer();int w=img.getWidth(),h=img.getHeight(),row=plane.getRowStride();
      int[] px=new int[w*h];byte[] line=new byte[w*4];
      for(int y=0;y<h;y++){b.position(y*row);b.get(line);for(int x=0;x<w;x++)px[y*w+x]=(line[x*4]&255)<<16|(line[x*4+1]&255)<<8|(line[x*4+2]&255);}
      Double v=Reader.read(px,w,h);
      if(v==null||v<20){ /* low enough to test on carpet, which reads far too light */int n=++looked;runOnUiThread(()->{if(!edited&&box.length()==0){SpannableString t=new SpannableString("Looking...");t.setSpan(new android.text.style.ForegroundColorSpan(0),8+n%3,10,0);status.setText(t);}});return;}
      // exactly 100 short of the last weigh-in or the current reading: the leading 1 was missed
      if(Math.abs(v+100-last)<=5||votes.stream().anyMatch(x->Math.abs(v+100-x)<0.05))return;
      // the most common of the last 15 readings wins. It takes two to show up, and a lead of two to replace what's shown
      votes.add(v);if(votes.size()>15)votes.remove();
      double best=v;for(double x:votes)if(count(x)>count(best))best=x;
      if(count(best)>=2&&(best==shown||shown<0||count(best)>=count(shown)+2)){shown=best;double pick=best;runOnUiThread(()->offer(pick,false));}
    }finally{img.close();}}
  int count(double v){return java.util.Collections.frequency(votes,v);}
  protected void onDestroy(){super.onDestroy();worker.shutdown();}
}

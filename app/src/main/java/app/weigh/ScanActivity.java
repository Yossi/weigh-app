package app.weigh;
import android.Manifest; import android.os.*; import android.util.Size; import android.view.*; import android.widget.*;
import android.text.*; import androidx.activity.ComponentActivity; import androidx.activity.result.contract.ActivityResultContracts;
import androidx.camera.core.*; import androidx.camera.core.resolutionselector.*; import androidx.camera.lifecycle.ProcessCameraProvider; import androidx.camera.view.PreviewView;
import java.nio.ByteBuffer; import java.util.List; import java.util.concurrent.*;
public class ScanActivity extends ComponentActivity {
  final ExecutorService worker=Executors.newSingleThreadExecutor();
  PreviewView view; TextView status; double seen=-1,last=-1;
  EditText box; boolean edited, filling; int looked;
  protected void onCreate(Bundle s){super.onCreate(s);getWindow().addFlags(128);
    getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    List<Db.Row> old=new Db(this).all(); if(!old.isEmpty())last=old.get(0).lb;
    float u=getResources().getDisplayMetrics().density;int pad=(int)(16*u);
    LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xFF000000);root.setFitsSystemWindows(true);root.setFocusableInTouchMode(true);
    view=new PreviewView(this);view.setScaleType(PreviewView.ScaleType.FIT_CENTER);
    status=new TextView(this);status.setText("Point at the red numbers");status.setTextSize(16);status.setTextColor(0xFFBBBBBB);status.setGravity(Gravity.CENTER);status.setPadding(pad,pad,pad,0);
    box=new EditText(this);box.setInputType(8194);box.setHint("lb");box.setOnFocusChangeListener((v,on)->box.setHint(on?"":"lb"));box.setTextSize(44);box.setGravity(Gravity.CENTER);box.setTextColor(-1);box.setHintTextColor(0xFF777777);
    box.addTextChangedListener(new TextWatcher(){
      public void beforeTextChanged(CharSequence c,int a,int b,int d){} public void onTextChanged(CharSequence c,int a,int b,int d){}
      public void afterTextChanged(Editable e){if(filling)return;edited=e.length()>0;
        status.setText(edited?"Using your number. Clear the box to scan again.":"Point at the red numbers");}});
    Button ok=new Button(this);ok.setText("Log weight");ok.setTextSize(18);ok.setTextColor(-1);
    android.graphics.drawable.GradientDrawable red=new android.graphics.drawable.GradientDrawable();red.setColor(0xFFE5484D);red.setCornerRadius(28*u);ok.setBackground(red);
    ok.setOnClickListener(x->log());
    root.addView(view,new LinearLayout.LayoutParams(-1,0,1));root.addView(status,-1,-2);root.addView(box,-1,-2);
    LinearLayout.LayoutParams at=new LinearLayout.LayoutParams(-1,(int)(56*u));at.setMargins(pad,pad/2,pad,pad);root.addView(ok,at);setContentView(root);
    var ask=registerForActivityResult(new ActivityResultContracts.RequestPermission(),yes->{if(yes)start();else status.setText("Camera access is off. Type your weight below.");});
    ask.launch(Manifest.permission.CAMERA);}
  void log(){
    try{double w=Double.parseDouble(box.getText().toString());if(w>0&&w<1000){new Db(this).add(w);Toast.makeText(this,"Logged "+w+" lb",Toast.LENGTH_SHORT).show();finish();return;}}catch(NumberFormatException n){}
    box.setError("Enter a number like 169.8");}
  // every source of readings (camera now, Bluetooth later) comes through here
  void offer(double v){if(edited)return;
    filling=true;box.setText(String.valueOf(v));filling=false;box.setSelection(box.length());box.setError(null);
    status.setText(last>0&&Math.abs(last-v)>5?"Over 5 lb from your last entry. Check it.":"Read from the scale. Tap the number to change it.");}
  void start(){var future=ProcessCameraProvider.getInstance(this);future.addListener(()->{try{
      var provider=future.get();Preview p=new Preview.Builder().build();p.setSurfaceProvider(view.getSurfaceProvider());
      ImageAnalysis a=new ImageAnalysis.Builder().setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        .setResolutionSelector(new ResolutionSelector.Builder().setResolutionStrategy(new ResolutionStrategy(new Size(2560,1920),ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build();
      a.setAnalyzer(worker,this::frame);
      Camera c=provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,p,a);
      c.getCameraControl().setZoomRatio(2f);c.getCameraControl().setExposureCompensationIndex(c.getCameraInfo().getExposureState().getExposureCompensationRange().clamp(-1));
    }catch(Exception e){status.setText("Camera failed: "+e.getMessage());}},getMainExecutor());}
  void frame(ImageProxy img){try{if(edited)return;
      var plane=img.getPlanes()[0];ByteBuffer b=plane.getBuffer();int w=img.getWidth(),h=img.getHeight(),row=plane.getRowStride();
      int[] px=new int[w*h];byte[] line=new byte[w*4];
      for(int y=0;y<h;y++){b.position(y*row);b.get(line);for(int x=0;x<w;x++)px[y*w+x]=(line[x*4]&255)<<16|(line[x*4+1]&255)<<8|(line[x*4+2]&255);}
      Double v=Reader.read(px,w,h);
      if(v==null||v<50){int n=++looked;runOnUiThread(()->{if(!edited&&box.length()==0){SpannableString t=new SpannableString("Looking...");t.setSpan(new android.text.style.ForegroundColorSpan(0),8+n%3,10,0);status.setText(t);}});return;}
      // exactly 100 short of the last weigh-in or the current reading: the leading 1 was missed
      if(Math.abs(v+100-last)<=5||Math.abs(v+100-seen)<0.05)return;
      if(v==seen)runOnUiThread(()->offer(v)); // two matching frames in a row
      seen=v;
    }finally{img.close();}}
  protected void onDestroy(){super.onDestroy();worker.shutdown();}
}

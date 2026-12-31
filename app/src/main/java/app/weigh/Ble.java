package app.weigh;
import android.Manifest; import android.annotation.SuppressLint; import android.bluetooth.*; import android.bluetooth.le.*;
import android.content.*; import android.content.pm.PackageManager; import android.os.*; import java.util.*; import java.util.function.*;
/** Live weight from a Renpho / QN-Scale over Bluetooth LE. Protocol as worked out by openScale (QNHandler). All on the main thread. */
@SuppressLint("MissingPermission")
class Ble {
  static final String[] PERMS={Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT};
  final Context c; final DoubleConsumer weight; final Consumer<String> state;
  final Handler main=new Handler(Looper.getMainLooper()); final ArrayDeque<BooleanSupplier> queue=new ArrayDeque<>();
  BluetoothLeScanner scanner; BluetoothGatt gatt; String name="";
  boolean running,busy,configured; int type; double factor;
  final Runnable rescan=this::scan;
  Ble(Context c,DoubleConsumer weight,Consumer<String> state){this.c=c;this.weight=weight;this.state=state;}

  void start(){if(running)return;
    for(String p:PERMS)if(c.checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED){state.accept("Bluetooth not allowed");return;}
    running=true;scan();}
  void stop(){running=false;main.removeCallbacks(rescan);stopScan();close();}
  void scan(){if(!running)return;
    BluetoothAdapter a=c.getSystemService(BluetoothManager.class).getAdapter();
    scanner=a!=null&&a.isEnabled()?a.getBluetoothLeScanner():null;
    if(scanner==null){state.accept("Bluetooth is off. Tap to turn it on.");main.postDelayed(rescan,3000);return;}
    state.accept("Bluetooth: looking for the scale");
    scanner.startScan(null,new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),found);}
  void stopScan(){try{if(scanner!=null)scanner.stopScan(found);}catch(IllegalStateException e){}scanner=null;}
  void close(){queue.clear();busy=false;if(gatt!=null){gatt.disconnect();gatt.close();gatt=null;}}

  @SuppressWarnings("deprecation") // the replacement only exists on Android 17 and up
  BluetoothGatt connect(BluetoothDevice d){return d.connectGatt(c,false,link,BluetoothDevice.TRANSPORT_LE,BluetoothDevice.PHY_LE_1M_MASK,main);}

  final ScanCallback found=new ScanCallback(){
    public void onScanResult(int t,ScanResult r){
      String n=r.getScanRecord()==null?null:r.getScanRecord().getDeviceName();
      if(!running||gatt!=null||n==null)return;
      String l=n.toLowerCase(Locale.ROOT);if(!l.contains("qn-scale")&&!l.contains("renpho"))return;
      name=n;stopScan();state.accept("Bluetooth: connecting");
      configured=false;type=0;factor=100;
      gatt=connect(r.getDevice());}
    public void onScanFailed(int e){state.accept("Bluetooth scan failed ("+e+")");}
  };

  final BluetoothGattCallback link=new BluetoothGattCallback(){
    public void onConnectionStateChange(BluetoothGatt g,int status,int now){
      if(g!=gatt)return;
      if(now==BluetoothProfile.STATE_CONNECTED&&status==0)g.discoverServices();
      else{close();if(running){state.accept("Bluetooth: disconnected");main.postDelayed(rescan,2000);}}}
    public void onServicesDiscovered(BluetoothGatt g,int status){
      if(g!=gatt)return;
      if(g.getService(uuid(0xFFE0))==null&&g.getService(uuid(0xFFF0))==null){state.accept("Bluetooth: unsupported scale");return;}
      listen(0xFFE1,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
      listen(0xFFE2,BluetoothGattDescriptor.ENABLE_INDICATION_VALUE);
      listen(0xFFF1,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
      state.accept("Bluetooth: connected");}
    public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor d,int status){done();}
    public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic ch,int status){done();}
    public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic ch,byte[] value){
      if(g==gatt&&!ch.getUuid().equals(uuid(0xFFE2)))frame(value);}
  };

  // Android runs one GATT operation at a time, so queue them
  void add(BooleanSupplier op){queue.add(op);next();}
  void next(){while(!busy&&!queue.isEmpty())busy=queue.poll().getAsBoolean();}
  void done(){busy=false;next();}
  static UUID uuid(int n){return UUID.fromString(String.format("0000%04x-0000-1000-8000-00805f9b34fb",n));}
  BluetoothGattCharacteristic find(int id){if(gatt==null)return null;
    for(BluetoothGattService s:gatt.getServices()){BluetoothGattCharacteristic ch=s.getCharacteristic(uuid(id));if(ch!=null)return ch;}
    return null;}
  void listen(int id,byte[] mode){BluetoothGattCharacteristic ch=find(id);if(ch==null)return;
    add(()->{gatt.setCharacteristicNotification(ch,true);BluetoothGattDescriptor d=ch.getDescriptor(uuid(0x2902));
      if(d==null)return false;return gatt.writeDescriptor(d,mode)==BluetoothStatusCodes.SUCCESS;});}
  void write(int id,byte[] data){BluetoothGattCharacteristic ch=find(id);if(ch==null)return;
    add(()->gatt.writeCharacteristic(ch,data,(ch.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE)!=0
        ?BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT:BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)==BluetoothStatusCodes.SUCCESS);}
  /** Sends [op, length, protocol type, args..., checksum]. */
  void command(int op,int... args){byte[] m=new byte[args.length+4];m[0]=(byte)op;m[1]=(byte)m.length;m[2]=(byte)type;
    for(int i=0;i<args.length;i++)m[i+3]=(byte)args[i];
    int sum=0;for(int i=0;i<m.length-1;i++)sum+=m[i];m[m.length-1]=(byte)sum;
    write(find(0xFFF2)!=null?0xFFF2:0xFFE3,m);}
  static int u16(byte[] d,int i){return (d[i]&255)<<8|(d[i+1]&255);}

  void frame(byte[] d){
    if(d==null||d.length<3)return;
    if(type==0)type=d[2]&255;
    int op=d[0]&255;
    if(op==0x12&&d.length>10){ // scale info: set the unit to lb so the display stays readable by the camera
      factor=d[10]==1?100:10;
      if(!configured){configured=true;
        int noBody=type==0xFF&&name.equalsIgnoreCase("renpho-scale")?1:0; // weight only: no body analysis
        command(0x13,2,0x10,noBody,0,0);
        if(find(0xFFF2)!=null&&find(0xFFE3)!=null){byte[] cfg={0x13,9,(byte)type,2,0x10,(byte)noBody,0,0,(byte)(0x13+9+type+2+0x10+noBody)};write(0xFFE3,cfg);}
        int t=(int)(System.currentTimeMillis()/1000-946702800L);
        byte[] time={2,(byte)t,(byte)(t>>8),(byte)(t>>16),(byte)(t>>24)};
        write(0xFFE4,time);write(0xFFF2,time);}
    }else if(op==0x14){int t=(int)(System.currentTimeMillis()/1000-946702800L);command(0x20,t,t>>8,t>>16,t>>24);
    }else if(op==0x21){
      if(type==0xFF&&name.equalsIgnoreCase("renpho-scale")){
        // newer Renpho firmware wants a guest profile. Age, height and algorithm 0 ask for weight only, so no BMI
        byte[] m={(byte)0xA0,0x0D,0x02,(byte)0xFE,(byte)0xFF,(byte)0xEE,0,0,0,0,0,0x02,0};
        int sum=0;for(int i=0;i<m.length-1;i++)sum+=m[i];m[m.length-1]=(byte)sum;
        write(find(0xFFF2)!=null?0xFFF2:0xFFE3,m);
      }else{ // two fixed replies; byte 3 of each is a sub-type, not the protocol type
        int keep=type;type=0x04;command(0xA0,0xFE,0,0,0,0,0,0,0,0);
        type=0x02;command(0xA0,0x01,0,0x08,0,0x21,0x06,0xB8,0x04,0x02);type=keep;}
      command(0x22,0x00,0x03);
    }else if(op==0x10&&d.length>=10){
      boolean alt=(d[4]&255)<=2&&(type==0xFF||factor==10)&&d.length>=11,stable;int raw;
      if(alt){stable=d[4]==2||(d[4]==1&&type!=0xFF);raw=u16(d,5);}else{stable=d[5]==1;raw=u16(d,3);}
      if(!stable)return;
      if(type==0xFF)command(0x1F,0x10);
      double kg;
      if(alt&&type==0xFF)kg=raw/100.0; // hundredths, whatever the 0x12 message claims
      else{kg=raw/factor;if(kg<=5||kg>=250)kg/=10;}
      weight.accept(Math.round(kg*2.2046226218*5)/5.0); // nearest 0.2 lb, like the display
    }
  }
}

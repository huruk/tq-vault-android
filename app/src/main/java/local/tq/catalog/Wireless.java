package local.tq.catalog;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import android.security.keystore.*;
import java.io.*;
import java.security.*;
import java.security.cert.Certificate;
import java.util.concurrent.*;
import javax.security.auth.x500.X500Principal;
import io.github.muntashirakon.adb.*;

public class Wireless extends Activity {
    static final String HOST="127.0.0.1", ALIAS="ledger-local-tls-v2";
    static final String ROOT="/sdcard/Android/data/com.dotemu.titanquest/files/Preferences/SaveData/Main";
    static final ExecutorService worker=Executors.newSingleThreadExecutor();
    TextView status;
    EditText pairing,code,port;
    Button pair,sync,settings;
    TextView detected,instruction;
    LocalPorts ports;
    int syncPort,pairPort;
    boolean working,paired,manual,waiting;
    ScrollView scroll;
    void detectedPort(boolean isPair,int value){
        if(isPair){
            pairPort=value;
            pairing.setText(value==0?"":""+value);
            if(value>0&&!working){
                if(!code.hasFocus())code.setText("");
                status.setText("Enter the six digits from Settings, then tap Pair.");
                code.requestFocus();
                scroll.post(()->scroll.smoothScrollTo(0,0));
            }
        }else{
            syncPort=value;
            port.setText(value==0?"":""+value);
        }
        detected.setText((syncPort>0?"Sync port "+syncPort:"Searching for sync port")+
                (pairPort>0?"    /    Pair port "+pairPort:""));
        if(waiting&&!working&&syncPort>0){
            waiting=false;
            run(false);
        }
    }
    void openSettings(){
        status.setText("Tap Wireless debugging, then Pair device with pairing code.");
        Intent i=new Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS);
        i.putExtra(":settings:fragment_args_key","toggle_adb_wireless");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
        try{startActivity(i);}
        catch(ActivityNotFoundException e){status.setText("Open Developer options > Wireless debugging in Settings.");}
    }
    protected void onDestroy(){
        if(ports!=null)ports.close();
        super.onDestroy();
    }
    static class Client extends AbsAdbConnectionManager {
        final PrivateKey key;
        final Certificate cert;
        Client()throws Exception{
            KeyStore keys=KeyStore.getInstance("AndroidKeyStore");
            keys.load(null);
            if(!keys.containsAlias(ALIAS)){
                KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA","AndroidKeyStore");
                gen.initialize(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_SIGN)
                    .setCertificateSubject(new X500Principal("CN=Titan Ledger"))
                    .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA384,
                        KeyProperties.DIGEST_SHA512, KeyProperties.DIGEST_NONE)
                    // Conscrypt applies TLS signature padding before calling Android Keystore.
                    // Authorize that signing operation only, without granting decryption.
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                        KeyProperties.SIGNATURE_PADDING_RSA_PSS).build());
                gen.generateKeyPair();
            }
            key=(PrivateKey)keys.getKey(ALIAS,null);
            cert=keys.getCertificate(ALIAS);
            setApi(Build.VERSION.SDK_INT);
            setTimeout(12,TimeUnit.SECONDS);
            setHostAddress(HOST);
        }
        protected PrivateKey getPrivateKey(){return key;}
        protected Certificate getCertificate(){return cert;}
        protected String getDeviceName(){return "TitanLedger";}
        byte[] readSaves()throws Exception{
            FutureTask<byte[]> transfer=new FutureTask<>(this::transfer);
            Thread thread=new Thread(transfer,"LedgerRead");
            thread.start();
            try{
                return transfer.get(30,TimeUnit.SECONDS);
            }finally{
                transfer.cancel(true);
            }
        }
        byte[] transfer()throws Exception{
            // A single fixed, binary-safe read. No input from the user enters the shell.
            String cmd="exec:cd "+ROOT+" || exit 1; for f in */Player.chr; do "+
                "test -f \"$f\" || exit 2; printf C:; stat -c %s \"$f\" || exit 3; cat \"$f\" || exit 4; "+
                "dir=${f%/Player.chr}; for i in 0 1 2; do b=\"$dir/${i}winsys.dxg\"; printf B%s: \"$i\"; "+
                "if test -f \"$b\"; then stat -c %s \"$b\" || exit 5; cat \"$b\" || exit 6; else echo 0; fi; done; done; "+
                "if test -d ../Sys; then cd ../Sys || exit 7; test -r . || exit 8; fi; "+
                "i=0; for f in winsys.dxg 0miscsys.dxg 1miscsys.dxg 2miscsys.dxg; do "+
                "printf S%s: \"$i\"; if test -f \"$f\"; then test -s \"$f\" || exit 9; "+
                "stat -c %s \"$f\" || exit 10; cat \"$f\" || exit 11; else echo 0; fi; i=$((i+1)); done; echo END";
            try(AdbStream stream=openStream(cmd)){
                InputStream in=stream.openInputStream();
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                byte[] buf=new byte[32768];
                int n;
                int remaining=0;
                StringBuilder header=new StringBuilder();
                while((n=in.read(buf))!=-1){
                    if(out.size()+n>48*1024*1024)throw new IOException("Inventory exceeds import limit");
                    out.write(buf,0,n);
                    // exec: may stay open after the process exits. Only recognize END
                    // at a frame boundary, never inside a binary Player.chr payload.
                    for(int i=0;i<n;){
                        if(remaining>0){
                            int skip=Math.min(remaining,n-i);
                            remaining-=skip;
                            i+=skip;
                            continue;
                        }
                        char c=(char)buf[i++];
                        if(c!='\n'){
                            if(header.length()>16)throw new IOException("Invalid frame header");
                            header.append(c);
                        }else{
                            if(header.toString().equals("END")){
                                android.util.Log.i("LedgerSync","Transfer complete: "+out.size()+" bytes");
                                return out.toByteArray();
                            }
                            String frame=header.toString();int colon=frame.indexOf(':');
                            remaining=Integer.parseInt(colon<0?frame:frame.substring(colon+1));
                            if(remaining<0||remaining>8388608)throw new IOException("Invalid frame length");
                            header.setLength(0);
                        }
                    }
                }
                return out.toByteArray();
            }
        }
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    LinearLayout page;
    TextView text(String s,int size){
        TextView v=new TextView(this);
        v.setText(s);v.setTextSize(size);v.setTextColor(size>16?0xffffce80:0xffc8dcdc);
        v.setPadding(0,dp(6),0,dp(6));
        page.addView(v);
        return v;
    }
    EditText input(String hint,boolean secret){
        EditText v=new EditText(this);
        v.setHint(hint);
        v.setContentDescription(hint);
        v.setInputType(InputType.TYPE_CLASS_NUMBER|(secret?InputType.TYPE_NUMBER_VARIATION_PASSWORD:0));
        v.setSaveEnabled(false);
        v.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        v.setSingleLine();
        return v;
    }
    Button button(String name){
        Button b=new Button(this);b.setText(name);b.setAllCaps(false);return b;
    }
    void line(View... views){
        LinearLayout row=new LinearLayout(this);
        for(View v:views)row.addView(v,new LinearLayout.LayoutParams(0,dp(56),1));
        page.addView(row);
    }
    public void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        scroll=new ScrollView(this);
        scroll.setBackgroundColor(0xff091a20);
        scroll.setOnApplyWindowInsetsListener((v,in)->{
            v.setPadding(in.getSystemWindowInsetLeft(),in.getSystemWindowInsetTop(),in.getSystemWindowInsetRight(),in.getSystemWindowInsetBottom());return in;
        });
        page=new LinearLayout(this);
        page.setPadding(dp(16),dp(8),dp(16),dp(20));
        page.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(page);
        setContentView(scroll);
        paired=getPreferences(0).getBoolean(ALIAS,false);
        text("Wireless sync",22);
        status=text(paired?"Save and exit Titan Quest, then sync.":"Open settings alongside Ledger to pair this phone.",15);
        settings=button("Open wireless debugging settings");
        settings.setOnClickListener(v->openSettings());
        pair=button("Pair & sync");
        pair.setOnClickListener(v->run(true));
        sync=button("Sync inventory");
        sync.setOnClickListener(v->run(false));
        page.addView(sync);
        sync.setVisibility(paired?View.VISIBLE:View.GONE);
        code=input("6-digit code",true);
        code.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        code.setOnEditorActionListener((v,id,event)->{if(!working)run(true);return true;});
        line(code,pair);
        page.addView(settings);
        detected=text("Searching for local ADB ports...",14);

        instruction=text("1. Enable Wireless debugging on trusted Wi-Fi. Tap the row itself.\n2. Choose Pair device with pairing code. Leave that popup open.\n3. Enter only the code here. The ports fill automatically.",15);
        text("Pairing grants broad ADB access. Ledger reads this phone's saves. Save and exit the game before syncing.",14);
        Button advanced=button("Manual ports");
        page.addView(advanced);
        pairing=input("Pair port",false);port=input("Sync port",false);
        line(pairing,port);
        View fields=(View)pairing.getParent();
        TextView help=text("Left: temporary port from the pairing popup. Right: port on the main Wireless debugging screen.",14);
        fields.setVisibility(View.GONE);help.setVisibility(View.GONE);
        advanced.setOnClickListener(v->{
            manual=!manual;
            fields.setVisibility(manual?View.VISIBLE:View.GONE);
            help.setVisibility(manual?View.VISIBLE:View.GONE);
        });
        Button done=button("Back to inventory");
        done.setOnClickListener(v->finish());
        page.addView(done);
        ports=new LocalPorts(getSystemService(android.net.nsd.NsdManager.class),this::detectedPort);
        ports.start();
        worker.execute(()->{
            try(Client client=new Client()){
                TlsCheck.verify(client.key,client.cert);
                android.util.Log.i("LedgerSync","Local mutual TLS 1.3 passed");
            }catch(Exception|LinkageError e){
                android.util.Log.e("LedgerSync","Local TLS check failed",e);
                report("This phone could not sign the TLS request. Pairing code not checked.",false);
            }
        });
    }
    void run(boolean setup){
        if(working)return;
        int p;
        try{
            p=Integer.parseInt((setup?pairing:port).getText().toString());
            if(p<1024||p>65535)throw new NumberFormatException();
        }catch(NumberFormatException e){status.setText(setup?"Open the pairing code popup and wait for port detection. Manual ports are below.":"Enable Wireless debugging and wait for port detection. Manual ports are below.");return;}
        if((setup && (p==syncPort || (pairPort>0 && p!=pairPort))) || (!setup && p==pairPort)){
            status.setText("Pairing and sync use different ports. Use the detected port for this step.");
            return;
        }
        String pin=setup?code.getText().toString():"";
        if(setup&&!pin.matches("[0-9]{6}")){status.setText("Enter the six digits shown by Android.");return;}
        code.setText("");
        status.setText(setup?"Pairing locally...":"Reading character saves...");
        working=true;
        pair.setEnabled(false);sync.setEnabled(false);
        worker.execute(()->{
            try(Client client=new Client()){
                if(setup){
                    if(!client.pair(HOST,p,pin))throw new IOException("Pairing rejected");
                    getPreferences(0).edit().putBoolean(ALIAS,true).apply();
                    runOnUiThread(()->{
                        if(isDestroyed())return;
                        paired=true;
                        sync.setVisibility(View.VISIBLE);
                        working=false;
                        pair.setEnabled(true);sync.setEnabled(true);
                        if(port.length()>0)run(false);
                        else{
                            waiting=true;
                            status.setText("Paired. Waiting for the sync port...");
                        }
                    });
                }else{
                    if(!client.connect(HOST,p))throw new IOException("Could not connect");
                    getPreferences(0).edit().putInt("port",p).apply();
                    File catalog;
                    try{
                        catalog=InstalledGame.prepare(getApplicationContext());
                    }catch(Exception e){
                        android.util.Log.w("LedgerCatalog","Cannot initialize",e);
                        throw new SaveReader.Invalid("Unable to read installed Titan Quest data. Previous inventory retained.");
                    }
                    String result=SaveReader.refresh(getDataDir(),catalog,client.readSaves());
                    android.util.Log.i("LedgerSync",result);
                    report(result,true);
                }
            }catch(Exception|LinkageError e){
                String reason=e.getClass().getSimpleName();
                String msg=setup?"Use a fresh code and pairing port.":"Check Wireless debugging and the main port.";
                if(e instanceof javax.net.ssl.SSLHandshakeException)
                    msg="Android rejected the secure connection. Check that the pairing popup is still open and try a fresh code.";
                if(e instanceof io.github.muntashirakon.adb.AdbPairingRequiredException)
                    msg="Android needs a new pairing. Tap Open wireless debugging settings.";
                if(e instanceof TimeoutException)msg="Read timed out. Close Titan Quest and retry sync.";
                if(e instanceof ExecutionException)android.util.Log.w("LedgerSync","Read failed",e);
                if(e instanceof SaveReader.Invalid)msg=e.getMessage();
                android.util.Log.w("LedgerSync",(setup?"Pair":"Sync")+" failed: "+reason);
                if(e instanceof javax.net.ssl.SSLException || e instanceof IOException)
                    android.util.Log.w("LedgerSync","Transport failure",e);
                report(msg,false);
            }
        });
    }
    void report(String msg,boolean ok){
        runOnUiThread(()->{
            if(isDestroyed())return;
            working=false;
            status.setText(msg);
            sync.setEnabled(true);pair.setEnabled(true);
            if(ok){setResult(RESULT_OK);Toast.makeText(this,msg,Toast.LENGTH_LONG).show();finish();}
        });
    }
}

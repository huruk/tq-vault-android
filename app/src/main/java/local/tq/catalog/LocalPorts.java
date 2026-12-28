package local.tq.catalog;

import android.net.nsd.*;
import android.os.*;
import java.net.*;
import java.util.*;
import java.util.function.BiConsumer;

/** Only use advertisements resolving to an address assigned to this phone. */
final class LocalPorts {
    final NsdManager nsd;
    final Handler main=new Handler(Looper.getMainLooper());
    final BiConsumer<Boolean,Integer> update;
    final List<NsdManager.DiscoveryListener> listeners=new ArrayList<>();
    final Map<String,NsdServiceInfo> seen=new HashMap<>();
    final Map<String,Integer> resolved=new HashMap<>();
    final Queue<NsdServiceInfo> pending=new ArrayDeque<>();
    boolean busy,closed;
    LocalPorts(NsdManager manager,BiConsumer<Boolean,Integer> callback){
        nsd=manager;update=callback;
    }
    void start(){
        watch("_adb-tls-connect._tcp",false);
        watch("_adb-tls-pairing._tcp",true);
    }
    void watch(String type,boolean pairing){
        NsdManager.DiscoveryListener listener=new NsdManager.DiscoveryListener(){
            String key(NsdServiceInfo s){return type+"/"+s.getServiceName();}
            public void onDiscoveryStarted(String t){}
            public void onDiscoveryStopped(String t){}
            public void onStopDiscoveryFailed(String t,int code){}
            public void onStartDiscoveryFailed(String t,int code){}
            public void onServiceFound(NsdServiceInfo s){
                main.post(()->{
                    if(closed)return;
                    seen.put(key(s),s); pending.add(s); next();
                });
            }
            public void onServiceLost(NsdServiceInfo s){
                main.post(()->{
                    seen.remove(key(s));
                    if(!closed&&resolved.remove(key(s))!=null)update.accept(pairing,0);
                });
            }
        };
        try{
            nsd.discoverServices(type,NsdManager.PROTOCOL_DNS_SD,listener);
            listeners.add(listener);
        }catch(RuntimeException ignored){}
    }
    static boolean local(InetAddress a){
        try{return a!=null&&!a.isAnyLocalAddress()&&NetworkInterface.getByInetAddress(a)!=null;}
        catch(SocketException ex){return false;}
    }
    void next(){
        if(closed||busy||pending.isEmpty())return;
        NsdServiceInfo item=pending.remove();
        busy=true;
        try{
            nsd.resolveService(item,new NsdManager.ResolveListener(){
                public void onResolveFailed(NsdServiceInfo s,int error){main.post(()->{busy=false;next();});}
                public void onServiceResolved(NsdServiceInfo s){
                    boolean own=local(s.getHost());
                    if(Build.VERSION.SDK_INT>=34)for(InetAddress a:s.getHostAddresses())own|=local(a);
                    boolean here=own;
                    main.post(()->{
                        busy=false;
                        boolean pair=item.getServiceType().contains("pairing");
                        String key=(pair?"_adb-tls-pairing":"_adb-tls-connect")+"._tcp/"+item.getServiceName();
                        if(!closed&&here&&seen.get(key)==item&&s.getPort()>1023){
                            resolved.put(key,s.getPort());
                            update.accept(pair,s.getPort());
                        }
                        next();
                    });
                }
            });
        }catch(RuntimeException ignored){busy=false;next();}
    }
    void close(){
        closed=true;
        for(NsdManager.DiscoveryListener listener:listeners)
            try{nsd.stopServiceDiscovery(listener);}catch(RuntimeException ignored){}
    }
}

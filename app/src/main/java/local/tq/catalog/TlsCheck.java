package local.tq.catalog;

import java.net.*;
import java.security.*;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.concurrent.*;
import javax.net.ssl.*;

/** Exercise the same TLS provider against a short-lived loopback endpoint before pairing. */
final class TlsCheck {
    static void verify(PrivateKey key,Certificate cert)throws Exception{
        KeyStore trust=KeyStore.getInstance(KeyStore.getDefaultType());
        trust.load(null);
        trust.setCertificateEntry("ledger",cert);
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tm.init(trust);
        X509ExtendedKeyManager km=new X509ExtendedKeyManager(){
            public String[] getClientAliases(String t,Principal[] p){return new String[]{"ledger"};}
            public String[] getServerAliases(String t,Principal[] p){return new String[]{"ledger"};}
            public String chooseClientAlias(String[] t,Principal[] p,Socket s){return "ledger";}
            public String chooseServerAlias(String t,Principal[] p,Socket s){return "RSA".equals(t)?"ledger":null;}
            public PrivateKey getPrivateKey(String a){return key;}
            public X509Certificate[] getCertificateChain(String a){return new X509Certificate[]{(X509Certificate)cert};}
        };
        SSLContext ctx=SSLContext.getInstance("TLSv1.3",org.conscrypt.Conscrypt.newProvider());
        ctx.init(new KeyManager[]{km},tm.getTrustManagers(),null);
        InetAddress host=InetAddress.getByName("127.0.0.1");
        try(SSLServerSocket server=(SSLServerSocket)ctx.getServerSocketFactory().createServerSocket(0,1,host)){
            server.setSoTimeout(5000);
            server.setEnabledProtocols(new String[]{"TLSv1.3"});
            server.setNeedClientAuth(true);
            FutureTask<Void> accept=new FutureTask<>(()->{
                try(SSLSocket socket=(SSLSocket)server.accept()){
                    socket.setSoTimeout(5000);
                    socket.startHandshake();
                    socket.getSession().getPeerCertificates();
                    socket.getOutputStream().write(1);
                }
                return null;
            });
            new Thread(accept,"LedgerTLSCheck").start();
            try(SSLSocket client=(SSLSocket)ctx.getSocketFactory().createSocket(host,server.getLocalPort())){
                client.setSoTimeout(5000);
                client.startHandshake();
                if(client.getInputStream().read()!=1)throw new SSLException("Missing TLS confirmation");
                accept.get(5,TimeUnit.SECONDS);
            }catch(Exception e){
                if(accept.isDone())accept.get();
                throw e;
            }
        }
    }
}

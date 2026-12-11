package com.fensoft.c4;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Manufacturer API only: no shell, arbitrary paths, filesystem deletion or root escalation. */
final class YLogMaintenance {
    interface Command { String run(String operation) throws IOException; }
    static final class Result {
        final long recoveredMiB,remainingMiB;
        Result(long before,long after){recoveredMiB=before<0||after<0?-1:Math.max(0,before-after);remainingMiB=after;}
    }
    private static final Pattern STATUS=Pattern.compile("(?m)^\\s*status\\s*=\\s*(enable|disable)\\s*$");
    private static final Pattern SIZE=Pattern.compile("\\bAPLogSize:(-?\\d+)\\b");

    static Result clean(Command command) throws IOException {
        status(command.run("query")); // Reject missing/incompatible services before any mutation.
        long before=size(command.run("space"));
        command.run("disable");
        requireDisabled(command.run("query"));
        String confirmation=command.run("clear");
        long after=size(command.run("space"));
        // This firmware deletes the log directory on clear, then returns APLogSize:-1.
        // Do not mistake unknown size for zero: require the manufacturer's explicit acknowledgement.
        if(after<0&&!"OK".equals(confirmation.trim()))throw new IOException("YLog n’a pas confirmé le nettoyage et sa mesure d’espace est indisponible.");
        if(after>1)throw new IOException("Nettoyage incomplet : "+after+" Mio de journaux restants. La collecte a été désactivée.");
        requireDisabled(command.run("query"));
        return new Result(before,after);
    }
    private static String status(String output) throws IOException {
        Matcher match=STATUS.matcher(output);
        if(!match.find())throw new IOException("YLog indisponible ou accès refusé par le système.");
        return match.group(1);
    }
    private static void requireDisabled(String output) throws IOException {
        if(!"disable".equals(status(output)))throw new IOException("YLog est encore actif. Opération interrompue.");
    }
    private static long size(String output) throws IOException {
        Matcher match=SIZE.matcher(output);
        if(match.find())try{long value=Long.parseLong(match.group(1));if(value>=-1)return value;}catch(NumberFormatException ignored){}
        throw new IOException("Impossible de vérifier l’espace occupé par YLog.");
    }

    static final class NativeCommand implements Command {
        public String run(String operation) throws IOException {
            // Only these four fixed operations may reach the manufacturer service.
            if(!operation.equals("query")&&!operation.equals("space")&&!operation.equals("disable")&&!operation.equals("clear"))
                throw new IOException("Commande YLog non autorisée.");
            final Process process;
            try{process=new ProcessBuilder("/system/bin/ylogctl",operation).redirectErrorStream(true).start();}
            catch(IOException failure){throw new IOException("Commande YLog absente ou inaccessible sur cet appareil.",failure);}
            final ByteArrayOutputStream output=new ByteArrayOutputStream();
            final IOException[] readFailure=new IOException[1];
            Thread reader=new Thread(()->{
                try(InputStream input=process.getInputStream()){
                    byte[] buffer=new byte[1024];int count;
                    while((count=input.read(buffer))!=-1){
                        if(output.size()+count>65536)throw new IOException("Réponse YLog trop volumineuse.");
                        output.write(buffer,0,count);
                    }
                }catch(IOException failure){readFailure[0]=failure;process.destroy();}
            },"ylog-output");
            reader.setDaemon(true);reader.start();
            long deadline=System.nanoTime()+45_000_000_000L;
            try{
                int exit;
                while(true){
                    try{exit=process.exitValue();break;}catch(IllegalThreadStateException running){}
                    if(System.nanoTime()>=deadline)throw new IOException("YLog ne répond pas. Vérifiez son état avant de réessayer.");
                    Thread.sleep(50);
                }
                reader.join(1000);
                if(reader.isAlive())throw new IOException("Réponse YLog incomplète.");
                if(readFailure[0]!=null)throw readFailure[0];
                if(exit!=0)throw new IOException("Commande YLog refusée ou en échec (code "+exit+").");
                return output.toString("UTF-8");
            }catch(InterruptedException interrupted){
                Thread.currentThread().interrupt();throw new IOException("Opération YLog interrompue.",interrupted);
            }finally{
                process.destroy();
                try{process.getInputStream().close();}catch(IOException ignored){}
                try{process.getOutputStream().close();}catch(IOException ignored){}
                try{process.getErrorStream().close();}catch(IOException ignored){}
            }
        }
    }
    private YLogMaintenance(){}
}

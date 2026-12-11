package com.fensoft.c4;

import java.io.IOException;
import java.util.ArrayDeque;

public final class YLogMaintenanceTest {
    private static final class Commands implements YLogMaintenance.Command {
        final ArrayDeque<String[]> replies=new ArrayDeque<>();
        Commands reply(String command,String output){replies.add(new String[]{command,output});return this;}
        public String run(String command) throws IOException {
            if(replies.isEmpty())throw new AssertionError("Unexpected command: "+command);
            String[] next=replies.remove();
            if(!next[0].equals(command))throw new AssertionError("Expected "+next[0]+", got "+command);
            if(next[1]==null)throw new IOException("Permission denied");
            return next[1];
        }
        void done(){if(!replies.isEmpty())throw new AssertionError("Missing commands");}
    }
    private static String space(int size){return "Root:/storage/emulated/0/ylog/ap/   APLogSize:"+size+" APLogMaxSize:24665 DiskFreeSpace:2151 DiskReserved:60";}
    private static Commands initial(){return new Commands().reply("query","status = enable\nfile = example.ylog").reply("space",space(16521));}
    private static void fails(Commands commands) throws Exception {
        try{YLogMaintenance.clean(commands);throw new AssertionError("Failure must not be reported as success");}
        catch(IOException expected){}
        commands.done();
    }
    public static void main(String[] args) throws Exception {
        // A missing stop check would permit clear and consume an unexpected command.
        fails(initial().reply("disable","").reply("query","status = enable"));
        fails(new Commands().reply("query",null));
        fails(new Commands().reply("query","socket_local_client ylogctl failed"));
        fails(new Commands().reply("query","status = disable").reply("space","unknown"));
        fails(initial().reply("disable",null));
        fails(initial().reply("disable","").reply("query","status = disable").reply("clear",null));
        fails(initial().reply("disable","").reply("query","status = disable").reply("clear","").reply("space",space(16521)));
        Commands success=initial().reply("disable","").reply("query","status = disable").reply("clear","").reply("space",space(0)).reply("query","status = disable");
        YLogMaintenance.Result result=YLogMaintenance.clean(success);
        if(result.recoveredMiB!=16521||result.remainingMiB!=0)throw new AssertionError("Incorrect recovered space");
        success.done();
        Commands restarted=initial().reply("disable","").reply("query","status = disable").reply("clear","").reply("space",space(0)).reply("query","status = enable");
        fails(restarted);
        Commands empty=new Commands().reply("query","status = disable").reply("space",space(0)).reply("disable","").reply("query","status = disable").reply("clear","").reply("space",space(0)).reply("query","status = disable");
        if(YLogMaintenance.clean(empty).recoveredMiB!=0)throw new AssertionError("Empty cleanup");
        empty.done();
        // Firmware reports -1 after clear removes the AP log directory; only its OK acknowledges cleanup.
        Commands removed=initial().reply("disable","").reply("query","status = disable").reply("clear","\nOK\n").reply("space",space(-1)).reply("query","status = disable");
        YLogMaintenance.Result missing=YLogMaintenance.clean(removed);
        if(missing.recoveredMiB!=-1||missing.remainingMiB!=-1)throw new AssertionError("Unknown size must not become a fabricated gain");
        removed.done();
        Commands alreadyRemoved=new Commands().reply("query","status = disable").reply("space",space(-1)).reply("disable","").reply("query","status = disable").reply("clear","OK").reply("space",space(-1)).reply("query","status = disable");
        YLogMaintenance.clean(alreadyRemoved);alreadyRemoved.done();
        fails(initial().reply("disable","").reply("query","status = disable").reply("clear","Permission denied").reply("space",space(-1)));
        fails(new Commands().reply("query","status = disable").reply("space",space(-2)));
        System.out.println("PASS YLog maintenance safety and results");
    }
}

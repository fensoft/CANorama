package com.fensoft.c4;
import java.util.regex.*;
/** Version alignment never replaces identifiable development firmware. */
final class C5FirmwareVersion {
    private static final String BASE="(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)";
    private static final Pattern STABLE=Pattern.compile("v?"+BASE);
    private static final Pattern DEV=Pattern.compile("(?:dev|[0-9a-f]{7,40}(?:-dirty)?|v?"+BASE+"-(?:[0-9]+-g[0-9a-f]{7,40}(?:-dirty)?|dirty|dev(?:[.-][0-9a-z]+)*))",Pattern.CASE_INSENSITIVE);
    static boolean development(String version){return version!=null&&version.length()<=80&&DEV.matcher(version).matches();}
    static boolean stable(String version){try{parts(version);return true;}catch(IllegalArgumentException e){return false;}}
    private static long[] parts(String value){Matcher m=STABLE.matcher(value==null?"":value);if(!m.matches())throw new IllegalArgumentException("Unrecognized firmware version");try{return new long[]{Long.parseLong(m.group(1)),Long.parseLong(m.group(2)),Long.parseLong(m.group(3))};}catch(NumberFormatException e){throw new IllegalArgumentException("Invalid firmware version",e);}}
    static int compare(String a,String b){long[] x=parts(a),y=parts(b);for(int i=0;i<3;i++)if(x[i]!=y[i])return x[i]<y[i]?-1:1;return 0;}
    static boolean replace(String target,String running){parts(target);if(development(running))return false;return compare(target,running)!=0;}
    private C5FirmwareVersion(){}
}

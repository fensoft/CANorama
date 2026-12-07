package com.fensoft.c4;
import java.util.*;
import java.util.regex.*;

/** Read-only interpretation of the selected Confort DBC. */
public final class DbcCatalogue {
    private static final Pattern MESSAGE=Pattern.compile("^BO_\\s+(\\d+)\\s+(\\w+)\\s*:\\s*(\\d+)\\s+\\w+");
    private static final Pattern SIGNAL=Pattern.compile("^\\s*SG_\\s+(\\w+)(?:\\s+(M|m\\d+))?\\s*:\\s*(\\d+)\\|(\\d+)@(0|1)([+-])\\s*\\(([^,]+),([^\\)]+)\\)\\s*\\[[^]]*\\]\\s*\"([^\"]*)\"");
    private static final Pattern FRAME=Pattern.compile("\\b0x([0-9a-fA-F]+)\\s*·\\s*(\\d+)\\s*·\\s*((?:[0-9a-fA-F]{2}(?:\\s+|$)){1,8})");
    private static final class Signal {String name,unit,mux;int start,length;boolean little,signed;double factor,offset,min,max;Map<Long,String> labels=new TreeMap<>();}
    private static final class Message {String name;int length;List<Signal> values=new ArrayList<>();}
    private final Map<Long,Message> messages=new HashMap<>();
    public final int frames,signals;
    public final String fingerprint;
    public DbcCatalogue(String dbc) {
        Message current=null;int n=0;
        for(String line:dbc.split("\\r?\\n")){Matcher m=MESSAGE.matcher(line);if(m.find()){long id=Long.parseLong(m.group(1));current=new Message();current.name=m.group(2);current.length=Integer.parseInt(m.group(3));if(current.length<0||current.length>8||messages.put(id,current)!=null)throw new IllegalArgumentException("DBC ambiguë ou longueur invalide");continue;}
            Matcher s=SIGNAL.matcher(line);if(current!=null&&s.find()){try{Signal v=new Signal();v.name=s.group(1);v.mux=s.group(2);v.start=Integer.parseInt(s.group(3));v.length=Integer.parseInt(s.group(4));v.little=s.group(5).equals("1");v.signed=s.group(6).equals("-");v.factor=Double.parseDouble(s.group(7));v.offset=Double.parseDouble(s.group(8));v.unit=s.group(9);Matcher range=Pattern.compile("\\[([^|]+)\\|([^]]+)\\]").matcher(line);if(range.find()){v.min=Double.parseDouble(range.group(1));v.max=Double.parseDouble(range.group(2));}if(v.start<0||v.start>63||v.length<1||v.length>64||!Double.isFinite(v.factor)||!Double.isFinite(v.offset))continue;current.values.add(v);n++;}catch(NumberFormatException ignored){}}
        }
        frames=messages.size();if(frames==0)throw new IllegalArgumentException("DBC sans trame");signals=n;
        Pattern values=Pattern.compile("^VAL_\\s+(\\d+)\\s+(\\w+)\\s+(.+);\\s*$"),pair=Pattern.compile("(-?\\d+)\\s+\"((?:\\\\.|[^\"\\\\])*)\"");
        for(String line:dbc.split("\\r?\\n")){Matcher val=values.matcher(line.trim());if(!val.matches())continue;Message message=messages.get(Long.parseLong(val.group(1)));if(message==null)continue;for(Signal signal:message.values)if(signal.name.equals(val.group(2))){Matcher item=pair.matcher(val.group(3));while(item.find())try{signal.labels.put(Long.parseLong(item.group(1)),item.group(2).replace("\\\"","\"").replace("\\\\","\\"));}catch(NumberFormatException ignored){}}}
        try{byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(dbc.getBytes(java.nio.charset.StandardCharsets.UTF_8));StringBuilder out=new StringBuilder();for(byte b:hash)out.append(String.format(Locale.ROOT,"%02x",b&255));fingerprint=out.toString();}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public static final class SignalInfo {
        public final long messageId;public final String key,message,name,unit,mux;public final double min,max,factor,offset;public final Map<Long,String> labels;
        private final Signal signal;private final int dlc;
        private SignalInfo(long id,Message message,Signal signal){this.messageId=id;this.key=id+":"+signal.name;this.message=message.name;this.name=signal.name;this.unit=signal.unit;this.mux=signal.mux;this.min=signal.min;this.max=signal.max;this.factor=signal.factor;this.offset=signal.offset;this.labels=Collections.unmodifiableMap(signal.labels);this.signal=signal;this.dlc=message.length;}
        public String idLabel(){return String.format(Locale.ROOT,(messageId&0x80000000L)!=0?"0x%08X":"0x%03X",messageId&0x1fffffffL);}
    }
    public static final class DecodedSignal {
        public final SignalInfo info;public final String bus,label,associationKey,exactValue;public final long rawBits;public final double value;
        private DecodedSignal(String fingerprint,String bus,SignalInfo info,long bits){this.info=info;this.bus=bus;this.rawBits=bits;long number=bits;Signal signal=info.signal;if(signal.signed&&signal.length<64&&(bits&(1L<<(signal.length-1)))!=0)number|=(-1L<<signal.length);java.math.BigInteger integer=!signal.signed&&signal.length==64?new java.math.BigInteger(Long.toUnsignedString(bits)):java.math.BigInteger.valueOf(number);java.math.BigDecimal physical=new java.math.BigDecimal(integer).multiply(java.math.BigDecimal.valueOf(signal.factor)).add(java.math.BigDecimal.valueOf(signal.offset));exactValue=physical.stripTrailingZeros().toPlainString();value=physical.doubleValue();label=signal.labels.containsKey(number)?signal.labels.get(number):"";associationKey="SIGNAL · "+fingerprint+" · "+bus+" · "+info.key+" · "+Long.toHexString(bits);}
        public String displayValue(){return exactValue.replace('.',',')+(info.unit.isEmpty()?"":" "+info.unit)+(label.isEmpty()?"":" · "+label);}
        public String description(){return info.name+" = "+displayValue()+"\n"+info.message+" · "+info.idLabel()+" · "+bus;}
    }
    public List<SignalInfo> signalDefinitions(){List<SignalInfo> result=new ArrayList<>();for(Long id:new TreeSet<>(messages.keySet())){Message message=messages.get(id);for(Signal signal:message.values)result.add(new SignalInfo(id,message,signal));}return result;}
    SignalInfo signalInfo(String key){
        int split=key.indexOf(':');if(split<1)return null;
        try{long id=Long.parseLong(key.substring(0,split));Message message=messages.get(id);if(message!=null)for(Signal signal:message.values)if(signal.name.equals(key.substring(split+1)))return new SignalInfo(id,message,signal);}catch(NumberFormatException ignored){}return null;
    }
    String signalUnit(String key){
        int separator=key.indexOf(':');if(separator<1)return "";
        try{Message message=messages.get(Long.parseLong(key.substring(0,separator)));if(message!=null){String name=key.substring(separator+1);for(Signal signal:message.values)if(signal.name.equals(name))return signal.unit;}}catch(NumberFormatException ignored){}
        return "";
    }
    public DecodedSignal savedSignal(String bus,String key,String rawHex){
        if(rawHex==null||!rawHex.matches("[0-9a-fA-F]{1,16}"))return null;
        java.math.BigInteger bits=new java.math.BigInteger(rawHex,16);
        for(SignalInfo info:signalDefinitions())if(info.key.equals(key)&&bits.bitLength()<=info.signal.length)return new DecodedSignal(fingerprint,bus,info,bits.longValue());
        return null;
    }
    private static final class ParsedFrame {long id;boolean extended;byte[] data;}
    private static ParsedFrame parseFrame(String frame){
        if(frame==null)return null;String[] parts=frame.trim().split("·",-1);if(parts.length!=3||!parts[0].trim().matches("(?i)0x[0-9a-f]{1,8}")||!parts[1].trim().matches("[0-8]"))return null;
        ParsedFrame parsed=new ParsedFrame();parsed.id=Long.parseLong(parts[0].trim().substring(2),16);parsed.extended=parts[0].trim().length()==10||parsed.id>0x7ff;if(parsed.id>0x1fffffffL)return null;int dlc=Integer.parseInt(parts[1].trim());String payload=parts[2].trim();String[] hex=payload.isEmpty()?new String[0]:payload.split("\\s+");if(hex.length!=dlc)return null;parsed.data=new byte[dlc];for(int i=0;i<dlc;i++){if(!hex[i].matches("(?i)[0-9a-f]{2}"))return null;parsed.data[i]=(byte)Integer.parseInt(hex[i],16);}return parsed;
    }
    public List<DecodedSignal> decode(String bus,String frame){
        List<DecodedSignal> result=new ArrayList<>();if(!"Confort".equals(bus)&&!"Chargeur CD".equals(bus))return result;ParsedFrame parsed=parseFrame(frame);if(parsed==null)return result;
        long id=parsed.extended?parsed.id|0x80000000L:parsed.id;Message message=messages.get(id);if(message==null||message.length!=parsed.data.length)return result;
        Long selector=null;for(Signal signal:message.values)if("M".equals(signal.mux)){selector=raw(signal,parsed.data);break;}
        for(Signal signal:message.values){if(signal.mux!=null&&signal.mux.startsWith("m")&&(selector==null||selector!=Long.parseLong(signal.mux.substring(1))))continue;Long bits=raw(signal,parsed.data);if(bits==null)continue;DecodedSignal decoded=new DecodedSignal(fingerprint,bus,new SignalInfo(id,message,signal),bits);if(Double.isFinite(decoded.value))result.add(decoded);}return result;
    }
    private static void writeRaw(Signal signal,byte[] data,long bits){int bit=signal.start;for(int i=0;i<signal.length;i++){if(bit<0||bit>=data.length*8)throw new IllegalArgumentException("Signal hors de la trame");int value=(int)((bits>>>(signal.little?i:signal.length-1-i))&1);data[bit/8]=(byte)((data[bit/8]&~(1<<(bit%8)))|(value<<(bit%8)));bit=signal.little?bit+1:(bit%8==0?bit+15:bit-1);}}
    public String encodeSignal(String key,double value,String previous){
        SignalInfo info=null;for(SignalInfo candidate:signalDefinitions())if(candidate.key.equals(key)){info=candidate;break;}if(info==null)throw new IllegalArgumentException("Signal absent de la DBC");Signal signal=info.signal;
        if(!Double.isFinite(value)||signal.factor==0||value<info.min||value>info.max)throw new IllegalArgumentException("Valeur hors limites DBC");double rawValue=(value-signal.offset)/signal.factor;double rounded=Math.rint(rawValue);double minimum=signal.signed?-Math.scalb(1,signal.length-1):0,maximum=Math.scalb(1,signal.signed?signal.length-1:signal.length)-1;
        if(!Double.isFinite(rawValue)||Math.abs(rawValue-rounded)>1e-6||rounded<minimum||rounded>maximum||Math.abs(rounded)>9007199254740991d)throw new IllegalArgumentException("Valeur non représentable exactement");
        ParsedFrame parsed=parseFrame(previous);byte[] data=parsed!=null&&parsed.id==(info.messageId&0x1fffffffL)&&parsed.extended==((info.messageId&0x80000000L)!=0)&&parsed.data.length==info.dlc?parsed.data.clone():new byte[info.dlc];
        if(signal.mux!=null&&signal.mux.startsWith("m")){Signal selector=null;for(Signal candidate:messages.get(info.messageId).values)if("M".equals(candidate.mux)){selector=candidate;break;}if(selector==null)throw new IllegalArgumentException("Multiplexeur absent");writeRaw(selector,data,Long.parseLong(signal.mux.substring(1)));}
        writeRaw(signal,data,(long)rounded);StringBuilder out=new StringBuilder(info.idLabel()).append(" · ").append(data.length).append(" ·");for(byte b:data)out.append(String.format(Locale.ROOT," %02X",b&255));return out.toString();
    }
    private static Long raw(Signal s,byte[] data){long value=0;int bit=s.start;for(int i=0;i<s.length;i++){if(bit<0||bit>=data.length*8)return null;int b=(data[bit/8]>>(bit%8))&1;if(s.little)value|=(long)b<<i;else value=(value<<1)|b;bit=s.little?bit+1:(bit%8==0?bit+15:bit-1);}return value;}
    public List<String> simulatedFrames(Random random,int knownCount,int unknownCount){
        ArrayList<Long> known=new ArrayList<>(),unknown=new ArrayList<>();for(Map.Entry<Long,Message> e:messages.entrySet())if(e.getKey()<=0x7ff&&e.getValue().length>0&&!e.getValue().values.isEmpty())known.add(e.getKey());
        for(long id=0;id<=0x7ff;id++)if(!messages.containsKey(id))unknown.add(id);
        Collections.sort(known);Collections.shuffle(known,random);Collections.shuffle(unknown,random);ArrayList<String> result=new ArrayList<>();
        for(int i=0;i<Math.min(knownCount,known.size());i++)result.add(simulatedFrame(random,known.get(i),messages.get(known.get(i)).length));
        for(int i=0;i<Math.min(unknownCount,unknown.size());i++)result.add(simulatedFrame(random,unknown.get(i),1+random.nextInt(8)));
        return result;
    }
    private static String simulatedFrame(Random random,long id,int length){StringBuilder out=new StringBuilder(String.format(Locale.ROOT,"0x%03X · %d ·",id,length));for(int i=0;i<length;i++)out.append(String.format(Locale.ROOT," %02X",random.nextInt(256)));return out.toString();}
    private static String normalizeSearch(String text){return java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);}
    public static boolean matchesLog(String line,String query,DbcCatalogue catalogue){
        String normalized=normalizeSearch(query).trim();if(normalized.isEmpty())return true;
        StringBuilder text=new StringBuilder(line);
        String[] parts=line.split(" · ",3);
        ParsedFrame frame=parts.length==3?parseFrame(parts[2]):null;
        if(frame!=null){
            text.append(' ').append(frame.id).append(" 0x").append(Long.toHexString(frame.id)).append(frame.extended?" Étendu ":" Standard ");
            for(byte value:frame.data)text.append(String.format(Locale.ROOT,"%02X",value&255));
            if(catalogue!=null){Message message=catalogue.messages.get(frame.extended?frame.id|0x80000000L:frame.id);if(message!=null){text.append(' ').append(message.name);for(Signal signal:message.values)text.append(' ').append(signal.name);}}
        }
        String searchable=normalizeSearch(text.toString());
        for(String term:normalized.split("\\s+"))if(!searchable.contains(term))return false;
        return true;
    }
    public String formatLog(String line){
        String[] parts=line.split(" · ");String time=parts.length>0?parts[0]:"";
        if(line.contains("MARQUEUR ·"))return time+" - Marqueur - "+line.substring(line.indexOf("MARQUEUR ·")+"MARQUEUR ·".length()).trim();
        for(String bus:new String[]{"Confort","Chargeur CD"}){String separator=" · "+bus+" · ";int location=line.indexOf(separator);if(location>=0){List<DecodedSignal> signals=decode(bus,line.substring(location+separator.length()));if(!signals.isEmpty()){StringBuilder formatted=new StringBuilder();for(DecodedSignal signal:signals){if(formatted.length()>0)formatted.append('\n');formatted.append(signal.info.idLabel()).append(" - ").append(time).append(" - ").append(signal.info.name).append(" - ").append(signal.displayValue());}return formatted.toString();}}}
        String decoded=decorate(line);String[] fields=decoded.split(" · ");StringBuilder result=new StringBuilder();Matcher identifier=FRAME.matcher(line);String id=identifier.find()?"0x"+identifier.group(1):"?";
        for(int i=0;i<fields.length;i++){int equals=fields[i].indexOf('=');if(equals>0){if(result.length()>0)result.append('\n');result.append(id).append(" - ").append(time).append(" - ").append(fields[i],0,equals).append(" - ").append(fields[i].substring(equals+1));}}
        if(result.length()>0)return result.toString();
        return formatRaw(line);
    }
    public static String formatRaw(String line){
        String[] parts=line.split(" · ");String time=parts.length>0?parts[0]:"";
        if(line.contains("MARQUEUR ·"))return time+" - Marqueur - "+line.substring(line.indexOf("MARQUEUR ·")+"MARQUEUR ·".length()).trim();
        Matcher frame=FRAME.matcher(line);if(frame.find())return "0x"+frame.group(1)+" - "+time+" - "+frame.group(3).trim();
        return line;
    }
    public String decorate(String line){
        if(!line.contains(" · Confort · ")||line.contains("MARQUEUR ·"))return line;
        Matcher m=FRAME.matcher(line);if(!m.find())return line;long id=Long.parseLong(m.group(1),16);if(id>0x7ff)id|=0x80000000L;Message message=messages.get(id);if(message==null)return line;
        int actual=Integer.parseInt(m.group(2));String[] hex=m.group(3).trim().split("\\s+");if(actual!=message.length||hex.length!=actual)return line+" · "+message.name+" [DLC "+actual+"/"+message.length+"]";
        byte[] bytes=new byte[hex.length];for(int i=0;i<hex.length;i++)bytes[i]=(byte)Integer.parseInt(hex[i],16);Long selector=null;for(Signal s:message.values)if("M".equals(s.mux)){selector=raw(s,bytes);break;}
        StringBuilder out=new StringBuilder(line).append(" · ").append(message.name);for(Signal s:message.values){if(s.mux!=null&&s.mux.startsWith("m")&&(selector==null||selector.longValue()!=Long.parseLong(s.mux.substring(1))))continue;Long bits=raw(s,bytes);if(bits==null)continue;long number=bits;if(s.signed&&(number&(1L<<(s.length-1)))!=0)number|=(-1L<<s.length);double value=number*s.factor+s.offset;if(!Double.isFinite(value))continue;out.append(" · ").append(s.name).append("=").append(String.format(Locale.ROOT,"%.6g",value).replaceAll("(\\.\\d*?)0+$","$1").replaceAll("\\.$",""));if(!s.unit.isEmpty())out.append(" ").append(s.unit);}
        return out.toString();
    }
}

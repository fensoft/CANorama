package com.fensoft.c4;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Offline DBMUXEv -> classic CAN DBC. No Android dependency or network access. */
public final class PsaDbcConverter {
    public interface Repository {
        String read(String path);
        List<String> list(String directory);
    }
    public static final class ZipRepository implements Repository, Closeable {
        private final ZipFile zip;
        private final String prefix;
        private final Map<String,List<String>> directories = new HashMap<>();
        public ZipRepository(File file) throws IOException {
            zip = new ZipFile(file);
            String root = null;
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                String name = entries.nextElement().getName();
                if (name.equals("architectures.yml") || name.endsWith("/architectures.yml")) { root = name.substring(0, name.length()-"architectures.yml".length()); break; }
            }
            if (root == null) { zip.close(); throw new IOException("Base PSA-RE sans architectures.yml"); }
            prefix = root;
            entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().startsWith(prefix)) continue;
                String path = entry.getName().substring(prefix.length());
                int slash = path.lastIndexOf('/');
                if (slash >= 0) { String dir=path.substring(0,slash); List<String> children=directories.get(dir); if(children==null){children=new ArrayList<>();directories.put(dir,children);}children.add(path.substring(slash+1)); }
            }
            for (List<String> names : directories.values()) Collections.sort(names);
        }
        public List<String> list(String directory) { return new ArrayList<>(get(directories,directory, Collections.<String>emptyList())); }
        public String read(String path) {
            if (path.contains("..") || path.startsWith("/")) throw new IllegalArgumentException("Chemin PSA-RE invalide");
            ZipEntry entry = zip.getEntry(prefix+path);
            if (entry == null) throw new IllegalArgumentException("Définition absente : "+path);
            try (InputStream input = zip.getInputStream(entry); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192]; int n;
                while ((n=input.read(buffer)) != -1) { if (bytes.size()+n > 4*1024*1024) throw new IOException("Définition trop volumineuse"); bytes.write(buffer,0,n); }
                return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            } catch (IOException e) { throw new IllegalArgumentException("Lecture impossible : "+path,e); }
        }
        public void close() throws IOException { zip.close(); }
    }
    public static final class Vehicle {
        public final String car, version, label, architecture;
        Vehicle(String car,String version,String label,String architecture) { this.car=car; this.version=version; this.label=label; this.architecture=architecture; }
        @Override public String toString() { return label; }
    }
    public static final class Result {
        public final String dbc, architecture;
        public final int frames, signals;
        public final List<String> warnings;
        Result(String dbc,String architecture,int frames,int signals,List<String> warnings) { this.dbc=dbc; this.architecture=architecture; this.frames=frames; this.signals=signals; this.warnings=Collections.unmodifiableList(warnings); }
    }
    private final Repository repository;
    private final String revision;
    private final Yaml yaml;
    private final Map<String,Object> architectures;
    public PsaDbcConverter(Repository repository,String revision) {
        this.repository=repository; this.revision=revision;
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false); options.setMaxAliasesForCollections(30); options.setCodePointLimit(4*1024*1024); options.setNestingDepthLimit(60);
        yaml = new Yaml(new SafeConstructor(options));
        architectures = load("architectures.yml");
    }
    @SuppressWarnings("unchecked") private static Map<String,Object> map(Object value) { return value instanceof Map ? (Map<String,Object>)value : Collections.emptyMap(); }
    @SuppressWarnings("unchecked") private static List<Object> list(Object value) { return value instanceof List ? (List<Object>)value : Collections.emptyList(); }
    private Map<String,Object> load(String path) {
        try { Object data=yaml.load(repository.read(path)); if (!(data instanceof Map)) throw new IllegalArgumentException("Document YAML non structuré : "+path); return map(data); }
        catch (RuntimeException e) { throw new IllegalArgumentException("YAML invalide : "+path+" · "+e.getMessage(),e); }
    }
    private static String carId(String value) {
        String id=value.replaceFirst("\\.ya?ml$", "");
        if (!id.matches("[A-Za-z0-9_-]+")) throw new IllegalArgumentException("Modèle invalide");
        return id;
    }
    private List<String> chain(String architecture) {
        ArrayList<String> out=new ArrayList<>(); Set<String> seen=new HashSet<>();
        while (architecture!=null) {
            if (!seen.add(architecture)) throw new IllegalArgumentException("Héritage cyclique : "+architecture);
            int dot=architecture.indexOf('.'); if(dot<1)throw new IllegalArgumentException("Architecture invalide : "+architecture);
            String family=architecture.substring(0,dot), variant=architecture.substring(dot+1);
            Map<String,Object> variants=map(architectures.get(family));
            if(!variants.containsKey(variant))throw new IllegalArgumentException("Architecture inconnue : "+architecture);
            out.add(0,architecture);
            Object parent=map(variants.get(variant)).get("parent");
            architecture=parent==null?null:parent.toString().contains(".")?parent.toString():family+"."+parent;
        }
        return out;
    }
    private Map<String,Object> buses(String architecture) {
        Map<String,Object> out=new LinkedHashMap<>();
        for(String av:chain(architecture)) {
            int dot=av.indexOf('.'); Map<String,Object> variant=map(map(architectures.get(av.substring(0,dot))).get(av.substring(dot+1)));
            for(Map.Entry<String,Object> net:map(variant.get("networks")).entrySet())
                for(Map.Entry<String,Object> bus:map(net.getValue()).entrySet())out.put(net.getKey()+"."+bus.getKey(),bus.getValue());
        }
        return out;
    }
    public List<Vehicle> vehicles(String bus) {
        ArrayList<Vehicle> out=new ArrayList<>();
        for(String file:repository.list("cars")) {
            if(!file.endsWith(".yml")&&!file.endsWith(".yaml"))continue;
            Map<String,Object> car=load("cars/"+file), codes=map(car.get("codes"));
            for(Map.Entry<String,Object> version:map(car.get("versions")).entrySet()) {
                Map<String,Object> details=map(version.getValue()); String architecture=String.valueOf(details.get("architecture"));
                if("none".equals(architecture)||"null".equals(architecture))continue;
                if(!buses(architecture).containsKey(bus) || !canBus(buses(architecture).get(bus)))continue;
                List<Object> fitted=list(details.get("buses")); if(!fitted.isEmpty()&&!fitted.contains(bus))continue;
                String label=carId(file);
                List<Object> names=list(details.get("codes"));
                Object name=codes.get(names.isEmpty()?carId(file):String.valueOf(names.get(0)));
                if(name==null&&!codes.isEmpty())name=codes.values().iterator().next();
                if(name instanceof List && !list(name).isEmpty())name=list(name).get(0);
                Object familyName=codes.get(carId(file));
                if(name instanceof String && familyName instanceof String && ((String)familyName).startsWith((String)name))name=familyName;
                if(name!=null)label=name.toString();
                String years=String.valueOf(get(details,"years",get(car,"years","")));
                label+=" · "+version.getKey()+(years.isEmpty()?"":" · "+years);
                out.add(new Vehicle(carId(file),version.getKey(),label,architecture));
            }
        }
        Collections.sort(out,(a,b)->a.label.toLowerCase(Locale.ROOT).compareTo(b.label.toLowerCase(Locale.ROOT)));
        return out;
    }
    private static boolean canBus(Object definition) { return String.valueOf(map(definition).get("protocol")).startsWith("CAN"); }
    private static String name(Object value) {
        String n=String.valueOf(value).replaceAll("[^A-Za-z0-9_]","_");
        if(n.isEmpty()||Character.isDigit(n.charAt(0)))n="_"+n;
        if(Arrays.asList("VERSION","NS_","BS_","BU_","BO_","SG_","CM_","BA_","VAL_","EV_").contains(n))n+="_";
        return n;
    }
    private static String quote(Object value) { return String.valueOf(value).replace("\\","\\\\").replace("\"","'").replace('\n',' ').replace('\r',' '); }
    private static String text(Object value) { Map<String,Object> m=map(value); return quote(get(m,"fr",get(m,"en",""))); }
    private static String number(Object value) { if(value==null)return "0"; return new BigDecimal(value.toString()).stripTrailingZeros().toPlainString(); }
    private static long integer(Object value) { return value instanceof Number?((Number)value).longValue():Long.decode(value.toString()); }
    private static final Pattern BITS=Pattern.compile("^(\\d+)\\.([0-7])(?:-(\\d+)\\.([0-7]))?$");
    private static int[] geometry(String bits,int bytes,boolean little) {
        Matcher m=BITS.matcher(bits); if(!m.matches())return null;
        int first=Integer.parseInt(m.group(1))-1, bit=Integer.parseInt(m.group(2));
        int linear=first*8+7-bit;
        int end=m.group(3)==null?linear:(Integer.parseInt(m.group(3))-1)*8+7-Integer.parseInt(m.group(4));
        int size=end-linear+1;
        if(first<0||size<1||size>64||end>=bytes*8)return null;
        int start=little?first*8+(linear/8==end/8?7-end%8:0):first*8+bit;
        return new int[]{start,size};
    }
    public Result generate(String carName,String version,String bus) {
        String car=carId(carName); Map<String,Object> vehicle=load("cars/"+car+".yml");
        Map<String,Object> versions=map(vehicle.get("versions"));
        if(!versions.containsKey(version))throw new IllegalArgumentException("Version inconnue : "+version);
        Map<String,Object> details=map(versions.get(version)); String architecture=String.valueOf(details.get("architecture"));
        Map<String,Object> networks=buses(architecture);
        if(!networks.containsKey(bus)||!canBus(networks.get(bus))||(!list(details.get("buses")).isEmpty()&&!list(details.get("buses")).contains(bus)))throw new IllegalArgumentException("Bus CAN indisponible pour ce véhicule : "+bus);
        Map<String,Map<String,Object>> frames=new TreeMap<>(); Map<String,String> paths=new HashMap<>();
        for(String av:chain(architecture)) {
            String dir="buses/"+av+"/"+bus;
            for(String file:repository.list(dir))if(file.endsWith(".yml")) { frames.put(file,load(dir+"/"+file)); paths.put(file,dir+"/"+file); }
        }
        Map<Long,Integer> counts=new HashMap<>();
        for(Map<String,Object> f:frames.values())if(Arrays.asList("can","can-tp").contains(f.get("type"))) { long id=dbcId(f);counts.put(id,get(counts,id,0)+1); }
        ArrayList<String> warnings=new ArrayList<>();Set<Long> warned=new HashSet<>();Set<String> nodes=new TreeSet<>(), usedNames=new HashSet<>();
        StringBuilder messages=new StringBuilder(),comments=new StringBuilder(),attrs=new StringBuilder(),values=new StringBuilder(),muxValues=new StringBuilder(); int frameCount=0, signalCount=0;
        for(Map.Entry<String,Map<String,Object>> entry:frames.entrySet()) {
            Map<String,Object> f=entry.getValue();if(!Arrays.asList("can","can-tp").contains(f.get("type")))continue;
            long id=dbcId(f);
            if(counts.get(id)>1) {if(warned.add(id))warnings.add(String.format(Locale.ROOT,"0x%03X : définitions concurrentes exclues",integer(f.get("id"))));continue;}
            boolean transport="can-tp".equals(f.get("type")); int length=transport?8:(int)integer(get(f,"length",8));
            if(length<0||length>8)throw new IllegalArgumentException("Longueur CAN invalide : "+entry.getKey());
            List<Object> senders=list(f.get("senders")), receivers=list(f.get("receivers"));
            for(Object n:senders)nodes.add(name(n)); for(Object n:receivers)nodes.add(name(n));
            String sender=senders.isEmpty()?"Vector__XXX":name(senders.get(0));String rcv=nodeList(receivers);
            String messageName=name(get(f,"name","FRAME_"+id));
            if(!usedNames.add(messageName)) { messageName+="_"+Long.toHexString(id);if(!usedNames.add(messageName))throw new IllegalArgumentException("Nom de trame ambigu"); }
            messages.append("BO_ ").append(id).append(' ').append(messageName).append(": ").append(length).append(' ').append(sender).append('\n');
            comments.append("CM_ BO_ ").append(id).append(" \"").append(text(f.get("comment"))).append(" | PSA-RE ").append(quote(revision)).append(" ").append(quote(paths.get(entry.getKey()))).append("; reference candidate non validee sur le vehicule.\";\n");
            for(Object period:list(f.get("periodicity")))if(period.toString().matches("\\d+ms")) { attrs.append("BA_ \"GenMsgCycleTime\" BO_ ").append(id).append(' ').append(period.toString().replace("ms","")).append(";\n");break; }
            if(!transport)for(Map.Entry<String,Object> signal:map(f.get("signals")).entrySet()) {
                Map<String,Object> s=map(signal.getValue());if(Boolean.TRUE.equals(s.get("unused")))continue;
                boolean little="little_endian".equals(s.get("byte_order"));int[] g=geometry(String.valueOf(s.get("bits")),length,little);
                if(g==null)throw new IllegalArgumentException("Champ non exportable : "+entry.getKey()+"/"+signal.getKey());
                String sn=name(signal.getKey());boolean signed="sint".equals(s.get("type"));Object factor=get(s,"factor",1), offset=get(s,"offset",0);
                BigDecimal maximum=BigDecimal.valueOf(2).pow(signed?g[1]-1:g[1]).subtract(BigDecimal.ONE).multiply(new BigDecimal(factor.toString())).add(new BigDecimal(offset.toString()));
                Object min=get(s,"min",0), max=get(s,"max",maximum);
                Map<String,Object> mux=map(s.get("mux"));String marker="";
                if(Boolean.TRUE.equals(s.get("mux_selector")))marker=" M";
                else if(!mux.isEmpty()) {
                    List<Object> ids=list(mux.get("values"));if(ids.isEmpty())throw new IllegalArgumentException("Multiplexage vide"); marker=" m"+integer(ids.get(0));
                    if(ids.size()>1) {muxValues.append("SG_MUL_VAL_ ").append(id).append(' ').append(sn).append(' ').append(name(mux.get("selector"))).append(' ');for(int i=0;i<ids.size();i++){if(i>0)muxValues.append(", ");long value=integer(ids.get(i));muxValues.append(value).append('-').append(value);}muxValues.append(";\n");}
                }
                List<Object> specific=list(s.get("receivers")); for(Object n:specific)nodes.add(name(n));
                messages.append(" SG_ ").append(sn).append(marker).append(" : ").append(g[0]).append('|').append(g[1]).append('@').append(little?'1':'0').append(signed?'-':'+').append(" (").append(number(factor)).append(',').append(number(offset)).append(") [").append(number(min)).append('|').append(number(max)).append("] \"").append(quote(get(s,"units",""))).append("\" ").append(specific.isEmpty()?rcv:nodeList(specific)).append('\n');
                if(s.containsKey("comment"))comments.append("CM_ SG_ ").append(id).append(' ').append(sn).append(" \"").append(text(s.get("comment"))).append("\";\n");
                Map<String,Object> choices=map(s.get("values"));StringBuilder pairs=new StringBuilder();
                for(Map.Entry<?,?> choice:choices.entrySet()) {Map<String,Object> label=map(choice.getValue());if(label.isEmpty()||(label.size()==1&&label.containsKey("unused")))continue;pairs.append(' ').append(integer(choice.getKey())).append(" \"").append(text(label)).append('"');}
                if(pairs.length()>0)values.append("VAL_ ").append(id).append(' ').append(sn).append(pairs).append(" ;\n");
                signalCount++;
            }
            messages.append('\n');frameCount++;
        }
        if(frameCount==0)throw new IllegalArgumentException("Aucune trame CAN pour "+bus);
        String dbc="VERSION \"PSA-RE "+quote(revision)+" / "+car+" / "+quote(version)+" / "+quote(bus)+"\"\n\nNS_ :\n CM_\n BA_DEF_\n BA_\n VAL_\n SG_MUL_VAL_\n\nBS_:\nBU_: "+join(" ",nodes)+"\n\n"+messages+comments+"BA_DEF_ BO_ \"GenMsgCycleTime\" INT 0 65535;\nBA_DEF_ \"BusType\" STRING;\nBA_DEF_DEF_ \"GenMsgCycleTime\" 0;\nBA_DEF_DEF_ \"BusType\" \"CAN\";\nBA_ \"BusType\" \"CAN\";\n"+attrs+values+muxValues;
        return new Result(dbc,architecture,frameCount,signalCount,warnings);
    }
    private static <K,V> V get(Map<K,V> map,K key,V fallback) { V value=map.get(key);return value==null?fallback:value; }
    private static String join(String separator,Collection<String> strings) {StringBuilder result=new StringBuilder();for(String s:strings){if(result.length()>0)result.append(separator);result.append(s);}return result.toString();}
    private static long dbcId(Map<String,Object> frame) { long id=integer(frame.get("id")); if(id<0||id>0x1fffffffL)throw new IllegalArgumentException("Identifiant CAN invalide");return id|(Boolean.TRUE.equals(frame.get("extended"))||id>0x7ff?0x80000000L:0); }
    private static String nodeList(List<Object> nodes) { ArrayList<String> names=new ArrayList<>();for(Object n:nodes)names.add(name(n));return names.isEmpty()?"Vector__XXX":join(",",names); }
}

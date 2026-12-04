package com.fensoft.c4;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Host JVM tests; no Android runtime or vehicle required. */
public final class PsaDbcConverterTest {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static void fails(Runnable action, String message) {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError(message);
    }
    private static final class Memory implements PsaDbcConverter.Repository {
        final Map<String,String> files = new LinkedHashMap<>();
        public String read(String path) { if (!files.containsKey(path)) throw new IllegalArgumentException(path); return files.get(path); }
        public List<String> list(String dir) {
            List<String> names = new ArrayList<>();
            for (String path : files.keySet()) if (path.startsWith(dir + "/") && !path.substring(dir.length()+1).contains("/")) names.add(path.substring(dir.length()+1));
            return names;
        }
    }
    public static void main(String[] args) throws Exception {
        DbcCatalogue catalogue = new DbcCatalogue("BO_ 416 EXAMPLE: 8 BSI\n SG_ VALUE : 0|1@1+ (1,0) [0|1] \"\" BSI\n");
        check(catalogue.frames == 1 && catalogue.signals == 1, "DBC catalogue counts");
        check(catalogue.decorate("12:00 · Confort · 0x1A0 · 4 · 00 00 00 00").contains("DLC 4/8"), "short simulated payload remains explicitly incompatible");
        check(!catalogue.decorate("MARQUEUR · 0x1A0 · 8 · observation").contains("EXAMPLE"), "markers are not CAN frames");
        Memory r = new Memory();
        r.files.put("architectures.yml", "AEE2004:\n  full:\n    networks:\n      LS:\n        CONF: {protocol: CAN, bitrate: 125}\n  ev:\n    parent: full\n");
        r.files.put("cars/B5.yml", "codes: {B5: 'Citroen C4 I'}\nversions:\n  c4: {architecture: AEE2004.full, buses: [LS.CONF], years: '2004-2011'}\n  evolved: {architecture: AEE2004.ev, buses: [LS.CONF]}\n");
        r.files.put("cars/Unknown.yml", "versions: {old: {architecture: none}}\n");
        String base = "id: 0x036\nname: BSI\ntype: can\nlength: 8\nperiodicity: [100ms]\nsenders: [BSI]\nsignals:\n  RPM: {bits: '1.7-2.0', type: uint, factor: 0.125}\n  SIGNED: {bits: '3.7-3.0', type: sint, min: -128, max: 127}\n";
        r.files.put("buses/AEE2004.full/LS.CONF/036.yml", base);
        r.files.put("buses/AEE2004.ev/LS.CONF/036.yml", base.replace("name: BSI", "name: EVOLVED"));
        r.files.put("buses/AEE2004.full/LS.CONF/100.yml", "id: 0x100\nname: INHERITED\ntype: can\nlength: 1\n");
        PsaDbcConverter converter = new PsaDbcConverter(r, "test-revision");
        check(converter.vehicles("LS.CONF").size() == 2, "vehicle versions listed");
        PsaDbcConverter.Result generated = converter.generate("B5.yaml", "evolved", "LS.CONF");
        check(generated.frames == 2, "inherit parent frames without duplicate override");
        check(generated.dbc.contains("EVOLVED"), "child definition selected");
        check(generated.dbc.contains("7|16@0+ (0.125,0)"), "Motorola coordinates and scale");
        check(generated.dbc.contains("23|8@0- (1,0) [-128|127]"), "signed field");
        check(generated.dbc.contains("GenMsgCycleTime\" BO_ 54 100"), "periodicity");
        r.files.put("buses/AEE2004.full/LS.CONF/859.yml", "id: 0x859\nname: EXTENDED\ntype: can\nlength: 2\nsignals:\n  INTEL: {bits: '1.7-2.0', byte_order: little_endian, type: uint}\n");
        PsaDbcConverter.Result extended=converter.generate("B5","c4","LS.CONF");
        check(extended.dbc.contains("BO_ 2147485785 EXTENDED"), "extended CAN marker");
        check(extended.dbc.contains("0|16@1+"), "Intel byte order");
        r.files.remove("buses/AEE2004.full/LS.CONF/859.yml");
        fails(() -> converter.generate("B5", "c4", "HS.IS"), "unsupported bus rejected");
        fails(() -> converter.generate("../B5", "c4", "LS.CONF"), "invalid car id rejected");
        r.files.put("buses/AEE2004.full/LS.CONF/100_OTHER.yml", "id: 0x100\nname: AMBIGUOUS\ntype: can\nlength: 1\n");
        generated = converter.generate("B5", "c4", "LS.CONF");
        check(generated.frames == 1 && !generated.warnings.isEmpty(), "ambiguous IDs excluded and reported");
        r.files.put("cars/Bad.yml", "!!java.net.URL ['https://example.com']");
        fails(() -> converter.generate("Bad", "c4", "LS.CONF"), "safe YAML rejects object construction");
        try (PsaDbcConverter.ZipRepository zip = new PsaDbcConverter.ZipRepository(new File(args[0]))) {
            PsaDbcConverter actual = new PsaDbcConverter(zip, "67f7581e7622410efdbb29c7eda3b86982b9b450");
            check(actual.vehicles("LS.CONF").stream().anyMatch(v -> v.car.equals("B5") && v.version.equals("c4")), "B5 available in embedded repository");
            check(actual.vehicles("LS.CONF").stream().anyMatch(v -> v.car.equals("A3") && v.label.contains("C3")), "searchable commercial name when variant does not list codes");
            PsaDbcConverter.Result b5 = actual.generate("B5", "c4", "LS.CONF");
            check(b5.frames == 298 && b5.signals == 2745, "real B5 reference counts: " + b5.frames + "/" + b5.signals);
            check(b5.warnings.stream().anyMatch(w -> w.contains("4A8")), "real duplicate disclosed");
            Files.write(Paths.get(args[1]), b5.dbc.getBytes(StandardCharsets.UTF_8));
            if(args.length>2 && "--all".equals(args[2])) {
                Path directory=Paths.get(args[1]).getParent().resolve("vehicles");Files.createDirectories(directory);
                for(PsaDbcConverter.Vehicle v:actual.vehicles("LS.CONF")) {
                    PsaDbcConverter.Result result=actual.generate(v.car,v.version,"LS.CONF");
                    new DbcCatalogue(result.dbc);
                    Files.write(directory.resolve(v.car+"_"+v.version+".dbc"),result.dbc.getBytes(StandardCharsets.UTF_8));
                }
                System.out.println("PASS generated every listed vehicle");
            }
            System.out.println("B5: " + b5.frames + " frames / " + b5.signals + " signals; vehicles=" + actual.vehicles("LS.CONF").size());
        }
        System.out.println("PASS PsaDbcConverterTest");
    }
}

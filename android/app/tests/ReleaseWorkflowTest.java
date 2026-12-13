import java.nio.file.*;
import java.util.*;
import org.yaml.snakeyaml.Yaml;

/** Offline validation of the release workflow and credential boundaries. */
public final class ReleaseWorkflowTest {
    static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        Map<String,Object> root = new Yaml().load(Files.readString(Path.of(args[0])));
        Map<String,Object> concurrency=(Map<String,Object>)root.get("concurrency");
        require("canorama-release".equals(concurrency.get("group")), "All release tags must share a global concurrency lock");
        require(Boolean.FALSE.equals(concurrency.get("cancel-in-progress")), "A newer release must not cancel an active publication");
        Map<String,Object> permissions=(Map<String,Object>)root.get("permissions");
        require("read".equals(permissions.get("contents")), "Default token must be read only");
        Map<String,Object> jobs=(Map<String,Object>)root.get("jobs");
        Map<String,Object> firmware=(Map<String,Object>)jobs.get("firmware");
        require(firmware != null, "Both ESP firmware profiles must build before Android validation");
        require(!firmware.toString().contains("secrets."), "Firmware builds must never receive signing secrets");
        Map<String,Object> validate=(Map<String,Object>)jobs.get("validate");
        Map<String,Object> release=(Map<String,Object>)jobs.get("release");
        require("firmware".equals(validate.get("needs")), "Android validation must depend on firmware matrix");
        require(firmware.toString().contains("c5-v0.1") && firmware.toString().contains("c5-v1.x"), "Firmware matrix needs both silicon profiles");
        Map<?,?> matrix=(Map<?,?>)((Map<?,?>)firmware.get("strategy")).get("matrix");
        require(List.of("c5-v0.1", "c5-v1.x").equals(matrix.get("profile")), "Firmware matrix contains only the two explicit profiles");
        require(firmware.toString().contains("--profile") && firmware.toString().contains("-AppOnly") && firmware.toString().contains("descriptor.json") && firmware.toString().contains("app.bin"), "Matrix must build and upload validated app-only profile artifacts");
        require(!firmware.containsKey("permissions") || "read".equals(((Map<?,?>)firmware.get("permissions")).get("contents")), "Firmware job cannot elevate token permissions");
        require(validationBundle(release), "Release must consume the complete verified firmware bundle");
        require(developmentBuild(validate), "Dev APK must not embed firmware");
        require(firmware.toString().contains("-Version $version.VersionName"), "ESP builds must use Android manifest version, not git describe");
        require("validate".equals(release.get("needs")), "Signing must depend on validation");
        require("write".equals(((Map<?,?>)release.get("permissions")).get("contents")), "Release needs contents write");
        String validation=validate.toString();
        require(!validation.contains("secrets."), "Validation must never receive signing secrets");
        require(validation.contains("C5FlashTests.ps1"), "ROM development-protection tests must run before signing");
        require(validation.contains("-BuildOnly") && validation.contains("run-release-metadata-tests.ps1"), "Compile and metadata tests must run before secrets");
        for (Object job : jobs.values()) {
            for (Map<String,Object> step : (List<Map<String,Object>>)((Map<?,?>)job).get("steps")) {
                if (step.containsKey("uses")) require(Set.of(
                    "actions/checkout@d23441a48e516b6c34aea4fa41551a30e30af803",
                    "actions/setup-java@b6effb05e454b25005698d916606bdc6ffcbf961",
                    "actions/setup-python@6d4fd22b20465ccc0f7354476588e8df7c9ca0e0",
                    "actions/upload-artifact@cf430e030ddbb5b0abf93d22962f4752f3646cd9",
                    "actions/download-artifact@9000827ccba6bdab643e8b6fd33ac0654aef8333"
                ).contains(step.get("uses").toString()), "Pin approved official actions to their exact commit SHA");
            }
        }
        List<Map<String,Object>> steps=(List<Map<String,Object>>)release.get("steps");
        int credentialSteps=0; int publishIndex=-1; int signatureIndex=-1;
        for(int i=0;i<steps.size();i++) {
            Map<String,Object> step=steps.get(i);
            if(step.toString().contains("secrets.")) {
                credentialSteps++;
                String script=step.get("run").toString();
                require(script.contains("finally") && script.contains("Remove-Item -LiteralPath $key"), "Ephemeral keystore needs cleanup");
                require(!script.contains("Write-Output") && !script.contains("-storepass "), "Secrets must not be logged or in argv");
            }
            String script=Objects.toString(step.get("run"), "");
            if(script.contains("18f9e8ccebcabc014d2e78d5359c7f736021afd3e85863f8296c4424054c6438")) signatureIndex=i;
            if(script.contains("gh release upload")) {
                publishIndex=i;
                require(script.indexOf("gh release create") < script.indexOf("gh release upload"), "Create draft before upload");
                require(script.indexOf("gh release upload") < script.indexOf("gh release edit"), "Upload before publication");
                require(script.contains("firmware-index.json") && script.contains("c5-v0.1.bin") && script.contains("c5-v1.x.bin"), "Publish the complete downloadable firmware alongside the APK");
                require(script.contains("--draft") && script.contains("--clobber") && script.contains("Refusing to overwrite published release"), "Draft retry and immutable published releases");
            }
        }
        require(credentialSteps==1, "Only signing step receives keystore secrets");
        require(signatureIndex>=0 && publishIndex>signatureIndex, "Production certificate must be verified before upload");
        System.out.println("PASS release YAML, pinned actions, token/secrets boundaries, build gate, signing identity, draft publication ordering");
    }
    @SuppressWarnings("unchecked")
    static boolean developmentBuild(Map<String,Object> job) {
        boolean found=false;
        for(Map<String,Object> step:(List<Map<String,Object>>)job.get("steps")){
            String script=Objects.toString(step.get("run"),"");
            if(script.contains("./android/app/build.ps1")){
                if(script.contains("-FirmwareBundleDirectory")||!script.contains("-BuildOnly"))return false;
                found=true;
            }
        }
        return found;
    }
    @SuppressWarnings("unchecked")
    static boolean validationBundle(Map<String,Object> job) {
        List<Map<String,Object>> steps=(List<Map<String,Object>>)job.get("steps");
        int download=-1, combine=-1, build=-1;
        for(int i=0;i<steps.size();i++) {
            String text=steps.get(i).toString();
            if(text.contains("download-artifact@")) download=i;
            if(text.contains("--combine") && text.contains("--verify-bundle")) combine=i;
            if(text.contains("./android/app/build.ps1") && text.contains("-FirmwareBundleDirectory")) build=i;
        }
        return download>=0 && combine>download && build>combine;
    }
}

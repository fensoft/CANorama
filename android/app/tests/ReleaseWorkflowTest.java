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
        Map<String,Object> validate=(Map<String,Object>)jobs.get("validate");
        Map<String,Object> release=(Map<String,Object>)jobs.get("release");
        require("validate".equals(release.get("needs")), "Signing must depend on validation");
        require("write".equals(((Map<?,?>)release.get("permissions")).get("contents")), "Release needs contents write");
        String validation=validate.toString();
        require(!validation.contains("secrets."), "Validation must never receive signing secrets");
        require(validation.contains("-BuildOnly") && validation.contains("run-release-metadata-tests.ps1"), "Compile and metadata tests must run before secrets");
        for (Object job : jobs.values()) {
            for (Map<String,Object> step : (List<Map<String,Object>>)((Map<?,?>)job).get("steps")) {
                if (step.containsKey("uses")) require(step.get("uses").toString().matches("actions/(checkout|setup-java)@[a-f0-9]{40}"), "Pin actions to full commit SHA");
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
                require(script.contains("--draft") && script.contains("--clobber") && script.contains("Refusing to overwrite published release"), "Draft retry and immutable published releases");
            }
        }
        require(credentialSteps==1, "Only signing step receives keystore secrets");
        require(signatureIndex>=0 && publishIndex>signatureIndex, "Production certificate must be verified before upload");
        System.out.println("PASS release YAML, pinned actions, token/secrets boundaries, build gate, signing identity, draft publication ordering");
    }
}

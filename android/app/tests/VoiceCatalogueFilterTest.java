package com.fensoft.c4;
import java.util.Arrays;
import java.util.Collections;

public final class VoiceCatalogueFilterTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args){
        check(VoiceCatalogueFilter.matches("","","Média","Lecture","media.play",Collections.emptyList()),"empty filter includes all actions");
        check(!VoiceCatalogueFilter.matches("Navigation","","Média","Lecture","media.play",Collections.emptyList()),"group excludes unrelated actions");
        check(VoiceCatalogueFilter.matches("Média","media lecture","Média","Lecture","media.play",Collections.emptyList()),"accent-insensitive tokens span group and label");
        check(VoiceCatalogueFilter.matches("","  ECOLE  ","Navigation","Maison","nav.home",Arrays.asList("conduis-moi à l'école")),"custom phrases are searchable");
        check(VoiceCatalogueFilter.matches("","nav.home","Navigation","Maison","nav.home",Collections.emptyList()),"canonical action ID is searchable");
        check(!VoiceCatalogueFilter.matches("","maison inconnu","Navigation","Maison","nav.home",Arrays.asList("rentrer")),"every query token is required");
        check(!VoiceCatalogueFilter.matches("Média","école","Navigation","Maison","nav.home",Arrays.asList("école")),"query cannot bypass group filter");
        System.out.println("PASS "+checks+" voice catalogue filter checks");
    }
}

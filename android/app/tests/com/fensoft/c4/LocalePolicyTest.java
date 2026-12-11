package com.fensoft.c4;

import java.util.Arrays;

public final class LocalePolicyTest {
    private static int checks;
    private static void eq(String expected,String actual){checks++;if(!expected.equals(actual))throw new AssertionError(expected+" != "+actual);}
    public static void main(String[] args){
        eq("en",LocalePolicy.resolve("auto",Arrays.asList("ja-JP","en-GB")));
        eq("de",LocalePolicy.resolve("auto",Arrays.asList("de-CH","fr-FR")));
        eq("es",LocalePolicy.resolve("es",Arrays.asList("fr-FR")));
        eq("it",LocalePolicy.resolve("auto",Arrays.asList("it_IT")));
        eq("fr",LocalePolicy.resolve(null,Arrays.asList("fr-CA")));
        eq("en",LocalePolicy.resolve("auto",Arrays.asList("ja-JP")));
        eq("en",LocalePolicy.resolve("invalid",Arrays.asList("ja-JP")));
        for(String language:LocalePolicy.LANGUAGES)eq(language,LocalePolicy.resolve(language,Arrays.asList("ja")));
        eq("en",LocalePolicy.resolve("auto",java.util.Collections.<String>emptyList()));
        System.out.println("PASS "+checks+" Android locale policy checks");
    }
}

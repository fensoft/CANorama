package com.fensoft.c4;
import java.math.BigDecimal;

final class DecodedValueFilter {
    static final String[] OPERATORS={"any","eq","ne","lt","le","gt","ge","between"};
    static final String[] LABELS={"Toutes les valeurs","=","≠","<","≤",">","≥","Entre"};
    final String operator,first,second;
    private final BigDecimal a,b;
    DecodedValueFilter(String operator,String first,String second){
        boolean valid=false;for(String option:OPERATORS)if(option.equals(operator))valid=true;if(!valid)throw new IllegalArgumentException("Comparaison invalide");
        this.operator=operator;a=operator.equals("any")?null:number(first);b=operator.equals("between")?number(second):null;
        if(b!=null&&a.compareTo(b)>0)throw new IllegalArgumentException("Le minimum doit être inférieur ou égal au maximum");
        this.first=a==null?"":a.stripTrailingZeros().toPlainString();this.second=b==null?"":b.stripTrailingZeros().toPlainString();
    }
    static BigDecimal number(String value){
        if(value==null||value.trim().length()>80||!value.trim().matches("[+-]?(?:\\d+(?:[.,]\\d*)?|[.,]\\d+)"))throw new IllegalArgumentException("Indiquez une valeur numérique valide");
        return new BigDecimal(value.trim().replace(',','.'));
    }
    boolean matches(String value){try{BigDecimal decoded=number(value);if(a==null)return true;int comparison=decoded.compareTo(a);switch(operator){case "eq":return comparison==0;case "ne":return comparison!=0;case "lt":return comparison<0;case "le":return comparison<=0;case "gt":return comparison>0;case "ge":return comparison>=0;case "between":return comparison>=0&&decoded.compareTo(b)<=0;default:return false;}}catch(IllegalArgumentException e){return false;}}
    String description(){if(operator.equals("any"))return "toutes les valeurs";if(operator.equals("between"))return first+" ≤ valeur ≤ "+second;int index=0;for(int i=0;i<OPERATORS.length;i++)if(OPERATORS[i].equals(operator))index=i;return "valeur "+LABELS[index]+" "+first;}
}

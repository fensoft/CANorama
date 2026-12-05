package com.fensoft.c4;
public final class DecodedAssociationTest {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void rejected(String op,String first,String second){boolean failed=false;try{new DecodedValueFilter(op,first,second);}catch(IllegalArgumentException e){failed=true;}check(failed,"invalid filter rejected");}
    public static void main(String[] args){
        for(String action:new String[]{"SET Vitesse","SET Régime moteur","SET Température moteur","SET Consommation","SET Consommation moyenne","SET Climatisation","SET Contact","SET Marche arrière","SET Défaut moteur"}){
            check(SignalAssociation.isSet(action),action+" must follow the decoded signal value");
            SignalAssociation binding=new SignalAssociation(action,new DecodedValueFilter("any","",""));
            check(SignalAssociation.parse(binding.encode()).accepts("82.5",false),"measurement rules accept changing physical values");
        }
        check(new DecodedValueFilter("any","","").matches("-9"),"any");
        check(new DecodedValueFilter("eq","1,50","").matches("1.5"),"decimal comma and exact equality");
        check(new DecodedValueFilter("ne","1","").matches("2"),"not equal");
        check(new DecodedValueFilter("lt","2","").matches("1.999"),"less");
        check(!new DecodedValueFilter("lt","2","").matches("2"),"strict boundary");
        check(new DecodedValueFilter("le","2","").matches("2"),"less equal");
        check(new DecodedValueFilter("gt","-2","").matches("-1"),"greater signed");
        check(new DecodedValueFilter("ge","-2","").matches("-2"),"greater equal");
        DecodedValueFilter range=new DecodedValueFilter("between","0","100");
        check(range.matches("0")&&range.matches("100")&&!range.matches("100.1"),"inclusive interval");
        check(new DecodedValueFilter("eq","18446744073709551615","").matches("18446744073709551615"),"64-bit exact comparison");
        rejected("between","2","1");rejected("eq","NaN","");rejected("bad","1","");rejected("eq","","");
        SignalAssociation legacy=SignalAssociation.parse("Volume +");check(legacy.legacy&&legacy.accepts("9",true)&&!legacy.accepts("9",false),"legacy retains raw exact match");
        SignalAssociation dynamic=new SignalAssociation(SignalAssociation.SET_VOLUME,range);
        SignalAssociation restored=SignalAssociation.parse(dynamic.encode());
        check(!restored.legacy&&restored.accepts("40",false)&&restored.accepts("80",false)&&!restored.accepts("101",true),"SET follows changing decoded value filtered by range");
        check(SignalAssociation.percentage("42.5")==43&&SignalAssociation.percentage("-5")==0&&SignalAssociation.percentage("99999999999999999999999")==100,"SET rounding and clamping");
        check(SignalAssociation.parse("@assoc1|broken").action.equals("Aucune action"),"malformed rule fails closed");
        check(SignalAssociation.parse("@assoc2|SET Volume|any||").action.equals("Aucune action"),"unknown stored version fails closed");
        check(SignalAssociation.parse("bad|rule").action.equals("Aucune action"),"malformed legacy value fails closed");
        String base="SIGNAL · dbc · Confort · 421:VOLUME",incoming=base+" · 14";
        check(SignalAssociation.sameSignal(base,incoming)&&SignalAssociation.sameSignal(base+" · 0",incoming),"direct and learned signal keys route equally");
        check(SignalAssociation.sameSignal(base+" · rule:first",incoming)&&SignalAssociation.sameSignal(base+" · rule:second",incoming),"multiple independent direct rules per signal");
        check(SignalAssociation.rawSample((base+" · rule:first").split(" · "))==null&&SignalAssociation.rawSample(incoming.split(" · ")).equals("14"),"rule identity never treated as a sample");
        check(!SignalAssociation.sameSignal("SIGNAL · other · Confort · 421:VOLUME",incoming),"DBC identity stays isolated");
        String[] parkingActions={"SET Parking avant gauche","SET Parking avant centre","SET Parking avant droite","SET Parking arrière gauche","SET Parking arrière centre","SET Parking arrière droite"};
        String[] sensors={"frontLeft","frontCenter","frontRight","rearLeft","rearCenter","rearRight"};
        for(int i=0;i<6;i++)check(SignalAssociation.isSet(parkingActions[i])&&sensors[i].equals(SignalAssociation.parkingSensor(parkingActions[i])),"six parking routes");
        check(SignalAssociation.setHelp(parkingActions[0]).contains("min/max DBC"),"radar uses the associated signal range, not centimetres");
        check(SignalAssociation.parkingShown("show",false,false),"force show");
        check(!SignalAssociation.parkingShown("hide",true,true),"hide overrides reverse and demo");
        check(SignalAssociation.parkingShown("auto",true,false)&&!SignalAssociation.parkingShown("auto",false,false),"automatic visibility retained");
        SignalAssociation.ParkingZeroDelay delay=new SignalAssociation.ParkingZeroDelay();
        check(!delay.hidden(true,true,0),"zero radar initially visible");
        check(!delay.hidden(true,true,1000),"keep popup after one second");
        check(!delay.hidden(true,true,1999),"keep popup before two seconds");
        check(delay.hidden(true,true,2000)&&delay.hidden(true,true,9000),"hide after two continuous seconds and stay hidden");
        check(!delay.hidden(true,false,9100),"nonzero radar reappears immediately");
        check(!delay.hidden(true,true,9200),"restart delay after a nonzero value");
        check(!delay.hidden(false,true,9300),"disabled radar clears timer");
        check(!delay.hidden(true,true,20000)&&!delay.hidden(true,true,21999)&&delay.hidden(true,true,22000),"new activation gets its own full delay");
        System.out.println("Decoded filters and SET associations: all checks passed");
    }
}

package com.fensoft.c4;

public final class DbcPrecisionTest {
    static void expect(int want,double step,double origin,double factor,double offset){int actual=DbcPrecision.decimals(step,origin,factor,offset);if(actual!=want)throw new AssertionError("Expected "+want+" decimals, got "+actual+" for "+step+" / "+origin+" / "+factor+" / "+offset);}
    public static void main(String[] args){
        expect(0,1,0,1,0);expect(1,.1,0,1,0);expect(3,.125,0,1,0);
        expect(1,1,.5,1,0);expect(0,.5,0,2,0);expect(2,.5,.5,.1,.03);
        expect(3,-.125,-2,1,0);expect(3,.1,.2,-.25,.025);
        expect(4,.25,.1234,0,.1234);expect(0,10,3,1,0);
        expect(7,.0078125,0,1,0);expect(8,.00000001,0,1,0);
        expect(1,Double.NaN,0,1,0);
        System.out.println("PASS automatic DBC precision: steps, offsets, conversions and finite fallback");
    }
}

package com.fensoft.c4;

import java.math.BigDecimal;

/** Decimal resolution of the complete raw -> DBC -> widget affine conversion. */
final class DbcPrecision {
    static final int MAX_AUTO=18;
    static int decimals(double step,double origin,double factor,double offset){
        if(!Double.isFinite(step)||!Double.isFinite(origin)||!Double.isFinite(factor)||!Double.isFinite(offset))return 1;
        BigDecimal scale=BigDecimal.valueOf(factor);
        BigDecimal increment=BigDecimal.valueOf(step).multiply(scale);
        BigDecimal zero=BigDecimal.valueOf(origin).multiply(scale).add(BigDecimal.valueOf(offset));
        return Math.max(0,Math.min(MAX_AUTO,Math.max(increment.stripTrailingZeros().scale(),zero.stripTrailingZeros().scale())));
    }
}

package com.fensoft.c4;

public final class RadarPositionTest {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        RadarPosition.Offset center=RadarPosition.restore(0,0,1000,800,200,200);
        check(center.x==0&&center.y==0,"default position is centered");
        RadarPosition.Offset edges=RadarPosition.constrain(-999,999,1000,800,200,200,0);
        check(edges.x==-400&&edges.y==300,"drag stays entirely inside screen");
        RadarPosition.Offset snapped=RadarPosition.constrain(20,-19,1000,800,200,200,24);
        check(snapped.x==0&&snapped.y==0,"release near center snaps both axes exactly");
        RadarPosition.Offset aligned=RadarPosition.constrain(18,100,1000,800,200,200,24);
        check(aligned.x==0&&aligned.y==100,"snap to one center axis does not erase the other coordinate");
        RadarPosition.Offset free=RadarPosition.constrain(25,-25,1000,800,200,200,24);
        check(free.x==25&&free.y==-25,"outside snap radius keeps chosen position");
        float x=RadarPosition.fraction(200,1000,200),y=RadarPosition.fraction(90,800,200);
        RadarPosition.Offset restored=RadarPosition.restore(x,y,1000,800,200,200);
        check(restored.x==200&&restored.y==90,"saved normalized coordinates restore on reopening");
        RadarPosition.Offset rotated=RadarPosition.restore(x,y,1400,1000,200,200);
        check(rotated.x==300&&rotated.y==120,"relative position adapts to a changed display size");
        RadarPosition.Offset invalid=RadarPosition.restore(Float.NaN,Float.POSITIVE_INFINITY,1000,800,200,200);
        check(invalid.x==0&&invalid.y==0,"invalid stored numbers fall back to center");
        RadarPosition.Offset clamped=RadarPosition.restore(-12,10,1000,800,200,200);
        check(clamped.x==-400&&clamped.y==300,"stored coordinates cannot move overlay off screen");
        RadarPosition.Offset tiny=RadarPosition.constrain(100,-100,100,100,200,200,24);
        check(tiny.x==0&&tiny.y==0&&RadarPosition.fraction(80,100,200)==0,"no movement range when overlay fills screen");
        RadarPosition.Offset shortScreen=RadarPosition.constrain(0,18,500,240,200,200,24);
        check(shortScreen.y==18,"snap does not swallow nearly all available travel on a short screen");
        System.out.println("Radar position: bounds, center snapping, persistence and display changes passed");
    }
}

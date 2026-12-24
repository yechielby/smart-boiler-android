package il.boiler.demo;
import org.junit.Test;
import static org.junit.Assert.*;

public class DurationDialTest {
    @Test public void dialLandmarksAndUniformSpacingAreExact(){
        float[] marks={0,90,180,270,360};
        for(int m=0;m<=120;m+=30){assertEquals(marks[m/30],DurationDial.degrees(m),0f);assertEquals(m,DurationDial.minuteAt(marks[m/30]));}
        assertEquals(255,DurationDial.degrees(85),0f);assertEquals(285,DurationDial.degrees(95),0f);
        for(int m=0;m<=120;m+=5)assertEquals(m,DurationDial.minuteAt(DurationDial.degrees(m)));
    }
    @Test public void draggingAcrossTheSeamCannotWrapEitherWay(){
        DurationDial dial=new DurationDial();assertEquals(0,dial.value());dial.set(120);dial.begin(358);
        dial.move(1);dial.move(14);assertEquals(120,dial.value());
        dial.end();dial.set(0);dial.begin(0);dial.move(355);dial.move(340);assertEquals(0,dial.value());
        dial.end();dial.begin(345);dial.move(331);assertEquals(110,dial.value());
    }
    @Test public void exactInputAboveTheTopDoesNotChangeClockScale(){
        DurationDial dial=new DurationDial();assertTrue(dial.set(1440));assertEquals(1440,dial.value());
        assertFalse(dial.set(1441));assertFalse(DurationDial.valid(0));assertEquals(360,DurationDial.degrees(1440),0f);
        dial.set(0);assertTrue(dial.step(1));assertEquals(5,dial.value());dial.pick(360-16);assertEquals(115,dial.value());dial.pick(359);assertEquals(120,dial.value());
        assertFalse(dial.pick(0));assertFalse(dial.pick(10));assertEquals(120,dial.value());
        dial.set(0);assertFalse(dial.pick(0));assertFalse(dial.pick(355));assertEquals(0,dial.value());
    }
    @Test public void centerAndScreenAxesMapToClockwiseAngle(){
        assertEquals(0f,DurationDial.angle(0,-1),.001f);assertEquals(90f,DurationDial.angle(1,0),.001f);
        assertEquals(180f,DurationDial.angle(0,1),.001f);assertEquals(270f,DurationDial.angle(-1,0),.001f);
    }
}

package me.aap.fermata.addon.web.input;

import org.junit.Test;
import java.util.Map;
import static org.junit.Assert.*;
import static android.view.KeyEvent.*;
import static me.aap.fermata.addon.web.input.InputPolicy.*;
import static me.aap.fermata.addon.web.input.InputPolicy.Command.*;
import static me.aap.fermata.addon.web.input.InputPolicy.Profile.*;

public class ControllerTest {
	@Test public void navigationPolicyDistinguishesProfiles() {
		assertEquals(UP, key(AUTOMATIC, Map.of(), KEYCODE_DPAD_UP,false));
		assertEquals(HOST, key(BMW, Map.of(), KEYCODE_DPAD_UP,false));
		assertEquals(PREVIOUS, key(MERCEDES, Map.of(), KEYCODE_DPAD_UP,false));
		assertEquals(LEFT, key(MERCEDES, Map.of(), KEYCODE_DPAD_LEFT,false));
		assertEquals(PREVIOUS, key(DPAD, Map.of(), KEYCODE_TAB,true));
		assertEquals(PASS, key(LEGACY, Map.of(), KEYCODE_DPAD_CENTER,false));
		assertTrue(wheel(ROTARY, false,true));
		assertFalse(wheel(AUTOMATIC,false,true));
		assertFalse(wheel(DPAD,true,false));
	}
	@Test public void mappingIsScopedAndModifiersDistinguishTab() {
		var map = Map.of(keyToken(KEYCODE_TAB,true), CONFIRM);
		assertEquals(CONFIRM, key(CUSTOM,map,KEYCODE_TAB,true));
		assertEquals(NEXT, key(CUSTOM,map,KEYCODE_TAB,false));
		assertEquals(PREVIOUS, key(AUTOMATIC,map,KEYCODE_TAB,true));
		assertFalse(learnable(KEYCODE_A));
		assertFalse(learnable(KEYCODE_HOME));
		assertFalse(learnable(KEYCODE_VOLUME_UP));
	}
	@Test public void oneOutputForEachKeyStrategy() {
		assertEquals(KEYCODE_NUMPAD_ENTER,outputKey(Strategy.NATIVE,KEYCODE_NUMPAD_ENTER,0));
		assertEquals(KEYCODE_SPACE,outputKey(Strategy.SPACE,0,0));
		assertEquals(KEYCODE_DPAD_CENTER,outputKey(Strategy.CENTER,0,0));
		assertEquals(KEYCODE_ENTER,outputKey(Strategy.ENTER,0,0));
		assertEquals(KEYCODE_BUTTON_A,outputKey(Strategy.CUSTOM_KEY,0,KEYCODE_BUTTON_A));
		assertEquals(0,outputKey(Strategy.POINTER,0,0));
	}
	private final PressTracker press = new PressTracker();
	private boolean event(int code, long down, long time, boolean up, int repeat, boolean cancel, Command c) {
		return press.step(4,code,down,time,up,repeat,cancel,500,c);
	}
	@Test public void acceptOnlyMatchingReleaseOnce() {
		assertFalse(event(23,10,10,true,0,false,CONFIRM));
		assertFalse(event(23,20,20,false,0,false,CONFIRM));
		assertTrue(event(23,20,41,true,0,false,CONFIRM));
		assertFalse(event(23,20,41,true,0,false,CONFIRM));
		assertFalse(event(66,20,20,false,0,false,CONFIRM));
		assertFalse(event(66,20,41,true,0,false,CONFIRM));
		assertFalse(event(23,45,45,false,0,false,CONFIRM));
		assertTrue(event(23,45,71,true,0,false,CONFIRM));
	}
	@Test public void suppressLongCancelledAndLostFocus() {
		event(23,10,10,false,0,false,CONFIRM);
		assertFalse(event(23,10,550,true,0,false,CONFIRM));
		event(23,600,600,false,0,false,CONFIRM);
		assertFalse(event(23,600,610,false,1,false,CONFIRM));
		assertFalse(event(23,600,620,true,0,false,CONFIRM));
		event(4,700,700,false,0,false,BACK);
		assertFalse(event(4,700,710,true,0,true,BACK));
		event(23,800,800,false,0,false,CONFIRM);
		press.reset();
		assertFalse(event(23,800,810,true,0,false,CONFIRM));
	}
	@Test public void staleReleaseDoesNotCancelAnotherPress() {
		event(23,20,20,false,0,false,CONFIRM);
		event(23,60,60,false,0,false,CONFIRM);
		assertFalse(event(23,20,69,true,0,false,CONFIRM));
		assertTrue(event(23,60,75,true,0,false,CONFIRM));
	}
	@Test public void navigationRepeatsAreRateLimited() {
		assertTrue(event(20,100,100,false,0,false,DOWN));
		assertFalse(event(20,100,100,false,0,false,DOWN));
		assertFalse(event(20,100,130,false,1,false,DOWN));
		assertTrue(event(20,100,220,false,2,false,DOWN));
		assertFalse(event(20,100,230,true,0,false,DOWN));
	}
	@Test public void detentsAccumulateByStream() {
		var d = new Detents();
		assertEquals(0,d.steps(1,1,26,.5f,10));
		assertEquals(1,d.steps(1,1,26,.5f,12));
		assertEquals(-3,d.steps(1,1,26,-3,20));
		assertEquals(0,d.steps(1,1,26,.75f,30));
		assertEquals(0,d.steps(2,1,26,.75f,32));
		assertEquals(0,d.steps(2,1,9,.5f,35));
		assertEquals(0,d.steps(2,1,9,.5f,460));
		assertEquals(8,d.steps(2,1,9,123f,465));
		assertEquals(0,d.steps(2,1,9,Float.NaN,466));
	}
	@Test public void wizardRejectsAmbiguousMappings() {
		var cal = new Calibration();
		assertTrue(cal.learn("a26+"));
		assertFalse(cal.learn("a26+"));
		assertEquals(1,cal.step);
		assertTrue(cal.learn("a26-"));
		cal.step += 2;
		assertTrue(cal.learn("k23"));
		assertTrue(cal.learn("hostBack"));
		assertTrue(cal.testing());
		assertFalse(cal.confirmed);
		assertFalse(cal.learn("k66"));
	}
}

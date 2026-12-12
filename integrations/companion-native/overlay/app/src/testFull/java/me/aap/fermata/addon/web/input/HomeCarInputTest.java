package me.aap.fermata.addon.web.input;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static android.view.KeyEvent.*;
import static me.aap.fermata.addon.web.input.InputPolicy.Command;

final class HomeCarInputTest {
    @Test void bmwDirectionsAndConfirmation() {
        assertEquals(Command.UP, InputPolicy.key("BMW", KEYCODE_DPAD_UP, false));
        assertEquals(Command.DOWN, InputPolicy.key("BMW", KEYCODE_DPAD_DOWN, false));
        assertEquals(Command.LEFT, InputPolicy.key("BMW", KEYCODE_DPAD_LEFT, false));
        assertEquals(Command.RIGHT, InputPolicy.key("BMW", KEYCODE_DPAD_RIGHT, false));
        assertEquals(Command.CONFIRM, InputPolicy.key("BMW", KEYCODE_DPAD_CENTER, false));
        assertEquals(Command.BACK, InputPolicy.key("BMW", KEYCODE_BACK, false));
    }

    @Test void mercedesSequentialAndHorizontalNavigation() {
        assertEquals(Command.PREVIOUS, InputPolicy.key("MERCEDES", KEYCODE_DPAD_UP, false));
        assertEquals(Command.NEXT, InputPolicy.key("MERCEDES", KEYCODE_DPAD_DOWN, false));
        assertEquals(Command.LEFT, InputPolicy.key("MERCEDES", KEYCODE_DPAD_LEFT, false));
        assertEquals(Command.RIGHT, InputPolicy.key("MERCEDES", KEYCODE_DPAD_RIGHT, false));
        assertEquals(Command.CONFIRM, InputPolicy.key("MERCEDES", KEYCODE_ENTER, false));
        assertEquals(Command.BACK, InputPolicy.key("MERCEDES", KEYCODE_BACK, false));
    }

    @Test void touchProfileDoesNotConsumeKeys() {
        assertEquals(Command.PASS, InputPolicy.key("LEGACY", KEYCODE_DPAD_CENTER, false));
        assertEquals(Command.PASS, InputPolicy.key("LEGACY", KEYCODE_BACK, false));
    }

    @Test void shortProjectedConfirmActivatesExactlyOnce() {
        PressTracker t = new PressTracker();
        assertFalse(t.stepProjected(1,23,100,false,0,false,500,Command.CONFIRM));
        assertTrue(t.stepProjected(1,23,200,true,0,false,500,Command.CONFIRM));
        assertFalse(t.stepProjected(1,23,201,true,0,false,500,Command.CONFIRM));
    }

    @Test void canceledOrLongGestureDoesNotActivate() {
        PressTracker t = new PressTracker();
        assertFalse(t.stepProjected(1,23,100,false,0,false,500,Command.CONFIRM));
        assertFalse(t.stepProjected(1,23,700,true,0,false,500,Command.CONFIRM));
        assertFalse(t.stepProjected(1,23,1000,false,0,false,500,Command.CONFIRM));
        assertFalse(t.stepProjected(1,23,1100,true,0,true,500,Command.CONFIRM));
        assertFalse(t.stepProjected(1,23,1200,true,0,false,500,Command.CONFIRM));
    }

    @Test void directionalEventFiresOnDownOnly() {
        PressTracker t = new PressTracker();
        assertTrue(t.step(1,19,100,100,false,0,false,500,Command.UP));
        assertFalse(t.step(1,19,100,110,false,0,false,500,Command.UP));
        assertFalse(t.step(1,19,100,200,true,0,false,500,Command.UP));
    }

    @Test void resumeExpiresAndRejectsClockRollback() {
        assertTrue(ResumePolicy.fresh(1000, 301000));
        assertFalse(ResumePolicy.fresh(1000, 301001));
        assertFalse(ResumePolicy.fresh(1000, 999));
        assertFalse(ResumePolicy.fresh(0, 1));
    }

    @Test void resumeAcceptsOnlySimpleDashboardPaths() {
        assertTrue(ResumePolicy.dashboardPath("/lovelace/garage"));
        assertTrue(ResumePolicy.dashboardPath("/dashboard-car/0"));
        assertFalse(ResumePolicy.dashboardPath("//evil.example/path"));
        assertFalse(ResumePolicy.dashboardPath("/auth/token"));
        assertFalse(ResumePolicy.dashboardPath("/api/service"));
        assertFalse(ResumePolicy.dashboardPath("/lovelace/../config"));
        assertFalse(ResumePolicy.dashboardPath("/lovelace/0?token=secret"));
        assertFalse(ResumePolicy.dashboardPath("/lovelace/0#fragment"));
        assertFalse(ResumePolicy.dashboardPath("/lovelace/%2F"));
        assertEquals(0, ResumePolicy.clampScroll(-1));
        assertEquals(1_000_000, ResumePolicy.clampScroll(Integer.MAX_VALUE));
    }

    @Test void resetDropsOutstandingGesture() {
        PressTracker t = new PressTracker();
        t.stepProjected(1,23,100,false,0,false,500,Command.CONFIRM);
        t.reset();
        assertFalse(t.stepProjected(1,23,200,true,0,false,500,Command.CONFIRM));
    }
}

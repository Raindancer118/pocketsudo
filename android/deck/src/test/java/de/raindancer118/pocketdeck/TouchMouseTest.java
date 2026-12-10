package de.raindancer118.pocketdeck;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class TouchMouseTest {
    private static final float SLOP = 10;

    private final List<String> out = new ArrayList<>();
    private boolean zoomed;

    private TouchMouse mouse() {
        return new TouchMouse(SLOP, new TouchMouse.Out() {
            @Override
            public void mouse(String type, float x, float y) {
                out.add(type + " " + (int) x + "," + (int) y);
            }

            @Override
            public void pan(float dx, float dy) {
                out.add("pan " + (int) dx + "," + (int) dy);
            }

            @Override
            public void held() {
                out.add("held");
            }

            @Override
            public boolean zoomed() {
                return zoomed;
            }
        });
    }

    @Test
    public void dragHoldsTheButtonFromTheStartPoint() {
        TouchMouse m = mouse();
        m.down(100, 100, 0);
        m.move(105, 100, 10); // inside slop: still a possible tap
        m.move(150, 100, 40);
        m.move(200, 100, 80);
        m.up(210, 100, 100);
        assertEquals(List.of("down 100,100", "move 150,100", "move 200,100", "up 210,100"), out);
    }

    @Test
    public void dragMovesAreThrottledButNeverLost() {
        TouchMouse m = mouse();
        m.down(0, 0, 0);
        m.move(50, 0, 100);
        m.move(60, 0, 105); // within MOVE_MS of the last move: skipped
        m.move(70, 0, 110);
        m.up(70, 0, 112); // up carries the final position
        assertEquals(List.of("down 0,0", "move 50,0", "up 70,0"), out);
    }

    @Test
    public void tapClicksAtOnce() {
        TouchMouse m = mouse();
        m.down(100, 100, 0);
        m.move(104, 102, 20);
        m.up(104, 102, 60);
        assertEquals(List.of("tap 100,100"), out);
    }

    @Test
    public void secondQuickTapLandsOnTheFirstSoTheComputerSeesADoubleClick() {
        TouchMouse m = mouse();
        m.down(100, 100, 0);
        m.up(100, 100, 50);
        m.down(108, 95, 200);
        m.up(108, 95, 250);
        assertEquals(List.of("tap 100,100", "tap 100,100"), out);
    }

    @Test
    public void slowSecondTapIsItsOwnClick() {
        TouchMouse m = mouse();
        m.down(100, 100, 0);
        m.up(100, 100, 50);
        m.down(108, 95, 900);
        m.up(108, 95, 950);
        assertEquals(List.of("tap 100,100", "tap 108,95"), out);
    }

    @Test
    public void holdAndReleaseIsARightClick() {
        TouchMouse m = mouse();
        m.down(100, 100, 0);
        m.longPress();
        m.up(100, 100, 700);
        assertEquals(List.of("held", "right 100,100"), out);
    }

    @Test
    public void holdThenMoveOnlyMovesThePointer() {
        TouchMouse m = mouse();
        m.down(100, 100, 0);
        m.longPress();
        m.move(160, 100, 600);
        m.up(160, 100, 700);
        assertEquals(List.of("held", "move 160,100"), out);
    }

    @Test
    public void longPressAfterTheFingerMovedChangesNothing() {
        TouchMouse m = mouse();
        m.down(100, 100, 0);
        m.move(150, 100, 100);
        m.longPress();
        m.up(150, 100, 700);
        assertEquals(List.of("down 100,100", "move 150,100", "up 150,100"), out);
    }

    @Test
    public void zoomedDragPansAndHoldThenDragDrags() {
        zoomed = true;
        TouchMouse m = mouse();
        m.down(100, 100, 0);
        m.move(150, 100, 50);
        m.move(170, 90, 100);
        m.up(170, 90, 120);
        assertEquals(List.of("pan 50,0", "pan 20,-10"), out);

        out.clear();
        m.down(100, 100, 1000);
        m.longPress();
        m.move(150, 100, 1600);
        m.up(160, 100, 1700);
        assertEquals(List.of("held", "down 100,100", "move 150,100", "up 160,100"), out);
    }

    @Test
    public void secondFingerReleasesAHeldButton() {
        TouchMouse m = mouse();
        m.down(100, 100, 0);
        m.move(150, 100, 50);
        m.cancel();
        m.up(150, 100, 100); // the gesture is over, nothing more
        assertEquals(List.of("down 100,100", "move 150,100", "up 150,100"), out);
    }

    @Test
    public void cancelWithoutDragSendsNothing() {
        TouchMouse m = mouse();
        m.down(100, 100, 0);
        m.cancel();
        assertTrue(out.isEmpty());
    }
}

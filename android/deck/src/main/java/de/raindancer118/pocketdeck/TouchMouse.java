package de.raindancer118.pocketdeck;

/**
 * One finger on the stream as a mouse, like a touchscreen: tap clicks, drag
 * drags with the left button held, hold and release right-clicks, hold then
 * move only moves the pointer. Zoomed in, a plain drag pans the picture
 * instead and hold then drag is the mouse drag.
 */
final class TouchMouse {
    interface Out {
        /** tap, right, down, move or up at a touch position. */
        void mouse(String type, float x, float y);

        void pan(float dx, float dy);

        /** The long press was recognised; time for haptic feedback. */
        void held();

        boolean zoomed();
    }

    static final long MOVE_MS = 16, DOUBLE_MS = 350;

    private enum State { IDLE, PENDING, HELD, DRAG, HOVER, PAN }

    private final float slop;
    private final Out out;
    private State state = State.IDLE;
    private boolean zoomedAtDown;
    private float downX, downY, lastX, lastY, sentX, sentY;
    private long lastSent;
    private long lastTapT = Long.MIN_VALUE / 2;
    private float lastTapX, lastTapY;

    TouchMouse(float slop, Out out) {
        this.slop = slop;
        this.out = out;
    }

    void down(float x, float y, long t) {
        state = State.PENDING;
        zoomedAtDown = out.zoomed();
        downX = lastX = x;
        downY = lastY = y;
    }

    void longPress() {
        if (state != State.PENDING) return;
        state = State.HELD;
        out.held();
    }

    void move(float x, float y, long t) {
        switch (state) {
            case PENDING:
                if (!beyondSlop(x, y)) return;
                if (zoomedAtDown) {
                    state = State.PAN;
                    pan(x, y);
                } else {
                    startDrag(x, y, t);
                }
                return;
            case HELD:
                if (!beyondSlop(x, y)) return;
                if (zoomedAtDown) {
                    startDrag(x, y, t);
                } else {
                    state = State.HOVER;
                    sendMove(x, y, t);
                }
                return;
            case DRAG:
            case HOVER:
                if (t - lastSent >= MOVE_MS) {
                    sendMove(x, y, t);
                } else {
                    lastX = x;
                    lastY = y;
                }
                return;
            case PAN:
                pan(x, y);
                return;
            default:
        }
    }

    void up(float x, float y, long t) {
        switch (state) {
            case PENDING:
                tap(t);
                break;
            case HELD:
                out.mouse("right", downX, downY);
                break;
            case DRAG:
                out.mouse("up", x, y);
                break;
            case HOVER:
                if (x != sentX || y != sentY) out.mouse("move", x, y);
                break;
            default:
        }
        state = State.IDLE;
    }

    /** A second finger took over: end the gesture without leaving the button pressed. */
    void cancel() {
        if (state == State.DRAG) out.mouse("up", lastX, lastY);
        state = State.IDLE;
    }

    private void tap(long t) {
        float x = downX, y = downY;
        // fingers never land twice on the same pixel; snap so the computer sees a double click
        if (t - lastTapT <= DOUBLE_MS && Math.hypot(x - lastTapX, y - lastTapY) <= 3 * slop) {
            x = lastTapX;
            y = lastTapY;
        }
        out.mouse("tap", x, y);
        lastTapT = t;
        lastTapX = x;
        lastTapY = y;
    }

    private void startDrag(float x, float y, long t) {
        state = State.DRAG;
        out.mouse("down", downX, downY);
        sendMove(x, y, t);
    }

    private void sendMove(float x, float y, long t) {
        out.mouse("move", x, y);
        lastSent = t;
        sentX = lastX = x;
        sentY = lastY = y;
    }

    private void pan(float x, float y) {
        out.pan(x - lastX, y - lastY);
        lastX = x;
        lastY = y;
    }

    private boolean beyondSlop(float x, float y) {
        return Math.hypot(x - downX, y - downY) > slop;
    }
}

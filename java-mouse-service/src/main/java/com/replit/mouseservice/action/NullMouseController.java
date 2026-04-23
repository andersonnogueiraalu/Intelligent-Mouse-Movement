package com.replit.mouseservice.action;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * No-op {@link MouseController} that records every call. Useful for unit
 * tests and for headless CI environments where {@link java.awt.Robot}
 * cannot be constructed.
 */
public final class NullMouseController implements MouseController {

    private final List<Point> moves = Collections.synchronizedList(new ArrayList<>());
    private volatile Point location;

    public NullMouseController() {
        this(new Point(0, 0));
    }

    public NullMouseController(Point initial) {
        this.location = new Point(initial);
    }

    @Override
    public Point currentLocation() {
        return new Point(location);
    }

    @Override
    public void moveTo(int x, int y) {
        location = new Point(x, y);
        moves.add(new Point(x, y));
    }

    @Override
    public void sleep(long millis) {
        // Tests don't actually want to wait.
    }

    public List<Point> recordedMoves() {
        synchronized (moves) {
            return List.copyOf(moves);
        }
    }
}

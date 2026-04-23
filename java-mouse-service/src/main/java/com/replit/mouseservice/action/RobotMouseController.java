package com.replit.mouseservice.action;

import java.awt.AWTException;
import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Robot;

/**
 * Phase-1 implementation backed by {@link java.awt.Robot}. Zero external
 * dependencies; sufficient for the screen-lock-prevention use case on
 * Windows, macOS, and Linux desktop environments.
 */
public final class RobotMouseController implements MouseController {

    private final Robot robot;

    public RobotMouseController() throws AWTException {
        this(new Robot());
    }

    /** Visible for tests. */
    RobotMouseController(Robot robot) {
        this.robot = robot;
    }

    @Override
    public Point currentLocation() {
        return MouseInfo.getPointerInfo().getLocation();
    }

    @Override
    public void moveTo(int x, int y) {
        robot.mouseMove(x, y);
    }
}

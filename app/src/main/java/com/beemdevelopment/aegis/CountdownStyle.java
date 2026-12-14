package com.beemdevelopment.aegis;

/**
 * OTP Valid: how the countdown until the next code is drawn in ViewMode.LIST and ViewMode.GRID.
 * Stored by name in the preferences.
 */
public enum CountdownStyle {
    // the ring on its own (default, as before)
    RING,
    // the ring with the remaining seconds in its middle
    RING_WITH_NUMBER,
    // only the remaining seconds, in a color of the user's choice
    NUMBER;

    public static CountdownStyle fromName(String name) {
        for (CountdownStyle style : values()) {
            if (style.name().equals(name)) {
                return style;
            }
        }
        return RING;
    }

    public boolean hasRing() {
        return this != NUMBER;
    }

    public boolean hasNumber() {
        return this != RING;
    }
}

package com.beemdevelopment.aegis;

import androidx.annotation.ColorInt;

/**
 * OTP Valid: the colors that can be chosen for the countdown number. THEME follows the
 * color of the countdown ring of the current theme. Stored by name in the preferences.
 */
public enum CountdownColor {
    THEME(0),
    GREEN(0xFF43A047),
    TEAL(0xFF00897B),
    BLUE(0xFF1E88E5),
    PURPLE(0xFF8E24AA),
    PINK(0xFFD81B60),
    RED(0xFFE53935),
    ORANGE(0xFFFB8C00),
    YELLOW(0xFFFDD835),
    GREY(0xFF757575);

    @ColorInt
    private final int _color;

    CountdownColor(@ColorInt int color) {
        _color = color;
    }

    /**
     * Returns the color, or the given theme color for THEME.
     */
    @ColorInt
    public int resolve(@ColorInt int themeColor) {
        return this == THEME ? themeColor : _color;
    }

    public static CountdownColor fromName(String name, CountdownColor fallback) {
        for (CountdownColor color : values()) {
            if (color.name().equals(name)) {
                return color;
            }
        }
        return fallback;
    }
}

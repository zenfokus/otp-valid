package com.beemdevelopment.aegis;

import androidx.annotation.LayoutRes;

public enum ViewMode {
    NORMAL,
    COMPACT,
    SMALL,
    TILES,
    // OTP Valid: slim rows in a grouped list (default). Appended at the end, because the
    // ordinal is stored in the preferences.
    LIST,
    // OTP Valid: cards in a grid, with the same behaviour as LIST
    GRID;

    private static ViewMode[] _values;

    static {
        _values = values();
    }

    public static ViewMode fromInteger(int x) {
        return _values[x];
    }

    @LayoutRes
    public int getLayoutId() {
        switch (this) {
            case NORMAL:
                return R.layout.card_entry;
            case COMPACT:
                return R.layout.card_entry_compact;
            case SMALL:
                return R.layout.card_entry_small;
            case TILES:
                return R.layout.card_entry_tile;
            case LIST:
                return R.layout.card_entry_row;
            case GRID:
                return R.layout.card_entry_grid;
            default:
                return R.layout.card_entry;
        }
    }

    /**
     * Reports whether this is one of the OTP Valid modes (LIST and GRID): every entry has
     * its own countdown ring, the account name is shown below the issuer and the next code
     * fades in shortly before the current one expires.
     */
    public boolean isListStyle() {
        return this == LIST || this == GRID;
    }

    /**
     * Retrieves the offset (in dp) that should exist between entries in this view mode.
     */
    public float getItemOffset() {
        if (this == ViewMode.LIST) {
            return 0;
        } else if (this == ViewMode.COMPACT) {
            return 1;
        } else if (this == ViewMode.TILES) {
            return 4;
        }

        return 8;
    }

    public int getSpanCount() {
        if (this == ViewMode.TILES || this == ViewMode.GRID) {
            return 2;
        }

        return 1;
    }

    public String getFormattedAccountName(String accountName) {
        if (this == ViewMode.TILES || this == ViewMode.GRID) {
            return accountName;
        }

        return String.format("(%s)", accountName);
    }
}

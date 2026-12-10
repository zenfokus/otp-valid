package com.beemdevelopment.aegis.helpers;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;

import androidx.core.content.res.ResourcesCompat;

import com.amulyakhare.textdrawable.TextDrawable;
import com.beemdevelopment.aegis.R;
import com.google.android.material.color.MaterialColors;

import java.text.BreakIterator;

public class TextDrawableHelper {
    // OTP Valid: monograms use one neutral color from the theme instead of a
    // color per issuer, to match the calm look of the rest of the app.
    private static Typeface _typeface;

    private TextDrawableHelper() {

    }

    public static TextDrawable generate(String text, String fallback, View view) {
        if (text == null || text.isEmpty()) {
            if (fallback == null || fallback.isEmpty()) {
                return null;
            }
            text = fallback;
        }

        Context context = view.getContext();
        int color = MaterialColors.getColor(context, R.attr.colorMonogram, Color.DKGRAY);
        int textColor = MaterialColors.getColor(context, R.attr.colorOnMonogram, Color.WHITE);
        int width = view.getLayoutParams().width;
        int height = view.getLayoutParams().height;

        return TextDrawable.builder().beginConfig()
                .width(width)
                .height(height)
                .textColor(textColor)
                .useFont(getTypeface(context))
                .fontSize(Math.round(Math.min(width, height) * 0.42f))
                .endConfig()
                .buildRound(getFirstGrapheme(text).toUpperCase(), color);
    }

    private static Typeface getTypeface(Context context) {
        if (_typeface == null) {
            try {
                _typeface = ResourcesCompat.getFont(context, R.font.inter_semibold);
            } catch (Resources.NotFoundException e) {
                _typeface = null;
            }

            if (_typeface == null) {
                _typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            }
        }

        return _typeface;
    }

    private static String getFirstGrapheme(String text) {
        BreakIterator iter = BreakIterator.getCharacterInstance();
        iter.setText(text);

        int start = iter.first(), end = iter.next();
        if (end == BreakIterator.DONE) {
            return "";
        }

        return text.substring(start, end);
    }
}

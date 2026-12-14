package com.beemdevelopment.aegis.ui.views;

import android.animation.ArgbEvaluator;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Handler;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ProgressBar;

import androidx.annotation.ColorInt;

import com.beemdevelopment.aegis.CountdownColor;
import com.beemdevelopment.aegis.CountdownStyle;
import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.AnimationsHelper;
import com.beemdevelopment.aegis.otp.TotpInfo;
import com.google.android.material.color.MaterialColors;

public class TotpProgressBar extends ProgressBar {
    private int _period = TotpInfo.DEFAULT_PERIOD;
    private Handler _handler;
    private float _animDurationScale;

    // OTP Valid: configurable countdown (see CountdownStyle). Only views that set
    // app:configurableCountdown follow the settings, all others stay plain progress bars.
    private boolean _configurable;
    private CountdownStyle _style = CountdownStyle.RING;
    private CountdownColor _numberColor = CountdownColor.THEME;
    private boolean _gradient;
    private CountdownColor _gradientEndColor = CountdownColor.RED;
    @ColorInt
    private int _themeColor;
    @ColorInt
    private int _expiringColor;
    private float _expiringFraction;
    private Paint _textPaint;
    private int _lastSeconds = -1;

    public TotpProgressBar(Context context) {
        super(context);
    }

    public TotpProgressBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context, attrs);
    }

    public TotpProgressBar(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context, attrs);
    }

    public TotpProgressBar(Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        init(context, attrs);
    }

    private void init(Context context, AttributeSet attrs) {
        TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.TotpProgressBar);
        boolean configurable = a.getBoolean(R.styleable.TotpProgressBar_configurableCountdown, false);
        a.recycle();
        if (!configurable || isInEditMode()) {
            return;
        }

        _configurable = true;
        Preferences prefs = new Preferences(context);
        _style = prefs.getCountdownStyle();
        _numberColor = prefs.getCountdownColor();
        _gradient = prefs.isCountdownGradientEnabled();
        _gradientEndColor = prefs.getCountdownGradientEndColor();
        _themeColor = MaterialColors.getColor(this, R.attr.colorProgressbar);
        _expiringColor = MaterialColors.getColor(this, R.attr.colorCodeExpiring);

        if (_style.hasNumber()) {
            _textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            _textPaint.setTextAlign(Paint.Align.CENTER);
            _textPaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
            _textPaint.setFontFeatureSettings("tnum");
            float sp = _style == CountdownStyle.NUMBER ? 16 : 10;
            _textPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, getResources().getDisplayMetrics()));

            // the remaining seconds are worth reading out, the ring on its own is not
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        }
    }

    public void setPeriod(int period) {
        if (period != _period) {
            _period = period;
            if (_style.hasNumber()) {
                requestLayout();
            }
        }
    }

    /**
     * OTP Valid: how far the countdown has turned into the "expiring" color, from 0 (normal)
     * to 1 (expiring). A color gradient chosen for the number takes precedence over this.
     */
    public void setExpiringFraction(float fraction) {
        _expiringFraction = fraction;
        if (!_configurable) {
            // not configurable: keep the behaviour of a plain tinted ring
            setProgressTintList(ColorStateList.valueOf(blend(MaterialColors.getColor(this, R.attr.colorProgressbar),
                    MaterialColors.getColor(this, R.attr.colorCodeExpiring), fraction)));
            return;
        }

        setProgressTintList(ColorStateList.valueOf(blend(_themeColor, _expiringColor, fraction)));
        invalidate();
    }

    public void start() {
        stop();
        _handler = new Handler();
        _animDurationScale = AnimationsHelper.Scale.ANIMATOR.getValue(getContext());
        refresh();
    }

    public void stop() {
        if (_handler != null) {
            _handler.removeCallbacksAndMessages(null);
            _handler = null;
        }
    }

    public void restart() {
        stop();
        start();
    }

    private void refresh() {
        // calculate the current progress the bar should start at
        int maxProgress = getMax();
        long millisTillRotation = TotpInfo.getMillisTillNextRotation(_period);
        int currentProgress = (int) (maxProgress * ((float) millisTillRotation / (_period * 1000)));

        if (!_style.hasRing()) {
            // OTP Valid: only the number is drawn, so there's nothing to animate. Redraw once
            // the number of remaining seconds changes.
            setProgress(currentProgress);
            updateSeconds();
            long millisTillNextSecond = millisTillRotation % 1000;
            _handler.postDelayed(this::refresh, (millisTillNextSecond == 0 ? 1000 : millisTillNextSecond) + 10);
            return;
        }

        // start progress animation, compensating for any changes to the animator duration scale settings
        float animPart = (float) maxProgress / _period;
        int animEnd = (int) (Math.floor(currentProgress / animPart) * animPart);
        int animPartDuration = _animDurationScale > 0 ? (int) (1000 / _animDurationScale) : 0;
        float animDurationFraction = (float) (currentProgress - animEnd) / animPart;
        int realAnimDuration = (int) (1000 * animDurationFraction);
        int animDuration =  (int) (animPartDuration * animDurationFraction);

        ObjectAnimator animation = ObjectAnimator.ofInt(this, "progress", currentProgress, animEnd);
        animation.setDuration(animDuration);
        animation.setInterpolator(new LinearInterpolator());
        animation.start();
        updateSeconds();

        // the animation only lasts for (less than) one second, so restart it after that
        _handler.postDelayed(this::refresh, realAnimDuration);
    }

    private int getRemainingSeconds() {
        return (int) Math.ceil(TotpInfo.getMillisTillNextRotation(_period) / 1000.0);
    }

    private void updateSeconds() {
        if (!_style.hasNumber()) {
            return;
        }

        int seconds = getRemainingSeconds();
        if (seconds != _lastSeconds) {
            _lastSeconds = seconds;
            setContentDescription(getResources().getQuantityString(R.plurals.countdown_seconds_remaining, seconds, seconds));
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (!_style.hasNumber()) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            return;
        }

        // the layouts give the size of the plain ring, which is too small for a number
        float density = getResources().getDisplayMetrics().density;
        int base = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
                ? MeasureSpec.getSize(widthMeasureSpec) : Math.round(22 * density);
        int width;
        int height;
        if (_style == CountdownStyle.RING_WITH_NUMBER) {
            width = height = base + Math.round(6 * density);
        } else {
            String widest = String.valueOf(_period).replaceAll("\\d", "8");
            Paint.FontMetrics metrics = _textPaint.getFontMetrics();
            width = Math.max(base, (int) Math.ceil(_textPaint.measureText(widest)) + getPaddingLeft() + getPaddingRight());
            height = Math.max(base, (int) Math.ceil(metrics.descent - metrics.ascent) + getPaddingTop() + getPaddingBottom());
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
        if (_style.hasRing()) {
            super.onDraw(canvas);
        }
        if (!_style.hasNumber()) {
            return;
        }

        int seconds = getRemainingSeconds();
        String text = String.valueOf(seconds);
        if (_style == CountdownStyle.RING_WITH_NUMBER) {
            // keep three digits (periods of 100 seconds and more) inside the ring
            float inner = getWidth() * 0.62f;
            float size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 10, getResources().getDisplayMetrics());
            _textPaint.setTextSize(size);
            float textWidth = _textPaint.measureText(text);
            if (textWidth > inner) {
                _textPaint.setTextSize(size * inner / textWidth);
            }
        }

        _textPaint.setColor(getNumberColor(seconds));
        float x = getWidth() / 2f;
        float y = getHeight() / 2f - (_textPaint.descent() + _textPaint.ascent()) / 2f;
        canvas.drawText(text, x, y, _textPaint);
    }

    @ColorInt
    private int getNumberColor(int seconds) {
        if (_style == CountdownStyle.RING_WITH_NUMBER) {
            return blend(_themeColor, _expiringColor, _expiringFraction);
        }

        int start = _numberColor.resolve(_themeColor);
        if (_gradient) {
            int end = _gradientEndColor.resolve(_themeColor);
            float fraction = _period <= 1 ? 1f : (float) (_period - seconds) / (_period - 1);
            return blendHue(start, end, Math.max(0f, Math.min(1f, fraction)));
        }

        return blend(start, _expiringColor, _expiringFraction);
    }

    @ColorInt
    private static int blend(@ColorInt int from, @ColorInt int to, float fraction) {
        return (int) new ArgbEvaluator().evaluate(fraction, from, to);
    }

    /**
     * Blends two colors through the color wheel (shortest way), so that green to red passes
     * yellow instead of turning brown.
     */
    @ColorInt
    static int blendHue(@ColorInt int from, @ColorInt int to, float fraction) {
        float[] a = new float[3];
        float[] b = new float[3];
        Color.colorToHSV(from, a);
        Color.colorToHSV(to, b);

        // a grey has no hue of its own, so take the hue of the other color
        if (a[1] < 0.05f) {
            a[0] = b[0];
        } else if (b[1] < 0.05f) {
            b[0] = a[0];
        }

        float hueDiff = b[0] - a[0];
        if (hueDiff > 180) {
            hueDiff -= 360;
        } else if (hueDiff < -180) {
            hueDiff += 360;
        }

        float[] hsv = new float[]{
                (a[0] + hueDiff * fraction + 360) % 360,
                a[1] + (b[1] - a[1]) * fraction,
                a[2] + (b[2] - a[2]) * fraction
        };
        int alpha = Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * fraction);
        return Color.HSVToColor(alpha, hsv);
    }
}

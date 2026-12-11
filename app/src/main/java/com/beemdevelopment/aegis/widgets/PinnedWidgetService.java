package com.beemdevelopment.aegis.widgets;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import com.beemdevelopment.aegis.R;

import java.text.BreakIterator;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * OTP Valid: fills the rows of the pinned accounts widget from the widget cache.
 */
public class PinnedWidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Factory(getApplicationContext());
    }

    private static class Factory implements RemoteViewsFactory {
        private final Context _context;
        private List<PinnedWidget.Item> _items = Collections.emptyList();

        Factory(Context context) {
            _context = context;
        }

        @Override
        public void onCreate() {

        }

        @Override
        public void onDataSetChanged() {
            _items = PinnedWidget.read(_context);
        }

        @Override
        public void onDestroy() {
            _items = Collections.emptyList();
        }

        @Override
        public int getCount() {
            return _items.size();
        }

        @Override
        public RemoteViews getViewAt(int position) {
            RemoteViews row = new RemoteViews(_context.getPackageName(), R.layout.widget_pinned_row);
            if (position >= _items.size()) {
                return row;
            }

            PinnedWidget.Item item = _items.get(position);
            String label = item.label;
            String account = item.accountName;
            if (label.isEmpty()) {
                label = account != null ? account : _context.getString(R.string.widget_unnamed_account);
                account = null;
            }

            row.setTextViewText(R.id.widget_row_label, label);
            row.setContentDescription(R.id.widget_row, account == null ? label : label + ", " + account);
            if (account != null && !account.isEmpty()) {
                row.setTextViewText(R.id.widget_row_account, account);
                row.setViewVisibility(R.id.widget_row_account, View.VISIBLE);
            } else {
                row.setViewVisibility(R.id.widget_row_account, View.GONE);
            }

            Bitmap icon = item.icon != null ? BitmapFactory.decodeFile(item.icon.getPath()) : null;
            if (icon != null) {
                row.setImageViewBitmap(R.id.widget_row_icon, icon);
                row.setViewVisibility(R.id.widget_row_icon, View.VISIBLE);
                row.setViewVisibility(R.id.widget_row_letter, View.GONE);
            } else {
                row.setTextViewText(R.id.widget_row_letter, firstLetter(label));
                row.setViewVisibility(R.id.widget_row_icon, View.GONE);
                row.setViewVisibility(R.id.widget_row_letter, View.VISIBLE);
            }

            row.setViewVisibility(R.id.widget_row_divider, position < _items.size() - 1 ? View.VISIBLE : View.GONE);

            Intent fillIn = new Intent();
            fillIn.putExtra(PinnedWidgetProvider.EXTRA_ENTRY_UUID, item.uuid);
            row.setOnClickFillInIntent(R.id.widget_row, fillIn);
            return row;
        }

        private static String firstLetter(String text) {
            BreakIterator iter = BreakIterator.getCharacterInstance();
            iter.setText(text);
            int start = iter.first(), end = iter.next();
            if (end == BreakIterator.DONE) {
                return "";
            }
            return text.substring(start, end).toUpperCase(Locale.getDefault());
        }

        @Override
        public RemoteViews getLoadingView() {
            return null;
        }

        @Override
        public int getViewTypeCount() {
            return 1;
        }

        @Override
        public long getItemId(int position) {
            return position < _items.size() ? _items.get(position).uuid.hashCode() : position;
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }
    }
}

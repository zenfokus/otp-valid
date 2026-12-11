package com.beemdevelopment.aegis.widgets;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.AtomicFile;

import com.beemdevelopment.aegis.Preferences;
import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.icons.IconType;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.beemdevelopment.aegis.vault.VaultEntryIcon;
import com.caverock.androidsvg.SVG;
import com.google.common.io.BaseEncoding;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * OTP Valid: the data behind the home screen widget with the pinned accounts.
 *
 * The widget has to work while the vault is locked, so it reads a small cache in the app's
 * private no-backup folder. The cache only holds what the widget shows: the entry UUID, the
 * service name, the icon as a small PNG and, only if the user turned it on, the account name.
 * It never holds secrets or codes. It is rewritten every time the vault is saved or unlocked,
 * and removed when the vault file is deleted.
 */
public final class PinnedWidget {
    private static final String TAG = PinnedWidget.class.getSimpleName();
    private static final String DIR = "widget";
    private static final String FILENAME = "pinned.json";
    private static final String ICON_DIR = "icons";
    private static final int ICON_SIZE = 128;

    private PinnedWidget() {

    }

    public static class Item {
        public final String uuid;
        public final String label;
        @Nullable public final String accountName;
        @Nullable public final File icon;

        Item(String uuid, String label, @Nullable String accountName, @Nullable File icon) {
            this.uuid = uuid;
            this.label = label;
            this.accountName = accountName;
            this.icon = icon;
        }
    }

    /**
     * Writes the cache for the given vault entries and redraws the widgets.
     * Errors are only logged: the widget must never get in the way of saving the vault.
     */
    public static void update(@NonNull Context context, @NonNull Collection<VaultEntry> entries) {
        update(context, entries, new Preferences(context).isWidgetAccountNamesEnabled());
    }

    public static void update(@NonNull Context context, @NonNull Collection<VaultEntry> entries, boolean withAccountNames) {
        try {
            write(context, entries, withAccountNames);
        } catch (IOException | JSONException | RuntimeException e) {
            Log.e(TAG, "Unable to update the widget cache", e);
        }
        notifyWidgets(context);
    }

    /**
     * Removes the cache, for example after the vault file was deleted.
     */
    public static void clear(@NonNull Context context) {
        deleteRecursive(getDir(context));
        notifyWidgets(context);
    }

    @NonNull
    public static List<Item> read(@NonNull Context context) {
        AtomicFile file = new AtomicFile(new File(getDir(context), FILENAME));
        if (!file.getBaseFile().exists()) {
            return Collections.emptyList();
        }

        List<Item> items = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(new String(file.readFully(), StandardCharsets.UTF_8));
            File iconDir = getIconDir(context);
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.getJSONObject(i);
                String iconName = obj.optString("icon", "");
                File icon = iconName.isEmpty() ? null : new File(iconDir, iconName);
                String accountName = obj.optString("account", "");
                items.add(new Item(obj.getString("uuid"), obj.optString("label", ""),
                        accountName.isEmpty() ? null : accountName,
                        icon != null && icon.exists() ? icon : null));
            }
        } catch (IOException | JSONException e) {
            Log.e(TAG, "Unable to read the widget cache", e);
            return Collections.emptyList();
        }

        return items;
    }

    private static void write(Context context, Collection<VaultEntry> entries, boolean withAccountNames)
            throws IOException, JSONException {
        File iconDir = getIconDir(context);
        if (!iconDir.exists() && !iconDir.mkdirs()) {
            throw new IOException("Unable to create " + iconDir);
        }

        JSONArray array = new JSONArray();
        Set<String> usedIcons = new HashSet<>();
        for (VaultEntry entry : entries) {
            if (!entry.isFavorite()) {
                continue;
            }

            JSONObject obj = new JSONObject();
            obj.put("uuid", entry.getUUID().toString());
            obj.put("label", entry.getIssuer());
            if (withAccountNames) {
                obj.put("account", entry.getName());
            }

            String iconName = writeIcon(iconDir, entry.getIcon());
            if (iconName != null) {
                obj.put("icon", iconName);
                usedIcons.add(iconName);
            }
            array.put(obj);
        }

        AtomicFile file = new AtomicFile(new File(getDir(context), FILENAME));
        FileOutputStream stream = file.startWrite();
        try {
            stream.write(array.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(stream);
        } catch (IOException e) {
            file.failWrite(stream);
            throw e;
        }

        // Drop the icons of accounts that are no longer pinned
        File[] icons = iconDir.listFiles();
        if (icons != null) {
            for (File icon : icons) {
                if (!usedIcons.contains(icon.getName())) {
                    //noinspection ResultOfMethodCallIgnored
                    icon.delete();
                }
            }
        }
    }

    /**
     * Stores the icon as a small PNG named after its hash, so an icon is only drawn again when it changes.
     */
    @Nullable
    private static String writeIcon(File iconDir, @Nullable VaultEntryIcon icon) throws IOException {
        if (icon == null) {
            return null;
        }

        String name = BaseEncoding.base16().lowerCase().encode(icon.getHash()) + ".png";
        File file = new File(iconDir, name);
        if (file.exists()) {
            return name;
        }

        Bitmap rendered = render(icon);
        if (rendered == null) {
            return null;
        }
        Bitmap bitmap = cropCircle(rendered);
        rendered.recycle();

        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        } finally {
            bitmap.recycle();
        }
        return name;
    }

    @Nullable
    private static Bitmap render(VaultEntryIcon icon) {
        if (icon.getType() == IconType.SVG) {
            try {
                SVG svg = SVG.getFromInputStream(new ByteArrayInputStream(icon.getBytes()));
                Bitmap bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888);
                svg.renderToCanvas(new Canvas(bitmap), new RectF(0, 0, ICON_SIZE, ICON_SIZE));
                return bitmap;
            } catch (Exception e) {
                Log.e(TAG, "Unable to draw an SVG icon for the widget", e);
                return null;
            }
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(icon.getBytes(), 0, icon.getBytes().length, options);
        int sample = 1;
        while (Math.min(options.outWidth, options.outHeight) / (sample * 2) >= ICON_SIZE) {
            sample *= 2;
        }
        options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        Bitmap decoded = BitmapFactory.decodeByteArray(icon.getBytes(), 0, icon.getBytes().length, options);
        if (decoded == null) {
            return null;
        }
        Bitmap scaled = Bitmap.createScaledBitmap(decoded, ICON_SIZE, ICON_SIZE, true);
        if (scaled != decoded) {
            decoded.recycle();
        }
        return scaled;
    }

    /**
     * Icons are round in the app, so they are round in the widget too.
     */
    private static Bitmap cropCircle(Bitmap source) {
        Bitmap out = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.drawCircle(ICON_SIZE / 2f, ICON_SIZE / 2f, ICON_SIZE / 2f, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(source, null, new RectF(0, 0, ICON_SIZE, ICON_SIZE), paint);
        return out;
    }

    public static void notifyWidgets(@NonNull Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) {
            return;
        }
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, PinnedWidgetProvider.class));
        if (ids.length > 0) {
            manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_list);
            PinnedWidgetProvider.updateWidgets(context, manager, ids);
        }
    }

    private static File getDir(Context context) {
        return new File(context.getNoBackupFilesDir(), DIR);
    }

    private static File getIconDir(Context context) {
        return new File(getDir(context), ICON_DIR);
    }

    private static void deleteRecursive(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursive(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }
}

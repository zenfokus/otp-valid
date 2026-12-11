package com.beemdevelopment.aegis.ui.views;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.FolderListBuilder;

public class FolderHeaderHolder extends RecyclerView.ViewHolder {
    private final TextView _name;
    private final TextView _count;
    private final ImageView _icon;
    private final ImageView _chevron;

    public FolderHeaderHolder(@NonNull View view) {
        super(view);
        _name = view.findViewById(R.id.folder_name);
        _count = view.findViewById(R.id.folder_count);
        _icon = view.findViewById(R.id.folder_icon);
        _chevron = view.findViewById(R.id.folder_chevron);
    }

    public void setData(@NonNull FolderListBuilder.Section section) {
        Context context = itemView.getContext();

        String name;
        boolean showIcon = true;
        boolean showCount = true;
        switch (section.getType()) {
            case FAVORITES:
                name = context.getString(R.string.folder_favorites);
                _icon.setImageResource(R.drawable.ic_otp_pin);
                showCount = section.isCollapsible();
                break;
            case UNGROUPED:
                name = context.getString(R.string.folder_no_folder);
                _icon.setImageResource(R.drawable.ic_outline_folder_24);
                break;
            case SYSTEM:
                name = context.getString(R.string.folder_section_system);
                showIcon = false;
                showCount = false;
                break;
            case FOLDERS:
                name = context.getString(R.string.folder_section_own);
                showIcon = false;
                showCount = false;
                break;
            case FOLDER:
                name = section.getCount() == 0
                        ? context.getString(R.string.folder_empty)
                        : context.getResources().getQuantityString(R.plurals.folder_account_count, section.getCount(), section.getCount());
                showIcon = false;
                showCount = false;
                break;
            default:
                name = section.getName();
                _icon.setImageResource(R.drawable.ic_outline_folder_24);
                break;
        }

        _name.setText(name);
        _icon.setVisibility(showIcon ? View.VISIBLE : View.GONE);
        _count.setVisibility(showCount ? View.VISIBLE : View.GONE);
        _count.setText(String.valueOf(section.getCount()));
        _chevron.setVisibility(section.isCollapsible() ? View.VISIBLE : View.GONE);
        _chevron.setRotation(section.isCollapsed() ? -90f : 0f);

        if (section.isCollapsible()) {
            String state = context.getString(section.isCollapsed() ? R.string.folder_collapsed : R.string.folder_expanded);
            itemView.setContentDescription(name + ", " + context.getResources().getQuantityString(R.plurals.folder_account_count, section.getCount(), section.getCount()) + ", " + state);
        } else {
            itemView.setContentDescription(null);
        }
    }
}

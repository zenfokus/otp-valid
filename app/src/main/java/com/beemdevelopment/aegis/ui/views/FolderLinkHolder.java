package com.beemdevelopment.aegis.ui.views;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.FolderListBuilder;

/**
 * A folder in the folder overview: icon, name, number of accounts and a chevron.
 */
public class FolderLinkHolder extends RecyclerView.ViewHolder {
    private final ImageView _icon;
    private final TextView _name;
    private final TextView _count;

    public FolderLinkHolder(@NonNull View view) {
        super(view);
        _icon = view.findViewById(R.id.folder_link_icon);
        _name = view.findViewById(R.id.folder_link_name);
        _count = view.findViewById(R.id.folder_link_count);
    }

    public void setData(@NonNull FolderListBuilder.FolderLink link) {
        Context context = itemView.getContext();
        String name = getName(context, link);

        switch (link.getType()) {
            case ALL:
                _icon.setImageResource(R.drawable.ic_otp_list);
                break;
            case UNGROUPED:
                _icon.setImageResource(R.drawable.ic_otp_tray);
                break;
            default:
                _icon.setImageResource(R.drawable.ic_outline_folder_24);
                break;
        }

        _name.setText(name);
        _count.setText(String.valueOf(link.getCount()));
        itemView.setContentDescription(name + ", " + context.getResources().getQuantityString(R.plurals.folder_account_count, link.getCount(), link.getCount()));
    }

    @NonNull
    public static String getName(@NonNull Context context, @NonNull FolderListBuilder.FolderLink link) {
        switch (link.getType()) {
            case ALL:
                return context.getString(R.string.folder_all_accounts);
            case UNGROUPED:
                return context.getString(R.string.folder_no_folder);
            default:
                return link.getName() != null ? link.getName() : "";
        }
    }
}

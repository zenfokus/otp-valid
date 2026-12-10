package com.beemdevelopment.aegis.ui.views;

import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.vault.VaultGroup;

public class GroupHolder extends RecyclerView.ViewHolder {
    private final View _row;
    private final TextView _slotName;
    private final TextView _slotCount;
    private final ImageView _dragHandle;
    private final View _divider;

    public GroupHolder(final View view) {
        super(view);
        _row = view.findViewById(R.id.group_row);
        _slotName = view.findViewById(R.id.text_group_name);
        _slotCount = view.findViewById(R.id.text_group_count);
        _dragHandle = view.findViewById(R.id.button_drag);
        _divider = view.findViewById(R.id.group_divider);
    }

    public void setData(VaultGroup group, int entryCount, boolean isLast) {
        _slotName.setText(group.getName());
        _slotCount.setText(itemView.getResources().getQuantityString(R.plurals.folder_account_count, entryCount, entryCount));
        _divider.setVisibility(isLast ? View.GONE : View.VISIBLE);
    }

    public void setOnRowClickListener(View.OnClickListener listener) {
        _row.setOnClickListener(listener);
    }

    public View getDragHandle() {
        return _dragHandle;
    }
}

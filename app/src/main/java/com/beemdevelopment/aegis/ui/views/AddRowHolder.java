package com.beemdevelopment.aegis.ui.views;

import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;

/**
 * The "add" row at the end of the folder overview and of every folder.
 */
public class AddRowHolder extends RecyclerView.ViewHolder {
    private final TextView _label;

    public AddRowHolder(@NonNull View view) {
        super(view);
        _label = view.findViewById(R.id.add_row_label);
    }

    public void setData(boolean inOverview) {
        _label.setText(inOverview ? R.string.add_folder_or_account : R.string.add_account);
    }
}

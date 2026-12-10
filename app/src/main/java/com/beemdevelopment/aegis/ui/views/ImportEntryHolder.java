package com.beemdevelopment.aegis.ui.views;

import android.content.Context;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.TextDrawableHelper;
import com.beemdevelopment.aegis.ui.models.ImportEntry;
import com.beemdevelopment.aegis.vault.VaultEntry;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;

public class ImportEntryHolder extends RecyclerView.ViewHolder implements ImportEntry.Listener {
    private final ImageView _icon;
    private final TextView _issuer;
    private final TextView _accountName;
    private final TextView _duplicate;
    private final MaterialCheckBox _checkbox;

    private ImportEntry _data;

    public ImportEntryHolder(final View view) {
        super(view);

        _icon = view.findViewById(R.id.ivTextDrawable);
        _issuer = view.findViewById(R.id.profile_issuer);
        _accountName = view.findViewById(R.id.profile_account_name);
        _duplicate = view.findViewById(R.id.text_duplicate);
        _checkbox = view.findViewById(R.id.checkbox_import_entry);
    }

    public void setData(ImportEntry data, boolean replaceContents) {
        _data = data;

        Context context = itemView.getContext();
        VaultEntry entry = _data.getEntry();
        boolean hasIssuer = !entry.getIssuer().isEmpty();
        _issuer.setText(hasIssuer ? entry.getIssuer() : (!entry.getName().isEmpty() ? entry.getName() : context.getString(R.string.unknown_issuer)));
        _accountName.setText(hasIssuer ? entry.getName() : "");
        _accountName.setVisibility(hasIssuer && !entry.getName().isEmpty() ? View.VISIBLE : View.GONE);
        _icon.setImageDrawable(TextDrawableHelper.generate(entry.getIssuer(), entry.getName(), _icon));
        _duplicate.setVisibility(_data.isDuplicate() && !replaceContents ? View.VISIBLE : View.GONE);
        _checkbox.setChecked(_data.isChecked());
    }

    void setCorners(boolean first, boolean last) {
        ImportEntriesAdapter.applyCorners((MaterialCardView) itemView, first, last);
    }

    public ImportEntry getData() {
        return _data;
    }

    @Override
    public void onCheckedChanged(boolean value) {
        _checkbox.setChecked(value);
    }
}

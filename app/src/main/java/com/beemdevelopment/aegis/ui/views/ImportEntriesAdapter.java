package com.beemdevelopment.aegis.ui.views;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.beemdevelopment.aegis.R;
import com.beemdevelopment.aegis.helpers.MetricsHelper;
import com.beemdevelopment.aegis.ui.models.ImportEntry;
import com.beemdevelopment.aegis.ui.models.ImportSelection;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.ShapeAppearanceModel;

import java.util.ArrayList;
import java.util.List;

/**
 * The preview of an import: the import mode, then the entries grouped by folder,
 * each folder with a tri-state checkbox.
 */
public class ImportEntriesAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final int TYPE_HEADER = 0;
    private static final int TYPE_SECTION = 1;
    private static final int TYPE_ENTRY = 2;

    private final Listener _listener;
    private final List<Object> _items = new ArrayList<>();
    private ImportSelection _selection;
    private boolean _replaceContents;
    private boolean _canReplace = true;

    public ImportEntriesAdapter(@NonNull Listener listener) {
        _listener = listener;
    }

    public void setSelection(@NonNull ImportSelection selection) {
        _selection = selection;
        _items.clear();
        for (ImportSelection.Section section : selection.getSections()) {
            _items.add(section);
            _items.addAll(section.getEntries());
        }
        notifyDataSetChanged();
    }

    public void setReplaceContents(boolean replace) {
        _replaceContents = replace;
    }

    public void setCanReplace(boolean canReplace) {
        _canReplace = canReplace;
    }

    /**
     * Rebinds the header and the folder checkboxes after the selection changed.
     */
    public void refreshSelectionState() {
        for (int i = 0; i < getItemCount(); i++) {
            if (getItemViewType(i) != TYPE_ENTRY) {
                notifyItemChanged(i, Boolean.TRUE);
            }
        }
    }

    @Override
    public int getItemCount() {
        return _selection == null ? 0 : _items.size() + 1;
    }

    @Override
    public int getItemViewType(int position) {
        if (position == 0) {
            return TYPE_HEADER;
        }
        return _items.get(position - 1) instanceof ImportSelection.Section ? TYPE_SECTION : TYPE_ENTRY;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        switch (viewType) {
            case TYPE_HEADER:
                return new HeaderHolder(inflater.inflate(R.layout.card_import_header, parent, false));
            case TYPE_SECTION:
                return new SectionHolder(inflater.inflate(R.layout.card_import_section, parent, false));
            default:
                return new ImportEntryHolder(inflater.inflate(R.layout.card_import_entry, parent, false));
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        if (holder instanceof HeaderHolder) {
            ((HeaderHolder) holder).bind();
        } else if (holder instanceof SectionHolder) {
            ((SectionHolder) holder).bind((ImportSelection.Section) _items.get(position - 1));
        } else {
            ImportEntryHolder entryHolder = (ImportEntryHolder) holder;
            ImportEntry entry = (ImportEntry) _items.get(position - 1);
            entry.setOnCheckedChangedListener(entryHolder);
            entryHolder.setData(entry, _replaceContents);
            entryHolder.setCorners(isFirstInSection(position - 1), isLastInSection(position - 1));
            holder.itemView.setOnClickListener(v -> {
                entry.setIsChecked(!entry.isChecked());
                // the same entry may be shown in more than one folder
                notifyEntryChanged(entry);
                _listener.onSelectionChanged();
            });
        }
    }

    private void notifyEntryChanged(ImportEntry entry) {
        for (int i = 0; i < _items.size(); i++) {
            if (_items.get(i) == entry) {
                notifyItemChanged(i + 1, Boolean.TRUE);
            }
        }
    }

    @Override
    public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
        if (holder instanceof ImportEntryHolder && ((ImportEntryHolder) holder).getData() != null) {
            ((ImportEntryHolder) holder).getData().setOnCheckedChangedListener(null);
        }
    }

    private boolean isFirstInSection(int index) {
        return index == 0 || _items.get(index - 1) instanceof ImportSelection.Section;
    }

    private boolean isLastInSection(int index) {
        return index == _items.size() - 1 || _items.get(index + 1) instanceof ImportSelection.Section;
    }

    private class HeaderHolder extends RecyclerView.ViewHolder {
        private final MaterialButtonToggleGroup _toggle;
        private final MaterialButton _replaceButton;
        private final TextView _count;
        private final MaterialButton _selectAll;

        HeaderHolder(@NonNull View view) {
            super(view);
            _toggle = view.findViewById(R.id.toggle_import_mode);
            _replaceButton = view.findViewById(R.id.button_mode_replace);
            _count = view.findViewById(R.id.text_selected_count);
            _selectAll = view.findViewById(R.id.button_select_all);

            _toggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
                if (!isChecked) {
                    return;
                }
                boolean replace = checkedId == R.id.button_mode_replace;
                if (replace != _replaceContents) {
                    _listener.onReplaceContentsChanged(replace);
                }
            });
            _selectAll.setOnClickListener(v -> {
                _selection.setAllChecked(_selection.getState() != ImportSelection.CheckState.ALL);
                notifyItemRangeChanged(1, _items.size(), Boolean.TRUE);
                _listener.onSelectionChanged();
            });
        }

        void bind() {
            Context context = itemView.getContext();
            int checkedId = _replaceContents ? R.id.button_mode_replace : R.id.button_mode_add;
            if (_toggle.getCheckedButtonId() != checkedId) {
                _toggle.check(checkedId);
            }
            _replaceButton.setEnabled(_canReplace);
            _count.setText(context.getString(R.string.import_selected_count,
                    _selection.getCheckedCount(), _selection.getEntries().size()));
            _selectAll.setText(_selection.getState() == ImportSelection.CheckState.ALL
                    ? R.string.import_select_none : R.string.import_select_all);
        }
    }

    private class SectionHolder extends RecyclerView.ViewHolder {
        private final ImageView _icon;
        private final TextView _name;
        private final TextView _count;
        private final MaterialCheckBox _checkbox;

        SectionHolder(@NonNull View view) {
            super(view);
            _icon = view.findViewById(R.id.folder_icon);
            _name = view.findViewById(R.id.folder_name);
            _count = view.findViewById(R.id.folder_count);
            _checkbox = view.findViewById(R.id.checkbox_folder);
        }

        void bind(ImportSelection.Section section) {
            Context context = itemView.getContext();
            String name = section.getGroup() != null
                    ? section.getGroup().getName()
                    : context.getString(R.string.folder_no_folder);
            _name.setText(name);
            _icon.setImageResource(R.drawable.ic_outline_folder_24);
            _count.setText(String.valueOf(section.getEntries().size()));

            switch (_selection.getState(section)) {
                case ALL:
                    _checkbox.setCheckedState(MaterialCheckBox.STATE_CHECKED);
                    break;
                case SOME:
                    _checkbox.setCheckedState(MaterialCheckBox.STATE_INDETERMINATE);
                    break;
                default:
                    _checkbox.setCheckedState(MaterialCheckBox.STATE_UNCHECKED);
                    break;
            }

            itemView.setContentDescription(context.getString(R.string.import_folder_checkbox_description, name));
            itemView.setOnClickListener(v -> {
                _selection.toggleSection(section);
                notifyItemRangeChanged(1, _items.size(), Boolean.TRUE);
                _listener.onSelectionChanged();
            });
        }
    }

    public interface Listener {
        void onSelectionChanged();

        void onReplaceContentsChanged(boolean replace);
    }

    static ShapeAppearanceModel buildCorners(Context context, boolean first, boolean last) {
        float radius = MetricsHelper.convertDpToPixels(context, 14);
        ShapeAppearanceModel.Builder builder = ShapeAppearanceModel.builder();
        if (first) {
            builder.setTopLeftCorner(CornerFamily.ROUNDED, radius);
            builder.setTopRightCorner(CornerFamily.ROUNDED, radius);
        }
        if (last) {
            builder.setBottomLeftCorner(CornerFamily.ROUNDED, radius);
            builder.setBottomRightCorner(CornerFamily.ROUNDED, radius);
        }
        return builder.build();
    }

    static void applyCorners(MaterialCardView card, boolean first, boolean last) {
        card.setShapeAppearanceModel(buildCorners(card.getContext(), first, last));
    }
}
